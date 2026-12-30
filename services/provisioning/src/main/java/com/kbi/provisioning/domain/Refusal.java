package com.kbi.provisioning.domain;

/** Why a request, or a call to another service, got nowhere. */
public enum Refusal {
  /** There is nothing under that identifier. */
  UNKNOWN,
  /** The data does not fit: another service, or the provider behind it, cannot take it. */
  UNREADABLE,
  /** Another service or the database cannot be used now, or gave no definite answer. */
  UNAVAILABLE,
  /** The core banking system refused. */
  DECLINED,
  /** The state does not allow this now. */
  WRONG_STATE
}
