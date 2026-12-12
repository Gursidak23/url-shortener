package com.moonshot.urlshortener.security;

import java.util.Collection;
import java.util.List;

import com.moonshot.urlshortener.domain.AppUser;
import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

/**
 * The signed-in account as Spring Security sees it. Lives in the HTTP session,
 * so it carries only the id, name and role; the password hash is erased once
 * authentication has finished.
 */
public final class AccountPrincipal implements UserDetails, CredentialsContainer {

    private static final long serialVersionUID = 1L;

    private final long id;
    private final String username;
    private final boolean admin;
    private String passwordHash;

    public AccountPrincipal(long id, String username, String passwordHash, boolean admin) {
        this.id = id;
        this.username = username;
        this.passwordHash = passwordHash;
        this.admin = admin;
    }

    public static AccountPrincipal of(AppUser user) {
        return new AccountPrincipal(user.getId(), user.getUsername(), user.getPasswordHash(), user.isAdmin());
    }

    public long getId() {
        return id;
    }

    public boolean isAdmin() {
        return admin;
    }

    public Viewer viewer() {
        return new Viewer(id, admin);
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return admin
                ? List.of(new SimpleGrantedAuthority("ROLE_USER"), new SimpleGrantedAuthority("ROLE_ADMIN"))
                : List.of(new SimpleGrantedAuthority("ROLE_USER"));
    }

    @Override
    public String getPassword() {
        return passwordHash;
    }

    @Override
    public String getUsername() {
        return username;
    }

    @Override
    public void eraseCredentials() {
        passwordHash = null;
    }
}
