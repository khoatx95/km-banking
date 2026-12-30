package com.kbi.risk.bootstrap;

import com.kbi.risk.adapter.out.persistence.JdbcDecisions;
import com.kbi.risk.adapter.out.persistence.JdbcPolicies;
import com.kbi.risk.application.port.out.Decisions;
import com.kbi.risk.application.port.out.Policies;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The repositories of risk. */
@Configuration(proxyBeanMethods = false)
class PersistenceConfig {
  @Bean
  Decisions decisions(JdbcClient jdbc) {
    return new JdbcDecisions(jdbc);
  }

  @Bean
  Policies policies(JdbcClient jdbc) {
    return new JdbcPolicies(jdbc);
  }
}
