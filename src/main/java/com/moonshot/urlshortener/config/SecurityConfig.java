package com.moonshot.urlshortener.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Personal-shortener access model: visitors may only follow short links (and
 * hosting platforms may probe health). Creating, listing, editing and deleting
 * links, the dashboard, API docs and metrics all require the owner's login.
 *
 * <p>The owner account comes from {@code spring.security.user.name/password}
 * (env: {@code SPRING_SECURITY_USER_NAME}, {@code SPRING_SECURITY_USER_PASSWORD}).
 * If no password is configured, Spring Boot generates a random one at startup and
 * logs it, so there is never a known default password.
 */
@Configuration
public class SecurityConfig {

    /** Same pattern as RedirectController's mapping, so only real short codes are public. */
    static final String SHORT_CODE_PATH = "/{shortCode:[0-9A-Za-z]{1,16}}";

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.GET, SHORT_CODE_PATH).permitAll()
                        .requestMatchers(HttpMethod.GET, "/actuator/health").permitAll()
                        // Error dispatches (e.g. the 404 for an unknown short code).
                        .requestMatchers("/error").permitAll()
                        .anyRequest().authenticated())
                .httpBasic(Customizer.withDefaults())
                // Stateless JSON API authenticated per request: there is no session
                // cookie for a cross-site request to ride on, and the JSON endpoints
                // require Content-Type: application/json, which forces a CORS
                // preflight that no other origin is allowed to pass.
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS));
        return http.build();
    }
}
