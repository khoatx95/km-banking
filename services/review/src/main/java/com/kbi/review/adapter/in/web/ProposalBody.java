package com.kbi.review.adapter.in.web;

import com.kbi.review.domain.Outcome;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** The outcome one reviewer proposes, with its reason. */
record ProposalBody(
    @NotNull Outcome outcome, @NotNull @Pattern(regexp = "^[a-z-]{1,40}$") String reason) {}
