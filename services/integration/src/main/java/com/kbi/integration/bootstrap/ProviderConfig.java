package com.kbi.integration.bootstrap;

import com.kbi.integration.adapter.out.provider.client.corebanking.SimulatorCoreBankingClient;
import com.kbi.integration.adapter.out.provider.client.ekycvendor.SimulatorEkycVendorClient;
import com.kbi.integration.adapter.out.provider.client.email.EmailClient;
import com.kbi.integration.adapter.out.provider.client.email.SimulatorEmailClient;
import com.kbi.integration.adapter.out.provider.client.email.SmtpEmailClient;
import com.kbi.integration.adapter.out.provider.client.esignature.SimulatorSignatureClient;
import com.kbi.integration.adapter.out.provider.client.nationalid.SimulatorNationalIdClient;
import com.kbi.integration.adapter.out.provider.client.push.SimulatorPushClient;
import com.kbi.integration.adapter.out.provider.client.telco.SimulatorTelcoClient;
import com.kbi.integration.adapter.out.provider.client.watchlist.SimulatorWatchlistClient;
import com.kbi.integration.adapter.out.provider.lane.LanedCoreBanking;
import com.kbi.integration.adapter.out.provider.lane.LanedEkycVendor;
import com.kbi.integration.adapter.out.provider.lane.LanedEmail;
import com.kbi.integration.adapter.out.provider.lane.LanedNationalId;
import com.kbi.integration.adapter.out.provider.lane.LanedPush;
import com.kbi.integration.adapter.out.provider.lane.LanedSignature;
import com.kbi.integration.adapter.out.provider.lane.LanedTelco;
import com.kbi.integration.adapter.out.provider.lane.LanedWatchlist;
import com.kbi.integration.adapter.out.provider.lane.Lanes;
import com.kbi.integration.application.port.out.CoreBankingGateway;
import com.kbi.integration.application.port.out.EkycVendorGateway;
import com.kbi.integration.application.port.out.EmailGateway;
import com.kbi.integration.application.port.out.NationalIdGateway;
import com.kbi.integration.application.port.out.PushGateway;
import com.kbi.integration.application.port.out.SignatureGateway;
import com.kbi.integration.application.port.out.TelcoGateway;
import com.kbi.integration.application.port.out.WatchlistGateway;
import com.kbi.integration.domain.Adapter;
import java.time.Clock;
import java.util.Objects;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;

/**
 * Chooses the provider of each adapter from the configuration, and puts its client within the lanes
 * (PRD-002 FR-002, FR-003). A new provider is a new client here; no other service changes.
 */
@Configuration(proxyBeanMethods = false)
class ProviderConfig {
  private final ProviderConnections connections;

  ProviderConfig(ProviderConnections connections) {
    this.connections = connections;
  }

  @Bean
  NationalIdGateway nationalIdGateway(Lanes lanes) {
    return new LanedNationalId(
        lanes, new SimulatorNationalIdClient(connections.http(Adapter.NATIONAL_ID)));
  }

  @Bean
  EkycVendorGateway ekycVendorGateway(Lanes lanes, Clock clock) {
    return new LanedEkycVendor(
        lanes,
        new SimulatorEkycVendorClient(
            connections.http(Adapter.EKYC_VENDOR), connections.documentImages(clock)));
  }

  @Bean
  WatchlistGateway watchlistGateway(Lanes lanes, Clock clock) {
    return new LanedWatchlist(
        lanes, new SimulatorWatchlistClient(connections.http(Adapter.WATCHLIST), clock));
  }

  @Bean
  TelcoGateway telcoGateway(Lanes lanes) {
    return new LanedTelco(lanes, new SimulatorTelcoClient(connections.http(Adapter.TELCO)));
  }

  @Bean
  PushGateway pushGateway(Lanes lanes) {
    return new LanedPush(lanes, new SimulatorPushClient(connections.http(Adapter.PUSH)));
  }

  @Bean
  EmailGateway emailGateway(Lanes lanes, ObjectProvider<JavaMailSender> mail) {
    var chosen = connections.adapter(Adapter.EMAIL);
    EmailClient client =
        switch (chosen.provider()) {
          case "simulator" -> new SimulatorEmailClient(connections.http(Adapter.EMAIL));
          case "smtp" ->
              new SmtpEmailClient(
                  Objects.requireNonNull(mail.getIfAvailable(), "spring.mail.host is not set"),
                  chosen.sender());
          default -> throw ProviderConnections.unknown(Adapter.EMAIL, chosen.provider());
        };
    return new LanedEmail(lanes, client);
  }

  @Bean
  CoreBankingGateway coreBankingGateway(Lanes lanes) {
    return new LanedCoreBanking(
        lanes, new SimulatorCoreBankingClient(connections.http(Adapter.CORE_BANKING)));
  }

  @Bean
  SignatureGateway signatureGateway(Lanes lanes) {
    return new LanedSignature(
        lanes, new SimulatorSignatureClient(connections.http(Adapter.E_SIGNATURE)));
  }
}
