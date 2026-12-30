package com.kbi.risk.bootstrap;

import com.kbi.risk.application.port.out.Decisions;
import com.kbi.risk.application.port.out.Policies;
import com.kbi.risk.application.port.out.UnitOfWork;
import com.kbi.risk.application.service.DecisionService;
import com.kbi.risk.domain.RiskPolicy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The use cases of the API. */
@Configuration(proxyBeanMethods = false)
class UseCaseConfig {
  @Bean
  DecisionService decisionService(
      UnitOfWork unitOfWork, Decisions decisions, Policies policies, RiskPolicy policy) {
    return new DecisionService(unitOfWork, decisions, policies, policy);
  }
}
