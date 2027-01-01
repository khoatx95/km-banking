package com.kbi.audit.bootstrap;

import com.kbi.audit.adapter.out.metrics.MicrometerSignals;
import com.kbi.audit.adapter.out.metrics.TracerCurrentTrace;
import com.kbi.audit.adapter.out.storage.FileSignatureStore;
import com.kbi.audit.application.port.out.AuditSignals;
import com.kbi.audit.application.port.out.CurrentTrace;
import com.kbi.audit.application.port.out.SignatureStore;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.tracing.Tracer;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

/** Chooses the implementations of the ports that reach outside the database. */
@Configuration(proxyBeanMethods = false)
class ServiceConfig {

  @Bean
  Clock clock() {
    return Clock.systemUTC();
  }

  @Bean
  CurrentTrace currentTrace(Tracer tracer) {
    return new TracerCurrentTrace(tracer);
  }

  @Bean
  SignatureStore signatureStore(AuditProperties properties, JsonMapper json) {
    return new FileSignatureStore(properties.signatureDirectory(), json);
  }

  @Bean
  AuditSignals auditSignals(MeterRegistry registry) {
    return new MicrometerSignals(registry);
  }
}
