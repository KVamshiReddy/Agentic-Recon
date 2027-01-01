package com.agenticrecon.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.media.Schema;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * API metadata, plus one rule that keeps the published contract honest for the
 * frontend's generated TypeScript types.
 *
 * Response types are Java records serialised by Jackson, which always writes
 * every field, as null when there is no value. So every response property is
 * marked required (always present), and the ones that can be null say so with
 * {@code @Schema(nullable = true)}. Request types keep the required list their
 * validation annotations produce.
 */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI agenticReconOpenApi() {
        SecurityScheme apiKey = new SecurityScheme()
                .type(SecurityScheme.Type.HTTP)
                .scheme("bearer")
                .description("An API key for agents and other programs: Authorization: Bearer ark_..."
                        + " An admin creates keys in the app (Account page) or with POST /api/admin/api-keys.");
        return new OpenAPI()
                .info(new Info()
                        .title("Agentic Recon API")
                        .version("v1")
                        .description("Fractional-share reconciliation: internal ledger vs T+1 settlement, at the"
                                + " precision set in each company's reconciliation profile. People sign in at"
                                + " POST /api/auth/login (session cookie and CSRF token); programs send an API key."
                                + " Every call sees only the caller's company."))
                .components(new Components().addSecuritySchemes("apiKey", apiKey))
                .addSecurityItem(new SecurityRequirement().addList("apiKey"));
    }

    @Bean
    public OpenApiCustomizer responsePropertiesAreAlwaysPresent() {
        return openApi -> {
            if (openApi.getComponents() == null || openApi.getComponents().getSchemas() == null) {
                return;
            }
            for (Map.Entry<String, Schema> entry : openApi.getComponents().getSchemas().entrySet()) {
                Schema<?> schema = entry.getValue();
                if (entry.getKey().endsWith("Request") || schema.getProperties() == null) {
                    continue;
                }
                schema.setRequired(new ArrayList<>(schema.getProperties().keySet()));

                Set<String> nullableRefs = NULLABLE_REFERENCES.getOrDefault(entry.getKey(), Set.of());
                for (String property : nullableRefs) {
                    Schema<?> ref = schema.getProperties().get(property);
                    if (ref == null || ref.get$ref() == null) {
                        throw new IllegalStateException(entry.getKey() + "." + property
                                + " is listed in NULLABLE_REFERENCES but is not a $ref property");
                    }
                    Schema<?> wrapped = new Schema<>();
                    wrapped.setAllOf(List.of(new Schema<>().$ref(ref.get$ref())));
                    wrapped.setNullable(true);
                    schema.getProperties().put(property, wrapped);
                }
            }
        };
    }

    /**
     * Properties whose type is another schema and which can be null. OpenAPI 3.0
     * allows no keywords beside a $ref, so swagger drops {@code nullable} there;
     * these are re-published as {@code allOf: [$ref], nullable: true}.
     */
    private static final Map<String, Set<String>> NULLABLE_REFERENCES = Map.of(
            "ConnectionsResponse", Set.of("server"),
            "CreatedCompanyResponse", Set.of("invite"),
            "CreatedUserResponse", Set.of("invite"),
            "OverviewResponse", Set.of("latestRun"),
            "SettlementPreviewResponse", Set.of("mapping"));

}
