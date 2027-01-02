package com.kbi.ekyc.adapter.out.persistence;

import com.kbi.ekyc.application.port.out.Checks;
import com.kbi.ekyc.domain.EkycCheck;
import com.kbi.ekyc.domain.EkycPolicy;
import com.kbi.ekyc.domain.Outcome;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Checks and their captures in PostgreSQL. */
public class JdbcChecks implements Checks {
  private static final String COLUMNS =
      "select check_id, application_id, command_id, outcome, checked_at, policy_version,"
          + " reason_codes, chip_authentic, adult, citizen, face_score, attack_score,"
          + " text_confidence, model_versions, face_pass, face_review, attack_review,"
          + " attack_reject, text_threshold, recovery_id, onboarding_face_score,"
          + " onboarding_face_pass, onboarding_face_review from ekyc_check";

  private static final List<String> EVIDENCE =
      List.of(
          "authentic",
          "adult",
          "citizen",
          "face",
          "attack",
          "confidence",
          "models",
          "facepass",
          "facereview",
          "attackreview",
          "attackreject",
          "textthreshold",
          "onboardingface",
          "onboardingpass",
          "onboardingreview");

  private final JdbcClient jdbc;

  /** Creates the repository. */
  public JdbcChecks(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void save(EkycCheck check) {
    Map<String, @Nullable Object> values = new HashMap<>();
    values.put("check", check.checkId());
    values.put("application", check.applicationId());
    values.put("command", check.commandId());
    values.put("outcome", check.outcome().name());
    values.put("checked", Columns.timestamp(check.checkedAt()));
    values.put("policy", check.policyVersion());
    values.put("reasons", String.join(",", check.reasonCodes()));
    values.put("recovery", check.recoveryId());
    write(check.evidence(), values);
    jdbc.sql(
            "insert into ekyc_check (check_id, application_id, command_id, outcome, checked_at,"
                + " policy_version, reason_codes, chip_authentic, adult, citizen, face_score,"
                + " attack_score, text_confidence, model_versions, face_pass, face_review,"
                + " attack_review, attack_reject, text_threshold, recovery_id,"
                + " onboarding_face_score, onboarding_face_pass, onboarding_face_review) values"
                + " (:check, :application, :command, :outcome, :checked, :policy, :reasons,"
                + " :authentic, :adult, :citizen, :face, :attack, :confidence, :models,"
                + " :facepass, :facereview, :attackreview, :attackreject, :textthreshold,"
                + " cast(:recovery as uuid), :onboardingface, :onboardingpass,"
                + " :onboardingreview)")
        .params(values)
        .update();
    if (!check.countsAgainstTheLimit()) {
      return;
    }
    UUID recovery = check.recoveryId();
    if (recovery == null) {
      jdbc.sql(
              "insert into capture_attempt (application_id, attempt_number, check_id)"
                  + " select :application, coalesce(max(attempt_number), 0) + 1, :check"
                  + " from capture_attempt where application_id = :application")
          .param("application", check.applicationId())
          .param("check", check.checkId())
          .update();
    } else {
      jdbc.sql(
              "insert into recovery_capture_attempt (recovery_id, attempt_number, application_id,"
                  + " check_id) select :recovery, coalesce(max(attempt_number), 0) + 1,"
                  + " :application, :check from recovery_capture_attempt"
                  + " where recovery_id = :recovery")
          .param("recovery", recovery)
          .param("application", check.applicationId())
          .param("check", check.checkId())
          .update();
    }
  }

  @Override
  public Optional<EkycCheck> answering(UUID applicationId, UUID commandId) {
    return jdbc.sql(COLUMNS + " where application_id = :application and command_id = :command")
        .param("application", applicationId)
        .param("command", commandId)
        .query((row, number) -> check(row))
        .optional();
  }

  @Override
  public Optional<EkycCheck> find(UUID checkId) {
    return jdbc.sql(COLUMNS + " where check_id = :check")
        .param("check", checkId)
        .query((row, number) -> check(row))
        .optional();
  }

  @Override
  public int failedCaptures(UUID applicationId) {
    return jdbc.sql("select count(*) from capture_attempt where application_id = :application")
        .param("application", applicationId)
        .query(Integer.class)
        .single();
  }

  @Override
  public int failedRecoveryCaptures(UUID recoveryId) {
    return jdbc.sql("select count(*) from recovery_capture_attempt where recovery_id = :recovery")
        .param("recovery", recoveryId)
        .query(Integer.class)
        .single();
  }

  private static void write(
      EkycCheck.@Nullable Evidence evidence, Map<String, @Nullable Object> values) {
    if (evidence == null) {
      for (String column : EVIDENCE) {
        values.put(column, null);
      }
      return;
    }
    EkycCheck.Scores scores = evidence.findings();
    values.put("authentic", scores.chipAuthentic());
    values.put("adult", evidence.adult());
    values.put("citizen", evidence.citizen());
    values.put("face", scores.faceScore());
    values.put("attack", scores.attackScore());
    values.put("confidence", scores.textConfidence());
    values.put("models", String.join(",", scores.modelVersions()));
    values.put("facepass", evidence.thresholds().facePass());
    values.put("facereview", evidence.thresholds().faceReview());
    values.put("attackreview", evidence.thresholds().attackReview());
    values.put("attackreject", evidence.thresholds().attackReject());
    values.put("textthreshold", evidence.thresholds().textConfidence());
    var earlier = evidence.onboardingMatch();
    values.put("onboardingface", earlier == null ? null : earlier.score());
    values.put("onboardingpass", earlier == null ? null : earlier.limits().pass());
    values.put("onboardingreview", earlier == null ? null : earlier.limits().review());
  }

  private static EkycCheck check(ResultSet row) throws SQLException {
    return new EkycCheck(
        row.getObject("check_id", UUID.class),
        row.getObject("application_id", UUID.class),
        row.getObject("command_id", UUID.class),
        Outcome.valueOf(row.getString("outcome")),
        codes(row.getString("reason_codes")),
        row.getTimestamp("checked_at").toInstant(),
        row.getString("policy_version"),
        evidence(row),
        row.getObject("recovery_id", UUID.class));
  }

  private static EkycCheck.@Nullable Evidence evidence(ResultSet row) throws SQLException {
    Boolean authentic = row.getObject("chip_authentic", Boolean.class);
    if (authentic == null) {
      return null;
    }
    var scores =
        new EkycCheck.Scores(
            authentic,
            row.getObject("face_score", Double.class),
            row.getObject("attack_score", Double.class),
            row.getObject("text_confidence", Double.class),
            codes(row.getString("model_versions")));
    var limits =
        new EkycPolicy.Thresholds(
            row.getDouble("face_pass"),
            row.getDouble("face_review"),
            row.getDouble("attack_review"),
            row.getDouble("attack_reject"),
            row.getDouble("text_threshold"));
    Double earlierPass = row.getObject("onboarding_face_pass", Double.class);
    var earlier =
        earlierPass == null
            ? null
            : new EkycCheck.OnboardingMatch(
                row.getObject("onboarding_face_score", Double.class),
                new EkycPolicy.Likeness(earlierPass, row.getDouble("onboarding_face_review")));
    return new EkycCheck.Evidence(
        scores, limits, row.getBoolean("adult"), row.getBoolean("citizen"), earlier);
  }

  private static List<String> codes(String written) {
    return Arrays.stream(written.split(",")).filter(code -> !code.isEmpty()).toList();
  }
}
