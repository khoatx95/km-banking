package com.kbi.ekyc.bootstrap;

import com.kbi.ekyc.application.port.out.Checks;
import com.kbi.ekyc.application.port.out.Policies;
import com.kbi.ekyc.application.port.out.UnitOfWork;
import com.kbi.ekyc.application.service.EkycService;
import com.kbi.ekyc.domain.EkycPolicy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The use cases of the API. */
@Configuration(proxyBeanMethods = false)
class UseCaseConfig {
  @Bean
  EkycService ekycService(
      UnitOfWork unitOfWork, Checks checks, Policies policies, EkycPolicy policy) {
    return new EkycService(unitOfWork, checks, policies, policy);
  }
}
