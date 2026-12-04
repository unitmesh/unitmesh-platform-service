package io.unitmesh.platform.integration;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class OpenApiContractExportTest extends BasePlatformIntegrationTest {

    private static final Path OPENAPI_DIR = Path.of("docs", "openapi");
    private static final Path OPENAPI_JSON = OPENAPI_DIR.resolve("openapi.json");
    private static final Path OPENAPI_YAML = OPENAPI_DIR.resolve("openapi.yaml");

    @Test
    void openApiSpecMatchesAuthoritativeContractAndExportsWhenRequested() throws Exception {
        MvcResult jsonResult = mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn();
        String rawJson = jsonResult.getResponse().getContentAsString(StandardCharsets.UTF_8);

        MvcResult yamlResult = mockMvc.perform(get("/v3/api-docs.yaml"))
                .andExpect(status().isOk())
                .andReturn();
        String rawYaml = normalizeNewlines(yamlResult.getResponse().getContentAsString(StandardCharsets.UTF_8));

        JsonNode root = objectMapper.readTree(rawJson);
        String prettyJson = normalizeNewlines(
                objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(root) + "\n"
        );

        // Validate OpenAPI 3.0.x metadata, servers, and security schemes
        assertThat(root.path("openapi").asText()).startsWith("3.0.");
        assertThat(root.path("info").path("title").asText()).isEqualTo("UnitMesh Platform Service API");
        assertThat(root.path("info").path("license").path("name").asText()).isEqualTo("MIT");
        assertThat(root.path("info").path("contact").path("url").asText()).isEqualTo("https://unitmesh.github.io");

        List<String> serverUrls = root.path("servers").findValuesAsText("url");
        assertThat(serverUrls).contains("http://localhost:8080", "http://localhost:8083");

        JsonNode securitySchemes = root.path("components").path("securitySchemes");
        assertThat(securitySchemes.has("bearerAuth")).isTrue();
        assertThat(securitySchemes.has("apiKeyAuth")).isTrue();
        assertThat(securitySchemes.has("internalServiceToken")).isTrue();

        // Validate all authoritative Platform Service paths
        JsonNode paths = root.path("paths");
        List<String> requiredPaths = List.of(
                "/.well-known/jwks.json",
                "/platform/.well-known/jwks.json",
                "/api/v1/auth/api-key/token",
                "/api/v1/projects",
                "/api/v1/projects/{id}",
                "/api/v1/projects/{id}/permissions",
                "/api/v1/projects/{id}/api-keys",
                "/api/v1/projects/{id}/api-keys/{keyId}",
                "/api/v1/projects/{id}/oauth-clients",
                "/api/v1/projects/{id}/oauth-clients/{clientId}",
                "/api/v1/projects/{id}/accounts",
                "/api/v1/projects/{id}/logs",
                "/api/v1/projects/{id}/webhooks",
                "/api/v1/projects/{id}/webhooks/{webhookId}",
                "/api/v1/projects/{id}/webhooks/{webhookId}/deliveries",
                "/api/v1/projects/{id}/webhooks/{webhookId}/deliveries/{deliveryId}/retry",
                "/api/v1/admin/projects",
                "/api/v1/admin/projects/{id}/status",
                "/api/v1/admin/api-keys",
                "/api/v1/admin/api-keys/{keyId}",
                "/api/v1/admin/webhooks",
                "/api/v1/admin/webhooks/deliveries",
                "/api/v1/admin/audit-logs",
                "/api/v1/admin/platform/audit-logs",
                "/api/v1/admin/platform/rotate-keys",
                "/internal/v1/events/{eventType}"
        );
        for (String path : requiredPaths) {
            assertThat(paths.has(path))
                    .as("Expected OpenAPI path %s to be present", path)
                    .isTrue();
        }

        if (Boolean.getBoolean("unitmesh.export-openapi")) {
            Files.createDirectories(OPENAPI_DIR);
            Files.writeString(OPENAPI_JSON, prettyJson, StandardCharsets.UTF_8);
            Files.writeString(OPENAPI_YAML, rawYaml, StandardCharsets.UTF_8);
        }

        // Snapshot drift check against committed docs/openapi/openapi.yaml
        assertThat(OPENAPI_YAML)
                .as("Committed OpenAPI YAML snapshot must exist at %s (run with -Dunitmesh.export-openapi=true to update)", OPENAPI_YAML)
                .exists();

        String committedYaml = normalizeNewlines(Files.readString(OPENAPI_YAML, StandardCharsets.UTF_8));
        assertThat(rawYaml)
                .as("Live /v3/api-docs.yaml drifted from docs/openapi/openapi.yaml; re-export with -Dunitmesh.export-openapi=true")
                .isEqualTo(committedYaml);
    }

    private static String normalizeNewlines(String content) {
        return content.replace("\r\n", "\n");
    }
}
