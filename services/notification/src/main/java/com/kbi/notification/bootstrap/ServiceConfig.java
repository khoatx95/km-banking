package com.kbi.notification.bootstrap;

import com.kbi.notification.adapter.out.metrics.MicrometerSignals;
import com.kbi.notification.adapter.out.metrics.TracerCurrentTrace;
import com.kbi.notification.application.port.out.CurrentTrace;
import com.kbi.notification.application.port.out.Signals;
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
