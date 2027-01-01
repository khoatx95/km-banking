package com.kbi.audit;

import com.kbi.audit.bootstrap.AuditApplication;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

/** Starts further instances of the service, each with a database and consumer group of its own. */
final class Instances {
  private Instances() {}

  static Map<String, String> settings(String database, Path signatures) {
    Containers.database(database);
    Map<String, String> settings = new LinkedHashMap<>(Settings.of(database, signatures));
    settings.put("spring.kafka.consumer.group-id", database);
    settings.put("server.port", "0");
    return settings;
  }

  /** Command line arguments, which override the defaults of the application. */
  static ConfigurableApplicationContext start(Map<String, String> settings) {
    String[] arguments =
        settings.entrySet().stream()
            .map(setting -> "--" + setting.getKey() + "=" + setting.getValue())
            .toArray(String[]::new);
    return new SpringApplicationBuilder(AuditApplication.class).run(arguments);
  }

  static int port(ConfigurableApplicationContext context) {
    return context.getEnvironment().getRequiredProperty("local.server.port", Integer.class);
  }
}
