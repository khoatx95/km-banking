package com.kbi.identity.bootstrap;

import com.kbi.identity.adapter.out.crypto.JwsSigner;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.Map;

/** ES256 with a key on P-256, and the public key that the services check the tokens with. */
class Es256Signer implements JwsSigner {
  private final ECKey key;

  /**
   * Creates the signer.
   *
   * @param privateKey Base64 of the PKCS#8 private key on P-256
   * @param publicKey Base64 of the SubjectPublicKeyInfo of the same key
   */
  Es256Signer(String privateKey, String publicKey) {
    try {
      KeyFactory factory = KeyFactory.getInstance("EC");
      var decoder = Base64.getDecoder();
      var signing =
          (ECPrivateKey)
              factory.generatePrivate(new PKCS8EncodedKeySpec(decoder.decode(privateKey)));
      var checking =
          (ECPublicKey) factory.generatePublic(new X509EncodedKeySpec(decoder.decode(publicKey)));
      this.key =
          new ECKey.Builder(Curve.P_256, checking)
              .privateKey(signing)
              .keyIDFromThumbprint()
              .build();
    } catch (GeneralSecurityException | JOSEException | ClassCastException broken) {
      throw new IllegalStateException("the step token key cannot be read", broken);
    }
  }

  @Override
  public String sign(Map<String, Object> claims) {
    var builder = new JWTClaimsSet.Builder();
    // The JWT library writes times as seconds only from dates.
    claims.forEach((name, value) ->
        builder.claim(name, value instanceof Instant instant ? Date.from(instant) : value));
    var token =
        new SignedJWT(
            new JWSHeader.Builder(JWSAlgorithm.ES256).keyID(key.getKeyID()).build(),
            builder.build());
    try {
      token.sign(new ECDSASigner(key));
    } catch (JOSEException broken) {
      throw new IllegalStateException("a step token cannot be signed", broken);
    }
    return token.serialize();
  }

  @Override
  public Map<String, Object> publicKeys() {
    return new JWKSet(key.toPublicJWK()).toJSONObject();
  }
}
