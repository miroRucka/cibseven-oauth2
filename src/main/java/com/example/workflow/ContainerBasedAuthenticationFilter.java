package com.example.workflow;

import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.cibseven.bpm.engine.ProcessEngine;
import org.cibseven.bpm.engine.rest.security.auth.AuthenticationProvider;
import org.cibseven.bpm.engine.rest.security.auth.AuthenticationResult;
import org.cibseven.bpm.webapp.impl.security.auth.Authentication;
import org.cibseven.bpm.webapp.impl.security.auth.Authentications;
import org.cibseven.bpm.webapp.impl.security.auth.AuthenticationUtil;
import org.cibseven.bpm.webapp.impl.security.auth.UserAuthentication;
import org.cibseven.bpm.webapp.impl.util.ProcessEngineUtil;
import org.cibseven.bpm.webapp.impl.util.ServletContextUtil;
import org.cibseven.webapp.auth.CIBUser;
import org.cibseven.webapp.auth.JwtTokenSettings;
import org.cibseven.webapp.auth.User;
import org.cibseven.webapp.auth.providers.JwtUserProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cglib.proxy.InvocationHandler;
import org.springframework.cglib.proxy.Proxy;

import java.io.IOException;
import java.time.Duration;
import java.util.*;
import java.util.regex.Pattern;


public class ContainerBasedAuthenticationFilter implements Filter {

    private static final Logger LOG = LoggerFactory.getLogger(ContainerBasedAuthenticationFilter.class);
    @Value("${cibseven.webclient.authentication.jwtSecret:}") String secret;
    @Value("${cibseven.webclient.authentication.tokenValidMinutes}") long validMinutes;
    @Value("${cibseven.webclient.authentication.tokenProlongMinutes}") long prolongMinutes;
    public static Pattern APP_PATTERN = Pattern.compile("/app/(cockpit|admin|tasklist|welcome|services)/([^/]+)/([^/]+)");
    public static Pattern API_ENGINE_PATTERN = Pattern.compile("/api/engine/engine/([^/]+)/.*");
    public static Pattern API_STATIC_PLUGIN_PATTERN = Pattern.compile("/api/(cockpit|admin|tasklist|welcome)/plugin/[^/]+/static/.*");
    public static Pattern API_PLUGIN_PATTERN = Pattern.compile("/api/(cockpit|admin|tasklist|welcome)/plugin/[^/]+/([^/]+)/.*");

    private AuthenticationProvider authenticationProvider;
    private static final String SESSION_ATTR_BEARER = "cibseven.bearer";

    private final JwtUserProvider<?> jwtUserProvider;

    public ContainerBasedAuthenticationFilter(JwtUserProvider<?> jwtUserProvider) {
        this.jwtUserProvider = jwtUserProvider;
    }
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

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {

        HttpServletRequest req = (HttpServletRequest) request;
        HttpServletResponse resp = (HttpServletResponse) response;

        String engineName = this.extractEngineName(req);

        if (engineName == null) {
            chain.doFilter(request, response);
            return;
        }

        LOG.info("Authentication provider found: {}", req.getRequestURI());
        ProcessEngine engine = this.getAddressedEngine(engineName);
        if (engine == null) {
            resp.sendError(404, "Process engine " + engineName + " not available");
            return;
        }

        AuthenticationResult authenticationResult = this.authenticationProvider.extractAuthenticatedUser(req, engine);
        if (!authenticationResult.isAuthenticated()) {
            resp.setStatus(401);
            this.authenticationProvider.augmentResponseByAuthenticationChallenge(resp, engine);
            return;
        }

        var authentications = AuthenticationUtil.getAuthsFromSession(req.getSession());
        String userId = authenticationResult.getAuthenticatedUser();
        if (!this.existisAuthentication(authentications, engineName, userId)) {
            List<String> groups = authenticationResult.getGroups();
            List<String> tenants = authenticationResult.getTenants();
            UserAuthentication authentication = this.createAuthentication(engine, userId, groups, tenants);
            authentications.addOrReplace(authentication);
        }

        HttpSession session = req.getSession(true);
        String bearer = (String) session.getAttribute(SESSION_ATTR_BEARER);

        if (bearer == null) {
            CIBUser user = new CIBUser(userId);
            JwtTokenSettings settings = new JwtTokenSettings(secret, validMinutes, prolongMinutes);
            bearer = jwtUserProvider.createToken(settings, true, false, user);

            session.setAttribute(SESSION_ATTR_BEARER, bearer);
            LOG.debug("Minted and cached Bearer for {}: {}", userId, mask(bearer));
        } else {
            LOG.debug("Reusing session Bearer for {}: {}", userId, mask(bearer));
        }
        final String authHeaderValue = bearer;

        if (authHeaderValue == null || authHeaderValue.isBlank()) {
            chain.doFilter(request, response);
            return;
        }

        HttpServletRequest wrapped = new HttpServletRequestWrapper(req) {
            @Override public String getHeader(String name) {
                if ("Authorization".equalsIgnoreCase(name)) return authHeaderValue;
                return super.getHeader(name);
            }

            @Override public Enumeration<String> getHeaders(String name) {
                if ("Authorization".equalsIgnoreCase(name)) {
                    return Collections.enumeration(Collections.singletonList(authHeaderValue));
                }
                return super.getHeaders(name);
            }

            @Override public Enumeration<String> getHeaderNames() {
                List<String> names = new ArrayList<>(Collections.list(super.getHeaderNames()));
                boolean has = names.stream().anyMatch(h -> "Authorization".equalsIgnoreCase(h));
                if (!has) names.add("Authorization");
                return Collections.enumeration(names);
            }
        };

        chain.doFilter(wrapped, response);
    }


    private static String mask(String bearer) {
        if (bearer == null) return "<null>";
        String t = bearer.startsWith("Bearer ") ? bearer.substring(7) : bearer;
        if (t.length() <= 12) return "Bearer " + t;
        return "Bearer " + t.substring(0, 12) + "…(" + t.length() + ")";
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
        if (requestUri.startsWith("/app/services/v1/auth") || requestUri.startsWith("/engine-rest/authorization")) {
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
