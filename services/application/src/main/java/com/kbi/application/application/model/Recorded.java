package com.kbi.application.application.model;

/**
 * The outcome of a change.
 *
 * @param value what is now on record
 * @param created whether this request added it, rather than finding it there
 * @param <T> the kind of record
 */
public record Recorded<T>(T value, boolean created) {}
