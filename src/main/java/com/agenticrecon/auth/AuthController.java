package com.agenticrecon.auth;

import com.agenticrecon.common.error.UnauthorizedException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Signing in and out, and who is signed in. */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
@Slf4j
public class AuthController {

    private final AuthenticationManager authenticationManager;
    private final SecurityContextRepository securityContextRepository;
    private final CsrfTokenRepository csrfTokenRepository;
    private final UserService userService;
    private final AppUserDetailsService userDetailsService;
    private final InviteService inviteService;
    private final ForgotPasswordService forgotPasswordService;

    /** Who is signed in: a person, or a program using an API key. 401 when nobody is. */
    @GetMapping("/me")
    public AuthUserResponse me(@AuthenticationPrincipal SignedInUser user) {
        return describe(user);
    }

    private AuthUserResponse describe(SignedInUser user) {
        String email = null;
        if (!user.isApiKey()) {
            email = userService.get(user.companyId(), user.getUsername()).getEmail();
        }
        return AuthUserResponse.from(user, email);
    }

    /** Checks the password and starts a session (an HttpOnly cookie). 401 for a wrong username or password. */
    @PostMapping("/login")
    public AuthUserResponse login(@Valid @RequestBody LoginRequest body, HttpServletRequest request,
                                  HttpServletResponse response) {
        Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(body.username(), body.password()));
        } catch (DisabledException e) {
            throw new UnauthorizedException("This account is disabled. Ask an admin of your company.");
        } catch (AuthenticationException e) {
            log.info("Failed sign-in for '{}'", body.username());
            throw new UnauthorizedException("Wrong username or password");
        }

        // A new session id at sign-in, so a session id planted beforehand is worthless.
        HttpSession existing = request.getSession(false);
        if (existing != null) {
            request.changeSessionId();
        }
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        securityContextRepository.saveContext(context, request, response);

        // And a new CSRF token.
        CsrfToken token = csrfTokenRepository.generateToken(request);
        csrfTokenRepository.saveToken(token, request, response);

        SignedInUser user = (SignedInUser) authentication.getPrincipal();
        log.info("{} signed in (company {})", user.getUsername(), user.companyCode());
        return describe(user);
    }

    /** Ends the session. */
    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        SecurityContextHolder.clearContext();
    }

    /** Who a link is for. 400 when it has expired or was used. */
    @PostMapping("/invite/check")
    public InvitedPersonResponse checkInvite(@Valid @RequestBody InviteTokenRequest body) {
        return inviteService.check(body.token());
    }

    /** Chooses a password with the link from an invitation. The person then signs in with it. */
    @PostMapping("/invite/accept")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void acceptInvite(@Valid @RequestBody AcceptInviteRequest body) {
        userService.acceptInvite(body.token(), body.password());
    }

    /** Emails a link to choose a new password. The answer is the same whether or not the account exists. */
    @PostMapping("/forgot")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void forgotPassword(@Valid @RequestBody ForgotPasswordRequest body) {
        forgotPasswordService.request(body.username());
    }

    /** Changes where the signed-in person's links go. */
    @PutMapping("/email")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changeEmail(@AuthenticationPrincipal SignedInUser user, @Valid @RequestBody ChangeEmailRequest body) {
        if (user.isApiKey()) {
            throw new UnauthorizedException("An API key has no email");
        }
        userService.changeOwnEmail(user, body.email(), body.currentPassword());
    }

    /** Changes the signed-in person's own password. This session goes on, their others end. */
    @PostMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePassword(@AuthenticationPrincipal SignedInUser user,
                               @Valid @RequestBody ChangePasswordRequest body, HttpServletRequest request,
                               HttpServletResponse response) {
        if (user.isApiKey()) {
            throw new UnauthorizedException("An API key has no password");
        }
        userService.changeOwnPassword(user, body.currentPassword(), body.newPassword());

        // The session must know the person with their new password, or it would end too.
        SignedInUser updated = (SignedInUser) userDetailsService.loadUserByUsername(user.getUsername());
        updated.eraseCredentials();
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                updated, null, updated.getAuthorities()));
        SecurityContextHolder.setContext(context);
        securityContextRepository.saveContext(context, request, response);
    }

}
