package io.unitmesh.platform.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import io.unitmesh.platform.shared.api.ApiResponse;
import io.unitmesh.platform.shared.config.PlatformProperties;
import io.unitmesh.platform.shared.exception.PlatformException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.text.ParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final IdentityJwtVerifier identityJwtVerifier;
    private final PlatformKeyService platformKeyService;
    private final PlatformProperties properties;
    private final ObjectMapper objectMapper;

    public JwtAuthenticationFilter(
            IdentityJwtVerifier identityJwtVerifier,
            PlatformKeyService platformKeyService,
            PlatformProperties properties,
            ObjectMapper objectMapper
    ) {
        this.identityJwtVerifier = identityJwtVerifier;
        this.platformKeyService = platformKeyService;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path.startsWith("/internal/")
                || path.equals("/.well-known/jwks.json")
                || path.equals("/platform/.well-known/jwks.json")
                || path.equals("/api/v1/auth/api-key/token");
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            filterChain.doFilter(request, response);
            return;
        }

        String token = header.substring(7).trim();
        if (token.isEmpty()) {
            filterChain.doFilter(request, response);
            return;
        }

        try {
            AuthenticatedPrincipal principal = authenticateToken(token);
            List<GrantedAuthority> authorities = buildAuthorities(principal);
            UsernamePasswordAuthenticationToken auth =
                    new UsernamePasswordAuthenticationToken(principal, null, authorities);
            SecurityContextHolder.getContext().setAuthentication(auth);
            filterChain.doFilter(request, response);
        } catch (PlatformException ex) {
            SecurityContextHolder.clearContext();
            response.setStatus(ex.getErrorCode().getStatus().value());
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            objectMapper.writeValue(
                    response.getWriter(),
                    ApiResponse.error(ex.getErrorCode().name(), ex.getMessage(), ex.getDetails())
            );
        }
    }

    private AuthenticatedPrincipal authenticateToken(String token) {
        if (isPlatformProjectJwt(token)) {
            JWTClaimsSet claims = platformKeyService.verifyProjectJwt(token);
            String projectId = claims.getSubject();
            String ownerUserId;
            List<String> scopes;
            try {
                ownerUserId = claims.getStringClaim("owner_user_id");
                scopes = claims.getStringListClaim("scopes");
            } catch (ParseException ex) {
                ownerUserId = null;
                scopes = Collections.emptyList();
            }
            return new AuthenticatedPrincipal(
                    ownerUserId,
                    null,
                    null,
                    "ACTIVE",
                    true,
                    List.of("PROJECT"),
                    "PROJECT",
                    projectId,
                    scopes != null ? scopes : Collections.emptyList()
            );
        }
        return identityJwtVerifier.verify(token);
    }

    private boolean isPlatformProjectJwt(String token) {
        try {
            SignedJWT jwt = SignedJWT.parse(token);
            JWTClaimsSet claims = jwt.getJWTClaimsSet();
            return "PROJECT".equals(claims.getStringClaim("token_type"))
                    && properties.getJwtIssuer().equals(claims.getIssuer());
        } catch (Exception ex) {
            return false;
        }
    }

    private static List<GrantedAuthority> buildAuthorities(AuthenticatedPrincipal principal) {
        List<GrantedAuthority> authorities = new ArrayList<>();
        if (principal.roles() != null) {
            for (String role : principal.roles()) {
                String normalized = role.startsWith("ROLE_") ? role : "ROLE_" + role;
                authorities.add(new SimpleGrantedAuthority(normalized));
            }
        }
        if (principal.scopes() != null) {
            for (String scope : principal.scopes()) {
                authorities.add(new SimpleGrantedAuthority("SCOPE_" + scope));
            }
        }
        return authorities;
    }
}
