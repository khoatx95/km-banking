package com.kbi.notification.bootstrap;

import com.kbi.notification.adapter.out.persistence.JdbcMessages;
import com.kbi.notification.adapter.out.persistence.JdbcRecoveries;
import com.kbi.notification.application.port.out.Messages;
import com.kbi.notification.application.port.out.Recoveries;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The repositories of notification. */
@Configuration(proxyBeanMethods = false)
class PersistenceConfig {
  @Bean
  Messages messages(JdbcClient jdbc) {
    return new JdbcMessages(jdbc);
  }

  @Bean
  Recoveries recoveries(JdbcClient jdbc) {
    return new JdbcRecoveries(jdbc);
  }
}
