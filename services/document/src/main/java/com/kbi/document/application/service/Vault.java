package com.kbi.document.application.service;

import com.kbi.document.application.model.DataKey;
import com.kbi.document.application.model.StoredObject;
import com.kbi.document.application.port.out.ApplicationKeys;
import com.kbi.document.application.port.out.FileCipher;
import com.kbi.document.application.port.out.Files;
import com.kbi.document.application.port.out.KeyService;
import com.kbi.document.application.port.out.ObjectStore;
import com.kbi.document.application.port.out.UnitOfWork;
import com.kbi.document.domain.StoredFile;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;

/**
 * The content of the files: encrypted with the data key of the application before it reaches the
 * object store, and checked against its digest before the first byte is given out (SAD-003 Files).
 */
public class Vault {
  private final UnitOfWork unitOfWork;
  private final ApplicationKeys keys;
  private final KeyService keyService;
  private final FileCipher cipher;
  private final ObjectStore objects;
  private final Files files;

  /** Creates the vault from its collaborators. */
  public Vault(
      UnitOfWork unitOfWork,
      ApplicationKeys keys,
      KeyService keyService,
      FileCipher cipher,
      ObjectStore objects,
      Files files) {
    this.unitOfWork = unitOfWork;
    this.keys = keys;
    this.keyService = keyService;
    this.cipher = cipher;
    this.objects = objects;
    this.files = files;
  }

  /** The SHA-256 of the content, in hexadecimal. */
  static String digest(byte[] content) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
    } catch (NoSuchAlgorithmException impossible) {
      throw new IllegalStateException("SHA-256 is not available", impossible);
    }
  }

  /** Encrypts the content into a new object, so that no upload ever replaces another's. */
  StoredObject store(StoredFile file, byte[] content) {
    byte[] key = key(file.applicationId());
    byte[] encrypted = cipher.encrypt(key, context(file), content);
    String object = "applications/" + file.applicationId() + "/files/" + UUID.randomUUID();
    objects.put(object, encrypted);
    return new StoredObject(object, digest(encrypted));
  }

  byte[] open(StoredFile file) {
    byte[] key = key(file.applicationId());
    String object = unitOfWork.execute(() -> files.objectKey(file.fileId())).orElseThrow();
    byte[] content = cipher.decrypt(key, context(file), objects.get(object));
    if (!digest(content).equals(file.digest())) {
      throw new IllegalStateException("the content of file " + file.fileId() + " has changed");
    }
    return content;
  }

  /** Binds the ciphertext to its place, so that it cannot be moved to another file. */
  private static String context(StoredFile file) {
    return file.applicationId() + "|" + file.fileId();
  }

  private byte[] key(UUID applicationId) {
    var wrapped = unitOfWork.execute(() -> keys.wrapped(applicationId));
    if (wrapped.isPresent()) {
      return keyService.unwrap(wrapped.get());
    }
    DataKey fresh = keyService.newKey();
    String kept = unitOfWork.execute(() -> keys.keep(applicationId, fresh.wrapped()));
    // Another upload of the application may have been first: its key counts.
    return kept.equals(fresh.wrapped()) ? fresh.plain() : keyService.unwrap(kept);
  }
}
