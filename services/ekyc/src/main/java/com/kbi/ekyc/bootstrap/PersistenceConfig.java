package com.kbi.ekyc.bootstrap;

import com.kbi.ekyc.adapter.out.persistence.JdbcChecks;
import com.kbi.ekyc.adapter.out.persistence.JdbcPolicies;
import com.kbi.ekyc.application.port.out.Checks;
import com.kbi.ekyc.application.port.out.Policies;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The repositories of ekyc. */
@Configuration(proxyBeanMethods = false)
class PersistenceConfig {
  @Bean
  Checks checks(JdbcClient jdbc) {
    return new JdbcChecks(jdbc);
  }

  @Bean
  Policies policies(JdbcClient jdbc) {
    return new JdbcPolicies(jdbc);
  }
}
