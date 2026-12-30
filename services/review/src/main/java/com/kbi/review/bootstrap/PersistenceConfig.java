package com.kbi.review.bootstrap;

import com.kbi.review.adapter.out.persistence.JdbcCaseSteps;
import com.kbi.review.adapter.out.persistence.JdbcCases;
import com.kbi.review.application.port.out.CaseSteps;
import com.kbi.review.application.port.out.Cases;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The repositories of review. */
@Configuration(proxyBeanMethods = false)
class PersistenceConfig {
  @Bean
  Cases cases(JdbcClient jdbc) {
    return new JdbcCases(jdbc);
  }

  @Bean
  CaseSteps caseSteps(JdbcClient jdbc) {
    return new JdbcCaseSteps(jdbc);
  }
}
