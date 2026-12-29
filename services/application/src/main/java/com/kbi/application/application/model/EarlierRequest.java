package com.kbi.application.application.model;

/** A request already made with a key: its fingerprint, and the record it produced or found. */
public record EarlierRequest(String fingerprint, String result) {}
