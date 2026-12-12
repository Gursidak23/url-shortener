package com.moonshot.urlshortener.controller;

import com.moonshot.urlshortener.domain.AppUser;
import com.moonshot.urlshortener.dto.LoginRequest;
import com.moonshot.urlshortener.dto.SessionResponse;
import com.moonshot.urlshortener.dto.SignupRequest;
import com.moonshot.urlshortener.exception.AccountException;
import com.moonshot.urlshortener.security.AccountPrincipal;
import com.moonshot.urlshortener.security.AccountProperties;
import com.moonshot.urlshortener.security.AuthThrottle;
import com.moonshot.urlshortener.security.RememberMe;
import com.moonshot.urlshortener.service.AccountService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Sign-up and sign-in for the web app. Signing out is {@code POST /api/v1/auth/logout},
 * handled by Spring Security's logout filter.
 */
@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Accounts", description = "Sign up, sign in and the current session")
public class AuthController {

    private final AccountService accounts;
    private final AccountProperties properties;
    private final AuthenticationManager authenticationManager;
    private final SessionAuthenticationStrategy sessionStrategy;
    private final SecurityContextRepository contextRepository;
    private final RememberMe rememberMe;
    private final AuthThrottle throttle;

    public AuthController(AccountService accounts, AccountProperties properties,
                          AuthenticationManager authenticationManager, SessionAuthenticationStrategy sessionStrategy,
                          SecurityContextRepository contextRepository, RememberMe rememberMe, AuthThrottle throttle) {
        this.accounts = accounts;
        this.properties = properties;
        this.authenticationManager = authenticationManager;
        this.sessionStrategy = sessionStrategy;
        this.contextRepository = contextRepository;
        this.rememberMe = rememberMe;
        this.throttle = throttle;
    }

    @GetMapping("/session")
    @Operation(summary = "Who is signed in, and whether sign-up is open")
    public SessionResponse session(@AuthenticationPrincipal AccountPrincipal me) {
        return describe(me);
    }

    @PostMapping("/login")
    @Operation(summary = "Sign in; sets the session cookie (and remember-me cookie if asked)")
    public SessionResponse login(@Valid @RequestBody LoginRequest body,
                                 HttpServletRequest request, HttpServletResponse response) {
        String username = AccountService.normalise(body.username());
        String ip = request.getRemoteAddr();
        if (throttle.loginBlocked(ip, username)) {
            throw new AccountException(HttpStatus.TOO_MANY_REQUESTS,
                    "Too many failed sign-ins. Wait 15 minutes and try again.");
        }
        Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(username, body.password()));
        } catch (AuthenticationException ex) {
            throttle.loginFailed(ip, username);
            throw new BadCredentialsException("Wrong username or password.");
        }
        throttle.loginSucceeded(ip, username);
        establish(authentication, body.remember(), request, response);
        return describe((AccountPrincipal) authentication.getPrincipal());
    }

    @PostMapping("/signup")
    @Operation(summary = "Create an account and sign in")
    public ResponseEntity<SessionResponse> signup(@Valid @RequestBody SignupRequest body,
                                                  HttpServletRequest request, HttpServletResponse response) {
        String ip = request.getRemoteAddr();
        if (throttle.signupBlocked(ip)) {
            throw new AccountException(HttpStatus.TOO_MANY_REQUESTS,
                    "Too many new accounts from this network. Try again in an hour.");
        }
        AppUser user = accounts.signup(body.username(), body.password(), body.inviteCode());
        throttle.signedUp(ip);

        AccountPrincipal principal = AccountPrincipal.of(user);
        Authentication authentication = UsernamePasswordAuthenticationToken.authenticated(
                principal, null, principal.getAuthorities());
        establish(authentication, true, request, response);
        principal.eraseCredentials();
        return ResponseEntity.status(HttpStatus.CREATED).body(describe(principal));
    }

    /** Stores the sign-in in the session, rotates session id and CSRF token, and optionally remembers it. */
    private void establish(Authentication authentication, boolean remember,
                           HttpServletRequest request, HttpServletResponse response) {
        sessionStrategy.onAuthentication(authentication, request, response);
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        contextRepository.saveContext(context, request, response);
        if (remember) {
            rememberMe.remember(request, response, authentication);
        }
        // The CSRF strategy above cleared the old token; issue the new one in this response.
        CsrfToken csrf = (CsrfToken) request.getAttribute(CsrfToken.class.getName());
        if (csrf != null) {
            csrf.getToken();
        }
    }

    private SessionResponse describe(AccountPrincipal me) {
        boolean signupEnabled = properties.signupEnabled();
        boolean inviteRequired = signupEnabled && properties.inviteRequired();
        if (me == null) {
            return new SessionResponse(false, null, false, signupEnabled, inviteRequired);
        }
        return new SessionResponse(true, me.getUsername(), me.isAdmin(), signupEnabled, inviteRequired);
    }
}
