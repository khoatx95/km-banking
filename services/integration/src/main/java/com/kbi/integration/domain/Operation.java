package com.kbi.integration.domain;

import java.time.Duration;
import java.util.Set;

/**
 * The operations of the adapters with their callers and limits, as PRD-002 lists them. An operation
 * that is not safe to repeat has one attempt.
 */
public enum Operation {
  VERIFY_CHIP(Adapter.NATIONAL_ID, "verify-chip", true, 5, 3, 12, 40, "ekyc"),
  READ_IDENTITY(Adapter.NATIONAL_ID, "read-identity", true, 5, 3, 12, 40, "ekyc"),
  EXTRACT_TEXT(Adapter.EKYC_VENDOR, "extract-text", true, 10, 2, 22, 60, "ekyc"),
  MATCH_FACES(Adapter.EKYC_VENDOR, "match-faces", true, 10, 2, 22, 60, "ekyc"),
  DETECT_ATTACK(Adapter.EKYC_VENDOR, "detect-attack", true, 10, 2, 22, 60, "ekyc"),
  SEARCH_WATCHLISTS(Adapter.WATCHLIST, "search-watchlists", true, 3, 3, 10, 30, "screening"),
  CHECK_SIM_OWNER(Adapter.TELCO, "check-sim-owner", true, 3, 3, 10, 30, "identity"),
  SEND_SMS(Adapter.TELCO, "send-sms", false, 5, 1, 5, 40, "identity notification"),
  SEND_PUSH(Adapter.PUSH, "send-push", true, 3, 3, 10, 30, "notification"),
  SEND_EMAIL(Adapter.EMAIL, "send-email", false, 10, 1, 10, 40, "notification"),
  FIND_CUSTOMER(
      Adapter.CORE_BANKING, "find-customer", true, 3, 3, 10, 30, "screening provisioning"),
  FIND_BY_REFERENCE(Adapter.CORE_BANKING, "find-by-reference", true, 3, 3, 10, 30, "provisioning"),
  CREATE_CUSTOMER(Adapter.CORE_BANKING, "create-customer", false, 15, 1, 15, 40, "provisioning"),
  CREATE_ACCOUNT(Adapter.CORE_BANKING, "create-account", false, 15, 1, 15, 40, "provisioning"),
  CLOSE_RECORDS(Adapter.CORE_BANKING, "close-records", false, 15, 1, 15, 40, "provisioning"),
  // The providers of release 0.1.0 give no idempotency key, so a signing is not repeated.
  START_SIGNING(Adapter.E_SIGNATURE, "start-signing", false, 10, 1, 10, 40, "document"),
  GET_EVIDENCE(Adapter.E_SIGNATURE, "get-evidence", true, 10, 1, 10, 40, "document");

  private final Adapter adapter;
  private final String id;
  private final boolean safeToRepeat;
  private final Duration attemptLimit;
  private final int attempts;
  private final Duration totalLimit;
  private final int concurrency;
  private final String callers;

  Operation(
      Adapter adapter,
      String id,
      boolean safe,
      int attemptSeconds,
      int attempts,
      int totalSeconds,
      int concurrency,
      String callers) {
    this.adapter = adapter;
    this.id = id;
    this.safeToRepeat = safe;
    this.attemptLimit = Duration.ofSeconds(attemptSeconds);
    this.attempts = attempts;
    this.totalLimit = Duration.ofSeconds(totalSeconds);
    this.concurrency = concurrency;
    this.callers = callers;
  }

  /** The adapter that performs it. */
  public Adapter adapter() {
    return adapter;
  }

  /** The name used in settings, metrics and provider paths. */
  public String id() {
    return id;
  }

  /** Whether the request may be sent again when its outcome is not known. */
  public boolean safeToRepeat() {
    return safeToRepeat;
  }

  /** The limits of PRD-002, and the concurrency limit of SAD-002. */
  public Limits limits() {
    return new Limits(attemptLimit, attempts, totalLimit, concurrency);
  }

  /** The services that may call it. */
  public Set<String> callers() {
    return Set.of(callers.split(" "));
  }
}
