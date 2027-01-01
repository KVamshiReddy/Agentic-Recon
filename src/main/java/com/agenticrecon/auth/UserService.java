package com.agenticrecon.auth;

import com.agenticrecon.audit.AuditService;
import com.agenticrecon.common.TradingCalendar;
import com.agenticrecon.common.error.BadRequestException;
import com.agenticrecon.common.error.ConflictException;
import com.agenticrecon.common.error.NotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * People and their passwords. An admin manages the people of their own company
 * only; every change is audited.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class UserService {

    public static final int MIN_PASSWORD_LENGTH = 12;

    /** How long the link in an invitation works. */
    public static final int INVITE_DAYS = 3;

    /** How long the link works that someone asked for on the sign-in page. */
    public static final int RESET_MINUTES = 60;

    /** Asking again sooner than this sends nothing, so nobody can flood an inbox. */
    private static final int RESET_PAUSE_MINUTES = 5;

    /** Lower-case letters, digits, dot, dash and underscore; 3 to 100 characters. */
    private static final Pattern USERNAME = Pattern.compile("[a-z0-9._-]{3,100}");

    private final AppUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;
    private final TradingCalendar calendar;
    private final SecureRandom random = new SecureRandom();

    @Transactional(readOnly = true)
    public List<AppUser> list(Long companyId) {
        return userRepository.findByCompanyIdOrderByUsernameAsc(companyId);
    }

    @Transactional
    public AppUser create(Long companyId, CreateUserRequest request, String actor) {
        AppUser user = createUser(companyId, request.username(), request.displayName(), request.email(),
                request.password(), request.role(), false);
        auditService.record(companyId, AuditService.ENTITY_USER, user.getUsername(), "CREATED", actor,
                "role " + user.getRole());
        return user;
    }

    /**
     * Creates a person without auditing; the caller records why. Used for a
     * company's first admin and for the platform admin at first start. Without a
     * password they must have an email: they choose one with the link sent there.
     */
    @Transactional
    public AppUser createUser(Long companyId, String username, String displayName, String email, String password,
                              Role role, boolean platformAdmin) {
        String normalized = normalize(username);
        List<String> errors = new ArrayList<>();
        if (!USERNAME.matcher(normalized).matches()) {
            errors.add("username must be 3 to 100 characters: lower-case letters, digits, '.', '-' or '_'");
        }
        if (role == Role.AGENT) {
            errors.add("role must be ADMIN or OPERATOR: AGENT is for API keys");
        }
        boolean hasPassword = password != null && !password.isEmpty();
        boolean hasEmail = email != null && !email.isBlank();
        if (hasPassword || !hasEmail) {
            errors.addAll(passwordProblems(password));
        }
        if (!errors.isEmpty()) {
            throw new BadRequestException("Invalid user", errors);
        }
        if (userRepository.existsByUsername(normalized)) {
            throw new ConflictException("The username '" + normalized + "' is taken");
        }
        // Until an invited person chooses a password, theirs is random and known to nobody.
        String firstPassword = hasPassword ? password : newSecret();
        AppUser user = userRepository.save(AppUser.builder()
                .companyId(companyId)
                .username(normalized)
                .displayName(displayName.strip())
                .email(hasEmail ? email.strip() : null)
                .passwordHash(passwordEncoder.encode(firstPassword))
                .joined(hasPassword)
                .role(role)
                .platformAdmin(platformAdmin)
                .enabled(true)
                .createdAt(calendar.now())
                .build());
        log.info("User {} created in company {} with role {}", normalized, companyId, role);
        return user;
    }

    @Transactional
    public AppUser update(Long companyId, String username, UpdateUserRequest request, SignedInUser actor) {
        AppUser user = get(companyId, username);
        if (request.role() == Role.AGENT) {
            throw new BadRequestException("role must be ADMIN or OPERATOR: AGENT is for API keys");
        }
        boolean losesAdmin = user.getRole() == Role.ADMIN
                && (request.role() != Role.ADMIN || !request.enabled());
        if (losesAdmin && user.getUsername().equals(actor.getUsername())) {
            throw new ConflictException("You cannot remove your own admin access. Ask another admin.");
        }
        if (losesAdmin && user.isEnabled()
                && userRepository.countByCompanyIdAndRoleAndEnabledTrue(companyId, Role.ADMIN) <= 1) {
            throw new ConflictException("A company needs at least one enabled admin");
        }

        List<String> changes = new ArrayList<>();
        if (!user.getDisplayName().equals(request.displayName().strip())) {
            changes.add("displayName " + user.getDisplayName() + " -> " + request.displayName().strip());
        }
        if (user.getRole() != request.role()) {
            changes.add("role " + user.getRole() + " -> " + request.role());
        }
        if (user.isEnabled() != request.enabled()) {
            changes.add("enabled " + user.isEnabled() + " -> " + request.enabled());
        }
        if (changes.isEmpty()) {
            return user;
        }
        user.setDisplayName(request.displayName().strip());
        user.setRole(request.role());
        user.setEnabled(request.enabled());
        auditService.record(companyId, AuditService.ENTITY_USER, user.getUsername(), "UPDATED", actor.actor(),
                String.join("; ", changes));
        return user;
    }

    /** An admin sets a new password for someone in their company. */
    @Transactional
    public void setPassword(Long companyId, String username, String password, String actor) {
        AppUser user = get(companyId, username);
        List<String> errors = passwordProblems(password);
        if (!errors.isEmpty()) {
            throw new BadRequestException("Invalid password", errors);
        }
        choosePassword(user, password);
        auditService.record(companyId, AuditService.ENTITY_USER, user.getUsername(), "PASSWORD_SET", actor,
                "password set by an admin");
    }

    /** A person changes their own password, proving they know the current one. */
    @Transactional
    public void changeOwnPassword(SignedInUser me, String currentPassword, String newPassword) {
        AppUser user = get(me.companyId(), me.getUsername());
        if (!passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            throw new BadRequestException("The current password is wrong");
        }
        List<String> errors = passwordProblems(newPassword);
        if (!errors.isEmpty()) {
            throw new BadRequestException("Invalid password", errors);
        }
        choosePassword(user, newPassword);
        auditService.record(me.companyId(), AuditService.ENTITY_USER, user.getUsername(), "PASSWORD_CHANGED",
                me.actor(), "changed their own password");
    }

    /**
     * Makes a new link for someone to choose their password, and returns its
     * secret. Any earlier link stops working; their current password does not.
     */
    @Transactional
    public String startInvite(Long companyId, String username, String email, String actor) {
        AppUser user = get(companyId, username);
        if (!user.isEnabled()) {
            throw new ConflictException(user.getUsername() + " is disabled. Enable the account first.");
        }
        user.setEmail(email.strip());
        String token = newLink(user, calendar.now().plusDays(INVITE_DAYS));
        auditService.record(companyId, AuditService.ENTITY_USER, user.getUsername(), "INVITED", actor,
                "link to choose a password, for " + user.getEmail());
        return token;
    }

    /**
     * A link for someone who forgot their password, or null when there is nobody
     * to send it to: no such account, disabled, no email, or asked a moment ago.
     */
    @Transactional
    public String startReset(String username) {
        Optional<AppUser> found = userRepository.findByUsername(normalize(username));
        if (found.isEmpty() || !found.get().isEnabled() || found.get().getEmail() == null) {
            return null;
        }
        AppUser user = found.get();
        LocalDateTime now = calendar.now();
        if (user.getResetAskedAt() != null
                && user.getResetAskedAt().plusMinutes(RESET_PAUSE_MINUTES).isAfter(now)) {
            return null;
        }
        user.setResetAskedAt(now);
        String token = newLink(user, now.plusMinutes(RESET_MINUTES));
        auditService.record(user.getCompanyId(), AuditService.ENTITY_USER, user.getUsername(), "PASSWORD_LINK",
                AuditService.SYSTEM_ACTOR, "asked for on the sign-in page");
        return token;
    }

    /** A person changes where their links go. Needs their password, because whoever gets a link gets in. */
    @Transactional
    public void changeOwnEmail(SignedInUser me, String email, String currentPassword) {
        AppUser user = get(me.companyId(), me.getUsername());
        if (!passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            throw new BadRequestException("The current password is wrong");
        }
        user.setEmail(email.strip());
        // A link already sent to the old address must not work any more.
        user.setInviteHash(null);
        user.setInviteExpiresAt(null);
        auditService.record(me.companyId(), AuditService.ENTITY_USER, user.getUsername(), "EMAIL_CHANGED",
                me.actor(), "changed their own email");
    }

    private String newLink(AppUser user, LocalDateTime expiresAt) {
        String token = newSecret();
        user.setInviteHash(ApiKeyService.hash(token));
        user.setInviteExpiresAt(expiresAt);
        return token;
    }

    /** The person an open link belongs to. The same answer for every link that doesn't work. */
    @Transactional(readOnly = true)
    public AppUser findInvited(String token) {
        Optional<AppUser> user = userRepository.findByInviteHash(ApiKeyService.hash(token));
        if (user.isEmpty() || !user.get().isEnabled() || inviteExpired(user.get())) {
            throw new BadRequestException("This link has expired or was already used. Ask for a new one.");
        }
        return user.get();
    }

    /** The person chooses their password. The link stops working. */
    @Transactional
    public void acceptInvite(String token, String password) {
        AppUser user = findInvited(token);
        List<String> errors = passwordProblems(password);
        if (!errors.isEmpty()) {
            throw new BadRequestException("Invalid password", errors);
        }
        choosePassword(user, password);
        auditService.record(user.getCompanyId(), AuditService.ENTITY_USER, user.getUsername(), "PASSWORD_CHANGED",
                user.getUsername(), "chose a password with their link");
    }

    public PersonStatus statusOf(AppUser user) {
        if (!user.isEnabled()) {
            return PersonStatus.DISABLED;
        }
        if (user.isJoined()) {
            return PersonStatus.ACTIVE;
        }
        if (user.getInviteHash() == null || inviteExpired(user)) {
            return PersonStatus.INVITE_EXPIRED;
        }
        return PersonStatus.INVITED;
    }

    private boolean inviteExpired(AppUser user) {
        return user.getInviteExpiresAt().isBefore(calendar.now());
    }

    /** A new password also ends any open link: it was for choosing one. */
    private void choosePassword(AppUser user, String password) {
        user.setPasswordHash(passwordEncoder.encode(password));
        user.setJoined(true);
        user.setInviteHash(null);
        user.setInviteExpiresAt(null);
    }

    private String newSecret() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    @Transactional(readOnly = true)
    public AppUser get(Long companyId, String username) {
        return userRepository.findByCompanyIdAndUsername(companyId, normalize(username))
                .orElseThrow(() -> new NotFoundException("No user " + username));
    }

    private static List<String> passwordProblems(String password) {
        List<String> errors = new ArrayList<>();
        if (password == null || password.length() < MIN_PASSWORD_LENGTH) {
            errors.add("password must be at least " + MIN_PASSWORD_LENGTH + " characters");
        }
        return errors;
    }

    private static String normalize(String username) {
        return username.strip().toLowerCase(Locale.ROOT);
    }

}
