package com.moonshot.urlshortener.security;

import java.time.Instant;

import com.moonshot.urlshortener.domain.AppUser;
import com.moonshot.urlshortener.repository.AppUserRepository;
import com.moonshot.urlshortener.repository.UrlMappingRepository;
import com.moonshot.urlshortener.service.AccountService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.security.SecurityProperties;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keeps the admin account in step with {@code spring.security.user.name/password}
 * (env {@code SPRING_SECURITY_USER_NAME} / {@code SPRING_SECURITY_USER_PASSWORD}):
 * created on first start, password and admin flag re-applied on every start, so
 * changing the env var and restarting is how the admin password is changed.
 *
 * <p>Also gives the admin every link that has no owner, i.e. links created
 * before accounts existed.
 */
@Component
public class AccountBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AccountBootstrap.class);

    private final SecurityProperties security;
    private final AppUserRepository users;
    private final UrlMappingRepository links;
    private final PasswordEncoder passwordEncoder;

    public AccountBootstrap(SecurityProperties security, AppUserRepository users,
                            UrlMappingRepository links, PasswordEncoder passwordEncoder) {
        this.security = security;
        this.users = users;
        this.links = links;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        SecurityProperties.User configured = security.getUser();
        String username = AccountService.normalise(configured.getName());
        if (username.isEmpty() || username.length() > 32) {
            throw new IllegalStateException("SPRING_SECURITY_USER_NAME must be 1 to 32 characters");
        }
        String password = configured.getPassword();

        AppUser admin = users.findByUsername(username).orElse(null);
        if (admin == null) {
            admin = users.save(new AppUser(username, passwordEncoder.encode(password), true, Instant.now()));
            log.info("Created admin account '{}'", username);
        } else {
            if (!passwordEncoder.matches(password, admin.getPasswordHash())) {
                admin.setPasswordHash(passwordEncoder.encode(password));
                log.info("Admin password for '{}' updated from configuration", username);
            }
            admin.setAdmin(true);
        }

        if (configured.isPasswordGenerated()) {
            // Same behaviour as Spring Boot's default user: never a known default password.
            log.warn("\n\nNo SPRING_SECURITY_USER_PASSWORD set. Admin '{}' password for this run: {}\n",
                    username, password);
        }

        int claimed = links.claimUnowned(admin.getId());
        if (claimed > 0) {
            log.info("Assigned {} link(s) without an owner to admin '{}'", claimed, username);
        }
    }
}
