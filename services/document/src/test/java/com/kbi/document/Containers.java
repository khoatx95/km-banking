package com.kbi.document;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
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

/** The real database, broker, object store and key service, started once for all tests. */
final class Containers {
  static final String POSTGRES_IMAGE =
      "postgres:17-alpine@sha256:f9cf3e1f0066f0eb0c48707d864f0ac5941e9ff454a072077d97a4d278d07d73";
  static final String KAFKA_IMAGE =
      "apache/kafka:4.4.0@sha256:833b867a9585a141da455dc2b57431c65cbccb27f11c91f694444cca9f777e0f";
  static final String STORE_IMAGE =
      "chrislusf/seaweedfs@sha256:99e4fa17c0e5e449e75faa67957a6216b4c342f9c5ab868474c25d5f028c3aef";
  static final String KEY_SERVICE_IMAGE =
      "openbao/openbao:2.7.4@sha256:"
          + "6e7c059d654591ae0bc342e9d86d7f8e8c63ecc3353d1b7ea9087da302969908";

  static final String ACCESS_KEY = "test-access";
  static final String SECRET_KEY = "test-secret";
  static final String BUCKET = "document";

  static final Network NETWORK = Network.newNetwork();

  static final PostgreSQLContainer POSTGRES =
      new PostgreSQLContainer(
              DockerImageName.parse(POSTGRES_IMAGE).asCompatibleSubstituteFor("postgres"))
          .withDatabaseName("document")
          .withUsername("document")
          .withPassword("owner-password")
          .withNetwork(NETWORK)
          .withNetworkAliases("document-db")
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

  static final GenericContainer<?> STORE =
      new GenericContainer<>(DockerImageName.parse(STORE_IMAGE))
          .withExposedPorts(8333)
          .withCopyFileToContainer(
              MountableFile.forClasspathResource("s3.json"), "/etc/seaweedfs/s3.json")
          .withCommand("server", "-dir=/data", "-s3", "-s3.config=/etc/seaweedfs/s3.json")
          .waitingFor(
              Wait.forLogMessage(".*Start Seaweed S3 API Server.*\\n", 1)
                  .withStartupTimeout(Duration.ofMinutes(2)));

  static final GenericContainer<?> KEY_SERVICE =
      new GenericContainer<>(DockerImageName.parse(KEY_SERVICE_IMAGE))
          .withExposedPorts(8200)
          .withEnv("BAO_DEV_ROOT_TOKEN_ID", "root")
          .withCommand("server", "-dev", "-dev-listen-address=0.0.0.0:8200")
          .waitingFor(Wait.forHttp("/v1/sys/health").forPort(8200));

  /** The AppRole of the service in the key service. */
  static final String ROLE_ID;

  static final String SECRET_ID;

  static {
    Startables.deepStart(Stream.of(POSTGRES, KAFKA, STORE, KEY_SERVICE)).join();
    createTopics();
    createBucket();
    bao("secrets", "enable", "transit");
    bao("write", "-f", "transit/keys/document-data");
    bao("auth", "enable", "approle");
    exec(
        KEY_SERVICE,
        "sh",
        "-c",
        "printf '%s' 'path \"transit/datakey/plaintext/document-data\" { capabilities ="
            + " [\"update\"] } path \"transit/decrypt/document-data\" { capabilities ="
            + " [\"update\"] }' | BAO_ADDR=http://127.0.0.1:8200 BAO_TOKEN=root bao policy write"
            + " document -");
    bao("write", "auth/approle/role/document", "token_policies=document");
    ROLE_ID = bao("read", "-field=role_id", "auth/approle/role/document/role-id").trim();
    SECRET_ID =
        bao("write", "-f", "-field=secret_id", "auth/approle/role/document/secret-id").trim();
  }

  private Containers() {}

  static String storeUrl() {
    return "http://" + STORE.getHost() + ":" + STORE.getMappedPort(8333);
  }

  static String keyServiceUrl() {
    return "http://" + KEY_SERVICE.getHost() + ":" + KEY_SERVICE.getMappedPort(8200);
  }

  /** A database of its own, for a test that runs a second instance. */
  static synchronized void database(String name) {
    String exists =
        exec(
            POSTGRES,
            "psql",
            "-U",
            "document",
            "-d",
            "document",
            "-tAc",
            "select 1 from pg_database where datname = '" + name + "'");
    if (exists.isBlank()) {
      exec(POSTGRES, "createdb", "-U", "document", name);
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

  private static String bao(String... arguments) {
    String[] command =
        Stream.concat(
                Stream.of("env", "BAO_ADDR=http://127.0.0.1:8200", "BAO_TOKEN=root", "bao"),
                Stream.of(arguments))
            .toArray(String[]::new);
    return exec(KEY_SERVICE, command);
  }

  /** The store's S3 port answers before the volume server does, so the bucket is retried. */
  private static void createBucket() {
    String script =
        "for i in $(seq 1 60); do echo 's3.bucket.create -name "
            + BUCKET
            + "' | weed shell -master=127.0.0.1:9333 >/dev/null 2>&1; echo 's3.bucket.list' |"
            + " weed shell -master=127.0.0.1:9333 | grep -qw "
            + BUCKET
            + " && exit 0; sleep 1; done; exit 1";
    exec(STORE, "sh", "-c", script);
  }

  /** The topics the service reads; it creates the ones it owns. */
  private static void createTopics() {
    var topics =
        Stream.of(
                "onboarding.signing-requested.v1",
                "onboarding.terms-void-requested.v1",
                "integration.e-signature-completed.v1",
                "onboarding.status-changed.v1",
                "provisioning.account-closed.v1",
                "audit.legal-hold-changed.v1",
                "identity.recovery-status-changed.v1")
            .map(name -> new NewTopic(name, 3, (short) 1))
            .toList();
    try (Admin admin =
        Admin.create(
            Map.of(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers()))) {
      admin.createTopics(topics).all().toCompletionStage().toCompletableFuture().join();
    }
  }
}
