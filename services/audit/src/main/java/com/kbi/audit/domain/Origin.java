package com.kbi.audit.domain;

/** The service that wrote an event and its number in that service's audit sequence. */
public record Origin(String service, long sequence) {}
