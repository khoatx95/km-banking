package com.kbi.audit.domain;

/** What is asked: place or lift, why, and the number of the case outside this system. */
public record HoldTerms(HoldChange change, HoldReason reason, String caseReference) {}
