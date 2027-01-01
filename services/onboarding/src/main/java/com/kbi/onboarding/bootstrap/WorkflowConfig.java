package com.kbi.onboarding.bootstrap;

import com.kbi.onboarding.application.port.out.AuditTrail;
import com.kbi.onboarding.application.port.out.Commands;
import com.kbi.onboarding.application.port.out.Events;
import com.kbi.onboarding.application.port.out.Inbox;
import com.kbi.onboarding.application.port.out.RecoveryList;
import com.kbi.onboarding.application.port.out.RetentionRepository;
import com.kbi.onboarding.application.port.out.Signals;
import com.kbi.onboarding.application.port.out.Timers;
import com.kbi.onboarding.application.port.out.UnitOfWork;
import com.kbi.onboarding.application.port.out.Workflows;
import com.kbi.onboarding.application.service.Changes;
import com.kbi.onboarding.application.service.DueWorkService;
import com.kbi.onboarding.application.service.OperatorService;
import com.kbi.onboarding.application.service.ResultService;
import com.kbi.onboarding.domain.WorkflowEngine;
import java.time.Clock;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Builds the use cases that move the workflow. */
@Configuration(proxyBeanMethods = false)
class WorkflowConfig {
  @Bean
  Changes.Store changeStore(
      Workflows workflows, Commands commands, Timers timers, RetentionRepository retention) {
    return new Changes.Store(workflows, commands, timers, retention);
  }

  @Bean
  Changes changes(
      Changes.Store store,
      Events events,
      AuditTrail audit,
      Signals signals,
      WorkflowEngine engine) {
    return new Changes(
        store,
        new Changes.Outputs(events, audit, signals),
        engine.terms(),
        () -> ThreadLocalRandom.current().nextDouble());
  }

  @Bean
  OperatorService operatorService(
      UnitOfWork unitOfWork,
      Workflows workflows,
      Changes changes,
      WorkflowEngine engine,
      Clock clock,
      RecoveryList recovery) {
    return new OperatorService(unitOfWork, workflows, changes, engine, clock, recovery);
  }

  @Bean
  ResultService resultService(
      UnitOfWork unitOfWork,
      Inbox inbox,
      Changes.Store store,
      AuditTrail audit,
      Signals signals,
      Clock clock,
      Changes changes,
      WorkflowEngine engine) {
    return new ResultService(
        new ResultService.Ports(
            unitOfWork, inbox, store.workflows(), store.commands(), audit, signals, clock),
        changes,
        engine);
  }

  @Bean
  DueWorkService dueWorkService(
      UnitOfWork unitOfWork,
      Changes.Store store,
      Clock clock,
      Changes changes,
      WorkflowEngine engine) {
    return new DueWorkService(
        new DueWorkService.Ports(
            unitOfWork, store.workflows(), store.commands(), store.timers(), clock),
        changes,
        engine);
  }
}
