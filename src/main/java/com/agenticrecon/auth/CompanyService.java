package com.agenticrecon.auth;

import com.agenticrecon.audit.AuditService;
import com.agenticrecon.common.TradingCalendar;
import com.agenticrecon.common.error.BadRequestException;
import com.agenticrecon.common.error.ConflictException;
import com.agenticrecon.common.error.NotFoundException;
import com.agenticrecon.profile.ProfileService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Companies: the customers of the platform. Only the platform admin creates
 * them. A new company gets the default reconciliation profile and its first
 * admin, who then adds the rest of their people.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class CompanyService {

    /** Upper-case letters, digits and underscore; 2 to 50 characters. */
    private static final Pattern CODE = Pattern.compile("[A-Z0-9_]{2,50}");

    private final CompanyRepository companyRepository;
    private final UserService userService;
    private final ProfileService profileService;
    private final AuditService auditService;
    private final TradingCalendar calendar;

    @Transactional(readOnly = true)
    public List<Company> list() {
        return companyRepository.findAllByOrderByNameAsc();
    }

    @Transactional
    public Company create(CreateCompanyRequest request, String actor) {
        String code = request.code().strip().toUpperCase(Locale.ROOT);
        if (!CODE.matcher(code).matches()) {
            throw new BadRequestException("code must be 2 to 50 characters: letters, digits or '_'");
        }
        if (companyRepository.existsByCode(code)) {
            throw new ConflictException("A company with code " + code + " already exists");
        }
        Company company = companyRepository.save(Company.builder()
                .code(code)
                .name(request.name().strip())
                .createdAt(calendar.now())
                .build());
        profileService.createDefault(company.getId(), company.getCode(), company.getName(), actor);
        AppUser admin = userService.createUser(company.getId(), request.adminUsername(), request.adminDisplayName(),
                request.adminEmail(), request.adminPassword(), Role.ADMIN, false);
        auditService.record(company.getId(), AuditService.ENTITY_COMPANY, code, "CREATED", actor,
                "company " + company.getName() + " with admin " + admin.getUsername());
        log.info("Company {} created by {} with admin {}", code, actor, admin.getUsername());
        return company;
    }

    @Transactional(readOnly = true)
    public Company get(String code) {
        return companyRepository.findByCode(code.strip().toUpperCase(Locale.ROOT))
                .orElseThrow(() -> new NotFoundException("No company " + code));
    }

    /** One of the company's admins. The platform admin doesn't deal with its other people. */
    @Transactional(readOnly = true)
    public AppUser getAdmin(Company company, String username) {
        AppUser user = userService.get(company.getId(), username);
        if (user.getRole() != Role.ADMIN) {
            throw new NotFoundException("No admin " + username);
        }
        return user;
    }

    @Transactional
    public Company rename(String code, String name, String actor) {
        Company company = get(code);
        String newName = name.strip();
        if (!company.getName().equals(newName)) {
            auditService.record(company.getId(), AuditService.ENTITY_COMPANY, company.getCode(), "RENAMED", actor,
                    company.getName() + " -> " + newName);
            company.setName(newName);
        }
        return company;
    }

}
