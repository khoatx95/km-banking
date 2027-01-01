package com.kbi.review.adapter.in.web;

import jakarta.validation.constraints.NotNull;

/** The answer of the second reviewer. */
record ConfirmationBody(@NotNull Boolean agreed) {}
