package com.agenticrecon.auth;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;
import java.util.List;

public record CompanyResponse(
        String code,
        String name,
        LocalDateTime createdAt,
        List<CompanyAdmin> admins
) {

    /** Who to talk to at a company. Its other people are its own business. */
    public record CompanyAdmin(
            String username,
            String displayName,
            @Schema(nullable = true) String email,
            PersonStatus status
    ) {
    }

}
