package com.kbi.identity.adapter.out.crypto;

import com.kbi.identity.application.port.out.PasskeyCeremony;
import com.kbi.identity.domain.Passkey;
import com.webauthn4j.WebAuthnManager;
import com.webauthn4j.converter.AttestedCredentialDataConverter;
import com.webauthn4j.converter.exception.DataConversionException;
import com.webauthn4j.converter.util.ObjectConverter;
import com.webauthn4j.credential.CredentialRecord;
import com.webauthn4j.credential.CredentialRecordImpl;
import com.webauthn4j.data.AuthenticationData;
import com.webauthn4j.data.AuthenticationParameters;
import com.webauthn4j.data.PublicKeyCredentialParameters;
import com.webauthn4j.data.PublicKeyCredentialType;
import com.webauthn4j.data.RegistrationData;
import com.webauthn4j.data.RegistrationParameters;
import com.webauthn4j.data.attestation.statement.COSEAlgorithmIdentifier;
import com.webauthn4j.data.attestation.statement.NoneAttestationStatement;
import com.webauthn4j.data.client.Origin;
import com.webauthn4j.data.client.challenge.DefaultChallenge;
import com.webauthn4j.server.ServerProperty;
import com.webauthn4j.verifier.exception.VerificationException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.stream.Collectors;
import tools.jackson.databind.json.JsonMapper;

/**
 * The registration and authentication ceremonies, checked by WebAuthn4J: origin, challenge, user
 * verification and signature.
 */
public class WebAuthnCeremony implements PasskeyCeremony {
  private final RelyingParty party;
  private final JsonMapper json;
  private final WebAuthnManager manager = WebAuthnManager.createNonStrictWebAuthnManager();
  private final AttestedCredentialDataConverter credentials =
      new AttestedCredentialDataConverter(new ObjectConverter());

  /**
   * Who asks for the passkey.
   *
   * @param id the domain the passkey belongs to
   * @param origins the origins the app answers from
   */
  public record RelyingParty(String id, List<String> origins) {
    /** Keeps an unchangeable copy of the origins. */
    public RelyingParty {
      origins = List.copyOf(origins);
    }
  }

  /** Creates the ceremony from its collaborators. */
  public WebAuthnCeremony(RelyingParty party, JsonMapper json) {
    this.party = party;
    this.json = json;
  }

  @Override
  public String options(UUID subjectId, String challenge) {
    String user =
        Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString(subjectId.toString().getBytes(StandardCharsets.UTF_8));
    return json.writeValueAsString(
        Map.of(
            "challenge", challenge,
            "rp", Map.of("id", party.id(), "name", "KBI"),
            "user", Map.of("id", user, "name", subjectId.toString(), "displayName", "Customer"),
            "pubKeyCredParams", List.of(Map.of("type", "public-key", "alg", -7)),
            "authenticatorSelection",
                Map.of("userVerification", "required", "residentKey", "required"),
            "attestation", "none",
            "timeout", 300_000));
  }

  @Override
  public Optional<Passkey> verify(String credential, String challenge) {
    try {
      RegistrationData data = manager.parseRegistrationResponseJSON(credential);
      manager.verify(data, parameters(challenge));
      var authenticator =
          Objects.requireNonNull(data.getAttestationObject()).getAuthenticatorData();
      var attested = Objects.requireNonNull(authenticator.getAttestedCredentialData());
      var encoder = Base64.getUrlEncoder().withoutPadding();
      return Optional.of(
          new Passkey(
              encoder.encodeToString(attested.getCredentialId()),
              encoder.encodeToString(credentials.convert(attested)),
              authenticator.getSignCount()));
    } catch (DataConversionException
        | VerificationException
        | IllegalArgumentException
        | NullPointerException refused) {
      return Optional.empty();
    }
  }

  @Override
  public OptionalLong authenticated(Passkey passkey, String assertion, String challenge) {
    try {
      AuthenticationData data = manager.parseAuthenticationResponseJSON(assertion);
      // User verification and user presence are both required.
      var expected =
          new AuthenticationParameters(
              server(challenge),
              record(passkey),
              List.of(Base64.getUrlDecoder().decode(passkey.credentialId())),
              true,
              true);
      manager.verify(data, expected);
      var authenticator = Objects.requireNonNull(data.getAuthenticatorData());
      return OptionalLong.of(authenticator.getSignCount());
    } catch (DataConversionException
        | VerificationException
        | IllegalArgumentException
        | NullPointerException refused) {
      return OptionalLong.empty();
    }
  }

  private CredentialRecord record(Passkey passkey) {
    return new CredentialRecordImpl(
        new NoneAttestationStatement(),
        null,
        null,
        null,
        passkey.signCount(),
        credentials.convert(Base64.getUrlDecoder().decode(passkey.publicKey())),
        null,
        null,
        null,
        null);
  }

  private ServerProperty server(String challenge) {
    return ServerProperty.builder()
        .origins(party.origins().stream().map(Origin::new).collect(Collectors.toSet()))
        .rpId(party.id())
        .challenge(new DefaultChallenge(Base64.getUrlDecoder().decode(challenge)))
        .build();
  }

  private RegistrationParameters parameters(String challenge) {
    var accepted =
        List.of(
            new PublicKeyCredentialParameters(
                PublicKeyCredentialType.PUBLIC_KEY, COSEAlgorithmIdentifier.ES256));
    // User verification and user presence are both required.
    return new RegistrationParameters(server(challenge), accepted, true, true);
  }
}
