package com.example.workflow;

import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.ws.rs.core.Response.Status;
import org.cibseven.bpm.engine.ProcessEngine;
import org.cibseven.bpm.engine.rest.security.auth.AuthenticationProvider;
import org.cibseven.bpm.engine.rest.security.auth.AuthenticationResult;
import org.cibseven.bpm.webapp.impl.security.auth.Authentication;
import org.cibseven.bpm.webapp.impl.security.auth.Authentications;
import org.cibseven.bpm.webapp.impl.security.auth.AuthenticationUtil;
import org.cibseven.bpm.webapp.impl.security.auth.UserAuthentication;
import org.cibseven.bpm.webapp.impl.util.ProcessEngineUtil;
import org.cibseven.bpm.webapp.impl.util.ServletContextUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.cibseven.bpm.webapp.impl.security.auth.ContainerBasedAuthenticationFilter.*;

public class ContainerBasedAuthenticationFilter implements Filter {

    private static final Logger LOG = LoggerFactory.getLogger(ContainerBasedAuthenticationFilter.class);

    public static Pattern APP_PATTERN = Pattern.compile("/app/(cockpit|admin|tasklist|welcome|services)/([^/]+)/([^/]+)");
    public static Pattern API_ENGINE_PATTERN = Pattern.compile("/api/engine/engine/([^/]+)/.*");
    public static Pattern API_STATIC_PLUGIN_PATTERN = Pattern.compile("/api/(cockpit|admin|tasklist|welcome)/plugin/[^/]+/static/.*");
    public static Pattern API_PLUGIN_PATTERN = Pattern.compile("/api/(cockpit|admin|tasklist|welcome)/plugin/[^/]+/([^/]+)/.*");

    private AuthenticationProvider authenticationProvider;

    @Override
    public void init(FilterConfig filterConfig) throws ServletException {
        String providerClass = filterConfig.getInitParameter("authentication-provider");
        if (providerClass == null) {
            throw new ServletException("authentication-provider init-param missing");
        }
        try {
            LOG.info("Initializing AuthenticationProvider: {}", providerClass);
            this.authenticationProvider =
                    (AuthenticationProvider) Class.forName(providerClass).getDeclaredConstructor().newInstance();
        } catch (Exception e) {
            LOG.error("Failed to instantiate AuthenticationProvider {}", providerClass, e);
            throw new ServletException(e);
        }
    }

    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain) throws IOException, ServletException {
        HttpServletRequest req = (HttpServletRequest) request;
        HttpServletResponse resp = (HttpServletResponse) response;
        String engineName = this.extractEngineName(req);
        if (engineName == null) {
            chain.doFilter(request, response);
        } else {
            LOG.info("Authentication provider found: {}", ((HttpServletRequest) request).getRequestURI());
            ProcessEngine engine = this.getAddressedEngine(engineName);
            if (engine == null) {
                resp.sendError(404, "Process engine " + engineName + " not available");
            } else {
                AuthenticationResult authenticationResult = this.authenticationProvider.extractAuthenticatedUser(req, engine);
                if (authenticationResult.isAuthenticated()) {
                    Authentications authentications = AuthenticationUtil.getAuthsFromSession(req.getSession());
                    String authenticatedUser = authenticationResult.getAuthenticatedUser();
                    if (!this.existisAuthentication(authentications, engineName, authenticatedUser)) {
                        List<String> groups = authenticationResult.getGroups();
                        List<String> tenants = authenticationResult.getTenants();
                        UserAuthentication authentication = this.createAuthentication(engine, authenticatedUser, groups, tenants);
                        authentications.addOrReplace(authentication);
                    }
                    chain.doFilter(request, response);
                } else {
                    resp.setStatus(Status.UNAUTHORIZED.getStatusCode());
                    this.authenticationProvider.augmentResponseByAuthenticationChallenge(resp, engine);
                }

            }
        }
    }


    protected String getRequestUri(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String context = request.getContextPath();
        if (context != null && !context.isEmpty() && uri.startsWith(context)) {
            uri = uri.substring(context.length());
        }

        ServletContext servletContext = request.getServletContext();
        String appPath = ServletContextUtil.getAppPath(servletContext);
        if (appPath != null && !appPath.isEmpty() && uri.startsWith(appPath)) {
            uri = uri.substring(appPath.length());
        }

        return uri;
    }


    protected String extractEngineName(HttpServletRequest request) {

        String requestUri = this.getRequestUri(request);
//
//        String requestMethod = request.getMethod();
//        LOG.debug("extractEngineName - incoming requestUri='{}', method='{}'", requestUri, requestMethod);
        if (requestUri.startsWith("/app/services/v1/auth")) {
            return "default";
        }
        return null;
//        Matcher appMatcher = APP_PATTERN.matcher(requestUri);
//        if (appMatcher.matches()) {
//            String engine = appMatcher.group(2);
//            LOG.debug("APP_PATTERN matched. engineName='{}'", engine);
//            return engine;
//        } else {
//            Matcher apiEngineMatcher = API_ENGINE_PATTERN.matcher(requestUri);
//            if (apiEngineMatcher.matches()) {
//                String engine = apiEngineMatcher.group(1);
//                LOG.debug("API_ENGINE_PATTERN matched. engineName='{}'", engine);
//                return engine;
//            } else {
//                Matcher apiStaticPluginPattern = API_STATIC_PLUGIN_PATTERN.matcher(requestUri);
//                if ("GET".equals(requestMethod) && apiStaticPluginPattern.matches()) {
//                    LOG.debug("API_STATIC_PLUGIN_PATTERN matched for GET. returning null (static resource)");
//                    return null;
//                } else {
//                    Matcher apiPluginPattern = API_PLUGIN_PATTERN.matcher(requestUri);
//                    if (apiPluginPattern.matches()) {
//                        String engine = apiPluginPattern.group(2);
//                        LOG.debug("API_PLUGIN_PATTERN matched. engineName='{}'", engine);
//                        return engine;
//                    } else {
//                        LOG.debug("No pattern matched. returning null");
//                        return null;
//                    }
//                }
//            }
//        }
    }

    protected ProcessEngine getAddressedEngine(String engineName) {
        return ProcessEngineUtil.lookupProcessEngine(engineName);
    }

    protected boolean existisAuthentication(Authentications authentications, String engineName, String username) {
        Authentication authentication = authentications.getAuthenticationForProcessEngine(engineName);
        return authentication != null && this.isAuthenticated(authentication, engineName, username);
    }

    protected boolean isAuthenticated(Authentication authentication, String engineName, String username) {
        String processEngineName = authentication.getProcessEngineName();
        String identityId = authentication.getIdentityId();
        return processEngineName.equals(engineName) && identityId.equals(username);
    }

    protected UserAuthentication createAuthentication(ProcessEngine processEngine, String username, List<String> groups, List<String> tenants) {
        return AuthenticationUtil.createAuthentication(processEngine, username, groups, tenants);
    }

    @Override
    public void destroy() {
    }
}
