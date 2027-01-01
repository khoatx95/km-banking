package com.kbi.integration.bootstrap;

import com.kbi.integration.application.port.out.AdapterSettings;
import com.kbi.integration.application.port.out.AuditTrail;
import com.kbi.integration.application.port.out.CallbackSignatures;
import com.kbi.integration.application.port.out.CallbackStore;
import com.kbi.integration.application.port.out.Inbox;
import com.kbi.integration.application.port.out.MessageHousekeeping;
import com.kbi.integration.application.port.out.OperationStore;
import com.kbi.integration.application.port.out.ReplaySwitch;
import com.kbi.integration.application.port.out.ResultEvents;
import com.kbi.integration.application.port.out.RetentionRepository;
import com.kbi.integration.application.port.out.Signals;
import com.kbi.integration.application.port.out.UnitOfWork;
import com.kbi.integration.application.service.CallbackService;
import com.kbi.integration.application.service.ErasureService;
import com.kbi.integration.application.service.LifecycleService;
import com.kbi.integration.application.service.ProviderCalls;
import com.kbi.integration.application.service.ReplayService;
import com.kbi.integration.application.service.StaleService;
import com.kbi.integration.application.service.UpkeepService;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Builds the use cases of the service itself. */
@Configuration(proxyBeanMethods = false)
class UseCaseConfig {
  @Bean
  CallbackService callbackService(
      UnitOfWork unitOfWork,
      OperationStore operations,
      CallbackStore callbacks,
      ResultEvents events,
      AuditTrail audit,
      CallbackSignatures signatures,
      AdapterSettings settings,
      Signals signals,
      Clock clock) {
    return new CallbackService(
        unitOfWork, operations, callbacks, events, audit, signatures, settings, signals, clock);
  }

  @Bean
  StaleService staleService(
      UnitOfWork unitOfWork, OperationStore operations, ProviderCalls calls, Clock clock) {
    return new StaleService(unitOfWork, operations, calls, clock);
  }

  @Bean
  LifecycleService lifecycleService(
      UnitOfWork unitOfWork, Inbox inbox, RetentionRepository retention, AuditTrail audit) {
    return new LifecycleService(unitOfWork, inbox, retention, audit);
  }

  @Bean
  ErasureService erasureService(
      UnitOfWork unitOfWork,
      RetentionRepository retention,
      AuditTrail audit,
      Signals signals,
      Clock clock) {
    return new ErasureService(unitOfWork, retention, audit, signals, clock);
  }

  @Bean
  UpkeepService upkeepService(
      UnitOfWork unitOfWork, AuditTrail audit, MessageHousekeeping housekeeping, Clock clock) {
    return new UpkeepService(unitOfWork, audit, housekeeping, clock);
  }

  @Bean
  ReplayService replayService(ReplaySwitch replaySwitch, UnitOfWork unitOfWork, AuditTrail audit) {
    return new ReplayService(replaySwitch, unitOfWork, audit);
  }
}
