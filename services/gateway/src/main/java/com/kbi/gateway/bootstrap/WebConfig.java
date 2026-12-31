package com.kbi.gateway.bootstrap;

import com.kbi.gateway.adapter.in.web.AccessLogFilter;
import com.kbi.gateway.adapter.in.web.ConnectionFilter;
import com.kbi.gateway.adapter.in.web.GuardFilter;
import com.kbi.gateway.adapter.in.web.ProblemReportValve;
import com.kbi.gateway.application.port.in.AdmitRequestUseCase;
import io.micrometer.core.instrument.MeterRegistry;
import org.apache.catalina.core.StandardHost;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

/**
 * The filters and their order. The observation filter of Spring stands at the second place, so the
 * headers are hidden before it and the other two run inside its trace.
 */
@Configuration(proxyBeanMethods = false)
class WebConfig {
  @Bean
  WebServerFactoryCustomizer<TomcatServletWebServerFactory> errorPages() {
    return factory ->
        factory.addContextCustomizers(context -> {
          if (context.getParent() instanceof StandardHost host) {
            host.setErrorReportValveClass(ProblemReportValve.class.getName());
          }
        });
  }

  @Bean
  FilterRegistrationBean<ConnectionFilter> connectionFilter() {
    var registration = new FilterRegistrationBean<>(new ConnectionFilter());
    registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
    return registration;
  }

  @Bean
  FilterRegistrationBean<AccessLogFilter> accessLogFilter() {
    var registration = new FilterRegistrationBean<>(new AccessLogFilter());
    registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
    return registration;
  }

  @Bean
  FilterRegistrationBean<GuardFilter> guardFilter(
      AdmitRequestUseCase admission, MeterRegistry metrics, GatewayProperties properties) {
    var registration =
        new FilterRegistrationBean<>(
            new GuardFilter(admission, metrics, properties.limits().bodyBytes()));
    registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 20);
    return registration;
  }
}
