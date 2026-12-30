package com.kbi.provisioning.bootstrap;

import com.kbi.provisioning.adapter.out.metrics.MicrometerSignals;
import com.kbi.provisioning.adapter.out.metrics.TracerCurrentTrace;
import com.kbi.provisioning.application.port.out.CurrentTrace;
import com.kbi.provisioning.application.port.out.Signals;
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
}
