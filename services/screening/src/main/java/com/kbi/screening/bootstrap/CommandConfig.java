package com.kbi.screening.bootstrap;

import com.kbi.screening.application.port.out.AuditTrail;
import com.kbi.screening.application.port.out.Blocklist;
import com.kbi.screening.application.port.out.CoreBankingGateway;
import com.kbi.screening.application.port.out.CustomerDataGateway;
import com.kbi.screening.application.port.out.Events;
import com.kbi.screening.application.port.out.Hashing;
import com.kbi.screening.application.port.out.IdentityHashes;
import com.kbi.screening.application.port.out.Inbox;
import com.kbi.screening.application.port.out.RetentionRepository;
import com.kbi.screening.application.port.out.Screenings;
import com.kbi.screening.application.port.out.Signals;
import com.kbi.screening.application.port.out.UnitOfWork;
import com.kbi.screening.application.port.out.WatchlistGateway;
import com.kbi.screening.application.service.CommandService;
import com.kbi.screening.application.service.Matching;
import com.kbi.screening.application.service.Searches;
import com.kbi.screening.domain.ScreeningPolicy;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The handling of the commands and statuses. */
@Configuration(proxyBeanMethods = false)
class CommandConfig {
  @Bean
  Searches searches(
      CustomerDataGateway customerData,
      WatchlistGateway watchlists,
      CoreBankingGateway coreBanking,
      ScreeningPolicy policy) {
    return new Searches(customerData, watchlists, coreBanking, policy);
  }

  @Bean
  Matching matching(IdentityHashes hashes, Blocklist blocklist, Hashing hashing, Clock clock) {
    return new Matching(hashes, blocklist, hashing, clock);
  }

  @Bean
  CommandService commandService(CommandService.Ports ports, Searches searches, Matching matching) {
    return new CommandService(ports, searches, matching);
  }

  @Bean
  CommandService.Ports commandPorts(
      UnitOfWork unitOfWork,
      Inbox inbox,
      Screenings screenings,
      Events events,
      IdentityHashes hashes,
      RetentionRepository retention,
      AuditTrail audit,
      Signals signals) {
    return new CommandService.Ports(
        unitOfWork, inbox, screenings, events, hashes, retention, audit, signals);
  }
}
