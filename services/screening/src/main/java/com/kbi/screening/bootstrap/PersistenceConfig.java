package com.kbi.screening.bootstrap;

import com.kbi.screening.adapter.out.persistence.JdbcBlocklist;
import com.kbi.screening.adapter.out.persistence.JdbcIdentityHashes;
import com.kbi.screening.adapter.out.persistence.JdbcPolicies;
import com.kbi.screening.adapter.out.persistence.JdbcScreenings;
import com.kbi.screening.application.port.out.Blocklist;
import com.kbi.screening.application.port.out.IdentityHashes;
import com.kbi.screening.application.port.out.Policies;
import com.kbi.screening.application.port.out.Screenings;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The repositories of screening. */
@Configuration(proxyBeanMethods = false)
class PersistenceConfig {
  @Bean
  Screenings screenings(JdbcClient jdbc) {
    return new JdbcScreenings(jdbc);
  }

  @Bean
  IdentityHashes identityHashes(JdbcClient jdbc) {
    return new JdbcIdentityHashes(jdbc);
  }

  @Bean
  Blocklist blocklist(JdbcClient jdbc) {
    return new JdbcBlocklist(jdbc);
  }

  @Bean
  Policies policies(JdbcClient jdbc) {
    return new JdbcPolicies(jdbc);
  }
}
