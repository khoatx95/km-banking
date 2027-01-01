package com.kbi.application.application.port.in;

import com.kbi.application.application.model.DataVersion;
import com.kbi.application.application.model.Page;
import com.kbi.application.application.model.Recorded;
import com.kbi.application.domain.DataSource;
import com.kbi.application.domain.Field;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Changing and reading customer data (PRD-001 FR-013, FR-015). */
public interface CustomerDataUseCase {
  /** Adds a version when a value changes. */
  Recorded<DataVersion> change(
      UUID applicationId,
      DataSource source,
      Map<Field, String> changes,
      String caller,
      String idempotencyKey);

  /** The newest version; the read is audited. */
  DataVersion current(UUID applicationId, String reader);

  /** The versions, oldest first; the read is audited. */
  Page<DataVersion> versions(UUID applicationId, @Nullable String cursor, int limit, String reader);
}
