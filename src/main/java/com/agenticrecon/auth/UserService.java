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

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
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

    /** Lower-case letters, digits, dot, dash and underscore; 3 to 100 characters. */
    private static final Pattern USERNAME = Pattern.compile("[a-z0-9._-]{3,100}");

    private final AppUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;
    private final TradingCalendar calendar;

    @Transactional(readOnly = true)
    public List<AppUser> list(Long companyId) {
        return userRepository.findByCompanyIdOrderByUsernameAsc(companyId);
    }

    @Transactional
    public AppUser create(Long companyId, CreateUserRequest request, String actor) {
        AppUser user = createUser(companyId, request.username(), request.displayName(), request.password(),
                request.role(), false);
        auditService.record(companyId, AuditService.ENTITY_USER, user.getUsername(), "CREATED", actor,
                "role " + user.getRole());
        return user;
    }

    /**
     * Creates a person without auditing; the caller records why. Used for a
     * company's first admin and for the platform admin at first start.
     */
    @Transactional
    public AppUser createUser(Long companyId, String username, String displayName, String password, Role role,
                              boolean platformAdmin) {
        String normalized = normalize(username);
        List<String> errors = new ArrayList<>();
        if (!USERNAME.matcher(normalized).matches()) {
            errors.add("username must be 3 to 100 characters: lower-case letters, digits, '.', '-' or '_'");
        }
        if (role == Role.AGENT) {
            errors.add("role must be ADMIN or OPERATOR: AGENT is for API keys");
        }
        errors.addAll(passwordProblems(password));
        if (!errors.isEmpty()) {
            throw new BadRequestException("Invalid user", errors);
        }
        if (userRepository.existsByUsername(normalized)) {
            throw new ConflictException("The username '" + normalized + "' is taken");
        }
        AppUser user = userRepository.save(AppUser.builder()
                .companyId(companyId)
                .username(normalized)
                .displayName(displayName.strip())
                .passwordHash(passwordEncoder.encode(password))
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
        user.setPasswordHash(passwordEncoder.encode(password));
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
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        auditService.record(me.companyId(), AuditService.ENTITY_USER, user.getUsername(), "PASSWORD_CHANGED",
                me.actor(), "changed their own password");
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
