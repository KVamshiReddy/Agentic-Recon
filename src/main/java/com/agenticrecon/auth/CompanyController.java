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

/** The companies on the platform. Platform admin only. */
@RestController
@RequestMapping("/api/admin/companies")
@RequiredArgsConstructor
public class CompanyController {

    private final CompanyService companyService;
    private final UserService userService;
    private final AppUserRepository userRepository;
    private final InviteService inviteService;

    @GetMapping
    public List<CompanyResponse> list() {
        List<CompanyResponse> result = new ArrayList<>();
        for (Company company : companyService.list()) {
            result.add(toResponse(company));
        }
        return result;
    }

    /** A new company with its default profile and first admin, who is emailed a link to choose a password. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CreatedCompanyResponse create(@AuthenticationPrincipal SignedInUser platformAdmin,
                                         @Valid @RequestBody CreateCompanyRequest request) {
        Company company = companyService.create(request, platformAdmin.actor());
        AppUser admin = companyService.getAdmin(company, request.adminUsername());
        InviteResponse invite = null;
        if (!admin.isJoined()) {
            invite = inviteService.invite(company.getId(), admin.getUsername(), admin.getEmail(),
                    platformAdmin.actor());
        }
        return new CreatedCompanyResponse(company.getCode(), company.getName(), invite);
    }

    @PutMapping("/{code}")
    public CompanyResponse rename(@AuthenticationPrincipal SignedInUser platformAdmin, @PathVariable String code,
                                  @Valid @RequestBody UpdateCompanyRequest request) {
        return toResponse(companyService.rename(code, request.name(), platformAdmin.actor()));
    }

    /** Sends a company's admin a new link to choose a password. The last one stops working. */
    @PostMapping("/{code}/admins/{username}/invite")
    public InviteResponse invite(@AuthenticationPrincipal SignedInUser platformAdmin, @PathVariable String code,
                                 @PathVariable String username, @Valid @RequestBody InviteRequest request) {
        Company company = companyService.get(code);
        AppUser admin = companyService.getAdmin(company, username);
        return inviteService.invite(company.getId(), admin.getUsername(), request.email(), platformAdmin.actor());
    }

    private CompanyResponse toResponse(Company company) {
        List<CompanyResponse.CompanyAdmin> admins = new ArrayList<>();
        for (AppUser admin : userRepository.findByCompanyIdAndRoleOrderByUsernameAsc(company.getId(), Role.ADMIN)) {
            admins.add(new CompanyResponse.CompanyAdmin(admin.getUsername(), admin.getDisplayName(), admin.getEmail(),
                    userService.statusOf(admin)));
        }
        return new CompanyResponse(company.getCode(), company.getName(), company.getCreatedAt(), admins);
    }

}
