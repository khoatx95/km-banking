package com.kbi.onboarding.bootstrap;

import com.kbi.onboarding.application.port.out.AuditTrail;
import com.kbi.onboarding.application.port.out.CustomerDataGateway;
import com.kbi.onboarding.application.port.out.Fingerprints;
import com.kbi.onboarding.application.port.out.IdentityGateway;
import com.kbi.onboarding.application.port.out.Signals;
import com.kbi.onboarding.application.port.out.StepRequests;
import com.kbi.onboarding.application.port.out.TermsAcceptances;
import com.kbi.onboarding.application.port.out.Timers;
import com.kbi.onboarding.application.port.out.UnitOfWork;
import com.kbi.onboarding.application.port.out.Workflows;
import com.kbi.onboarding.application.service.Changes;
import com.kbi.onboarding.application.service.CustomerStepService;
import com.kbi.onboarding.application.service.Keyed;
import com.kbi.onboarding.application.service.PasskeyService;
import com.kbi.onboarding.application.service.PhoneService;
import com.kbi.onboarding.application.service.StartService;
import com.kbi.onboarding.application.service.StepFlow;
import com.kbi.onboarding.application.service.TermsService;
import com.kbi.onboarding.domain.WorkflowEngine;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Builds the use cases of the customer. */
@Configuration(proxyBeanMethods = false)
class UseCaseConfig {
  @Bean
  Keyed keyed(StepRequests requests, Fingerprints fingerprints) {
    return new Keyed(requests, fingerprints);
  }

  @Bean
  StepFlow stepFlow(
      UnitOfWork unitOfWork,
      Workflows workflows,
      Timers timers,
      AuditTrail audit,
      Clock clock,
      Changes changes,
      Keyed keyed,
      TermsAcceptances acceptances) {
    return new StepFlow(
        new StepFlow.Ports(unitOfWork, workflows, timers, audit, clock, acceptances),
        changes,
        keyed);
  }

  @Bean
  CustomerStepService customerStepService(
      StepFlow flow, CustomerDataGateway data, WorkflowEngine engine) {
    return new CustomerStepService(flow, data, engine);
  }

  @Bean
  TermsService termsService(StepFlow flow, WorkflowEngine engine) {
    return new TermsService(flow, engine);
  }

  @Bean
  PasskeyService passkeyService(StepFlow flow, IdentityGateway identity) {
    return new PasskeyService(flow, identity);
  }

  @Bean
  PhoneService phoneService(IdentityGateway identity) {
    return new PhoneService(identity);
  }

  @Bean
  StartService.Ports startPorts(
      UnitOfWork unitOfWork,
      Workflows workflows,
      Timers timers,
      IdentityGateway identity,
      Fingerprints fingerprints,
      AuditTrail audit,
      Signals signals,
      Clock clock) {
    return new StartService.Ports(
        unitOfWork, workflows, timers, identity, fingerprints, audit, signals, clock);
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
