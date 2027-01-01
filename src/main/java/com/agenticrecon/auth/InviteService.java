package com.agenticrecon.auth;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * Invites a person: makes their link, then emails it. Not one transaction on
 * purpose: the link must be saved before the email goes out, and a slow mail
 * server must not hold a database connection.
 */
@Service
@RequiredArgsConstructor
public class InviteService {

    private final UserService userService;
    private final CompanyRepository companyRepository;
    private final InviteMailer mailer;

    public InviteResponse invite(Long companyId, String username, String email, String actor) {
        String token = userService.startInvite(companyId, username, email, actor);
        AppUser user = userService.get(companyId, username);
        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new IllegalStateException("No company " + companyId));

        String problem = mailer.sendInvite(user, company.getName(), token);
        if (problem == null) {
            return new InviteResponse(user.getUsername(), user.getEmail(), true, null, null);
        }
        return new InviteResponse(user.getUsername(), user.getEmail(), false, problem, token);
    }

    /** Who an open link is for. */
    public InvitedPersonResponse check(String token) {
        AppUser user = userService.findInvited(token);
        Company company = companyRepository.findById(user.getCompanyId())
                .orElseThrow(() -> new IllegalStateException("User " + user.getUsername() + " has no company"));
        return new InvitedPersonResponse(user.getUsername(), user.getDisplayName(), company.getName());
    }

}
