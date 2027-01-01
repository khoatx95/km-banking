package com.kbi.screening.adapter.in.web;

import com.kbi.screening.domain.BlocklistImport;
import java.util.UUID;

/** An import and whether it is in force; it names nobody who is listed. */
record ImportResponse(UUID importId, long version, boolean approved) {
  static ImportResponse of(BlocklistImport imported) {
    return new ImportResponse(
        imported.importId(), imported.version(), imported.approvedBy() != null);
  }
}
