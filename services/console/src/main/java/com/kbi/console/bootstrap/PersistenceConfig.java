package com.kbi.console.bootstrap;

import com.kbi.console.adapter.out.persistence.ColumnCipher;
import com.kbi.console.adapter.out.persistence.JdbcSessions;
import com.kbi.console.adapter.out.persistence.JdbcSignIns;
import com.kbi.console.adapter.out.persistence.TransactionalUnitOfWork;
import com.kbi.console.application.port.out.Sessions;
import com.kbi.console.application.port.out.SignIns;
import com.kbi.console.application.port.out.UnitOfWork;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The repositories of the console. */
@Configuration(proxyBeanMethods = false)
class PersistenceConfig {
  @Bean
  ColumnCipher columnCipher(ConsoleProperties properties) {
    return new ColumnCipher(properties.sessionKey());
  }

  @Bean
  Sessions sessions(JdbcClient jdbc, ColumnCipher cipher) {
    return new JdbcSessions(jdbc, cipher);
  }

  @Bean
  SignIns signIns(JdbcClient jdbc, ColumnCipher cipher) {
    return new JdbcSignIns(jdbc, cipher);
  }

  @Bean
  UnitOfWork unitOfWork() {
    return new TransactionalUnitOfWork();
  }
}
