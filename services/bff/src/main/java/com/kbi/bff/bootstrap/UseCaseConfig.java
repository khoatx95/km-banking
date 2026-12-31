package com.kbi.bff.bootstrap;

import com.kbi.bff.adapter.out.consent.YamlConsentCatalog;
import com.kbi.bff.adapter.out.metrics.MicrometerSignals;
import com.kbi.bff.application.port.out.ConsentCatalog;
import com.kbi.bff.application.port.out.Owners;
import com.kbi.bff.application.port.out.Signals;
import com.kbi.bff.application.service.RelayService;
import com.kbi.bff.application.service.TextService;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The use cases and what they read. */
@Configuration(proxyBeanMethods = false)
class UseCaseConfig {
  @Bean
  Clock clock() {
    return Clock.systemUTC();
  }

  @Bean
  ConsentCatalog consentCatalog(BffProperties properties) {
    return new YamlConsentCatalog(properties.consentTexts());
  }

  @Bean
  Signals signals(MeterRegistry metrics) {
    return new MicrometerSignals(metrics);
  }

  @Bean
  RelayService relayService(Owners owners) {
    return new RelayService(owners);
  }

  @Bean
  TextService textService(Owners owners, ConsentCatalog consents, Signals signals) {
    return new TextService(owners, consents, signals);
  }
}
