package com.kbi.screening.bootstrap;

import com.kbi.screening.adapter.out.crypto.HmacHashing;
import com.kbi.screening.application.port.out.Hashing;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The keyed hash of identity numbers. */
@Configuration(proxyBeanMethods = false)
class CryptoConfig {
  @Bean
  Hashing hashing(ServiceProperties properties) {
    return new HmacHashing(properties.keys().hash());
  }
}
