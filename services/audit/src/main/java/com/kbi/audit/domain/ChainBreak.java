package com.kbi.audit.domain;

/** The first position at which the log differs from what was recorded. */
public record ChainBreak(long position, String reason) {}
