package com.example.workflow.config;

import com.example.workflow.filter.WebAppAuthenticationProvider;
import jakarta.inject.Inject;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.cibseven.bpm.engine.rest.security.auth.ProcessEngineAuthenticationFilter;
import org.springframework.boot.autoconfigure.web.servlet.JerseyApplicationPath;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestTemplate;

@Configuration
public class CamundaRestSecurityConfig {

    private final JerseyApplicationPath applicationPath;

    @Inject
    public CamundaRestSecurityConfig(JerseyApplicationPath applicationPath) {
        this.applicationPath = applicationPath;
    }

    @Bean
    public FilterRegistrationBean<ProcessEngineAuthenticationFilter> processEngineAuthenticationFilter() {
        String restApiPath = applicationPath.getUrlMapping();

        FilterRegistrationBean<ProcessEngineAuthenticationFilter> filterRegistration = new FilterRegistrationBean<>();
        filterRegistration.setName("camunda-auth");
        filterRegistration.setFilter(new ProcessEngineAuthenticationFilter());
        filterRegistration.addInitParameter(
                "authentication-provider", WebAppAuthenticationProvider.class.getName());
        filterRegistration.addUrlPatterns("/engine-rest/**");
        filterRegistration.addUrlPatterns(restApiPath);
        filterRegistration.setDispatcherTypes(DispatcherType.REQUEST);

        return filterRegistration;
    }
    @Bean
    public RestTemplate restTemplate(HttpServletRequest request) {
        RestTemplate restTemplate = new RestTemplate();

        restTemplate.getInterceptors().add((req, body, execution) -> {
            HttpSession session = request.getSession(false);
            if (session != null) {
                String token = (String) session.getAttribute("BEARER_TOKEN");
                if (token != null && !token.isBlank()) {
                    req.getHeaders().set("Authorization", "Bearer " + token);
                }

                if (token != null) {
                    req.getHeaders().set("Authorization", "Bearer " + token);
                }
            }
            return execution.execute(req, body);
        });

        return restTemplate;
    }
}
