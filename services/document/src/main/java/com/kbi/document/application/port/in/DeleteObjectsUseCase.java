package com.kbi.document.application.port.in;

/** Removes from the object store what an erasure left there. */
public interface DeleteObjectsUseCase {
  /** Deletes the objects that wait for it; returns how many were deleted. */
  int deletePending();
}
