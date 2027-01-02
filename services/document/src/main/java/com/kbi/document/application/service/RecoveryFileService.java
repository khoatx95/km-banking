package com.kbi.document.application.service;

import com.kbi.document.application.model.RecoveryView;
import com.kbi.document.application.port.in.RecoveryFileUseCase;
import com.kbi.document.application.port.out.Files;
import com.kbi.document.application.port.out.RecoveryGateway;
import com.kbi.document.application.port.out.UnitOfWork;
import com.kbi.document.domain.FileKind;
import com.kbi.document.domain.Refusal;
import com.kbi.document.domain.RefusedException;
import com.kbi.document.domain.StoredFile;
import java.time.Clock;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Takes the captures of a recovery. The application has ended, so identity says whether the
 * recovery waits for them and has the consent; the files use the key of the application (SAD-005).
 */
public class RecoveryFileService implements RecoveryFileUseCase {
  private static final Set<FileKind> TAKEN =
      Set.of(FileKind.CHIP, FileKind.PORTRAIT, FileKind.SELFIE);
  private static final int MOST_FILES = 30;

  private final UnitOfWork unitOfWork;
  private final Files files;
  private final RecoveryGateway recoveries;
  private final Uploads uploads;

  /** Creates the service from its collaborators. */
  public RecoveryFileService(
      FileService.Ports ports, RecoveryGateway recoveries, Vault vault, Clock clock) {
    this.unitOfWork = ports.unitOfWork();
    this.files = ports.files();
    this.recoveries = recoveries;
    this.uploads =
        new Uploads(
            ports.unitOfWork(), ports.files(), ports.audit(), ports.signals(), vault, clock);
  }

  @Override
  public StoredFile upload(UUID recoveryId, UUID fileId, FileKind kind, byte[] content) {
    if (!TAKEN.contains(kind)) {
      throw new RefusedException(Refusal.BAD_CONTENT);
    }
    RecoveryView recovery =
        recoveries.find(recoveryId).orElseThrow(() -> new RefusedException(Refusal.UNKNOWN));
    StoredFile file = uploads.file(recovery.applicationId(), recoveryId, fileId, kind, content);
    if (unitOfWork.execute(() -> uploads.stored(file))) {
      return unitOfWork.execute(() -> files.find(fileId).orElseThrow());
    }
    if (!"STARTED".equals(recovery.status())) {
      throw new RefusedException(Refusal.NOT_TAKING);
    }
    if (!recovery.consentRecorded()) {
      throw new RefusedException(Refusal.NO_CONSENT);
    }
    StoredFile recorded = unitOfWork.execute(() -> record(recoveryId, file));
    return uploads.keep(recorded, content, List.of(kind.name(), "RECOVERY"));
  }

  @Override
  public List<StoredFile> files(UUID recoveryId) {
    return unitOfWork.execute(() -> files.ofRecovery(recoveryId));
  }

  private StoredFile record(UUID recoveryId, StoredFile file) {
    if (files.ofRecovery(recoveryId).size() >= MOST_FILES) {
      throw new RefusedException(Refusal.TOO_MANY);
    }
    return uploads.record(file);
  }
}
