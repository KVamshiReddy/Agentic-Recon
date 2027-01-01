package com.agenticrecon.auth;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * A person who signs in. Named AppUser so it is not confused with Spring
 * Security's own User class.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "users")
public class AppUser {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    /** Unique across all companies, so sign-in needs no company. */
    @Column(name = "username", nullable = false, unique = true)
    private String username;

    @Column(name = "display_name", nullable = false)
    private String displayName;

    /** Where invitations go. Null for people added without one. */
    @Column(name = "email")
    private String email;

    /** BCrypt hash. The password itself is never stored. */
    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    /** ADMIN or OPERATOR. */
    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false)
    private Role role;

    /** May create companies. Only the first admin has this. */
    @Column(name = "platform_admin", nullable = false)
    private boolean platformAdmin;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    /** False until an invited person has chosen their password. */
    @Column(name = "joined", nullable = false)
    private boolean joined;

    /** SHA-256 of the secret in the open link, or null when there is none. */
    @Column(name = "invite_hash")
    private String inviteHash;

    @Column(name = "invite_expires_at")
    private LocalDateTime inviteExpiresAt;

    /** When a link was last asked for on the sign-in page. */
    @Column(name = "reset_asked_at")
    private LocalDateTime resetAskedAt;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

}
