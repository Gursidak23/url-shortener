package com.moonshot.urlshortener.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.moonshot.urlshortener.domain.AppUser;
import com.moonshot.urlshortener.exception.AccountException;
import com.moonshot.urlshortener.repository.AppUserRepository;
import com.moonshot.urlshortener.security.AccountProperties;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;

class AccountServiceTest {

    private final AppUserRepository users = mock(AppUserRepository.class);
    private final PasswordEncoder encoder = PasswordEncoderFactories.createDelegatingPasswordEncoder();

    private AccountService service(boolean open, String invite) {
        return new AccountService(users, encoder, new AccountProperties(open, invite, "", 30, 10));
    }

    @Test
    void signupStoresLowerCaseNameAndHashedPassword() {
        when(users.saveAndFlush(any(AppUser.class))).thenAnswer(inv -> inv.getArgument(0));

        AppUser user = service(true, "").signup("  Alice.B ", "a long password", null);

        assertThat(user.getUsername()).isEqualTo("alice.b");
        assertThat(user.isAdmin()).isFalse();
        assertThat(user.getPasswordHash()).startsWith("{bcrypt}");
        assertThat(encoder.matches("a long password", user.getPasswordHash())).isTrue();
    }

    @Test
    void closedSignupIsRefused() {
        assertThatThrownBy(() -> service(false, "").signup("alice", "a long password", null))
                .isInstanceOf(AccountException.class)
                .extracting(e -> ((AccountException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
        verify(users, never()).saveAndFlush(any());
    }

    @Test
    void inviteCodeMustMatchWhenConfigured() {
        when(users.saveAndFlush(any(AppUser.class))).thenAnswer(inv -> inv.getArgument(0));
        AccountService invited = service(true, "let-me-in");

        assertThatThrownBy(() -> invited.signup("alice", "a long password", "wrong"))
                .isInstanceOf(AccountException.class);
        assertThatThrownBy(() -> invited.signup("alice", "a long password", null))
                .isInstanceOf(AccountException.class);
        assertThat(invited.signup("alice", "a long password", " let-me-in ").getUsername()).isEqualTo("alice");
    }

    @Test
    void usernameRules() {
        AccountService open = service(true, "");
        for (String bad : new String[] {"ab", "-alice", "al ice", "alice!", "x".repeat(33)}) {
            assertThatThrownBy(() -> open.signup(bad, "a long password", null))
                    .as(bad).isInstanceOf(AccountException.class);
        }
    }

    @Test
    void passwordRules() {
        AccountService open = service(true, "");
        assertThatThrownBy(() -> open.signup("alice", "short", null)).isInstanceOf(AccountException.class);
        assertThatThrownBy(() -> open.signup("alice", "é".repeat(40), null)).isInstanceOf(AccountException.class);
        assertThatThrownBy(() -> open.signup("alicealice", "AliceAlice", null)).isInstanceOf(AccountException.class);
    }

    @Test
    void takenUsernameIs409() {
        when(users.existsByUsername("alice")).thenReturn(true);

        assertThatThrownBy(() -> service(true, "").signup("Alice", "a long password", null))
                .isInstanceOf(AccountException.class)
                .extracting(e -> ((AccountException) e).getStatus()).isEqualTo(HttpStatus.CONFLICT);
    }
}
