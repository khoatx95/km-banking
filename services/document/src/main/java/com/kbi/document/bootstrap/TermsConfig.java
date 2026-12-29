package com.kbi.document.bootstrap;

import com.kbi.document.adapter.out.terms.YamlTermsCatalog;
import com.kbi.document.application.port.in.RegisterPolicyUseCase;
import com.kbi.document.application.port.out.TermsCatalog;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Reads the approved versions of the terms and registers them before any command is read: a version
 * without approval, or a known version with other words, stops the start.
 */
@Configuration(proxyBeanMethods = false)
class TermsConfig {
  @Bean
  TermsCatalog termsCatalog(ServiceProperties properties) {
    return new YamlTermsCatalog(properties.terms());
  }

  @Bean
  SmartInitializingSingleton termsRegistration(RegisterPolicyUseCase policies) {
    return policies::register;
  }
}
