package com.kbi.audit.application.port.out;

import com.kbi.audit.domain.DailySignature;
import java.time.LocalDate;
import java.util.List;

/** Signatures kept outside the database; a file is created once and never changed. */
public interface SignatureStore {
  /** Whether this day is signed. */
  boolean exists(LocalDate date);

  /** Stores a signature that does not exist yet. */
  void create(DailySignature signature);

  /** All signatures, oldest first. */
  List<DailySignature> all();
}
