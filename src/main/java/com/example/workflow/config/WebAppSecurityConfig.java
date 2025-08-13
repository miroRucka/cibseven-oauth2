package com.example.workflow.config;

import com.example.workflow.ContainerBasedAuthenticationFilter;
import com.example.workflow.filter.WebAppAuthenticationProvider;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.DispatcherType;
import org.cibseven.bpm.spring.boot.starter.property.CamundaBpmProperties;
import org.cibseven.bpm.spring.boot.starter.property.WebappProperty;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.security.SecurityProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.web.SecurityFilterChain;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.util.Base64;

@Configuration
@ConditionalOnProperty(name = "oauth2.enabled", havingValue = "true", matchIfMissing = true)
@EnableWebSecurity
public class WebAppSecurityConfig {

    private static final Logger log = LoggerFactory.getLogger(WebAppSecurityConfig.class);

    private final CamundaBpmProperties camunda;
    private final ClientRegistrationRepository clients;
    @Value("${cibseven.webclient.authentication.jwtSecret:}") String jwtSecret;
    public WebAppSecurityConfig(CamundaBpmProperties camunda, ClientRegistrationRepository clients) {
        this.camunda = camunda;
        this.clients = clients;
    }

    @Value("${oauth2.singlelogout.enabled:false}")
    private boolean singleLogout;

    @Bean
    @Order(1)
    public SecurityFilterChain engineRestSecurity(HttpSecurity http) throws Exception {
        http
                .securityMatcher("/engine-rest/**")
                .csrf(csrf -> csrf.disable())
                .authorizeHttpRequests(auth -> auth
                        .anyRequest().authenticated()
                )
                .oauth2ResourceServer(oauth2 ->
                        oauth2.jwt(Customizer.withDefaults())
                );

        return http.build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain ui(HttpSecurity http) throws Exception {
        http
                .securityMatcher("/app", "/app/**", "/login/**", "/oauth2/**", "/assets/**", "/error", "/engine-rest/**")
                .authorizeHttpRequests(reg -> reg
                        .requestMatchers("/login/**","/oauth2/**","/assets/**","/error", "/engine-rest/**").permitAll()
                        .requestMatchers("/app", "/app/**").authenticated()
                        .anyRequest().denyAll()
                )
                .oauth2Login(Customizer.withDefaults())
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED));
        return http.build();
    }

    private String resolveWebappPath() {
        WebappProperty w = camunda.getWebapp();
        String p = (w != null && w.getApplicationPath() != null) ? w.getApplicationPath() : "/app";
        return p.startsWith("/") ? p : "/" + p;
    }
    @Bean
    public ContainerBasedAuthenticationFilter containerBasedAuthenticationFilter(
            org.cibseven.webapp.auth.providers.JwtUserProvider<?> jwt) {
        return new ContainerBasedAuthenticationFilter(jwt);
    }
    @Bean
    public FilterRegistrationBean<ContainerBasedAuthenticationFilter> containerBasedAuthFilter(
            ContainerBasedAuthenticationFilter filter) {
        String webappPath = resolveWebappPath();
        var reg = new FilterRegistrationBean<ContainerBasedAuthenticationFilter>(filter);
        reg.setName("cibseven-container-auth");
        reg.addInitParameter("authentication-provider", WebAppAuthenticationProvider.class.getName());
        reg.setOrder(SecurityProperties.DEFAULT_FILTER_ORDER + 10);
        reg.addUrlPatterns(webappPath, webappPath + "/*", "/login/oauth2/code/*");
        reg.setDispatcherTypes(DispatcherType.REQUEST);
        return reg;
    }

}
