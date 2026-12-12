package com.moonshot.urlshortener.repository;

import java.time.Instant;
import java.util.Optional;

import com.moonshot.urlshortener.domain.UrlMapping;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UrlMappingRepository extends JpaRepository<UrlMapping, Long> {

    Optional<UrlMapping> findByShortCode(String shortCode);

    boolean existsByShortCode(String shortCode);

    Page<UrlMapping> findAllByOrderByCreatedAtDesc(Pageable pageable);

    Page<UrlMapping> findAllByOwnerIdOrderByCreatedAtDesc(Long ownerId, Pageable pageable);

    /** Hands links created before accounts existed to the admin. */
    @Modifying
    @Query("update UrlMapping u set u.ownerId = :ownerId where u.ownerId is null")
    int claimUnowned(@Param("ownerId") Long ownerId);

    @Modifying
    @Query("delete from UrlMapping u where u.expiresAt is not null and u.expiresAt < :now")
    int deleteExpired(@Param("now") Instant now);
}
