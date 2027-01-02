package com.kbi.document.domain;

/** Why a request is not done. */
public enum Refusal {
  /** No such file, grant or application. */
  UNKNOWN,
  /** The customer has not consented to what the upload needs. */
  NO_CONSENT,
  /** The application has ended. */
  CLOSED,
  /** The recovery is not waiting for files. */
  NOT_TAKING,
  /** The application already holds as many files as it may. */
  TOO_MANY,
  /** The ID of the file names another content. */
  OTHER_CONTENT,
  /** The content is not a file of the kind, or is too large. */
  BAD_CONTENT,
  /** As many files are being read as the service can hold at once. */
  BUSY,
  /** Another service or a store could not be used. */
  UNAVAILABLE
}
