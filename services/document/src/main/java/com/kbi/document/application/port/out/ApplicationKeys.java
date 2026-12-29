package com.kbi.document.application.port.out;

import java.util.Optional;
import java.util.UUID;

/** The wrapped data key of each application, and whether the application has ended. */
public interface ApplicationKeys {
  /** The wrapped key, when the application has one. */
  Optional<String> wrapped(UUID applicationId);

  /** Keeps the key, unless the application already has one; returns the one that counts. */
  String keep(UUID applicationId, String wrapped);

  /** Whether the application has ended. */
  boolean closed(UUID applicationId);

  /** Keeps whether the application has ended, unless a later status was applied. */
  void statusApplied(UUID applicationId, boolean closed, long sequence);
}
