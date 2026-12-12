package com.moonshot.urlshortener.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.web.authentication.rememberme.TokenBasedRememberMeServices;

/**
 * "Keep me signed in": a signed cookie holding the username, an expiry and an
 * HMAC over both plus the password hash. Changing a password therefore ends
 * every remembered sign-in for that account.
 *
 * <p>Needed on hosts that put the app to sleep: sessions live in memory and are
 * lost on restart, and this cookie signs the person straight back in.
 *
 * <p>The sign-in endpoint takes JSON, not a form, so the stock "remember-me"
 * request parameter is never present; {@link #remember} issues the cookie when
 * the JSON body asks for it.
 */
public class RememberMe extends TokenBasedRememberMeServices {

    public static final String COOKIE = "ce_remember";

    public RememberMe(String key, UserDetailsService userDetailsService, int days) {
        super(key, userDetailsService, RememberMeTokenAlgorithm.SHA256);
        setMatchingAlgorithm(RememberMeTokenAlgorithm.SHA256);
        setCookieName(COOKIE);
        setTokenValiditySeconds(days * 24 * 60 * 60);
    }

    public void remember(HttpServletRequest request, HttpServletResponse response, Authentication authentication) {
        onLoginSuccess(request, response, authentication);
    }
}
