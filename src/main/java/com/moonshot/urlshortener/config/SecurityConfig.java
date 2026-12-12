package com.moonshot.urlshortener.config;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonshot.urlshortener.security.AccountProperties;
import com.moonshot.urlshortener.security.AccountUserDetailsService;
import com.moonshot.urlshortener.security.JsonSecurityErrors;
import com.moonshot.urlshortener.security.RememberMe;
import com.moonshot.urlshortener.security.SpaCsrf;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.autoconfigure.security.SecurityProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.authentication.session.CompositeSessionAuthenticationStrategy;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;
import org.springframework.security.web.context.DelegatingSecurityContextRepository;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.util.matcher.RequestMatcher;

/**
 * Access model with accounts:
 *
 * <ul>
 *   <li>Public: following short links, the health probe, the web app's own files
 *       (it shows a sign-in screen), and signing up or in.</li>
 *   <li>Any signed-in account: creating links and managing its own links.</li>
 *   <li>Admin only (the account from {@code SPRING_SECURITY_USER_NAME/PASSWORD}):
 *       everyone's links, the admin endpoints and metrics.</li>
 * </ul>
 *
 * <p>The browser app signs in through {@code /api/v1/auth/*} and then holds a
 * session cookie (plus an optional 30-day remember-me cookie), protected by a
 * CSRF token. Scripts can keep sending HTTP Basic credentials on each request;
 * those requests don't use cookies, so they don't need the CSRF token.
 */
@Configuration
public class SecurityConfig {

    /** Same pattern as RedirectController's mapping, so only real short codes are public. */
    static final String SHORT_CODE_PATH = "/{shortCode:[0-9A-Za-z]{1,16}}";

    /** Requests authenticated by an Authorization: Basic header rather than by cookies. */
    private static final RequestMatcher BASIC_AUTH = (HttpServletRequest request) -> {
        String header = request.getHeader("Authorization");
        return header != null && header.regionMatches(true, 0, "Basic ", 0, 6);
    };

    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    @Bean
    AuthenticationManager authenticationManager(AccountUserDetailsService users, PasswordEncoder passwordEncoder) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider();
        provider.setUserDetailsService(users);
        provider.setPasswordEncoder(passwordEncoder);
        return new ProviderManager(provider);
    }

    @Bean
    CookieCsrfTokenRepository csrfTokenRepository() {
        return CookieCsrfTokenRepository.withHttpOnlyFalse();
    }

    @Bean
    SecurityContextRepository securityContextRepository() {
        return new DelegatingSecurityContextRepository(
                new RequestAttributeSecurityContextRepository(),
                new HttpSessionSecurityContextRepository());
    }

    /** New session id on sign-in (session fixation) and a fresh CSRF token. */
    @Bean
    SessionAuthenticationStrategy sessionAuthenticationStrategy(CookieCsrfTokenRepository csrfTokenRepository) {
        return new CompositeSessionAuthenticationStrategy(List.of(
                new ChangeSessionIdAuthenticationStrategy(),
                new CsrfAuthenticationStrategy(csrfTokenRepository)));
    }

    @Bean
    RememberMe rememberMe(AccountProperties accounts, SecurityProperties security, AccountUserDetailsService users) {
        return new RememberMe(rememberMeKey(accounts, security), users, accounts.rememberMeDays());
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, ObjectMapper objectMapper,
                                            CookieCsrfTokenRepository csrfTokenRepository,
                                            SecurityContextRepository securityContextRepository,
                                            RememberMe rememberMe) throws Exception {
        JsonSecurityErrors errors = new JsonSecurityErrors(objectMapper);
        http
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.GET, SHORT_CODE_PATH).permitAll()
                        .requestMatchers(HttpMethod.GET, "/actuator/health").permitAll()
                        // Error dispatches (e.g. the 404 for an unknown short code).
                        .requestMatchers("/error").permitAll()
                        // The web app's shell: it holds no data and shows the sign-in screen.
                        .requestMatchers(HttpMethod.GET, "/", "/index.html", "/css/**", "/js/**", "/favicon.ico")
                        .permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/auth/session").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/login", "/api/v1/auth/signup").permitAll()
                        .requestMatchers("/api/v1/admin/**", "/actuator/**").hasRole("ADMIN")
                        .anyRequest().authenticated())
                .httpBasic(basic -> basic.authenticationEntryPoint(errors))
                .exceptionHandling(ex -> ex.authenticationEntryPoint(errors).accessDeniedHandler(errors))
                .csrf(csrf -> csrf
                        .csrfTokenRepository(csrfTokenRepository)
                        .csrfTokenRequestHandler(new SpaCsrf.RequestHandler())
                        .ignoringRequestMatchers(BASIC_AUTH))
                .addFilterAfter(new SpaCsrf.CookieFilter(), BasicAuthenticationFilter.class)
                .securityContext(context -> context.securityContextRepository(securityContextRepository))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
                .rememberMe(remember -> remember.rememberMeServices(rememberMe).key(rememberMe.getKey()))
                .logout(logout -> logout
                        .logoutUrl("/api/v1/auth/logout")
                        .logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT))
                        .deleteCookies("JSESSIONID", RememberMe.COOKIE));
        return http.build();
    }

    /**
     * The configured key, or one derived from the admin password so a restart
     * (or a sleeping free-tier instance waking up) doesn't sign everyone out.
     */
    static String rememberMeKey(AccountProperties accounts, SecurityProperties security) {
        if (accounts.rememberMeKey() != null && !accounts.rememberMeKey().isBlank()) {
            return accounts.rememberMeKey();
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(
                    ("compression-engine/remember-me/" + security.getUser().getPassword())
                            .getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
