package com.kbi.document.bootstrap;

import com.kbi.document.application.port.out.ApplicationKeys;
import com.kbi.document.application.port.out.ApplicationRecords;
import com.kbi.document.application.port.out.AuditTrail;
import com.kbi.document.application.port.out.Inbox;
import com.kbi.document.application.port.out.MessageHousekeeping;
import com.kbi.document.application.port.out.RecoveryRecords;
import com.kbi.document.application.port.out.ReplaySwitch;
import com.kbi.document.application.port.out.RetentionRepository;
import com.kbi.document.application.port.out.Signals;
import com.kbi.document.application.port.out.UnitOfWork;
import com.kbi.document.application.service.ErasureService;
import com.kbi.document.application.service.LifecycleService;
import com.kbi.document.application.service.ReplayService;
import com.kbi.document.application.service.UpkeepService;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Builds the use cases of retention, upkeep and replay. */
@Configuration(proxyBeanMethods = false)
class UpkeepConfig {
  @Bean
  LifecycleService lifecycleService(
      UnitOfWork unitOfWork,
      Inbox inbox,
      RetentionRepository retention,
      AuditTrail audit,
      ApplicationKeys keys,
      RecoveryRecords recoveries) {
    return new LifecycleService(unitOfWork, inbox, retention, audit, keys, recoveries);
  }

  @Bean
  ErasureService erasureService(
      UnitOfWork unitOfWork,
      ApplicationRecords records,
      RetentionRepository retention,
      RecoveryRecords recoveries,
      AuditTrail audit,
      Signals signals,
      Clock clock) {
    return new ErasureService(unitOfWork, records, retention, recoveries, audit, signals, clock);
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
