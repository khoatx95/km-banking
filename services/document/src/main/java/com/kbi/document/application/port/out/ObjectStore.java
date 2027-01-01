package com.kbi.document.application.port.out;

/** Whole objects under a key; only the document service can reach them (PRD-003 FR-012). */
public interface ObjectStore {
  /** Stores or replaces the object. */
  void put(String key, byte[] content);

  /** The object. */
  byte[] get(String key);

  /** Removes the object; one that is not there counts as removed. */
  void delete(String key);
}
