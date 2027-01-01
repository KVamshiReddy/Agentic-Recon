package com.agenticrecon.auth;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;

/** People and API keys of the admin's own company. ADMIN only. */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminController {

    private final UserService userService;
    private final ApiKeyService apiKeyService;
    private final InviteService inviteService;

    @GetMapping("/users")
    public List<UserResponse> users(@AuthenticationPrincipal SignedInUser admin) {
        List<UserResponse> result = new ArrayList<>();
        for (AppUser user : userService.list(admin.companyId())) {
            result.add(UserResponse.from(user, userService.statusOf(user)));
        }
        return result;
    }

    /** With an email, the person gets a link to choose their password. */
    @PostMapping("/users")
    @ResponseStatus(HttpStatus.CREATED)
    public CreatedUserResponse createUser(@AuthenticationPrincipal SignedInUser admin,
                                   @Valid @RequestBody CreateUserRequest request) {
        AppUser user = userService.create(admin.companyId(), request, admin.actor());
        InviteResponse invite = null;
        if (!user.isJoined()) {
            invite = inviteService.invite(admin.companyId(), user.getUsername(), user.getEmail(), admin.actor());
            user = userService.get(admin.companyId(), user.getUsername());
        }
        return new CreatedUserResponse(user.getUsername(), user.getDisplayName(), userService.statusOf(user), invite);
    }

    /** Changes name, role, or whether the person can sign in. */
    @PutMapping("/users/{username}")
    public UserResponse updateUser(@AuthenticationPrincipal SignedInUser admin, @PathVariable String username,
                                   @Valid @RequestBody UpdateUserRequest request) {
        AppUser user = userService.update(admin.companyId(), username, request, admin);
        return UserResponse.from(user, userService.statusOf(user));
    }

    @PostMapping("/users/{username}/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setPassword(@AuthenticationPrincipal SignedInUser admin, @PathVariable String username,
                            @Valid @RequestBody SetPasswordRequest request) {
        userService.setPassword(admin.companyId(), username, request.password(), admin.actor());
    }

    /** Sends a new link to choose a password. The last one stops working. */
    @PostMapping("/users/{username}/invite")
    public InviteResponse invite(@AuthenticationPrincipal SignedInUser admin, @PathVariable String username,
                                 @Valid @RequestBody InviteRequest request) {
        return inviteService.invite(admin.companyId(), username, request.email(), admin.actor());
    }

    @GetMapping("/api-keys")
    public List<ApiKeyResponse> apiKeys(@AuthenticationPrincipal SignedInUser admin) {
        List<ApiKeyResponse> result = new ArrayList<>();
        for (ApiKey key : apiKeyService.list(admin.companyId())) {
            result.add(ApiKeyResponse.from(key));
        }
        return result;
    }

    /** Creates a key. The response holds the key itself, which is never shown again. */
    @PostMapping("/api-keys")
    @ResponseStatus(HttpStatus.CREATED)
    public CreatedApiKeyResponse createApiKey(@AuthenticationPrincipal SignedInUser admin,
                                              @Valid @RequestBody CreateApiKeyRequest request) {
        return apiKeyService.create(admin.companyId(), request, admin.actor());
    }

    /** The key stops working at once. Revoking cannot be undone. */
    @PostMapping("/api-keys/{id}/revoke")
    public ApiKeyResponse revokeApiKey(@AuthenticationPrincipal SignedInUser admin, @PathVariable Long id) {
        return ApiKeyResponse.from(apiKeyService.revoke(admin.companyId(), id, admin.actor()));
    }

}
