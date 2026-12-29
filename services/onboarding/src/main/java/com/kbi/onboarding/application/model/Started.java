package com.kbi.onboarding.application.model;

/** The application of a start, and whether this request created it. */
public record Started(ApplicationView application, boolean created) {}
