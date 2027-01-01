package com.kbi.integration.bootstrap;

import com.kbi.integration.adapter.out.metrics.MicrometerSignals;
import com.kbi.integration.adapter.out.metrics.TracerCurrentTrace;
import com.kbi.integration.adapter.out.security.HmacCallbackSignatures;
import com.kbi.integration.adapter.out.settings.ConfiguredAdapterSettings;
import com.kbi.integration.application.port.out.AdapterSettings;
import com.kbi.integration.application.port.out.CallbackSignatures;
import com.kbi.integration.application.port.out.CurrentTrace;
import com.kbi.integration.domain.Adapter;
import io.github.resilience4j.ratelimiter.RateLimiter;
import io.github.resilience4j.ratelimiter.RateLimiterConfig;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.tracing.Tracer;
import java.time.Clock;
import java.time.Duration;
import java.util.EnumMap;
import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Builds what is neither a use case, a provider nor storage. */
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
  MicrometerSignals signals(MeterRegistry registry) {
    return new MicrometerSignals(registry);
  }

  @Bean
  AdapterSettings adapterSettings(ServiceProperties properties) {
    Map<Adapter, String> providers = new EnumMap<>(Adapter.class);
    for (Adapter adapter : Adapter.values()) {
      var chosen = properties.adapters().get(adapter.id());
      if (chosen != null) {
        providers.put(adapter, chosen.provider());
      }
    }
    return new ConfiguredAdapterSettings(properties.features(), providers);
  }

  @Bean
  CallbackSignatures callbackSignatures(ServiceProperties properties) {
    return new HmacCallbackSignatures(
        properties.callback().currentKey(), properties.callback().nextKey());
  }

  @Bean
  RateLimiter callbackLimit(ServiceProperties properties) {
    return RateLimiter.of(
        "callbacks",
        RateLimiterConfig.custom()
            .limitForPeriod(properties.callback().ratePerSecond())
            .limitRefreshPeriod(Duration.ofSeconds(1))
            .timeoutDuration(Duration.ZERO)
            .build());
  }
}
