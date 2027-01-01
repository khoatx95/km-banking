package com.kbi.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The columns with identity data (PRD-003 FR-004). */
class EncryptionIT extends Stack {

  private byte[] payload(String database, UUID application, int version) {
    return owner(database)
        .sql(
            "select payload from customer_data_version where application_id = :id"
                + " and version_number = :version")
        .param("id", application)
        .param("version", version)
        .query(byte[].class)
        .single();
  }

  @Test
  @Tag("DATA-03")
  @Tag("DB-010")
  void identityValuesAreUnreadableInTheDatabaseAndReadableThroughTheService() {
    UUID application = withData();

    byte[] stored = payload("application", application, 1);
    String text = new String(stored, StandardCharsets.ISO_8859_1);

    assertThat(text).doesNotContain("Nguyen").doesNotContain("example").doesNotContain("fullName");
    assertThat(ByteBuffer.wrap(stored).getInt()).isEqualTo(1);
    assertThat(data(application).json().get("values").get("fullName").get("value").asString())
        .isEqualTo("Nguyen Van A");
    assertThat(
            owner()
                .sql(
                    "select fingerprint from request_key where application_id = :id"
                        + " and idempotency_key = 'data-1'")
                .param("id", application)
                .query(String.class)
                .single())
        .matches("[0-9a-f]{64}")
        .doesNotContain("Nguyen");
  }

  @Test
  @Tag("DATA-07")
  @Tag("ERR-003")
  @Tag("ERR-004")
  @Tag("ERR-005")
  void changedCiphertextIsRefusedWithoutTellingWhy() {
    UUID application = withData();
    byte[] stored = payload("application", application, 1);
    stored[stored.length - 1] ^= 1;
    owner()
        .sql("update customer_data_version set payload = :payload where application_id = :id")
        .param("payload", stored)
        .param("id", application)
        .update();

    var answer = data(application);

    assertThat(answer.status()).isEqualTo(500);
    assertThat(answer.header("Content-Type")).startsWith("application/problem+json");
    assertThat(answer.body())
        .doesNotContain("Exception")
        .doesNotContain("AEAD")
        .doesNotContain("Tag")
        .doesNotContain("com.kbi")
        .doesNotContain("Nguyen");
    assertThat(audited(application)).doesNotContain("customer-data-read");
  }

  @Test
  @Tag("DATA-07")
  void ciphertextCannotBeMovedToAnotherApplication() {
    UUID source = withData();
    UUID target = withData();
    owner()
        .sql(
            "update customer_data_version set payload = (select payload from"
                + " customer_data_version where application_id = :source) where application_id ="
                + " :target")
        .param("source", source)
        .param("target", target)
        .update();

    assertThat(data(target).status()).isEqualTo(500);
  }

  @Test
  @Tag("DATA-06")
  void newKeyWritesNewValuesAndOldOnesStayReadable() {
    var settings = Instances.settings("application_rotation");
    UUID application = UUID.randomUUID();
    try (var instance = Instances.start(settings)) {
      var api = new Api(Instances.port(instance));
      write(api, application, "{\"fullName\":\"Old Key\"}", "1");
    }
    settings.put("application.encryption.keys.[2]", Settings.KEY_TWO);
    settings.put("application.encryption.active-version", "2");
    try (var instance = Instances.start(settings)) {
      var api = new Api(Instances.port(instance));
      var old = api.get(path(application, "data"), onboarding());
      assertThat(old.json().get("values").get("fullName").get("value").asString())
          .isEqualTo("Old Key");
      write(api, application, "{\"fullName\":\"New Key\"}", "2");

      assertThat(
              api.get(path(application, "data"), onboarding())
                  .json()
                  .get("values")
                  .get("fullName")
                  .get("value")
                  .asString())
          .isEqualTo("New Key");
    }

    assertThat(ByteBuffer.wrap(payload("application_rotation", application, 1)).getInt())
        .isEqualTo(1);
    assertThat(ByteBuffer.wrap(payload("application_rotation", application, 2)).getInt())
        .isEqualTo(2);
  }

  private static void write(Api api, UUID application, String values, String key) {
    api.keyed(
        path(application, "consents"), onboarding(), "c" + key, consentBody(PROCESSING, "v1"));
    var written =
        api.keyed(
            path(application, "data-versions"),
            onboarding(),
            "d" + key,
            changeBody("CUSTOMER", values));
    assertThat(written.status()).isEqualTo(201);
  }
}
