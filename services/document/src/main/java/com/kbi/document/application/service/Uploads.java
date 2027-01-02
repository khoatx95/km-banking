package com.kbi.document.application.service;

import com.kbi.document.application.model.StoredObject;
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
import org.jspecify.annotations.Nullable;

/** The steps that every upload shares: the check, the record and the encrypted content. */
final class Uploads {
  private final UnitOfWork unitOfWork;
  private final Files files;
  private final AuditTrail audit;
  private final Signals signals;
  private final Vault vault;
  private final Clock clock;

  Uploads(
      UnitOfWork unitOfWork,
      Files files,
      AuditTrail audit,
      Signals signals,
      Vault vault,
      Clock clock) {
    this.unitOfWork = unitOfWork;
    this.files = files;
    this.audit = audit;
    this.signals = signals;
    this.vault = vault;
    this.clock = clock;
  }

  /** The record of an upload, once its content is a file of the kind. */
  StoredFile file(
      UUID applicationId, @Nullable UUID recoveryId, UUID fileId, FileKind kind, byte[] content) {
    return new StoredFile(
        fileId,
        applicationId,
        kind,
        checked(kind, content),
        Vault.digest(content),
        content.length,
        clock.instant().truncatedTo(ChronoUnit.MICROS),
        recoveryId);
  }

  /** Whether this very file is stored; another content under its ID is refused. */
  boolean stored(StoredFile file) {
    var known = files.find(file.fileId());
    if (known.isPresent() && !known.get().sameContent(file)) {
      throw new RefusedException(Refusal.OTHER_CONTENT);
    }
    return known.isPresent() && files.stored(file.fileId());
  }

  /** Adds the record inside the transaction of the caller, and returns the one that counts. */
  StoredFile record(StoredFile file) {
    files.add(file);
    StoredFile recorded = files.find(file.fileId()).orElseThrow();
    if (!recorded.sameContent(file)) {
      throw new RefusedException(Refusal.OTHER_CONTENT);
    }
    return recorded;
  }

  /** Stores the content of a recorded file and audits it with the codes. */
  StoredFile keep(StoredFile recorded, byte[] content, List<String> codes) {
    StoredObject object = vault.store(recorded, content);
    return unitOfWork.execute(() -> {
      // Of two uploads of one file at once, only the first to mark it is recorded.
      if (!files.markStored(recorded.fileId(), object)) {
        return recorded;
      }
      audit.write(
          new AuditFact(
              "document", "file-uploaded", "COMPLETED", codes, recorded.fileId().toString()),
          recorded.applicationId());
      signals.fileStored(recorded.kind());
      return recorded;
    });
  }

  private static MediaType checked(FileKind kind, byte[] content) {
    if (content.length > FileService.LARGEST) {
      throw new RefusedException(Refusal.BAD_CONTENT);
    }
    return MediaType.of(content)
        .filter(kind::accepts)
        .orElseThrow(() -> new RefusedException(Refusal.BAD_CONTENT));
  }
}
