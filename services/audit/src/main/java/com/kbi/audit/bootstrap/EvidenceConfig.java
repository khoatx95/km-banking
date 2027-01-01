package com.kbi.audit.bootstrap;

import com.kbi.audit.application.port.out.AuditSignals;
import com.kbi.audit.application.port.out.LedgerHistory;
import com.kbi.audit.application.port.out.LedgerRepository;
import com.kbi.audit.application.port.out.MessageHousekeeping;
import com.kbi.audit.application.port.out.PeriodRemovalRepository;
import com.kbi.audit.application.port.out.RetentionRepository;
import com.kbi.audit.application.port.out.SignatureStore;
import com.kbi.audit.application.port.out.SigningKey;
import com.kbi.audit.application.port.out.UnitOfWork;
import com.kbi.audit.application.service.CleanUpService;
import com.kbi.audit.application.service.ErasureService;
import com.kbi.audit.application.service.Journal;
import com.kbi.audit.application.service.RetentionService;
import com.kbi.audit.application.service.SigningService;
import com.kbi.audit.application.service.VerificationService;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Builds the use cases that keep the evidence and end its periods. */
@Configuration(proxyBeanMethods = false)
class EvidenceConfig {

  @Bean
  SigningService signing(
      LedgerRepository ledger, SignatureStore signatures, SigningKey key, Clock clock) {
    return new SigningService(ledger, signatures, key, clock);
  }

  @Bean
  VerificationService verification(
      LedgerRepository ledger,
      LedgerHistory history,
      SignatureStore signatures,
      SigningKey key,
      UnitOfWork unitOfWork,
      Journal journal,
      AuditSignals signals,
      Clock clock) {
    return new VerificationService(
        ledger, history, signatures, key, unitOfWork, journal, signals, clock);
  }

  @Bean
  ErasureService erasure(
      UnitOfWork unitOfWork,
      RetentionRepository retention,
      Journal journal,
      AuditSignals signals,
      Clock clock,
      AuditProperties properties) {
    return new ErasureService(
        unitOfWork, retention, journal, signals, clock, properties.erasureServices());
  }

  @Bean
  RetentionService retentionService(
      PeriodRemovalRepository periods, UnitOfWork unitOfWork, Journal journal, Clock clock) {
    return new RetentionService(periods, unitOfWork, journal, clock);
  }

  @Bean
  CleanUpService cleanUp(MessageHousekeeping messages, Clock clock) {
    return new CleanUpService(messages, clock);
  }
}
