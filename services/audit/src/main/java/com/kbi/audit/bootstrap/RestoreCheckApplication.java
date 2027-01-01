package com.kbi.audit.bootstrap;

import com.kbi.audit.adapter.in.cli.RestoreCheckCommand;
import com.kbi.audit.adapter.out.persistence.JdbcLedger;
import com.kbi.audit.adapter.out.persistence.JdbcLedgerHistory;
import com.kbi.audit.adapter.out.storage.FileSignatureStore;
import com.kbi.audit.application.port.out.SigningKey;
import com.kbi.audit.application.service.RestoredCopyService;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.ssl.SslAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.JdbcClientAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.JdbcTemplateAutoConfiguration;
import org.springframework.boot.restclient.autoconfigure.RestClientAutoConfiguration;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.json.JsonMapper;

/**
 * Checks a restored backup and ends (AC-017). It starts only what the check reads: no web server,
 * consumer, job or migration, so it takes no event and writes nothing. It is not a stereotype, so
 * the service's component scan does not pick it up.
 */
@ImportAutoConfiguration({
  SslAutoConfiguration.class,
  DataSourceAutoConfiguration.class,
  JdbcTemplateAutoConfiguration.class,
  JdbcClientAutoConfiguration.class,
  JacksonAutoConfiguration.class,
  RestClientAutoConfiguration.class
})
@EnableConfigurationProperties(AuditProperties.class)
public class RestoreCheckApplication {
  /**
   * Runs the check; a difference or a failure ends the process with a non-zero status.
   *
   * @param args the ISO-8601 time the backup was taken, then any {@code --name=value} settings
   */
  public static void main(String[] args) {
    if (args.length == 0) {
      throw new IllegalArgumentException("usage: <time the backup was taken, ISO-8601>");
    }
    try (ConfigurableApplicationContext context =
        new SpringApplicationBuilder(RestoreCheckApplication.class, KeyServiceConfig.class)
            .web(WebApplicationType.NONE)
            .run(args)) {
      if (!context.getBean(RestoreCheckCommand.class).run(args[0])) {
        throw new IllegalStateException("the restored copy failed the check");
      }
    }
  }

  @Bean
  RestoreCheckCommand restoreCheck(
      JdbcClient jdbc, AuditProperties properties, JsonMapper json, SigningKey key) {
    return new RestoreCheckCommand(
        new RestoredCopyService(
            new JdbcLedger(jdbc),
            new JdbcLedgerHistory(jdbc),
            new FileSignatureStore(properties.signatureDirectory(), json),
            key));
  }
}
