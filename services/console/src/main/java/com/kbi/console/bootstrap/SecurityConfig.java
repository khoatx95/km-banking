package com.kbi.console.bootstrap;

import com.kbi.console.adapter.in.web.AccessLogFilter;
import com.kbi.console.adapter.in.web.RequestSizeFilter;
import com.kbi.console.adapter.in.web.SessionFilter;
import com.kbi.console.application.port.in.SessionUseCase;
import com.kbi.console.domain.Role;
import jakarta.servlet.DispatcherType;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.HeadersConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;

/**
 * The pages of each role, the form token of the session and the headers of every answer (SAD-004
 * Browser). Deny by default.
 */
@Configuration(proxyBeanMethods = false)
class SecurityConfig {
  // Nothing from elsewhere, no script and no frame; images only as part of the page.
  private static final String CONTENT_POLICY =
      "default-src 'none'; style-src 'self'; img-src data:; form-action 'self'; "
          + "frame-ancestors 'none'; base-uri 'none'";

  @Bean
  SecurityFilterChain pages(HttpSecurity http, SessionUseCase sessions) {
    return http.addFilterBefore(new SessionFilter(sessions), CsrfFilter.class)
        .csrf(csrf -> csrf.csrfTokenRepository(new SessionCsrfTokens()))
        .authorizeHttpRequests(requests ->
            requests
                // The page of an unexpected failure is not a way to a page.
                .dispatcherTypeMatchers(DispatcherType.ERROR)
                .permitAll()
                .requestMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/*")
                .permitAll()
                .requestMatchers(
                    HttpMethod.GET,
                    "/console/sign-in",
                    "/console/callback",
                    "/console/signed-out",
                    "/console/console.css")
                .permitAll()
                .requestMatchers("/console/cases", "/console/cases/**")
                .hasRole(Role.REVIEWER.key())
                .requestMatchers("/console/applications", "/console/applications/**")
                .hasRole(Role.OPERATOR.key())
                .requestMatchers(HttpMethod.GET, "/console/audit")
                .hasRole(Role.AUDITOR.key())
                .requestMatchers(HttpMethod.GET, "/console/holds")
                .hasAnyRole(Role.AUDITOR.key(), Role.COMPLIANCE.key())
                .requestMatchers("/console/holds", "/console/holds/**")
                .hasRole(Role.COMPLIANCE.key())
                .requestMatchers("/console/blocklist", "/console/blocklist/**")
                .hasRole(Role.COMPLIANCE.key())
                .requestMatchers("/console/support", "/console/support/**")
                .hasRole(Role.SUPPORT.key())
                .requestMatchers("/console", "/console/", "/console/cleared")
                .authenticated()
                .requestMatchers(HttpMethod.POST, "/console/sign-out")
                .authenticated()
                .anyRequest()
                .denyAll())
        .exceptionHandling(errors ->
            errors
                .authenticationEntryPoint(SecurityEvents.signIn())
                .accessDeniedHandler(SecurityEvents.denied()))
        .headers(SecurityConfig::headers)
        // The session of the console is in its database, never in the servlet container.
        .sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .requestCache(cache -> cache.disable())
        .logout(logout -> logout.disable())
        .build();
  }

  private static void headers(HeadersConfigurer<HttpSecurity> headers) {
    headers
        .contentSecurityPolicy(policy -> policy.policyDirectives(CONTENT_POLICY))
        .referrerPolicy(referrer -> referrer.policy(ReferrerPolicy.NO_REFERRER));
    // Cache-Control: no-store, nosniff, frame denial and HSTS are Spring Security's defaults.
  }

  @Bean
  FilterRegistrationBean<AccessLogFilter> accessLog() {
    var registration = new FilterRegistrationBean<>(new AccessLogFilter());
    registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
    return registration;
  }

  @Bean
  FilterRegistrationBean<RequestSizeFilter> requestSize() {
    var registration = new FilterRegistrationBean<>(new RequestSizeFilter());
    registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 20);
    return registration;
  }
}
