package com.kbi.application.application.port.out;

import com.kbi.application.application.model.DataVersion;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Stored versions of customer data, encrypted; they are only added. */
public interface CustomerDataRepository {
  /** The newest version. */
  Optional<DataVersion> latest(UUID applicationId);

  /** The version with the number. */
  Optional<DataVersion> find(UUID applicationId, int version);

  /** At most {@code limit} versions after {@code version}, oldest first. */
  List<DataVersion> after(UUID applicationId, int version, int limit);

  /** Stores the version. */
  void add(DataVersion version);
}
