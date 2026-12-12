package com.moonshot.urlshortener.dto;

/**
 * What the web app needs on load: who is signed in (if anyone), and whether
 * the sign-up form should be offered and ask for an invite code.
 */
public record SessionResponse(
        boolean signedIn,
        String username,
        boolean admin,
        boolean signupEnabled,
        boolean inviteRequired) {
}
