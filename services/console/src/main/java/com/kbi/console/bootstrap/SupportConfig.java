package com.kbi.console.bootstrap;

import com.kbi.console.adapter.out.client.IdentitySupportClient;
import com.kbi.console.adapter.out.client.ServiceCalls;
import com.kbi.console.application.port.out.CredentialSupport;
import com.kbi.console.application.service.SessionService;
import com.kbi.console.application.service.SupportService;
import java.net.http.HttpClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

/** The page of support and its calls to identity (PRD-005 FR-002). */
@Configuration(proxyBeanMethods = false)
class SupportConfig {
  @Bean
  CredentialSupport credentialSupport(
      ConsoleProperties properties, HttpClient upstreamClient, RestClient.Builder builder) {
    var calls =
        ClientConfig.calls(
            "identity",
            properties,
            ClientConfig.rest(builder, upstreamClient, properties.calls().serviceTimeout()));
    return new IdentitySupportClient(
        new ServiceCalls(properties.services().identity(), calls, ClientConfig.mapper()));
  }

  @Bean
  SupportService supportService(SessionService sessions, CredentialSupport identity) {
    return new SupportService(sessions, identity);
  }
}
