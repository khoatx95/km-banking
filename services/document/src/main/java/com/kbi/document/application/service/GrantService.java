package com.kbi.document.application.service;

import com.kbi.document.application.model.Download;
import com.kbi.document.application.model.GrantRequest;
import com.kbi.document.application.model.IssuedGrant;
import com.kbi.document.application.port.in.GrantUseCase;
import com.kbi.document.application.port.out.AuditTrail;
import com.kbi.document.application.port.out.Files;
import com.kbi.document.application.port.out.Grants;
import com.kbi.document.application.port.out.Signals;
import com.kbi.document.application.port.out.UnitOfWork;
import com.kbi.document.domain.AuditFact;
import com.kbi.document.domain.ReadGrant;
import com.kbi.document.domain.Refusal;
import com.kbi.document.domain.RefusedException;
import com.kbi.document.domain.StoredFile;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.Semaphore;

/** Issues grants that work once and reads the file that one names; both are audited. */
public class GrantService implements GrantUseCase {
  private static final SecureRandom RANDOM = new SecureRandom();

  private final Ports ports;
  private final Vault vault;
  private final Clock clock;
  private final Semaphore reads;

  /** What the grant service reads and records through. */
  public record Ports(
      UnitOfWork unitOfWork, Files files, Grants grants, AuditTrail audit, Signals signals) {}

  /**
   * Creates the grant service.
   *
   * @param atOnce how many files may be open together; each is held whole in memory
   */
  public GrantService(Ports ports, Vault vault, Clock clock, int atOnce) {
    this.ports = ports;
    this.vault = vault;
    this.clock = clock;
    this.reads = new Semaphore(atOnce);
  }

  @Override
  public IssuedGrant issue(String issuer, GrantRequest wanted) {
    if (!ReadGrant.mayName(issuer, wanted.reader())) {
      throw new RefusedException(Refusal.UNKNOWN);
    }
    byte[] random = new byte[32];
    RANDOM.nextBytes(random);
    String secret = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
    Instant expires = clock.instant().plus(ReadGrant.LIFETIME);
    var grant =
        new ReadGrant(
            wanted.applicationId(), wanted.fileId(), wanted.reader(), wanted.purpose(), expires);
    ports
        .unitOfWork()
        .execute(() -> {
          file(grant);
          ports.grants().add(hash(secret), grant);
          audit("read-granted", grant);
          return true;
        });
    return new IssuedGrant(secret, expires);
  }

  @Override
  public Download read(String reader, String grant) {
    // Refused before the grant is used up, so that the reader can try again.
    if (!reads.tryAcquire()) {
      throw new RefusedException(Refusal.BUSY);
    }
    try {
      StoredFile file =
          ports
              .unitOfWork()
              .execute(() -> {
                ReadGrant used =
                    ports
                        .grants()
                        .use(hash(grant), reader, clock.instant())
                        .orElseThrow(() -> new RefusedException(Refusal.UNKNOWN));
                audit("file-read", used);
                return file(used);
              });
      byte[] content = vault.open(file);
      ports.signals().fileRead(reader);
      return new Download(file.mediaType(), content);
    } finally {
      reads.release();
    }
  }

  private StoredFile file(ReadGrant grant) {
    return ports
        .files()
        .find(grant.fileId())
        .filter(file -> file.applicationId().equals(grant.applicationId()))
        .filter(file -> ports.files().stored(file.fileId()))
        .orElseThrow(() -> new RefusedException(Refusal.UNKNOWN));
  }

  private void audit(String action, ReadGrant grant) {
    ports
        .audit()
        .write(
            new AuditFact(
                "document",
                action,
                "COMPLETED",
                List.of(grant.reader(), grant.purpose()),
                grant.fileId().toString()),
            grant.applicationId());
  }

  private static String hash(String secret) {
    return Vault.digest(secret.getBytes(StandardCharsets.UTF_8));
  }
}
