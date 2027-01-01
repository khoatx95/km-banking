package com.kbi.onboarding.application.model;

/** The first response to a key, and the digest of the request that got it. */
public record EarlierStep(String fingerprint, ApplicationView response) {}
