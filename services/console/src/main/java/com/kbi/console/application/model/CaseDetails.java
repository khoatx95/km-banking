package com.kbi.console.application.model;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A case with its findings.
 *
 * @param reviewCase the case
 * @param maskedIdentityNumber the identity number with most digits hidden
 * @param risk the decision of risk, if known
 * @param ekyc the card and face checks, if known
 * @param screening the list checks, if known
 * @param files the files that may be opened
 */
public record CaseDetails(
    CaseSummary reviewCase,
    String maskedIdentityNumber,
    Findings.@Nullable Risk risk,
    Findings.@Nullable Ekyc ekyc,
    Findings.@Nullable Screening screening,
    List<Findings.File> files) {
  /** Keeps an unchangeable copy of the files. */
  public CaseDetails {
    files = List.copyOf(files);
  }
}
