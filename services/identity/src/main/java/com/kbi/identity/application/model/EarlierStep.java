package com.kbi.identity.application.model;

/**
 * A step that was taken before.
 *
 * @param fingerprint keyed hash of the request
 * @param response the first response
 */
public record EarlierStep(String fingerprint, String response) {}
