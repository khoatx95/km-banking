package com.kbi.identity.adapter.in.web;

import java.util.UUID;

/** The customer of a confirmed number. */
record VerificationResponse(UUID subjectId) {}
