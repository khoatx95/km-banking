package com.kbi.screening.bootstrap;

import com.kbi.screening.application.port.out.AuditTrail;
import com.kbi.screening.application.port.out.Blocklist;
import com.kbi.screening.application.port.out.Hashing;
import com.kbi.screening.application.port.out.Policies;
import com.kbi.screening.application.port.out.Screenings;
import com.kbi.screening.application.port.out.UnitOfWork;
import com.kbi.screening.application.service.BlocklistService;
import com.kbi.screening.application.service.ScreeningService;
import com.kbi.screening.domain.ScreeningPolicy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The use cases of the API. */
@Configuration(proxyBeanMethods = false)
class UseCaseConfig {
  @Bean
  ScreeningService screeningService(
      UnitOfWork unitOfWork, Screenings screenings, Policies policies, ScreeningPolicy policy) {
    return new ScreeningService(unitOfWork, screenings, policies, policy);
  }

  @Bean
  BlocklistService blocklistService(
      UnitOfWork unitOfWork, Blocklist blocklist, Hashing hashing, AuditTrail audit) {
    return new BlocklistService(unitOfWork, blocklist, hashing, audit);
  }
}
