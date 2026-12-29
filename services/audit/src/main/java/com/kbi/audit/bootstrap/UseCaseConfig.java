package com.kbi.audit.bootstrap;

import com.kbi.audit.adapter.in.web.SearchFeature;
import com.kbi.audit.application.port.out.AuditSignals;
import com.kbi.audit.application.port.out.CurrentTrace;
import com.kbi.audit.application.port.out.HoldEventPublisher;
import com.kbi.audit.application.port.out.LedgerHistory;
import com.kbi.audit.application.port.out.LedgerRepository;
import com.kbi.audit.application.port.out.LegalHoldRepository;
import com.kbi.audit.application.port.out.ReplaySwitch;
import com.kbi.audit.application.port.out.RetentionRepository;
import com.kbi.audit.application.port.out.SourceRepository;
import com.kbi.audit.application.port.out.UnitOfWork;
import com.kbi.audit.application.service.Confirmations;
import com.kbi.audit.application.service.GapDetectionService;
import com.kbi.audit.application.service.Journal;
import com.kbi.audit.application.service.LegalHoldService;
import com.kbi.audit.application.service.RecordingService;
import com.kbi.audit.application.service.ReplayService;
import com.kbi.audit.application.service.SearchService;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Builds the use cases of recording, search and legal holds. */
@Configuration(proxyBeanMethods = false)
class UseCaseConfig {

  @Bean
  Journal journal(LedgerRepository ledger, CurrentTrace trace, Clock clock) {
    return new Journal(ledger, trace, clock);
  }

  @Bean
  Confirmations confirmations(RetentionRepository retention, LegalHoldRepository holds) {
    return new Confirmations(retention, holds);
  }

  @Bean
  RecordingService recording(
      UnitOfWork unitOfWork,
      LedgerRepository ledger,
      SourceRepository sources,
      Confirmations confirmations,
      AuditSignals signals,
      Clock clock) {
    return new RecordingService(unitOfWork, ledger, sources, confirmations, signals, clock);
  }

  @Bean
  GapDetectionService gapDetection(
      UnitOfWork unitOfWork,
      SourceRepository sources,
      AuditSignals signals,
      Clock clock,
      AuditProperties properties) {
    return new GapDetectionService(unitOfWork, sources, signals, clock, properties.sources());
  }

  @Bean
  SearchService search(UnitOfWork unitOfWork, LedgerHistory history, Journal journal) {
    return new SearchService(unitOfWork, history, journal);
  }

  @Bean
  SearchFeature searchFeature(AuditProperties properties) {
    return new SearchFeature(properties.features().searchEnabled());
  }

  @Bean
  LegalHoldService legalHoldService(
      UnitOfWork unitOfWork,
      LegalHoldRepository holds,
      RetentionRepository retention,
      HoldEventPublisher events,
      Journal journal,
      Clock clock,
      AuditProperties properties) {
    return new LegalHoldService(
        unitOfWork, holds, retention, events, journal, clock, properties.holdServices());
  }

  @Bean
  ReplayService replay(ReplaySwitch replaySwitch, UnitOfWork unitOfWork, Journal journal) {
    return new ReplayService(replaySwitch, unitOfWork, journal);
  }
}
