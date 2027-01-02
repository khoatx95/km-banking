package com.kbi.onboarding.bootstrap;

import com.kbi.onboarding.adapter.out.persistence.JdbcPhoneProofs;
import com.kbi.onboarding.application.port.out.AuditTrail;
import com.kbi.onboarding.application.port.out.Fingerprints;
import com.kbi.onboarding.application.port.out.IdentityGateway;
import com.kbi.onboarding.application.port.out.PhoneProofs;
import com.kbi.onboarding.application.port.out.Signals;
import com.kbi.onboarding.application.port.out.Timers;
import com.kbi.onboarding.application.port.out.UnitOfWork;
import com.kbi.onboarding.application.port.out.Workflows;
import com.kbi.onboarding.application.service.Changes;
import com.kbi.onboarding.application.service.Keyed;
import com.kbi.onboarding.application.service.StartService;
import com.kbi.onboarding.domain.WorkflowEngine;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Builds the start of an application and the record of the used phone verifications. */
@Configuration(proxyBeanMethods = false)
class StartConfig {
  @Bean
  PhoneProofs phoneProofs(JdbcClient jdbc) {
    return new JdbcPhoneProofs(jdbc);
  }

  @Bean
  StartService.Ports startPorts(
      UnitOfWork unitOfWork,
      Workflows workflows,
      Timers timers,
      IdentityGateway identity,
      PhoneProofs proofs,
      Fingerprints fingerprints,
      AuditTrail audit,
      Signals signals,
      Clock clock) {
    return new StartService.Ports(
        unitOfWork, workflows, timers, identity, proofs, fingerprints, audit, signals, clock);
  }

  @Bean
  StartService startService(
      StartService.Ports ports,
      Changes changes,
      Keyed keyed,
      WorkflowEngine engine,
      ServiceProperties properties) {
    var features = properties.features();
    return new StartService(
        ports,
        changes,
        keyed,
        engine,
        new StartService.Flags(
            features.newApplicationsEnabled(), features.termsAcceptanceEnabled()));
  }
}
