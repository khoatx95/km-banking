package com.kbi.provisioning.bootstrap;

import com.kbi.provisioning.adapter.out.persistence.JdbcProofs;
import com.kbi.provisioning.adapter.out.persistence.JdbcRequests;
import com.kbi.provisioning.application.port.out.Proofs;
import com.kbi.provisioning.application.port.out.Requests;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The repositories of provisioning. */
@Configuration(proxyBeanMethods = false)
class PersistenceConfig {
  @Bean
  Requests requests(JdbcClient jdbc) {
    return new JdbcRequests(jdbc);
  }

  @Bean
  Proofs proofs(JdbcClient jdbc) {
    return new JdbcProofs(jdbc);
  }
}
