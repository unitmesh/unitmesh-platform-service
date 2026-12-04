package io.unitmesh.platform.security;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@Tag(name = "JWKS", description = "Platform RS256 public key set for verifying Project JWTs")
public class JwksController {

    private final PlatformKeyService keyService;

    public JwksController(PlatformKeyService keyService) {
        this.keyService = keyService;
    }

    @GetMapping(
            value = {"/.well-known/jwks.json", "/platform/.well-known/jwks.json"},
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    @Operation(summary = "Retrieve Platform public JWKS (RFC 7517)")
    public Map<String, Object> jwks() {
        return keyService.getPublicJwks();
    }
}
