package com.kbi.document.application.service;

import com.kbi.document.application.port.in.FileUseCase;
import com.kbi.document.application.port.out.ApplicantGateway;
import com.kbi.document.application.port.out.ApplicationKeys;
import com.kbi.document.application.port.out.AuditTrail;
import com.kbi.document.application.port.out.Files;
import com.kbi.document.application.port.out.Signals;
import com.kbi.document.application.port.out.UnitOfWork;
import com.kbi.document.domain.FileKind;
import com.kbi.document.domain.Refusal;
import com.kbi.document.domain.RefusedException;
import com.kbi.document.domain.StoredFile;
import java.time.Clock;
import java.util.List;
import java.util.UUID;

/** Takes the files of the applicant: only with consent, only for an open application. */
public class FileService implements FileUseCase {
  /** The largest file (PRD-001 FR-020). */
  public static final int LARGEST = 10 * 1024 * 1024;

  private static final int MOST_FILES = 30;

  private final Ports ports;
  private final Uploads uploads;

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
    this.uploads =
        new Uploads(
            ports.unitOfWork(), ports.files(), ports.audit(), ports.signals(), vault, clock);
  }

  @Override
  public StoredFile upload(UUID applicationId, UUID fileId, FileKind kind, byte[] content) {
    var consent = kind.consent().orElseThrow(() -> new RefusedException(Refusal.BAD_CONTENT));
    StoredFile file = uploads.file(applicationId, null, fileId, kind, content);
    if (ports.unitOfWork().execute(() -> uploads.stored(file))) {
      return ports.unitOfWork().execute(() -> ports.files().find(fileId).orElseThrow());
    }
    if (!ports.applicants().consents(applicationId).contains(consent)) {
      throw new RefusedException(Refusal.NO_CONSENT);
    }
    StoredFile recorded = ports.unitOfWork().execute(() -> record(file));
    return uploads.keep(recorded, content, List.of(kind.name()));
  }

  @Override
  public List<StoredFile> files(UUID applicationId) {
    return ports.unitOfWork().execute(() -> ports.files().of(applicationId));
  }

  private StoredFile record(StoredFile file) {
    if (ports.keys().closed(file.applicationId())) {
      throw new RefusedException(Refusal.CLOSED);
    }
    if (ports.files().of(file.applicationId()).size() >= MOST_FILES) {
      throw new RefusedException(Refusal.TOO_MANY);
    }
    return uploads.record(file);
  }
}
