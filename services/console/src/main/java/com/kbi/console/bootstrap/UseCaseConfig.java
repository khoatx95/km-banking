package com.kbi.console.bootstrap;

import com.kbi.console.adapter.out.crypto.SecureRandoms;
import com.kbi.console.adapter.out.metrics.MicrometerSignals;
import com.kbi.console.application.port.out.AuditLog;
import com.kbi.console.application.port.out.Blocklists;
import com.kbi.console.application.port.out.IdentityProvider;
import com.kbi.console.application.port.out.LegalHolds;
import com.kbi.console.application.port.out.Randoms;
import com.kbi.console.application.port.out.Recoveries;
import com.kbi.console.application.port.out.Reviews;
import com.kbi.console.application.port.out.Sessions;
import com.kbi.console.application.port.out.SignIns;
import com.kbi.console.application.port.out.Signals;
import com.kbi.console.application.port.out.UnitOfWork;
import com.kbi.console.application.service.AuditService;
import com.kbi.console.application.service.BlocklistService;
import com.kbi.console.application.service.HoldService;
import com.kbi.console.application.service.RecoveryService;
import com.kbi.console.application.service.ReviewService;
import com.kbi.console.application.service.SessionService;
import com.kbi.console.application.service.SignInService;
import com.kbi.console.domain.SessionLimits;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The use cases of the console. */
@Configuration(proxyBeanMethods = false)
class UseCaseConfig {
  @Bean
  Clock clock() {
    return Clock.systemUTC();
  }

  @Bean
  Randoms randoms() {
    return new SecureRandoms();
  }

  @Bean
  Signals signals(MeterRegistry registry) {
    return new MicrometerSignals(registry);
  }

  @Bean
  SignInService signInService(
      IdentityProvider identity,
      SignIns signIns,
      Sessions sessions,
      Randoms randoms,
      Signals signals,
      Clock clock) {
    return new SignInService(
        new SignInService.Ports(identity, signIns, sessions, randoms, signals), clock);
  }

  @Bean
  SessionService sessionService(
      ConsoleProperties properties,
      UnitOfWork unitOfWork,
      Sessions sessions,
      SignIns signIns,
      IdentityProvider identity,
      Signals signals,
      Clock clock) {
    var limits = new SessionLimits(properties.sessions().idle(), properties.sessions().total());
    return new SessionService(
        new SessionService.Ports(unitOfWork, sessions, signIns, identity, signals), limits, clock);
  }

  @Bean
  ReviewService reviewService(SessionService sessions, Reviews reviews) {
    return new ReviewService(sessions, reviews);
  }

  @Bean
  RecoveryService recoveryService(SessionService sessions, Recoveries recoveries) {
    return new RecoveryService(sessions, recoveries);
  }

  @Bean
  AuditService auditService(SessionService sessions, AuditLog log) {
    return new AuditService(sessions, log);
  }

  @Bean
  HoldService holdService(SessionService sessions, LegalHolds holds) {
    return new HoldService(sessions, holds);
  }

  @Bean
  BlocklistService blocklistService(SessionService sessions, Blocklists blocklists) {
    return new BlocklistService(sessions, blocklists);
  }
}
