package com.kbi.identity;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The phone numbers at rest: encrypted, bound to their row, readable after a new key. */
class EncryptionIT extends Stack {
  private static String cipher(String database, UUID subject) {
    return owner(database)
        .sql("select phone_cipher from subject where subject_id = :id")
        .param("id", subject)
        .query(String.class)
        .single();
  }

  private static void store(UUID subject, String cipher) {
    owner()
        .sql("update subject set phone_cipher = :cipher where subject_id = :id")
        .param("cipher", cipher)
        .param("id", subject)
        .update();
  }

  private Api.Answer contact(Api api, UUID application) {
    return api.get(path(application, "contact"), Settings.ISSUER.service("notification"));
  }

  @Test
  @Tag("DATA-03")
  void theNumberIsStoredOnlyEncrypted() {
    Applicant applicant = applicant();

    String stored = cipher("identity", applicant.subject());

    assertThat(stored).startsWith("1:").doesNotContain(applicant.number());
    assertThat(contact(api(), applicant.application()).json().get("phoneNumber").asString())
        .isEqualTo(applicant.number());
  }

  @Test
  @Tag("DATA-07")
  void changedCiphertextIsRefused() {
    Applicant applicant = applicant();
    String stored = cipher("identity", applicant.subject());
    byte[] bytes = Base64.getDecoder().decode(stored.substring(2));
    bytes[bytes.length - 1] ^= 1;
    store(applicant.subject(), "1:" + Base64.getEncoder().encodeToString(bytes));

    var answer = contact(api(), applicant.application());

    assertThat(answer.status()).isEqualTo(500);
    assertThat(answer.body()).doesNotContain("AEAD").doesNotContain("Tag");
  }

  @Test
  @Tag("DATA-07")
  void ciphertextCannotBeMovedToAnotherCustomer() {
    Applicant source = applicant();
    Applicant target = applicant();

    store(target.subject(), cipher("identity", source.subject()));

    assertThat(contact(api(), target.application()).status()).isEqualTo(500);
  }

  private static final String NOTIFICATION = Settings.ISSUER.service("notification");

  /** A customer verified and bound on the instance; returns the application. */
  private UUID boundOn(Api api, String number) {
    var sent = api.post("/v1/phone-verifications", onboarding(), numberBody(number));
    UUID verification = verificationId(sent);
    var entry = "{\"code\":\"" + codeSentTo(number, 1) + "\"}";
    assertThat(
            api.post("/v1/phone-verifications/" + verification + "/attempts", onboarding(), entry)
                .status())
        .isEqualTo(204);
    var subject = api.get("/v1/phone-verifications/" + verification, onboarding()).json();
    UUID application = UUID.randomUUID();
    var binding =
        "{\"subjectId\":\""
            + subject.get("subjectId").asString()
            + "\",\"deviceKey\":\""
            + new Phone().deviceKey()
            + "\"}";
    assertThat(
            api.send(
                    "PUT",
                    path(application, "device-binding"),
                    onboarding(),
                    binding,
                    "application/json")
                .status())
        .isEqualTo(204);
    return application;
  }

  private static String cipherOf(UUID application) {
    return owner("identity_rotation")
        .sql(
            "select phone_cipher from subject join device_binding using (subject_id) where"
                + " application_id = :id")
        .param("id", application)
        .query(String.class)
        .single();
  }

  @Test
  @Tag("DATA-06")
  void newKeyWritesNewValuesAndOldOnesStayReadable() {
    var settings = Instances.settings("identity_rotation");
    String number = newNumber();
    UUID old;
    try (var instance = Instances.start(settings)) {
      old = boundOn(new Api(Instances.port(instance)), number);
    }
    settings.put("identity.keys.column.[2]", Settings.randomKey());
    settings.put("identity.keys.column-version", "2");
    try (var instance = Instances.start(settings)) {
      var api = new Api(Instances.port(instance));

      var read = api.get(path(old, "contact"), NOTIFICATION);
      UUID fresh = boundOn(api, newNumber());

      assertThat(read.json().get("phoneNumber").asString()).isEqualTo(number);
      assertThat(cipherOf(old)).startsWith("1:");
      assertThat(cipherOf(fresh)).startsWith("2:");
    }
  }
}
