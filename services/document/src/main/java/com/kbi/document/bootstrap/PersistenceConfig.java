package com.kbi.document.bootstrap;

import com.kbi.document.adapter.out.persistence.JdbcApplicationKeys;
import com.kbi.document.adapter.out.persistence.JdbcFiles;
import com.kbi.document.adapter.out.persistence.JdbcGrants;
import com.kbi.document.adapter.out.persistence.JdbcPendingDeletions;
import com.kbi.document.adapter.out.persistence.JdbcPolicies;
import com.kbi.document.adapter.out.persistence.JdbcRecoveryRecords;
import com.kbi.document.adapter.out.persistence.JdbcSignings;
import com.kbi.document.application.port.out.ApplicationKeys;
import com.kbi.document.application.port.out.Files;
import com.kbi.document.application.port.out.Grants;
import com.kbi.document.application.port.out.PendingDeletions;
import com.kbi.document.application.port.out.Policies;
import com.kbi.document.application.port.out.RecoveryRecords;
import com.kbi.document.application.port.out.Signings;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The repositories of document. */
@Configuration(proxyBeanMethods = false)
class PersistenceConfig {
  @Bean
  Files files(JdbcClient jdbc) {
    return new JdbcFiles(jdbc);
  }

  @Bean
  ApplicationKeys applicationKeys(JdbcClient jdbc) {
    return new JdbcApplicationKeys(jdbc);
  }

  @Bean
  Grants grants(JdbcClient jdbc) {
    return new JdbcGrants(jdbc);
  }

  @Bean
  Signings signings(JdbcClient jdbc) {
    return new JdbcSignings(jdbc);
  }

  @Bean
  PendingDeletions pendingDeletions(JdbcClient jdbc) {
    return new JdbcPendingDeletions(jdbc);
  }

  @Bean
  RecoveryRecords recoveryRecords(JdbcClient jdbc) {
    return new JdbcRecoveryRecords(jdbc);
  }

  @Bean
  Policies policies(JdbcClient jdbc) {
    return new JdbcPolicies(jdbc);
  }
}
