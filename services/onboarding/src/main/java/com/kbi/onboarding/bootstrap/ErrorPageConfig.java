package com.kbi.onboarding.bootstrap;

import com.kbi.onboarding.adapter.in.web.ProblemReportValve;
import org.apache.catalina.core.StandardHost;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** What the server refuses before the application sees it, in the form of the contract. */
@Configuration(proxyBeanMethods = false)
class ErrorPageConfig {
  @Bean
  WebServerFactoryCustomizer<TomcatServletWebServerFactory> errorPages() {
    return factory ->
        factory.addContextCustomizers(context -> {
          if (context.getParent() instanceof StandardHost host) {
            host.setErrorReportValveClass(ProblemReportValve.class.getName());
          }
        });
  }
}
