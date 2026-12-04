package io.unitmesh.platform.shared.web;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI platformOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("UnitMesh Platform Service API")
                        .version("1.0.0")
                        .description("Developer projects, API keys, short-lived Project JWT/JWKS, signed webhooks, developer request logs, and platform administration for UnitMesh.")
                        .contact(new Contact()
                                .name("UnitMesh Platform Team")
                                .url("https://unitmesh.github.io"))
                        .license(new License()
                                .name("MIT")
                                .url("https://opensource.org/licenses/MIT")))
                .servers(List.of(
                        new Server()
                                .url("http://localhost:8080")
                                .description("UnitMesh Gateway"),
                        new Server()
                                .url("http://localhost:8083")
                                .description("Direct Platform Service")
                ))
                .addSecurityItem(new SecurityRequirement().addList("bearerAuth"))
                .components(new Components()
                        .addSecuritySchemes("bearerAuth", new SecurityScheme()
                                .name("Authorization")
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("Identity Service User JWT (RS256) or Platform Service Project JWT (RS256)"))
                        .addSecuritySchemes("apiKeyAuth", new SecurityScheme()
                                .name("X-API-Key")
                                .type(SecurityScheme.Type.APIKEY)
                                .in(SecurityScheme.In.HEADER)
                                .description("Raw Project API key exchanged at POST /api/v1/auth/api-key/token"))
                        .addSecuritySchemes("internalServiceToken", new SecurityScheme()
                                .name("X-Internal-Service-Token")
                                .type(SecurityScheme.Type.APIKEY)
                                .in(SecurityScheme.In.HEADER)
                                .description("Service-to-service authentication token for /internal/v1/** endpoints")));
    }
}
