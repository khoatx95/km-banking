package com.kbi.risk.bootstrap;

import com.kbi.risk.application.port.out.AuditTrail;
import com.kbi.risk.application.port.out.CheckSources;
import com.kbi.risk.application.port.out.Decisions;
import com.kbi.risk.application.port.out.Events;
import com.kbi.risk.application.port.out.Inbox;
import com.kbi.risk.application.port.out.RetentionRepository;
import com.kbi.risk.application.port.out.Signals;
import com.kbi.risk.application.port.out.UnitOfWork;
import com.kbi.risk.application.service.CommandService;
import com.kbi.risk.domain.RiskPolicy;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The handling of the commands and statuses. */
@Configuration(proxyBeanMethods = false)
class CommandConfig {
  @Bean
  CommandService commandService(CommandService.Ports ports, RiskPolicy policy, Clock clock) {
    return new CommandService(ports, policy, clock);
  }

  @Bean
  CommandService.Ports commandPorts(
      UnitOfWork unitOfWork,
      Inbox inbox,
      CheckSources sources,
      Decisions decisions,
      Events events,
      RetentionRepository retention,
      AuditTrail audit,
      Signals signals) {
    return new CommandService.Ports(
        unitOfWork, inbox, sources, decisions, events, retention, audit, signals);
  }
}
