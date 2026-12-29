package com.kbi.document.application.port.out;

import java.util.List;

/** Objects of erased applications that the object store still holds. */
public interface PendingDeletions {
  /** The next keys to delete. */
  List<String> next(int limit);

  /** The object is gone. */
  void done(String key);
}
