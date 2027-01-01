package com.kbi.review.bootstrap;

import com.kbi.review.application.port.out.AuditTrail;
import com.kbi.review.application.port.out.CaseSteps;
import com.kbi.review.application.port.out.Cases;
import com.kbi.review.application.port.out.Events;
import com.kbi.review.application.port.out.Files;
import com.kbi.review.application.port.out.Findings;
import com.kbi.review.application.port.out.Signals;
import com.kbi.review.application.port.out.UnitOfWork;
import com.kbi.review.application.service.CaseService;
import com.kbi.review.application.service.OpeningService;
import com.kbi.review.application.service.QueueService;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The use cases of the API. */
@Configuration(proxyBeanMethods = false)
class UseCaseConfig {
  @Bean
  QueueService queueService(
      UnitOfWork unitOfWork,
      Cases cases,
      Findings findings,
      Files files,
      Signals signals,
      Clock clock) {
    return new QueueService(
        new QueueService.Ports(unitOfWork, cases, findings, files, signals), clock);
  }

  @Bean
  CaseService caseService(
      UnitOfWork unitOfWork,
      Cases cases,
      CaseSteps steps,
      Events events,
      AuditTrail audit,
      Signals signals,
      Clock clock) {
    return new CaseService(
        new CaseService.Ports(unitOfWork, cases, steps, events, audit, signals), clock);
  }

  @Bean
  OpeningService openingService(
      UnitOfWork unitOfWork, Cases cases, Files files, AuditTrail audit, Signals signals) {
    return new OpeningService(unitOfWork, cases, files, audit, signals);
  }
}
