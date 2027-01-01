package com.kbi.audit;

import static org.awaitility.Awaitility.await;

import com.kbi.audit.bootstrap.AuditApplication;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** The running service on the real containers; one context for the tests that extend this. */
@SpringBootTest(
    classes = AuditApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
abstract class Stack {
  static final Path SIGNATURES = Settings.temporaryDirectory();

  private static final AtomicLong SEQUENCE = new AtomicLong();

  @LocalServerPort int port;
  @Autowired DataSource dataSource;

  @DynamicPropertySource
  static void settings(DynamicPropertyRegistry registry) {
    Settings.of("audit", SIGNATURES).forEach((name, value) -> registry.add(name, () -> value));
  }

  Api api() {
    return new Api(port);
  }

  /** The database as its owner: what an administrator could do. */
  JdbcClient owner() {
    return JdbcClient.create(
        new DriverManagerDataSource(Containers.POSTGRES.getJdbcUrl(), "audit", "owner-password"));
  }

  JdbcClient runtime() {
    return JdbcClient.create(dataSource);
  }

  /** The next number of the sample service used by tests that need no gap detection. */
  static long nextSequence() {
    return SEQUENCE.incrementAndGet();
  }

  static String auditor() {
    return Settings.ISSUER.token("auditor-1", "auditor");
  }

  static String compliance(String person) {
    return Settings.ISSUER.token(person, "compliance");
  }

  long entries(UUID application) {
    return runtime()
        .sql("select count(*) from audit_entry where application_id = :id")
        .param("id", application)
        .query(Long.class)
        .single();
  }

  List<String> actions(UUID application) {
    return runtime()
        .sql(
            "select action_code from audit_entry where application_id = :id"
                + " order by entry_position limit 100")
        .param("id", application)
        .query(String.class)
        .list();
  }

  /** Publishes one audit event of the screening service and waits for its entry. */
  void recorded(UUID application, String action) {
    long before = entries(application);
    Events.publish(
        "screening.audit-recorded.v1",
        Events.audit("screening", nextSequence(), application, action));
    await().atMost(Duration.ofSeconds(30)).until(() -> entries(application) > before);
  }
}
