package com.kbi.identity.bootstrap;

import com.kbi.identity.adapter.out.persistence.ColumnCipher;
import com.kbi.identity.adapter.out.persistence.JdbcChallenges;
import com.kbi.identity.adapter.out.persistence.JdbcCodeQueue;
import com.kbi.identity.adapter.out.persistence.JdbcDevices;
import com.kbi.identity.adapter.out.persistence.JdbcOwnerChecks;
import com.kbi.identity.adapter.out.persistence.JdbcPasskeys;
import com.kbi.identity.adapter.out.persistence.JdbcStepRequests;
import com.kbi.identity.adapter.out.persistence.JdbcSubjects;
import com.kbi.identity.adapter.out.persistence.JdbcSuspensions;
import com.kbi.identity.adapter.out.persistence.JdbcVerifications;
import com.kbi.identity.application.port.out.Challenges;
import com.kbi.identity.application.port.out.CodeQueue;
import com.kbi.identity.application.port.out.Devices;
import com.kbi.identity.application.port.out.OwnerChecks;
import com.kbi.identity.application.port.out.Passkeys;
import com.kbi.identity.application.port.out.StepRequests;
import com.kbi.identity.application.port.out.Subjects;
import com.kbi.identity.application.port.out.Suspensions;
import com.kbi.identity.application.port.out.Verifications;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Chooses the implementations of the storage of phones, devices, passkeys and suspensions. */
@Configuration(proxyBeanMethods = false)
class PersistenceConfig {
  @Bean
  ColumnCipher columnCipher(ServiceProperties properties) {
    return new ColumnCipher(properties.keys().column(), properties.keys().columnVersion());
  }

  @Bean
  Verifications verifications(JdbcClient jdbc, ColumnCipher cipher, Clock clock) {
    return new JdbcVerifications(jdbc, cipher, clock);
  }

  @Bean
  CodeQueue codeQueue(JdbcClient jdbc, ColumnCipher cipher) {
    return new JdbcCodeQueue(jdbc, cipher);
  }

  @Bean
  Subjects subjects(JdbcClient jdbc, ColumnCipher cipher) {
    return new JdbcSubjects(jdbc, cipher);
  }

  @Bean
  Devices devices(JdbcClient jdbc) {
    return new JdbcDevices(jdbc);
  }

  @Bean
  Challenges challenges(JdbcClient jdbc) {
    return new JdbcChallenges(jdbc);
  }

  @Bean
  Passkeys passkeys(JdbcClient jdbc) {
    return new JdbcPasskeys(jdbc);
  }

  @Bean
  Suspensions suspensions(JdbcClient jdbc) {
    return new JdbcSuspensions(jdbc);
  }

  @Bean
  StepRequests stepRequests(JdbcClient jdbc) {
    return new JdbcStepRequests(jdbc);
  }

  @Bean
  OwnerChecks ownerChecks(JdbcClient jdbc) {
    return new JdbcOwnerChecks(jdbc);
  }
}
