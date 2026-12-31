package com.kbi.bff.bootstrap;

import com.kbi.bff.adapter.in.web.AccessLogFilter;
import com.kbi.bff.adapter.in.web.ApiFilter;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

/** The filters; both run inside the trace of Spring's observation filter. */
@Configuration(proxyBeanMethods = false)
class WebConfig {
  @Bean
  FilterRegistrationBean<AccessLogFilter> accessLogFilter() {
    var registration = new FilterRegistrationBean<>(new AccessLogFilter());
    registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
    return registration;
  }

  @Bean
  FilterRegistrationBean<ApiFilter> apiFilter(BffProperties properties) {
    var registration =
        new FilterRegistrationBean<>(
            new ApiFilter(
                properties.features().journeyEnabled(),
                properties.calls().jsonBytes(),
                properties.calls().fileBytes()));
    registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 20);
    return registration;
  }
}
