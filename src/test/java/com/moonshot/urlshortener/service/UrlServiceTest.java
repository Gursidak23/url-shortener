package com.moonshot.urlshortener.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;

import com.moonshot.urlshortener.alias.AliasBloomFilter;
import com.moonshot.urlshortener.cache.UrlCacheService;
import com.moonshot.urlshortener.domain.UrlMapping;
import com.moonshot.urlshortener.exception.AliasAlreadyExistsException;
import com.moonshot.urlshortener.exception.InvalidUrlException;
import com.moonshot.urlshortener.idgen.IdGenerator;
import com.moonshot.urlshortener.exception.NotFoundException;
import com.moonshot.urlshortener.repository.AppUserRepository;
import com.moonshot.urlshortener.repository.ClickRecordRepository;
import com.moonshot.urlshortener.repository.UrlMappingRepository;
import com.moonshot.urlshortener.repository.UrlStatsRepository;
import com.moonshot.urlshortener.security.Viewer;
import com.moonshot.urlshortener.support.TestProps;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class UrlServiceTest {

    @Mock
    UrlMappingRepository repository;
    @Mock
    IdGenerator idGenerator;
    @Mock
    UrlCacheService cache;
    @Mock
    AliasBloomFilter bloomFilter;
    @Mock
    UrlStatsRepository statsRepository;
    @Mock
    ClickRecordRepository clickRepository;
    @Mock
    AppUserRepository userRepository;

    static final Viewer OWNER = new Viewer(1L, false);
    static final Viewer STRANGER = new Viewer(2L, false);
    static final Viewer ADMIN = new Viewer(99L, true);

    UrlService service;

    @BeforeEach
    void setUp() {
        service = new UrlService(repository, idGenerator, TestProps.defaults(), cache, bloomFilter, statsRepository, clickRepository,
                userRepository);
    }

    @Test
    void shortenGeneratesBase62CodeWarmsCacheAndBloom() {
        when(idGenerator.nextId()).thenReturn(56_800_235_584L); // -> "1000000"
        when(repository.saveAndFlush(any(UrlMapping.class))).thenAnswer(inv -> inv.getArgument(0));

        UrlMapping mapping = service.shorten("https://example.com", null, null, 1L);

        assertThat(mapping.getShortCode()).isEqualTo("1000000");
        assertThat(mapping.getLongUrl()).isEqualTo("https://example.com");
        assertThat(mapping.isCustom()).isFalse();
        verify(cache).put(eq("1000000"), any(UrlMapping.class));
        verify(bloomFilter).add("1000000");
    }

    @Test
    void shortenRejectsInvalidUrl() {
        assertThatThrownBy(() -> service.shorten("not a url", null, null, 1L))
                .isInstanceOf(InvalidUrlException.class);
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void shortenRejectsReservedAlias() {
        assertThatThrownBy(() -> service.shorten("https://example.com", "api", null, 1L))
                .isInstanceOf(AliasAlreadyExistsException.class);
    }

    @Test
    void shortenRejectsAliasThatAlreadyExists() {
        when(bloomFilter.mightContain("taken")).thenReturn(true);
        when(repository.existsByShortCode("taken")).thenReturn(true);

        assertThatThrownBy(() -> service.shorten("https://example.com", "taken", null, 1L))
                .isInstanceOf(AliasAlreadyExistsException.class);
    }

    @Test
    void shortenSkipsDbCheckWhenBloomSaysDefinitelyNew() {
        when(bloomFilter.mightContain("fresh")).thenReturn(false);
        when(repository.saveAndFlush(any(UrlMapping.class))).thenAnswer(inv -> inv.getArgument(0));

        UrlMapping mapping = service.shorten("https://example.com", "fresh", null, 1L);

        assertThat(mapping.getShortCode()).isEqualTo("fresh");
        assertThat(mapping.isCustom()).isTrue();
        verify(repository, never()).existsByShortCode(anyString());
    }

    @Test
    void resolveReturnsCachedUrlWithoutTouchingDb() {
        when(cache.get("abc")).thenReturn(new UrlCacheService.Lookup(UrlCacheService.Status.HIT, "https://hit.com"));

        assertThat(service.resolveTargetUrl("abc")).contains("https://hit.com");
        verify(repository, never()).findByShortCode(anyString());
    }

    @Test
    void resolveReturnsEmptyForNegativeCacheWithoutTouchingDb() {
        when(cache.get("neg")).thenReturn(new UrlCacheService.Lookup(UrlCacheService.Status.NEGATIVE, null));

        assertThat(service.resolveTargetUrl("neg")).isEmpty();
        verify(repository, never()).findByShortCode(anyString());
    }

    @Test
    void resolveLoadsFromDbOnMissAndWarmsCache() {
        UrlMapping mapping = new UrlMapping("miss", "https://db.com", Instant.now(), null, false);
        when(cache.get("miss")).thenReturn(new UrlCacheService.Lookup(UrlCacheService.Status.MISS, null));
        when(repository.findByShortCode("miss")).thenReturn(Optional.of(mapping));

        assertThat(service.resolveTargetUrl("miss")).contains("https://db.com");
        verify(cache).put("miss", mapping);
    }

    @Test
    void resolveNegativeCachesUnknownCode() {
        when(cache.get("nope")).thenReturn(new UrlCacheService.Lookup(UrlCacheService.Status.MISS, null));
        when(repository.findByShortCode("nope")).thenReturn(Optional.empty());

        assertThat(service.resolveTargetUrl("nope")).isEmpty();
        verify(cache).putNegative("nope");
    }

    @Test
    void resolveTreatsExpiredMappingAsNotFound() {
        UrlMapping expired = new UrlMapping("old", "https://old.com",
                Instant.now().minusSeconds(3600), Instant.now().minusSeconds(60), false);
        when(cache.get("old")).thenReturn(new UrlCacheService.Lookup(UrlCacheService.Status.MISS, null));
        when(repository.findByShortCode("old")).thenReturn(Optional.of(expired));

        assertThat(service.resolveTargetUrl("old")).isEmpty();
        verify(cache).putNegative("old");
    }

    @Test
    void deleteRemovesMappingStatsAndClicksThenEvictsCache() {
        UrlMapping mapping = new UrlMapping("gone", "https://example.com", Instant.now(), null, true, 1L);
        when(repository.findByShortCode("gone")).thenReturn(Optional.of(mapping));

        service.delete("gone", OWNER);

        verify(clickRepository).deleteByCode("gone");
        verify(statsRepository).deleteById("gone");
        verify(repository).delete(mapping);
        verify(cache).evict("gone");
    }

    @Test
    void deleteUnknownCodeThrowsNotFound() {
        when(repository.findByShortCode("nope")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.delete("nope", OWNER))
                .isInstanceOf(com.moonshot.urlshortener.exception.NotFoundException.class);
    }

    @Test
    void updateChangesDestinationAndRefreshesCache() {
        UrlMapping mapping = new UrlMapping("code1", "https://old.example", Instant.now(), Instant.now().plusSeconds(60), false, 1L);
        when(repository.findByShortCode("code1")).thenReturn(Optional.of(mapping));
        when(repository.saveAndFlush(mapping)).thenReturn(mapping);

        UrlMapping updated = service.update("code1", " https://new.example/path ", null, true, OWNER);

        assertThat(updated.getLongUrl()).isEqualTo("https://new.example/path");
        assertThat(updated.getExpiresAt()).isNull();
        verify(cache).put("code1", mapping);
    }

    @Test
    void updateRejectsInvalidDestination() {
        UrlMapping mapping = new UrlMapping("code1", "https://old.example", Instant.now(), null, false, 1L);
        when(repository.findByShortCode("code1")).thenReturn(Optional.of(mapping));

        assertThatThrownBy(() -> service.update("code1", "javascript:alert(1)", null, false, OWNER))
                .isInstanceOf(InvalidUrlException.class);
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void shortenRecordsTheOwner() {
        when(idGenerator.nextId()).thenReturn(56_800_235_584L);
        when(repository.saveAndFlush(any(UrlMapping.class))).thenAnswer(inv -> inv.getArgument(0));

        assertThat(service.shorten("https://example.com", null, null, 1L).getOwnerId()).isEqualTo(1L);
    }

    @Test
    void someoneElsesLinkLooksMissing() {
        UrlMapping mapping = new UrlMapping("mine", "https://example.com", Instant.now(), null, false, 1L);
        when(repository.findByShortCode("mine")).thenReturn(Optional.of(mapping));

        assertThat(service.getMapping("mine", STRANGER)).isEmpty();
        assertThatThrownBy(() -> service.update("mine", "https://evil.example", null, false, STRANGER))
                .isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.delete("mine", STRANGER))
                .isInstanceOf(NotFoundException.class);
        verify(repository, never()).saveAndFlush(any());
        verify(repository, never()).delete(any(UrlMapping.class));
    }

    @Test
    void adminCanManageAnyLinkIncludingUnowned() {
        UrlMapping owned = new UrlMapping("theirs", "https://example.com", Instant.now(), null, false, 1L);
        UrlMapping legacy = new UrlMapping("legacy", "https://example.com", Instant.now(), null, false, null);
        when(repository.findByShortCode("theirs")).thenReturn(Optional.of(owned));
        when(repository.findByShortCode("legacy")).thenReturn(Optional.of(legacy));

        assertThat(service.getMapping("theirs", ADMIN)).contains(owned);
        assertThat(service.getMapping("legacy", ADMIN)).contains(legacy);
        assertThat(service.getMapping("legacy", OWNER)).isEmpty();
    }

    @Test
    void listShowsOnlyYourOwnLinksUnlessAdmin() {
        when(repository.findAllByOwnerIdOrderByCreatedAtDesc(eq(1L), any()))
                .thenReturn(new org.springframework.data.domain.PageImpl<>(java.util.List.of()));
        when(repository.findAllByOrderByCreatedAtDesc(any()))
                .thenReturn(new org.springframework.data.domain.PageImpl<>(java.util.List.of()));

        service.listRecent(50, OWNER);
        verify(repository).findAllByOwnerIdOrderByCreatedAtDesc(eq(1L), any());
        verify(repository, never()).findAllByOrderByCreatedAtDesc(any());

        service.listRecent(50, ADMIN);
        verify(repository).findAllByOrderByCreatedAtDesc(any());
    }
}
