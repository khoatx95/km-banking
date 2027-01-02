package com.kbi.identity;

import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.MessageDigest;
import java.security.Signature;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECPoint;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import tools.jackson.dataformat.cbor.CBORMapper;

/** A device with its key in secure hardware and its passkey authenticator, as a phone has them. */
final class Phone {
  private final KeyPair device = Settings.ecKey();
  private final KeyPair passkey = Settings.ecKey();
  private final byte[] credentialId = UUID.randomUUID().toString().getBytes(StandardCharsets.UTF_8);

  String deviceKey() {
    return Base64.getEncoder().encodeToString(device.getPublic().getEncoded());
  }

  /** The signature of the device key over the bytes of the challenge. */
  String sign(String challenge) {
    try {
      Signature signature = Signature.getInstance("SHA256withECDSA");
      signature.initSign(device.getPrivate());
      signature.update(Base64.getUrlDecoder().decode(challenge));
      return Base64.getEncoder().encodeToString(signature.sign());
    } catch (GeneralSecurityException impossible) {
      throw new IllegalStateException(impossible);
    }
  }

  /** The signature of the device key over a text. */
  String signText(String text) {
    return sign(
        Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString(text.getBytes(StandardCharsets.UTF_8)));
  }

  /** The registration response of the authenticator, with user verification or without it. */
  String register(String challenge, String origin, boolean userVerified) {
    Base64.Encoder url = Base64.getUrlEncoder().withoutPadding();
    final String client =
        "{\"type\":\"webauthn.create\",\"challenge\":\""
            + challenge
            + "\",\"origin\":\""
            + origin
            + "\"}";
    Map<String, Object> attestation = new LinkedHashMap<>();
    attestation.put("fmt", "none");
    attestation.put("attStmt", Map.of());
    attestation.put("authData", authenticatorData(userVerified));
    String id = url.encodeToString(credentialId);
    return "{\"id\":\""
        + id
        + "\",\"rawId\":\""
        + id
        + "\",\"type\":\"public-key\",\"clientExtensionResults\":{},\"response\":{"
        + "\"clientDataJSON\":\""
        + url.encodeToString(client.getBytes(StandardCharsets.UTF_8))
        + "\",\"attestationObject\":\""
        + url.encodeToString(CBOR.writeValueAsBytes(attestation))
        + "\"}}";
  }

  /** The authentication response of the authenticator over the challenge. */
  String authenticate(String challenge, String origin, boolean userVerified, int counter) {
    Base64.Encoder url = Base64.getUrlEncoder().withoutPadding();
    final byte[] client =
        ("{\"type\":\"webauthn.get\",\"challenge\":\""
                + challenge
                + "\",\"origin\":\""
                + origin
                + "\"}")
            .getBytes(StandardCharsets.UTF_8);
    // Flags: user present and user verified.
    ByteBuffer data = ByteBuffer.allocate(37);
    data.put(sha256(Settings.RP_ID));
    data.put((byte) (userVerified ? 0x05 : 0x01));
    data.putInt(counter);
    String id = url.encodeToString(credentialId);
    return "{\"id\":\""
        + id
        + "\",\"rawId\":\""
        + id
        + "\",\"type\":\"public-key\",\"clientExtensionResults\":{},\"response\":{"
        + "\"clientDataJSON\":\""
        + url.encodeToString(client)
        + "\",\"authenticatorData\":\""
        + url.encodeToString(data.array())
        + "\",\"signature\":\""
        + url.encodeToString(signed(data.array(), client))
        + "\"}}";
  }

  private byte[] signed(byte[] data, byte[] client) {
    try {
      Signature signature = Signature.getInstance("SHA256withECDSA");
      signature.initSign(passkey.getPrivate());
      signature.update(data);
      signature.update(MessageDigest.getInstance("SHA-256").digest(client));
      return signature.sign();
    } catch (GeneralSecurityException impossible) {
      throw new IllegalStateException(impossible);
    }
  }

  private byte[] authenticatorData(boolean userVerified) {
    ECPoint point = ((ECPublicKey) passkey.getPublic()).getW();
    Map<Integer, Object> key = new LinkedHashMap<>();
    key.put(1, 2);
    key.put(3, -7);
    key.put(-1, 1);
    key.put(-2, thirtyTwo(point.getAffineX()));
    key.put(-3, thirtyTwo(point.getAffineY()));
    byte[] cose = CBOR.writeValueAsBytes(key);
    ByteBuffer data = ByteBuffer.allocate(37 + 18 + credentialId.length + cose.length);
    data.put(sha256(Settings.RP_ID));
    // Flags: user present, user verified, attested credential data included.
    data.put((byte) (userVerified ? 0x45 : 0x41));
    data.putInt(0);
    data.put(new byte[16]);
    data.putShort((short) credentialId.length);
    data.put(credentialId);
    data.put(cose);
    return data.array();
  }

  private static final CBORMapper CBOR = CBORMapper.builder().build();

  private static byte[] thirtyTwo(BigInteger number) {
    byte[] bytes = number.toByteArray();
    byte[] fixed = new byte[32];
    int length = Math.min(bytes.length, 32);
    System.arraycopy(bytes, bytes.length - length, fixed, 32 - length, length);
    return fixed;
  }

  private static byte[] sha256(String text) {
    try {
      return MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
    } catch (GeneralSecurityException impossible) {
      throw new IllegalStateException(impossible);
    }
  }
}
