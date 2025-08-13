package com.example.workflow.filter;

import jakarta.servlet.http.HttpServletRequest;
import org.cibseven.bpm.engine.ProcessEngine;
import org.cibseven.bpm.engine.rest.security.auth.AuthenticationResult;
import org.cibseven.bpm.engine.rest.security.auth.impl.ContainerBasedAuthenticationProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

public class WebAppAuthenticationProvider extends ContainerBasedAuthenticationProvider {

    private static final Logger log = LoggerFactory.getLogger(WebAppAuthenticationProvider.class);

    @Override
    public AuthenticationResult extractAuthenticatedUser(HttpServletRequest request, ProcessEngine engine) {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        if (a == null || !a.isAuthenticated() || !(a.getPrincipal() instanceof OidcUser oidc)) {
            return AuthenticationResult.unsuccessful();
        }

        String id = oidc.getEmail();
        if (id == null || id.isBlank()) id = oidc.getSubject();
        if (id == null || id.isBlank()) return AuthenticationResult.unsuccessful();

        String bearerToken = null;
        if (a.getCredentials() instanceof String) {
            bearerToken = (String) a.getCredentials();
        } else if (oidc.getIdToken() != null) {
            bearerToken = oidc.getIdToken().getTokenValue();
        }

        if (bearerToken != null && !bearerToken.isBlank()) {
            request.getSession().setAttribute("BEARER_TOKEN", bearerToken);
            log.debug("Stored bearer token in session for user {}", id);
        } else {
            log.warn("Bearer token not found for user {}", id);
        }

        log.debug("Resolved authenticated user: {}", id);
        return new AuthenticationResult(id, true);
    }

}
