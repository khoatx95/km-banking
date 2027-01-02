package com.kbi.document.application.port.out;

import com.kbi.document.application.model.StoredObject;
import com.kbi.document.domain.StoredFile;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The records of the files. */
public interface Files {
  /** Records the file, not yet stored, unless its ID is taken. */
  void add(StoredFile file);

  /** The record of the file, stored or not. */
  Optional<StoredFile> find(UUID fileId);

  /** Whether the content of the file is in the object store. */
  boolean stored(UUID fileId);

  /** Where the content of the file is; empty while the store does not hold it. */
  Optional<String> objectKey(UUID fileId);

  /**
   * Records the object that holds the content. When another upload of the file was first, returns
   * false and leaves this object for deletion.
   */
  boolean markStored(UUID fileId, StoredObject object);

  /** The stored files of the application, the latest first, without those of a recovery. */
  List<StoredFile> of(UUID applicationId);

  /** The stored files of the recovery, the latest first. */
  List<StoredFile> ofRecovery(UUID recoveryId);
}
