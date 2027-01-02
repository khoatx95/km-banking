package com.kbi.identity.bootstrap;

import com.kbi.identity.application.port.out.ApplicationRecords;
import com.kbi.identity.application.port.out.AuditTrail;
import com.kbi.identity.application.port.out.Inbox;
import com.kbi.identity.application.port.out.MessageHousekeeping;
import com.kbi.identity.application.port.out.RecoveryErasures;
import com.kbi.identity.application.port.out.RecoverySignals;
import com.kbi.identity.application.port.out.ReplaySwitch;
import com.kbi.identity.application.port.out.RetentionRepository;
import com.kbi.identity.application.port.out.Signals;
import com.kbi.identity.application.port.out.UnitOfWork;
import com.kbi.identity.application.port.out.Verifications;
import com.kbi.identity.application.service.ErasureService;
import com.kbi.identity.application.service.LifecycleService;
import com.kbi.identity.application.service.ReplayService;
import com.kbi.identity.application.service.UpkeepService;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Builds the use cases of retention, upkeep and replay. */
@Configuration(proxyBeanMethods = false)
class UpkeepConfig {
  @Bean
  LifecycleService lifecycleService(
      UnitOfWork unitOfWork, Inbox inbox, RetentionRepository retention, AuditTrail audit) {
    return new LifecycleService(unitOfWork, inbox, retention, audit);
  }

  @Bean
  ErasureService erasureService(
      UnitOfWork unitOfWork,
      ApplicationRecords records,
      RetentionRepository retention,
      AuditTrail audit,
      Signals signals,
      Clock clock,
      RecoveryErasures erasures,
      RecoverySignals recoveries) {
    return new ErasureService(
        unitOfWork,
        records,
        retention,
        audit,
        signals,
        clock,
        new ErasureService.Recoveries(erasures, recoveries));
  }

  @Bean
  UpkeepService upkeepService(
      UnitOfWork unitOfWork,
      AuditTrail audit,
      MessageHousekeeping housekeeping,
      Verifications verifications,
      Clock clock) {
    return new UpkeepService(unitOfWork, audit, housekeeping, verifications, clock);
  }

  @Bean
  ReplayService replayService(ReplaySwitch replaySwitch, UnitOfWork unitOfWork, AuditTrail audit) {
    return new ReplayService(replaySwitch, unitOfWork, audit);
  }
}
