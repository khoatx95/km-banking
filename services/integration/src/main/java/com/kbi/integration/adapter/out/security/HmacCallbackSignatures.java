package com.kbi.integration.adapter.out.security;

import com.kbi.integration.application.port.out.CallbackSignatures;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.jspecify.annotations.Nullable;

/** HMAC-SHA256 in hexadecimal, under the current or the next callback key. */
public class HmacCallbackSignatures implements CallbackSignatures {
  private static final String ALGORITHM = "HmacSHA256";

  private final List<SecretKeySpec> keys;

  /** Creates the check from the two key slots; without a current key nothing is accepted. */
  public HmacCallbackSignatures(@Nullable String current, @Nullable String next) {
    this.keys =
        java.util.stream.Stream.of(current, next)
            .filter(key -> key != null && !key.isBlank())
            .map(key -> new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), ALGORITHM))
            .toList();
  }

  @Override
  public boolean matches(byte[] signedContent, String signature) {
    if (!signature.matches("[0-9a-f]{64}")) {
      return false;
    }
    byte[] given = HexFormat.of().parseHex(signature);
    boolean matched = false;
    for (SecretKeySpec key : keys) {
      try {
        Mac mac = Mac.getInstance(ALGORITHM);
        mac.init(key);
        // Both keys are tried, in constant time, so that the time tells nothing.
        matched |= MessageDigest.isEqual(mac.doFinal(signedContent), given);
      } catch (GeneralSecurityException impossible) {
        throw new IllegalStateException("HMAC-SHA256 is not available", impossible);
      }
    }
    return matched;
  }
}
