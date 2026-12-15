package com.agenticrecon.auth;

import java.time.LocalDateTime;

public record CompanyResponse(
        String code,
        String name,
        LocalDateTime createdAt
) {

    public static CompanyResponse from(Company company) {
        return new CompanyResponse(company.getCode(), company.getName(), company.getCreatedAt());
    }

}
