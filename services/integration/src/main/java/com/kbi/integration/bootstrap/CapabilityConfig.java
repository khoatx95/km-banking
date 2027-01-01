package com.kbi.integration.bootstrap;

import com.kbi.integration.application.port.out.AdapterSettings;
import com.kbi.integration.application.port.out.AuditTrail;
import com.kbi.integration.application.port.out.CoreBankingGateway;
import com.kbi.integration.application.port.out.EkycVendorGateway;
import com.kbi.integration.application.port.out.EmailGateway;
import com.kbi.integration.application.port.out.NationalIdGateway;
import com.kbi.integration.application.port.out.OperationStore;
import com.kbi.integration.application.port.out.PushGateway;
import com.kbi.integration.application.port.out.Signals;
import com.kbi.integration.application.port.out.SignatureGateway;
import com.kbi.integration.application.port.out.TelcoGateway;
import com.kbi.integration.application.port.out.UnitOfWork;
import com.kbi.integration.application.port.out.WatchlistGateway;
import com.kbi.integration.application.service.CoreBankingService;
import com.kbi.integration.application.service.EkycVendorService;
import com.kbi.integration.application.service.MessagingService;
import com.kbi.integration.application.service.NationalIdService;
import com.kbi.integration.application.service.ProviderCalls;
import com.kbi.integration.application.service.SignatureService;
import com.kbi.integration.application.service.TelcoService;
import com.kbi.integration.application.service.WatchlistService;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Builds the use cases of the capabilities, all through the one flow of a provider call. */
@Configuration(proxyBeanMethods = false)
class CapabilityConfig {
  @Bean
  ProviderCalls providerCalls(
      UnitOfWork unitOfWork,
      OperationStore operations,
      AdapterSettings settings,
      AuditTrail audit,
      Signals signals,
      Clock clock) {
    return new ProviderCalls(unitOfWork, operations, settings, audit, signals, clock);
  }

  @Bean
  NationalIdService nationalIdService(ProviderCalls calls, NationalIdGateway gateway) {
    return new NationalIdService(calls, gateway);
  }

  @Bean
  EkycVendorService ekycVendorService(ProviderCalls calls, EkycVendorGateway gateway) {
    return new EkycVendorService(calls, gateway);
  }

  @Bean
  WatchlistService watchlistService(ProviderCalls calls, WatchlistGateway gateway) {
    return new WatchlistService(calls, gateway);
  }

  @Bean
  TelcoService telcoService(ProviderCalls calls, TelcoGateway gateway) {
    return new TelcoService(calls, gateway);
  }

  @Bean
  MessagingService messagingService(ProviderCalls calls, PushGateway push, EmailGateway mail) {
    return new MessagingService(calls, push, mail);
  }

  @Bean
  CoreBankingService coreBankingService(ProviderCalls calls, CoreBankingGateway gateway) {
    return new CoreBankingService(calls, gateway);
  }

  @Bean
  SignatureService signatureService(ProviderCalls calls, SignatureGateway gateway) {
    return new SignatureService(calls, gateway);
  }
}
