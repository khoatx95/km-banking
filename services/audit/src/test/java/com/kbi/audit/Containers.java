package com.kbi.audit;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.NewTopic;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.lifecycle.Startables;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

/** The real database, broker and key service, started once for all integration tests. */
final class Containers {
  static final String POSTGRES_IMAGE =
      "postgres:17-alpine@sha256:f9cf3e1f0066f0eb0c48707d864f0ac5941e9ff454a072077d97a4d278d07d73";
  static final String KAFKA_IMAGE =
      "apache/kafka:4.4.0@sha256:833b867a9585a141da455dc2b57431c65cbccb27f11c91f694444cca9f777e0f";
  static final String BAO_IMAGE =
      "openbao/openbao:2.7.4@sha256:"
          + "6e7c059d654591ae0bc342e9d86d7f8e8c63ecc3353d1b7ea9087da302969908";
  static final String SECRET_ID = "test-secret-id";

  static final List<String> SERVICES =
      List.of(
          "onboarding",
          "application",
          "identity",
          "document",
          "ekyc",
          "screening",
          "risk",
          "review",
          "provisioning",
          "notification",
          "integration");

  static final Network NETWORK = Network.newNetwork();

  static final PostgreSQLContainer POSTGRES =
      new PostgreSQLContainer(
              DockerImageName.parse(POSTGRES_IMAGE).asCompatibleSubstituteFor("postgres"))
          .withDatabaseName("audit")
          .withUsername("audit")
          .withPassword("owner-password")
          .withNetwork(NETWORK)
          .withNetworkAliases("audit-db")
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

  static final GenericContainer<?> BAO =
      new GenericContainer<>(DockerImageName.parse(BAO_IMAGE))
          .withExposedPorts(8200)
          .withCommand("server", "-dev", "-dev-root-token-id=root")
          .withEnv(Map.of("BAO_ADDR", "http://127.0.0.1:8200", "BAO_TOKEN", "root"))
          .waitingFor(Wait.forHttp("/v1/sys/health").forPort(8200));

  static {
    Startables.deepStart(Stream.of(POSTGRES, KAFKA, BAO)).join();
    provisionKeyService();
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
            "audit",
            "-d",
            "audit",
            "-tAc",
            "select 1 from pg_database where datname = '" + name + "'");
    if (exists.isBlank()) {
      exec(POSTGRES, "createdb", "-U", "audit", name);
    }
  }

  static String keyServiceUrl() {
    return "http://" + BAO.getHost() + ":" + BAO.getMappedPort(8200);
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

  private static void provisionKeyService() {
    exec(
        BAO,
        "sh",
        "-ec",
        "bao secrets enable transit\n"
            + "bao write -f transit/keys/audit-signing type=ed25519\n"
            + "printf '%s\\n' 'path \"transit/sign/audit-signing\" { capabilities = [\"update\"] }'"
            + " 'path \"transit/verify/audit-signing\" { capabilities = [\"update\"] }'"
            + " | bao policy write audit -\n"
            + "bao auth enable approle\n"
            + "bao write auth/approle/role/audit token_policies=audit\n"
            + "bao write auth/approle/role/audit/role-id role_id=audit\n"
            + "bao write auth/approle/role/audit/custom-secret-id secret_id="
            + SECRET_ID);
  }

  private static void createTopics() {
    List<NewTopic> topics = new ArrayList<>();
    for (String service : SERVICES) {
      topics.add(new NewTopic(service + ".audit-recorded.v1", 3, (short) 1));
      topics.add(new NewTopic(service + ".audit-checkpointed.v1", 3, (short) 1));
    }
    topics.add(new NewTopic("onboarding.status-changed.v1", 3, (short) 1));
    topics.add(new NewTopic("provisioning.account-closed.v1", 3, (short) 1));
    try (Admin admin =
        Admin.create(
            Map.of(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers()))) {
      admin.createTopics(topics).all().toCompletionStage().toCompletableFuture().join();
    }
  }
}
