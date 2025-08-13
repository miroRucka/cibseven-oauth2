package com.example.workflow.config;

import jakarta.servlet.http.HttpServletRequest;
import org.cibseven.bpm.engine.ProcessEngine;
import org.cibseven.bpm.engine.rest.security.auth.AuthenticationResult;
import org.cibseven.bpm.engine.rest.security.auth.impl.ContainerBasedAuthenticationProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;

public class SpringSecurityCamundaAuthenticationProvider extends ContainerBasedAuthenticationProvider {

    private static final Logger log = LoggerFactory.getLogger(SpringSecurityCamundaAuthenticationProvider.class);

    @Override
    public AuthenticationResult extractAuthenticatedUser(HttpServletRequest request, ProcessEngine engine) {
        String token = extractTokenFromRequest(request);

        if (token == null) {
            log.warn("Authorization token not found in the request.");
            return AuthenticationResult.unsuccessful();
        }

        try {
            String userId = "student@posam.sk";

            log.debug("Authenticated user from token: {}", userId);

            request.getSession().setAttribute("BEARER_TOKEN", token);

            return new AuthenticationResult(userId, true);

        } catch (Exception e) {
            log.warn("Invalid token provided: {}", e.getMessage());
            return AuthenticationResult.unsuccessful();
        }
    }

    private String extractTokenFromRequest(HttpServletRequest request) {
        String bearerToken = request.getHeader("Authorization");
        if (bearerToken != null && bearerToken.startsWith("Bearer ")) {
            return bearerToken.substring(7);
        }
        return null;
    }
}