package com.kbi.document.application.model;

/**
 * An object in the object store.
 *
 * @param key where it is
 * @param digest the SHA-256 of its bytes, in hexadecimal
 */
public record StoredObject(String key, String digest) {}
