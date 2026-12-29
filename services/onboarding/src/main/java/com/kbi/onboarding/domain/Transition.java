package com.kbi.onboarding.domain;

/** One change of status. */
public record Transition(ApplicationStatus from, WorkflowEvent event, ApplicationStatus to) {}
