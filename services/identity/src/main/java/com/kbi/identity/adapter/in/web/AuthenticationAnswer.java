package com.kbi.identity.adapter.in.web;

/** Whether the authentication was accepted; no reason and no token (PRD-005 FR-022). */
record AuthenticationAnswer(String outcome) {}
