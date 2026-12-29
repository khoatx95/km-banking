package com.kbi.identity;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** What is stored, and what stays true when requests arrive at the same time. */
class PersistenceIT extends Stack {
  private static <T> List<T> atOnce(int times, Supplier<T> request) {
    var asked = new ArrayList<CompletableFuture<T>>();
    for (int index = 0; index < times; index++) {
      asked.add(CompletableFuture.supplyAsync(request));
    }
    return asked.stream().map(CompletableFuture::join).toList();
  }

  private static long count(String table, String column, Object value) {
    return owner()
        .sql("select count(*) from " + table + " where " + column + " = :value")
        .param("value", value)
        .query(Long.class)
        .single();
  }

  @Test
  @Tag("CON-001")
  @Tag("CON-003")
  void wrongEntriesAtTheSameTimeAreAllCounted() {
    String number = newNumber();
    UUID verification = verificationId(sendCode(number));
    String code = codeSentTo(number, 1);
    String wrong = code.equals("000000") ? "000001" : "000000";

    var statuses = atOnce(5, () -> attempt(verification, wrong).status());

    assertThat(statuses).containsOnly(422);
    assertThat(attempt(verification, code).status()).isEqualTo(410);
  }

  @Test
  @Tag("CON-007")
  void devicesBoundAtTheSameTimeLeaveOneBinding() {
    UUID subject = verified(newNumber());
    UUID application = UUID.randomUUID();

    var statuses = atOnce(6, () -> bind(application, subject, new Phone().deviceKey()).status());

    assertThat(statuses).containsExactlyInAnyOrder(204, 409, 409, 409, 409, 409);
    assertThat(count("device_binding", "application_id", application)).isEqualTo(1);
    assertThat(events(application, "identity.audit-recorded.v1")).hasSize(1);
  }

  @Test
  @Tag("CON-007")
  void oneChallengeGivesOneToken() {
    Applicant applicant = applicant();
    var challenge = challenge(applicant.application()).json();
    String id = challenge.get("challengeId").asString();
    String signature = applicant.phone().sign(challenge.get("challenge").asString());

    var statuses = atOnce(5, () -> stepToken(applicant.application(), id, signature).status());

    assertThat(statuses).containsExactlyInAnyOrder(201, 410, 410, 410, 410);
  }

  @Test
  @Tag("DB-001")
  @Tag("DB-008")
  void theStoredRecordsBelongToTheCustomer() {
    Applicant applicant = registered();

    var row =
        owner()
            .sql(
                "select subject_id, device_binding.disabled, credential.state, sign_count from"
                    + " device_binding join credential using (application_id) join subject using"
                    + " (subject_id) where application_id = :id")
            .param("id", applicant.application())
            .query()
            .singleRow();

    assertThat(row.values()).containsExactly(applicant.subject(), false, "INACTIVE", 0L);
    assertThat(count("subject", "subject_id", applicant.subject())).isEqualTo(1);
  }

  @Test
  @Tag("DB-012")
  void writtenAndChangedRowsSayWhenAndByWhom() {
    Applicant applicant = registered();

    var verification =
        owner()
            .sql(
                "select created_at < updated_at, created_by, updated_by from phone_verification"
                    + " where subject_id = :subject")
            .param("subject", applicant.subject())
            .query()
            .singleRow();
    var credential =
        owner()
            .sql(
                "select created_at is not null, created_by, updated_by from credential where"
                    + " application_id = :id")
            .param("id", applicant.application())
            .query()
            .singleRow();

    assertThat(verification.values()).containsExactly(true, "identity", "identity");
    assertThat(credential.values()).containsExactly(true, "identity", "identity");
  }

  @Test
  @Tag("TX-008")
  void refusedRequestsKeepOnlyWhatTheRuleSays() {
    Applicant applicant = applicant();
    UUID application = applicant.application();
    String number = newNumber();
    UUID verification = verificationId(sendCode(number));
    String code = codeSentTo(number, 1);
    String wrong = code.equals("000000") ? "000001" : "000000";

    var conflict = bind(application, applicant.subject(), new Phone().deviceKey());
    var refused = attempt(verification, wrong);

    // A conflicting device changes nothing; a wrong code is refused and still counted.
    assertThat(conflict.status()).isEqualTo(409);
    assertThat(events(application, "identity.audit-recorded.v1")).hasSize(1);
    assertThat(refused.status()).isEqualTo(422);
    assertThat(
            owner()
                .sql("select failures from phone_verification where verification_id = :id")
                .param("id", verification)
                .query(Integer.class)
                .single())
        .isEqualTo(1);
  }
}
