package com.kbi.onboarding.bootstrap;

import com.kbi.onboarding.adapter.out.metrics.MicrometerSignals;
import com.kbi.onboarding.adapter.out.metrics.RecoveryGauge;
import com.kbi.onboarding.adapter.out.metrics.TracerCurrentTrace;
import com.kbi.onboarding.application.port.out.CurrentTrace;
import com.kbi.onboarding.application.port.out.Signals;
import com.kbi.onboarding.application.port.out.Workflows;
import com.kbi.onboarding.domain.Terms;
import com.kbi.onboarding.domain.WorkflowEngine;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.tracing.Tracer;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Builds what is neither a use case nor storage. */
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
  Signals signals(MeterRegistry registry) {
    return new MicrometerSignals(registry);
  }

  @Bean
  RecoveryGauge recoveryGauge(MeterRegistry registry, Workflows workflows, Clock clock) {
    return new RecoveryGauge(registry, workflows, clock);
  }

  @Bean
  WorkflowEngine workflowEngine(ServiceProperties properties) {
    var terms = properties.terms();
    return new WorkflowEngine(new Terms(terms.version(), terms.digest()));
  }
}
