package com.moonshot.urlshortener.security;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Sign-up and sign-in settings ({@code app.accounts.*}).
 *
 * <ul>
 *   <li>{@code signup-enabled} (env {@code APP_ACCOUNTS_SIGNUP_ENABLED}): false closes
 *       sign-up; existing accounts keep working.</li>
 *   <li>{@code invite-code} (env {@code APP_ACCOUNTS_INVITE_CODE}): when set, sign-up
 *       asks for it. Share it only with the people you want to let in.</li>
 *   <li>{@code remember-me-key} (env {@code APP_ACCOUNTS_REMEMBER_ME_KEY}): signs the
 *       "keep me signed in" cookie. If empty, a key is derived from the admin
 *       password, so changing that password signs everyone out.</li>
 *   <li>{@code remember-me-days}: how long that cookie lasts.</li>
 *   <li>{@code signups-per-hour}: new accounts allowed from one address per hour.</li>
 * </ul>
 */
@ConfigurationProperties(prefix = "app.accounts")
public record AccountProperties(
        @DefaultValue("true") boolean signupEnabled,
        @DefaultValue("") String inviteCode,
        @DefaultValue("") String rememberMeKey,
        @DefaultValue("30") int rememberMeDays,
        @DefaultValue("10") int signupsPerHour) {

    public boolean inviteRequired() {
        return inviteCode != null && !inviteCode.isBlank();
    }
}
