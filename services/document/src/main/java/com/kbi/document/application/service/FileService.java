package com.kbi.document.application.service;

import com.kbi.document.application.model.StoredObject;
import com.kbi.document.application.port.in.FileUseCase;
import com.kbi.document.application.port.out.ApplicantGateway;
import com.kbi.document.application.port.out.ApplicationKeys;
import com.kbi.document.application.port.out.AuditTrail;
import com.kbi.document.application.port.out.Files;
import com.kbi.document.application.port.out.Signals;
import com.kbi.document.application.port.out.UnitOfWork;
import com.kbi.document.domain.AuditFact;
import com.kbi.document.domain.FileKind;
import com.kbi.document.domain.MediaType;
import com.kbi.document.domain.Refusal;
import com.kbi.document.domain.RefusedException;
import com.kbi.document.domain.StoredFile;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

/** Takes the files of the applicant: only with consent, only for an open application. */
public class FileService implements FileUseCase {
  /** The largest file (PRD-001 FR-020). */
  public static final int LARGEST = 10 * 1024 * 1024;

  private static final int MOST_FILES = 30;

  private final Ports ports;
  private final Vault vault;
  private final Clock clock;

  /** What the file service reads and records through. */
  public record Ports(
      UnitOfWork unitOfWork,
      Files files,
      ApplicationKeys keys,
      ApplicantGateway applicants,
      AuditTrail audit,
      Signals signals) {}

  /** Creates the file service from its collaborators. */
  public FileService(Ports ports, Vault vault, Clock clock) {
    this.ports = ports;
    this.vault = vault;
    this.clock = clock;
  }

  @Override
  public StoredFile upload(UUID applicationId, UUID fileId, FileKind kind, byte[] content) {
    var consent = kind.consent().orElseThrow(() -> new RefusedException(Refusal.BAD_CONTENT));
    MediaType type = checked(kind, content);
    StoredFile file =
        new StoredFile(
            fileId,
            applicationId,
            kind,
            type,
            Vault.digest(content),
            content.length,
            clock.instant().truncatedTo(ChronoUnit.MICROS));
    if (ports.unitOfWork().execute(() -> alreadyStored(file))) {
      return ports.unitOfWork().execute(() -> ports.files().find(fileId).orElseThrow());
    }
    if (!ports.applicants().consents(applicationId).contains(consent)) {
      throw new RefusedException(Refusal.NO_CONSENT);
    }
    StoredFile recorded = ports.unitOfWork().execute(() -> record(file));
    StoredObject object = vault.store(recorded, content);
    return ports
        .unitOfWork()
        .execute(() -> {
          // Of two uploads of one file at once, only the first to mark it is recorded.
          if (!ports.files().markStored(fileId, object)) {
            return recorded;
          }
          ports
              .audit()
              .write(
                  new AuditFact(
                      "document",
                      "file-uploaded",
                      "COMPLETED",
                      List.of(kind.name()),
                      fileId.toString()),
                  applicationId);
          ports.signals().fileStored(kind);
          return recorded;
        });
  }

  @Override
  public List<StoredFile> files(UUID applicationId) {
    return ports.unitOfWork().execute(() -> ports.files().of(applicationId));
  }

  private static MediaType checked(FileKind kind, byte[] content) {
    if (content.length > LARGEST) {
      throw new RefusedException(Refusal.BAD_CONTENT);
    }
    return MediaType.of(content)
        .filter(kind::accepts)
        .orElseThrow(() -> new RefusedException(Refusal.BAD_CONTENT));
  }

  /** Whether this very file is stored; another content under its ID is refused. */
  private boolean alreadyStored(StoredFile file) {
    var known = ports.files().find(file.fileId());
    if (known.isPresent() && !known.get().sameContent(file)) {
      throw new RefusedException(Refusal.OTHER_CONTENT);
    }
    return known.isPresent() && ports.files().stored(file.fileId());
  }

  private StoredFile record(StoredFile file) {
    if (ports.keys().closed(file.applicationId())) {
      throw new RefusedException(Refusal.CLOSED);
    }
    if (ports.files().of(file.applicationId()).size() >= MOST_FILES) {
      throw new RefusedException(Refusal.TOO_MANY);
    }
    ports.files().add(file);
    StoredFile recorded = ports.files().find(file.fileId()).orElseThrow();
    if (!recorded.sameContent(file)) {
      throw new RefusedException(Refusal.OTHER_CONTENT);
    }
    return recorded;
  }
}
