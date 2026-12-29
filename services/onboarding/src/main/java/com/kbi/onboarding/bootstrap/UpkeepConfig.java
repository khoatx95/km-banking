package com.kbi.onboarding.bootstrap;

import com.kbi.onboarding.application.port.out.ApplicationRecords;
import com.kbi.onboarding.application.port.out.AuditTrail;
import com.kbi.onboarding.application.port.out.Inbox;
import com.kbi.onboarding.application.port.out.MessageHousekeeping;
import com.kbi.onboarding.application.port.out.ReplaySwitch;
import com.kbi.onboarding.application.port.out.RetentionRepository;
import com.kbi.onboarding.application.port.out.Signals;
import com.kbi.onboarding.application.port.out.UnitOfWork;
import com.kbi.onboarding.application.service.ErasureService;
import com.kbi.onboarding.application.service.LifecycleService;
import com.kbi.onboarding.application.service.ReplayService;
import com.kbi.onboarding.application.service.ResultService;
import com.kbi.onboarding.application.service.UpkeepService;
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
      ResultService results) {
    return new LifecycleService(unitOfWork, inbox, retention, audit, results);
  }

  @Bean
  ErasureService erasureService(
      UnitOfWork unitOfWork,
      ApplicationRecords records,
      RetentionRepository retention,
      AuditTrail audit,
      Signals signals,
      Clock clock) {
    return new ErasureService(unitOfWork, records, retention, audit, signals, clock);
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
