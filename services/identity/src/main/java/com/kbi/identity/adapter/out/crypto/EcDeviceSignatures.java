package com.kbi.identity.adapter.out.crypto;

import com.kbi.identity.application.port.out.DeviceSignatures;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.Signature;
import java.security.interfaces.ECPublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.Optional;

/** ECDSA with SHA-256 on P-256, the curve of the secure hardware of phones. */
public class EcDeviceSignatures implements DeviceSignatures {
  private static final int FIELD_BITS = 256;

  @Override
  public boolean isKey(String deviceKey) {
    return key(deviceKey).isPresent();
  }

  @Override
  public boolean verifyText(String deviceKey, String text, String signature) {
    String encoded =
        Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString(text.getBytes(StandardCharsets.UTF_8));
    return verify(deviceKey, encoded, signature);
  }

  @Override
  public boolean verify(String deviceKey, String challenge, String signature) {
    Optional<ECPublicKey> key = key(deviceKey);
    if (key.isEmpty()) {
      return false;
    }
    try {
      Signature check = Signature.getInstance("SHA256withECDSA");
      check.initVerify(key.get());
      check.update(Base64.getUrlDecoder().decode(challenge));
      return check.verify(Base64.getDecoder().decode(signature));
    } catch (GeneralSecurityException | IllegalArgumentException refused) {
      return false;
    }
  }

  private static Optional<ECPublicKey> key(String deviceKey) {
    try {
      var spec = new X509EncodedKeySpec(Base64.getDecoder().decode(deviceKey));
      return KeyFactory.getInstance("EC").generatePublic(spec) instanceof ECPublicKey ec
              && ec.getParams().getCurve().getField().getFieldSize() == FIELD_BITS
          ? Optional.of(ec)
          : Optional.empty();
    } catch (GeneralSecurityException | IllegalArgumentException refused) {
      return Optional.empty();
    }
  }
}
