package com.example.workflow.config;

import com.example.workflow.filter.WebAppAuthenticationProvider;
import jakarta.inject.Inject;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.cibseven.bpm.engine.rest.security.auth.ProcessEngineAuthenticationFilter;
import org.springframework.boot.autoconfigure.security.SecurityProperties;
import org.springframework.boot.autoconfigure.web.servlet.JerseyApplicationPath;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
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
        FilterRegistrationBean<ProcessEngineAuthenticationFilter> filterRegistration = new FilterRegistrationBean<>();
        filterRegistration.setName("camunda-auth");
        filterRegistration.setFilter(new ProcessEngineAuthenticationFilter());
        filterRegistration.addInitParameter("authentication-provider", WebAppAuthenticationProvider.class.getName());
        filterRegistration.addUrlPatterns("/engine-rest/**");

        filterRegistration.setOrder(SecurityProperties.DEFAULT_FILTER_ORDER + 50);

        return filterRegistration;
    }

}
