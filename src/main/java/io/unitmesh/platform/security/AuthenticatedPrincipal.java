package io.unitmesh.platform.security;

import java.security.Principal;
import java.util.List;

public record AuthenticatedPrincipal(
        String userId,
        String username,
        String email,
        String status,
        boolean emailVerified,
        List<String> roles,
        String tokenType,
        String projectId,
        List<String> scopes
) implements Principal {

    @Override
    public String getName() {
        return "PROJECT".equals(tokenType) ? projectId : userId;
    }

    public boolean isAdmin() {
        return roles != null && roles.contains("ADMIN");
    }

    public boolean isProjectToken() {
        return "PROJECT".equals(tokenType);
    }

    public boolean hasScope(String scope) {
        return scopes != null && scopes.contains(scope);
    }
}
