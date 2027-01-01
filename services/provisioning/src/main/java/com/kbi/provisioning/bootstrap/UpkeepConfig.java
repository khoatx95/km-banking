package com.kbi.provisioning.bootstrap;

import com.kbi.provisioning.application.port.out.AuditTrail;
import com.kbi.provisioning.application.port.out.Inbox;
import com.kbi.provisioning.application.port.out.MessageHousekeeping;
import com.kbi.provisioning.application.port.out.ReplaySwitch;
import com.kbi.provisioning.application.port.out.RetentionRepository;
import com.kbi.provisioning.application.port.out.Signals;
import com.kbi.provisioning.application.port.out.UnitOfWork;
import com.kbi.provisioning.application.service.ErasureService;
import com.kbi.provisioning.application.service.LifecycleService;
import com.kbi.provisioning.application.service.ReplayService;
import com.kbi.provisioning.application.service.UpkeepService;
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
