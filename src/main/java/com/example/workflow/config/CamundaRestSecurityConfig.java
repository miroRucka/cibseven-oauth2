package com.example.workflow.config;

import com.example.workflow.ProcessEngineAuthenticationFilter;
import com.example.workflow.filter.WebAppAuthenticationProvider;
import jakarta.inject.Inject;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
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
                "authentication-provider", SpringSecurityCamundaAuthenticationProvider.class.getName());
        filterRegistration.addUrlPatterns("/engine-rest/**");
        filterRegistration.addUrlPatterns(restApiPath);
        filterRegistration.setDispatcherTypes(DispatcherType.REQUEST);

        return filterRegistration;
    }
}
