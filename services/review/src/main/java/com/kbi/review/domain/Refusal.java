package com.kbi.review.domain;

/** Why a request is refused. */
public enum Refusal {
  /** There is nothing under that identifier. */
  UNKNOWN,
  /** The request names data that does not fit, such as a reason of another outcome. */
  UNREADABLE,
  /** Another service or the database cannot be used now. */
  UNAVAILABLE,
  /** Another reviewer holds the case. */
  ASSIGNED_TO_ANOTHER,
  /** The reviewer does not hold the case. */
  NOT_ASSIGNED,
  /** One person cannot both propose and confirm (PRD-001 FR-033). */
  SAME_PERSON,
  /** The case is not in a state that allows this. */
  WRONG_STATE
}
