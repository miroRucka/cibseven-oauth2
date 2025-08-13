package com.example.workflow;//
// Source code recreated from a .class file by IntelliJ IDEA
// (powered by FernFlower decompiler)
//


import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.ws.rs.core.Response.Status;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.cibseven.bpm.engine.ProcessEngine;
import org.cibseven.bpm.engine.identity.Group;
import org.cibseven.bpm.engine.identity.Tenant;
import org.cibseven.bpm.engine.rest.dto.ExceptionDto;
import org.cibseven.bpm.engine.rest.exception.InvalidRequestException;
import org.cibseven.bpm.engine.rest.security.auth.AuthenticationProvider;
import org.cibseven.bpm.engine.rest.security.auth.AuthenticationResult;
import org.cibseven.bpm.engine.rest.util.EngineUtil;

public class ProcessEngineAuthenticationFilter implements Filter {
    protected static final Pattern[] WHITE_LISTED_URL_PATTERNS = new Pattern[]{Pattern.compile("^/engine/?")};
    protected static final Pattern ENGINE_REQUEST_URL_PATTERN = Pattern.compile("^/engine/(.*?)(/|$)");
    protected static final String DEFAULT_ENGINE_NAME = "default";
    public static final String AUTHENTICATION_PROVIDER_PARAM = "authentication-provider";
    public static final String SERVLET_PATH_PREFIX = "rest-url-pattern-prefix";
    protected AuthenticationProvider authenticationProvider;
    protected String servletPathPrefix;

    public void init(FilterConfig filterConfig) throws ServletException {
        String authenticationProviderClassName = filterConfig.getInitParameter("authentication-provider");
        if (authenticationProviderClassName == null) {
            throw new ServletException("Cannot instantiate authentication filter: no authentication provider set. init-param authentication-provider missing");
        } else {
            try {
                Class<?> authenticationProviderClass = Class.forName(authenticationProviderClassName);
                this.authenticationProvider = (AuthenticationProvider)authenticationProviderClass.newInstance();
            } catch (ClassNotFoundException e) {
                throw new ServletException("Cannot instantiate authentication filter: authentication provider not found", e);
            } catch (InstantiationException e) {
                throw new ServletException("Cannot instantiate authentication filter: cannot instantiate authentication provider", e);
            } catch (IllegalAccessException e) {
                throw new ServletException("Cannot instantiate authentication filter: constructor not accessible", e);
            } catch (ClassCastException e) {
                throw new ServletException("Cannot instantiate authentication filter: authentication provider does not implement interface " + AuthenticationProvider.class.getName(), e);
            }

            this.servletPathPrefix = filterConfig.getInitParameter("rest-url-pattern-prefix");
        }
    }

    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain) throws IOException, ServletException {
        HttpServletRequest req = (HttpServletRequest)request;
        HttpServletResponse resp = (HttpServletResponse)response;
        String servletPath = this.servletPathPrefix;
        if (servletPath == null) {
            servletPath = req.getServletPath();
        }

        String requestUrl = req.getRequestURI().substring(req.getContextPath().length() + servletPath.length());
        boolean requiresEngineAuthentication = this.requiresEngineAuthentication(requestUrl);
        if (!requiresEngineAuthentication) {
            chain.doFilter(request, response);
        } else {
            String engineName = this.extractEngineName(requestUrl);
            ProcessEngine engine = this.getAddressedEngine(engineName);
            if (engine == null) {
                resp.setStatus(Status.NOT_FOUND.getStatusCode());
                ExceptionDto exceptionDto = new ExceptionDto();
                exceptionDto.setType(InvalidRequestException.class.getSimpleName());
                exceptionDto.setMessage("Process engine " + engineName + " not available");
                ObjectMapper objectMapper = new ObjectMapper();
                resp.setContentType("application/json");
                objectMapper.writer().writeValue(resp.getWriter(), exceptionDto);
                resp.getWriter().flush();
            } else {
                AuthenticationResult authenticationResult = this.authenticationProvider.extractAuthenticatedUser(req, engine);
                if (authenticationResult.isAuthenticated()) {
                    try {
                        String authenticatedUser = authenticationResult.getAuthenticatedUser();
                        List<String> groups = authenticationResult.getGroups();
                        List<String> tenants = authenticationResult.getTenants();
                        this.setAuthenticatedUser(engine, authenticatedUser, groups, tenants);
                        chain.doFilter(request, response);
                    } finally {
                        this.clearAuthentication(engine);
                    }
                } else {
                    resp.setStatus(Status.UNAUTHORIZED.getStatusCode());
                    this.authenticationProvider.augmentResponseByAuthenticationChallenge(resp, engine);
                }

            }
        }
    }

    public void destroy() {
    }

    protected void setAuthenticatedUser(ProcessEngine engine, String userId, List<String> groupIds, List<String> tenantIds) {
        if (groupIds == null) {
            groupIds = this.getGroupsOfUser(engine, userId);
        }

        if (tenantIds == null) {
            tenantIds = this.getTenantsOfUser(engine, userId);
        }

        engine.getIdentityService().setAuthentication(userId, groupIds, tenantIds);
    }

    public void setAuthenticationProvider(AuthenticationProvider provider) {
        this.authenticationProvider = provider;
    }

    public void setServletPathPrefix(String prefix) {
        this.servletPathPrefix = prefix;
    }

    protected List<String> getGroupsOfUser(ProcessEngine engine, String userId) {
        List<Group> groups = engine.getIdentityService().createGroupQuery().groupMember(userId).list();
        List<String> groupIds = new ArrayList();

        for(Group group : groups) {
            groupIds.add(group.getId());
        }

        return groupIds;
    }

    protected List<String> getTenantsOfUser(ProcessEngine engine, String userId) {
        List<Tenant> tenants = engine.getIdentityService().createTenantQuery().userMember(userId).includingGroupsOfUser(true).list();
        List<String> tenantIds = new ArrayList();

        for(Tenant tenant : tenants) {
            tenantIds.add(tenant.getId());
        }

        return tenantIds;
    }

    protected void clearAuthentication(ProcessEngine engine) {
        engine.getIdentityService().clearAuthentication();
    }

    protected boolean requiresEngineAuthentication(String requestUrl) {
        for(Pattern whiteListedUrlPattern : WHITE_LISTED_URL_PATTERNS) {
            Matcher matcher = whiteListedUrlPattern.matcher(requestUrl);
            if (matcher.matches()) {
                return false;
            }
        }

        return true;
    }

    protected String extractEngineName(String requestUrl) {
        Matcher matcher = ENGINE_REQUEST_URL_PATTERN.matcher(requestUrl);
        return matcher.find() ? matcher.group(1) : "default";
    }

    protected ProcessEngine getAddressedEngine(String engineName) {
        return EngineUtil.lookupProcessEngine(engineName);
    }
}
