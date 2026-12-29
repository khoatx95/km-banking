package com.kbi.identity.adapter.out.crypto;

import com.kbi.identity.application.port.out.OneTimeSecrets;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Random codes and challenges; hashes with a key held outside the database. */
public class HmacSecrets implements OneTimeSecrets {
  private static final String ALGORITHM = "HmacSHA256";

  private final SecretKeySpec key;
  private final SecureRandom random = new SecureRandom();

  /** Creates the secrets from the Base64 of the hash key. */
  public HmacSecrets(String base64Key) {
    byte[] bytes = Base64.getDecoder().decode(base64Key);
    if (bytes.length < 32) {
      throw new IllegalArgumentException("the hash key is shorter than 32 bytes");
    }
    this.key = new SecretKeySpec(bytes, ALGORITHM);
  }

  @Override
  public String code() {
    return String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000));
  }

  @Override
  public String challenge() {
    byte[] bytes = new byte[32];
    random.nextBytes(bytes);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  }

  @Override
  public String hash(String value) {
    try {
      Mac mac = Mac.getInstance(ALGORITHM);
      mac.init(key);
      return HexFormat.of().formatHex(mac.doFinal(value.getBytes(StandardCharsets.UTF_8)));
    } catch (GeneralSecurityException impossible) {
      throw new IllegalStateException("HMAC-SHA-256 is not available", impossible);
    }
  }
}
