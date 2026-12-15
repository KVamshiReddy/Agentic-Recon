package com.agenticrecon;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.fail;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * Keeps frontend/openapi.json, the API contract the frontend's TypeScript types
 * are generated from, identical to what the backend actually serves.
 *
 * When the API changes, this test rewrites the file and fails once, so the
 * change shows up in git. The next build regenerates the frontend types from
 * it, and the TypeScript compiler then flags every screen the change breaks.
 */
@SpringBootTest(properties = "test.database=api-test")
@Import(TestcontainersConfiguration.class)
class OpenApiSnapshotTest extends ApiTestSupport {

    private static final Path SNAPSHOT = Path.of("frontend", "openapi.json");

    @Test
    void frontendContractMatchesTheLiveApi() throws Exception {
        String live = mvc.perform(get("/v3/api-docs")).andReturn().getResponse().getContentAsString();

        ObjectMapper mapper = new ObjectMapper()
                .enable(SerializationFeature.INDENT_OUTPUT)
                .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS);
        @SuppressWarnings("unchecked")
        Map<String, Object> spec = mapper.readValue(live, Map.class);
        spec.remove("servers");
        String normalised = mapper.writeValueAsString(spec).replace("\r\n", "\n") + "\n";

        String existing = Files.exists(SNAPSHOT)
                ? Files.readString(SNAPSHOT, StandardCharsets.UTF_8).replace("\r\n", "\n")
                : "";

        if (!normalised.equals(existing)) {
            Files.createDirectories(SNAPSHOT.getParent());
            Files.writeString(SNAPSHOT, normalised, StandardCharsets.UTF_8);
            fail("The API changed, so " + SNAPSHOT + " has been updated. Review the diff, then build again: "
                    + "the frontend types are regenerated from it and TypeScript will flag any screen it breaks.");
        }
    }

}
