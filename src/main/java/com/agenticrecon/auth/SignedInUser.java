package com.agenticrecon.auth;

import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

/**
 * Whoever is making the request: a person who signed in, or a program using an
 * API key. Controllers receive it with {@code @AuthenticationPrincipal} and
 * pass {@link #companyId()} and {@link #actor()} on to the services.
 *
 * Kept in the HTTP session for people, so it is Serializable. {@link CurrentUserFilter}
 * reads the person again on every call, so a change to them applies at once.
 */
public final class SignedInUser implements UserDetails, CredentialsContainer, Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** Authority added for platform admins, who may create companies. */
    public static final String PLATFORM_ADMIN = "PLATFORM_ADMIN";

    private final Long companyId;
    private final String companyCode;
    private final String companyName;
    private final String username;
    private final String displayName;
    private final Role role;
    private final boolean platformAdmin;
    private final boolean apiKey;
    private final boolean enabled;
    /** Changes with the password, without giving the hash away. See {@link #samePasswordAs}. */
    private final int passwordMark;
    private String passwordHash;

    public SignedInUser(Long companyId, String companyCode, String companyName, String username,
                        String displayName, Role role, boolean platformAdmin, boolean apiKey,
                        boolean enabled, String passwordHash) {
        this.companyId = companyId;
        this.companyCode = companyCode;
        this.companyName = companyName;
        this.username = username;
        this.displayName = displayName;
        this.role = role;
        this.platformAdmin = platformAdmin;
        this.apiKey = apiKey;
        this.enabled = enabled;
        this.passwordHash = passwordHash;
        this.passwordMark = Objects.hashCode(passwordHash);
    }

    public static SignedInUser person(AppUser user, Company company) {
        return new SignedInUser(company.getId(), company.getCode(), company.getName(), user.getUsername(),
                user.getDisplayName(), user.getRole(), user.isPlatformAdmin(), false, user.isEnabled(),
                user.getPasswordHash());
    }

    public static SignedInUser program(ApiKey key, Company company) {
        return new SignedInUser(company.getId(), company.getCode(), company.getName(), "apikey:" + key.getName(),
                key.getName() + " (API key)", key.getRole(), false, true, true, null);
    }

    public Long companyId() {
        return companyId;
    }

    public String companyCode() {
        return companyCode;
    }

    public String companyName() {
        return companyName;
    }

    public String displayName() {
        return displayName;
    }

    public Role role() {
        return role;
    }

    public boolean platformAdmin() {
        return platformAdmin;
    }

    public boolean isApiKey() {
        return apiKey;
    }

    /** False when the password was changed between the moments these two were read. */
    public boolean samePasswordAs(SignedInUser other) {
        return passwordMark == other.passwordMark;
    }

    /** The name the audit trail records: the username, or "apikey:name" for a program. */
    public String actor() {
        return username;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        List<GrantedAuthority> authorities = new ArrayList<>();
        authorities.add(new SimpleGrantedAuthority("ROLE_" + role.name()));
        if (platformAdmin) {
            authorities.add(new SimpleGrantedAuthority(PLATFORM_ADMIN));
        }
        return authorities;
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
    public boolean isEnabled() {
        return enabled;
    }

    /** Called by Spring Security after sign-in, so the hash is not kept in the session. */
    @Override
    public void eraseCredentials() {
        passwordHash = null;
    }

}
