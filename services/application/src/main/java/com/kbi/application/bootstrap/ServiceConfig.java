package com.kbi.application.bootstrap;

import com.kbi.application.adapter.in.web.SourceWriters;
import com.kbi.application.adapter.out.metrics.MicrometerSignals;
import com.kbi.application.adapter.out.metrics.TracerCurrentTrace;
import com.kbi.application.application.port.out.CurrentTrace;
import com.kbi.application.application.port.out.Signals;
import com.kbi.application.domain.DataSource;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.tracing.Tracer;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
  SourceWriters sourceWriters(ServiceProperties properties) {
    List<String> chip = properties.callers().chipWriters();
    return new SourceWriters(
        Map.of(
            DataSource.CHIP, Set.copyOf(chip),
            DataSource.OCR, Set.copyOf(chip),
            DataSource.CUSTOMER, Set.copyOf(properties.callers().customerWriters())));
  }
}
