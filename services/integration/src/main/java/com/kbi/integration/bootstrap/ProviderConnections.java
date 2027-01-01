package com.kbi.integration.bootstrap;

import com.kbi.integration.adapter.out.metrics.MicrometerSignals;
import com.kbi.integration.adapter.out.provider.document.DocumentImages;
import com.kbi.integration.adapter.out.provider.document.ServiceTokens;
import com.kbi.integration.adapter.out.provider.http.Credentials;
import com.kbi.integration.adapter.out.provider.http.ProviderHttp;
import com.kbi.integration.domain.Adapter;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.ssl.SslBundles;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** The connections to the providers and to the document service, each with its own client. */
@Component
class ProviderConnections {
  private static final Duration CONNECT_LIMIT = Duration.ofSeconds(3);

  private final ServiceProperties properties;
  private final SslBundles bundles;
  private final JsonMapper json;
  private final MicrometerSignals signals;

  ProviderConnections(
      ServiceProperties properties,
      SslBundles bundles,
      JsonMapper json,
      MicrometerSignals signals) {
    this.properties = properties;
    this.bundles = bundles;
    this.json = json;
    this.signals = signals;
  }

  ServiceProperties.AdapterProperties adapter(Adapter adapter) {
    return Objects.requireNonNull(
        properties.adapters().get(adapter.id()),
        () -> "integration.adapters." + adapter.id() + " is not set");
  }

  /** The connection of an adapter to the simulator. */
  ProviderHttp http(Adapter adapter) {
    var chosen = adapter(adapter);
    if (!chosen.provider().equals("simulator")) {
      throw unknown(adapter, chosen.provider());
    }
    URI url = Objects.requireNonNull(chosen.url(), "url of " + adapter.id());
    return new ProviderHttp(
        client(chosen.sslBundle()),
        url,
        new Credentials(
            Objects.requireNonNullElse(chosen.credential(), ""), chosen.nextCredential()),
        json,
        () -> signals.nextCredentialUsed(adapter));
  }

  DocumentImages documentImages(Clock clock) {
    return documentImages(client(properties.document().sslBundle()), clock);
  }

  private DocumentImages documentImages(HttpClient client, Clock clock) {
    var document = properties.document();
    String secret = Objects.requireNonNullElse(document.clientSecret(), "");
    var tokens =
        new ServiceTokens(client, document.tokenUrl(), document.clientId(), secret, json, clock);
    return new DocumentImages(client, document.url(), tokens);
  }

  private HttpClient client(@Nullable String bundle) {
    var builder =
        HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(CONNECT_LIMIT);
    if (bundle != null) {
      builder.sslContext(bundles.getBundle(bundle).createSslContext());
    }
    return builder.build();
  }

  static IllegalStateException unknown(Adapter adapter, String provider) {
    return new IllegalStateException(
        "no client for the provider " + provider + " of " + adapter.id());
  }
}
