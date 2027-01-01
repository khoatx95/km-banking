package com.kbi.review.bootstrap;

import com.kbi.review.application.port.out.AuditTrail;
import com.kbi.review.application.port.out.CaseSteps;
import com.kbi.review.application.port.out.Cases;
import com.kbi.review.application.port.out.Events;
import com.kbi.review.application.port.out.Findings;
import com.kbi.review.application.port.out.Inbox;
import com.kbi.review.application.port.out.RetentionRepository;
import com.kbi.review.application.port.out.Signals;
import com.kbi.review.application.port.out.UnitOfWork;
import com.kbi.review.application.service.CommandService;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The handling of the commands and statuses. */
@Configuration(proxyBeanMethods = false)
class CommandConfig {
  @Bean
  CommandService commandService(CommandService.Ports ports, Clock clock) {
    return new CommandService(ports, clock);
  }

  @Bean
  CommandService.Ports commandPorts(
      UnitOfWork unitOfWork,
      Inbox inbox,
      Cases cases,
      CaseSteps steps,
      Findings findings,
      Events events,
      RetentionRepository retention,
      AuditTrail audit,
      Signals signals) {
    return new CommandService.Ports(
        unitOfWork, inbox, cases, steps, findings, events, retention, audit, signals);
  }
}
