package io.unitmesh.platform.apikey;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.unitmesh.platform.shared.api.ApiResponse;
import io.unitmesh.platform.shared.web.HttpRequestUtils;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth/api-key")
@Tag(name = "API Key Auth", description = "Exchange a raw Project API key for a short-lived scoped Project JWT")
public class ApiKeyTokenController {

    private final ApiKeyService apiKeyService;

    public ApiKeyTokenController(ApiKeyService apiKeyService) {
        this.apiKeyService = apiKeyService;
    }

    @PostMapping("/token")
    @Operation(summary = "Exchange a raw Project API key (X-API-Key header or JSON body) for a 5-minute RS256 Project JWT")
    public ResponseEntity<ApiResponse<ApiKeyDtos.ProjectTokenResponse>> exchangeToken(
            @RequestHeader(value = "X-API-Key", required = false) String apiKeyHeader,
            @RequestBody(required = false) ApiKeyDtos.ExchangeTokenRequest request,
            HttpServletRequest httpRequest
    ) {
        String rawKey = (apiKeyHeader != null && !apiKeyHeader.isBlank())
                ? apiKeyHeader
                : (request != null ? request.apiKey() : null);

        ApiKeyDtos.ProjectTokenResponse token = apiKeyService.exchangeApiKeyForToken(
                rawKey,
                HttpRequestUtils.extractClientIp(httpRequest),
                HttpRequestUtils.extractUserAgent(httpRequest)
        );
        return ResponseEntity.ok(ApiResponse.ok(token));
    }
}
