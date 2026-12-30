package com.kbi.provisioning;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.stream.Stream;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.NewTopic;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.lifecycle.Startables;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

/** The real database and broker, started once for all integration tests. */
final class Containers {
  static final String POSTGRES_IMAGE =
      "postgres:17-alpine@sha256:f9cf3e1f0066f0eb0c48707d864f0ac5941e9ff454a072077d97a4d278d07d73";
  static final String KAFKA_IMAGE =
      "apache/kafka:4.4.0@sha256:833b867a9585a141da455dc2b57431c65cbccb27f11c91f694444cca9f777e0f";

  static final Network NETWORK = Network.newNetwork();

  static final PostgreSQLContainer POSTGRES =
      new PostgreSQLContainer(
              DockerImageName.parse(POSTGRES_IMAGE).asCompatibleSubstituteFor("postgres"))
          .withDatabaseName("provisioning")
          .withUsername("provisioning")
          .withPassword("owner-password")
          .withNetwork(NETWORK)
          .withNetworkAliases("provisioning-db")
          .withCopyFileToContainer(
              MountableFile.forClasspathResource("roles.sql"),
              "/docker-entrypoint-initdb.d/roles.sql")
          .withCommand("postgres", "-c", "wal_level=logical", "-c", "max_connections=200");

  static final KafkaContainer KAFKA =
      new KafkaContainer(
              DockerImageName.parse(KAFKA_IMAGE).asCompatibleSubstituteFor("apache/kafka"))
          .withNetwork(NETWORK)
          .withListener("kafka:19092")
          .withEnv("KAFKA_AUTO_CREATE_TOPICS_ENABLE", "false");

  static {
    Startables.deepStart(Stream.of(POSTGRES, KAFKA)).join();
    createTopics();
  }

  private Containers() {}

  /** A database of its own, for a test that runs a second instance. */
  static synchronized void database(String name) {
    String exists =
        exec(
            POSTGRES,
            "psql",
            "-U",
            "provisioning",
            "-d",
            "provisioning",
            "-tAc",
            "select 1 from pg_database where datname = '" + name + "'");
    if (exists.isBlank()) {
      exec(POSTGRES, "createdb", "-U", "provisioning", name);
    }
  }

  static String exec(GenericContainer<?> container, String... command) {
    try {
      var result = container.execInContainer(command);
      if (result.getExitCode() != 0) {
        throw new IllegalStateException(result.getStderr());
      }
      return result.getStdout();
    } catch (IOException failed) {
      throw new UncheckedIOException(failed);
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(interrupted);
    }
  }

  /** The topics the service reads; it creates the ones it owns. */
  private static void createTopics() {
    var topics =
        Stream.of(
                "onboarding.provisioning-requested.v1",
                "onboarding.closure-requested.v1",
                "onboarding.status-changed.v1",
                "risk.decision-made.v1",
                "review.case-decided.v1",
                "document.terms-signed.v1",
                "document.terms-voided.v1",
                "audit.legal-hold-changed.v1")
            .map(name -> new NewTopic(name, 3, (short) 1))
            .toList();
    try (Admin admin =
        Admin.create(
            Map.of(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers()))) {
      admin.createTopics(topics).all().toCompletionStage().toCompletableFuture().join();
    }
  }
}
