package io.unitmesh.platform.shared.web;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI platformOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("UnitMesh Platform Service API")
                        .version("1.0.0")
                        .description("Developer projects, API keys, Project JWT/JWKS, webhooks, developer request logs, and platform administration")
                        .contact(new Contact().name("UnitMesh Platform Team")))
                .addSecurityItem(new SecurityRequirement().addList("bearerAuth"))
                .components(new Components()
                        .addSecuritySchemes("bearerAuth", new SecurityScheme()
                                .name("Authorization")
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("Identity User JWT (RS256) or Platform Project JWT (RS256)"))
                        .addSecuritySchemes("apiKeyAuth", new SecurityScheme()
                                .name("X-API-Key")
                                .type(SecurityScheme.Type.APIKEY)
                                .in(SecurityScheme.In.HEADER)
                                .description("Raw Project API key exchanged at POST /api/v1/auth/api-key/token"))
                        .addSecuritySchemes("internalToken", new SecurityScheme()
                                .name("X-Internal-Service-Token")
                                .type(SecurityScheme.Type.APIKEY)
                                .in(SecurityScheme.In.HEADER)
                                .description("Service-to-service authentication token for /internal/v1/**")));
    }
}
