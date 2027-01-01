package com.kbi.document.bootstrap;

import com.kbi.document.adapter.out.crypto.AesFileCipher;
import com.kbi.document.adapter.out.kms.KeyServiceLogin;
import com.kbi.document.adapter.out.kms.OpenBaoKeyService;
import com.kbi.document.adapter.out.objects.S3ObjectStore;
import com.kbi.document.application.port.out.FileCipher;
import com.kbi.document.application.port.out.KeyService;
import com.kbi.document.application.port.out.ObjectStore;
import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.boot.ssl.SslBundles;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

/** The cipher of the files, the key service and the object store. */
@Configuration(proxyBeanMethods = false)
class CryptoConfig {
  private static final Duration CONNECT = Duration.ofSeconds(2);
  private static final Duration READ = Duration.ofSeconds(10);

  @Bean
  FileCipher fileCipher() {
    return new AesFileCipher();
  }

  @Bean
  KeyService keyService(ServiceProperties properties, SslBundles bundles) {
    var access = properties.keyService();
    HttpClient.Builder http = HttpClient.newBuilder().connectTimeout(CONNECT);
    String bundle = access.sslBundle();
    if (bundle != null) {
      http.sslContext(bundles.getBundle(bundle).createSslContext());
    }
    var requests = new JdkClientHttpRequestFactory(http.build());
    requests.setReadTimeout(READ);
    return new OpenBaoKeyService(
        RestClient.builder().baseUrl(access.url()).requestFactory(requests).build(),
        Breakers.of("key-service"),
        new KeyServiceLogin(access.roleId(), access.secretId(), access.keyName()));
  }

  @Bean(destroyMethod = "close")
  S3Client s3Client(ServiceProperties properties, SslBundles bundles) {
    var store = properties.store();
    var http = UrlConnectionHttpClient.builder().connectionTimeout(CONNECT).socketTimeout(READ);
    String bundle = store.sslBundle();
    if (bundle != null) {
      var trust = bundles.getBundle(bundle).getManagers().getTrustManagerFactory();
      http.tlsTrustManagersProvider(trust::getTrustManagers);
    }
    return S3Client.builder()
        .endpointOverride(store.endpoint())
        // An S3-compatible store has no regions; the signature needs a name for one.
        .region(Region.US_EAST_1)
        .forcePathStyle(true)
        .credentialsProvider(
            StaticCredentialsProvider.create(
                AwsBasicCredentials.create(store.accessKey(), store.secretKey())))
        .requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
        .responseChecksumValidation(ResponseChecksumValidation.WHEN_REQUIRED)
        .httpClientBuilder(http)
        .build();
  }

  @Bean
  ObjectStore objectStore(S3Client client, ServiceProperties properties) {
    return new S3ObjectStore(client, Breakers.of("object-store"), properties.store().bucket());
  }
}
