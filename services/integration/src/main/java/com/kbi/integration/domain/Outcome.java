package com.kbi.integration.domain;

/** What every operation answers, whatever the provider sends (PRD-002 Results). */
public enum Outcome {
  SUCCEEDED,
  DECLINED,
  INVALID_REQUEST,
  UNAVAILABLE,
  OUTCOME_UNKNOWN
}
