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

    @GetMapping
    public List<CompanyResponse> list() {
        List<CompanyResponse> result = new ArrayList<>();
        for (Company company : companyService.list()) {
            result.add(CompanyResponse.from(company));
        }
        return result;
    }

    /** A new company with its default profile and first admin. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CompanyResponse create(@AuthenticationPrincipal SignedInUser platformAdmin,
                                  @Valid @RequestBody CreateCompanyRequest request) {
        return CompanyResponse.from(companyService.create(request, platformAdmin.actor()));
    }

    @PutMapping("/{code}")
    public CompanyResponse rename(@AuthenticationPrincipal SignedInUser platformAdmin, @PathVariable String code,
                                  @Valid @RequestBody UpdateCompanyRequest request) {
        return CompanyResponse.from(companyService.rename(code, request.name(), platformAdmin.actor()));
    }

}
