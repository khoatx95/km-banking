package com.kbi.document.application.service;

import com.kbi.document.application.port.in.DeleteObjectsUseCase;
import com.kbi.document.application.port.out.ObjectStore;
import com.kbi.document.application.port.out.PendingDeletions;
import com.kbi.document.application.port.out.UnitOfWork;
import java.util.List;

/** Deletes the objects of erased applications. Their data key is already gone. */
public class DeletionService implements DeleteObjectsUseCase {
  private static final int BATCH = 200;

  private final UnitOfWork unitOfWork;
  private final PendingDeletions pending;
  private final ObjectStore objects;

  /** Creates the deletion service from its collaborators. */
  public DeletionService(UnitOfWork unitOfWork, PendingDeletions pending, ObjectStore objects) {
    this.unitOfWork = unitOfWork;
    this.pending = pending;
    this.objects = objects;
  }

  @Override
  public int deletePending() {
    int deleted = 0;
    List<String> keys;
    do {
      keys = unitOfWork.execute(() -> pending.next(BATCH));
      for (String key : keys) {
        objects.delete(key);
        unitOfWork.execute(() -> {
          pending.done(key);
          return true;
        });
        deleted++;
      }
    } while (keys.size() == BATCH);
    return deleted;
  }
}
