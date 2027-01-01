package com.kbi.risk.adapter.out.persistence;

import com.kbi.risk.application.port.out.Decisions;
import com.kbi.risk.domain.EkycFacts;
import com.kbi.risk.domain.Facts;
import com.kbi.risk.domain.Outcome;
import com.kbi.risk.domain.RiskDecision;
import com.kbi.risk.domain.ScreeningFacts;
import com.kbi.risk.domain.SimOwner;
import com.kbi.risk.domain.Verdict;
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

/** Decisions and their inputs in PostgreSQL. */
public class JdbcDecisions implements Decisions {
  private static final String COLUMNS =
      "select d.decision_id, d.application_id, d.command_id, d.outcome, d.score, d.reason_codes,"
          + " d.decided_at, d.policy_version, i.ekyc_check_id, i.ekyc_passed, i.adult,"
          + " i.citizen, i.face_score, i.attack_score, i.text_confidence, i.screening_check_id,"
          + " i.screening_hit, i.screening_codes, i.sim_owner from risk_decision d join"
          + " decision_input i on i.decision_id = d.decision_id";

  private final JdbcClient jdbc;

  /** Creates the repository. */
  public JdbcDecisions(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void save(RiskDecision decision) {
    jdbc.sql(
            "insert into risk_decision (decision_id, application_id, command_id, outcome, score,"
                + " reason_codes, decided_at, policy_version) values (:decision, :application,"
                + " :command, :outcome, :score, :reasons, :decided, :policy)")
        .param("decision", decision.decisionId())
        .param("application", decision.applicationId())
        .param("command", decision.commandId())
        .param("outcome", decision.verdict().outcome().name())
        .param("score", decision.verdict().score())
        .param("reasons", String.join(",", decision.verdict().reasonCodes()))
        .param("decided", Columns.timestamp(decision.decidedAt()))
        .param("policy", decision.policyVersion())
        .update();
    jdbc.sql(
            "insert into decision_input (decision_id, ekyc_check_id, ekyc_passed, adult, citizen,"
                + " face_score, attack_score, text_confidence, screening_check_id, screening_hit,"
                + " screening_codes, sim_owner) values (:decision, :ekyc, :passed, :adult,"
                + " :citizen, :face, :attack, :text, :screening, :hit, :codes, :owner)")
        .params(inputs(decision))
        .update();
  }

  private static Map<String, @Nullable Object> inputs(RiskDecision decision) {
    Facts facts = decision.facts();
    Map<String, @Nullable Object> values = new HashMap<>();
    values.put("decision", decision.decisionId());
    putEkyc(facts.ekyc(), values);
    ScreeningFacts screening = facts.screening();
    values.put("screening", screening == null ? null : screening.checkId());
    values.put("hit", screening == null ? null : screening.hit());
    values.put("codes", screening == null ? null : String.join(",", screening.reasonCodes()));
    values.put("owner", facts.simOwner().name());
    return values;
  }

  private static void putEkyc(@Nullable EkycFacts ekyc, Map<String, @Nullable Object> values) {
    EkycFacts.Scores scores = ekyc == null ? null : ekyc.scores();
    values.put("ekyc", ekyc == null ? null : ekyc.checkId());
    values.put("passed", ekyc == null ? null : ekyc.passed());
    values.put("adult", scores == null ? null : scores.adult());
    values.put("citizen", scores == null ? null : scores.citizen());
    values.put("face", scores == null ? null : scores.faceScore());
    values.put("attack", scores == null ? null : scores.attackScore());
    values.put("text", scores == null ? null : scores.textConfidence());
  }

  @Override
  public Optional<RiskDecision> find(UUID decisionId) {
    return jdbc.sql(COLUMNS + " where d.decision_id = :decision")
        .param("decision", decisionId)
        .query((row, number) -> decision(row))
        .optional();
  }

  @Override
  public Optional<RiskDecision> answering(UUID applicationId, UUID commandId) {
    return jdbc.sql(COLUMNS + " where d.application_id = :application and d.command_id = :command")
        .param("application", applicationId)
        .param("command", commandId)
        .query((row, number) -> decision(row))
        .optional();
  }

  private static RiskDecision decision(ResultSet row) throws SQLException {
    var facts = new Facts(ekyc(row), screening(row), SimOwner.valueOf(row.getString("sim_owner")));
    var verdict =
        new Verdict(
            Outcome.valueOf(row.getString("outcome")),
            row.getInt("score"),
            codes(row.getString("reason_codes")));
    return new RiskDecision(
        row.getObject("decision_id", UUID.class),
        row.getObject("application_id", UUID.class),
        row.getObject("command_id", UUID.class),
        facts,
        verdict,
        Columns.instant(row.getTimestamp("decided_at")),
        row.getString("policy_version"));
  }

  private static @Nullable EkycFacts ekyc(ResultSet row) throws SQLException {
    UUID check = row.getObject("ekyc_check_id", UUID.class);
    if (check == null) {
      return null;
    }
    Boolean adult = row.getObject("adult", Boolean.class);
    var scores =
        adult == null
            ? null
            : new EkycFacts.Scores(
                adult,
                row.getBoolean("citizen"),
                row.getObject("face_score", Double.class),
                row.getObject("attack_score", Double.class),
                row.getObject("text_confidence", Double.class));
    return new EkycFacts(check, row.getBoolean("ekyc_passed"), scores);
  }

  private static @Nullable ScreeningFacts screening(ResultSet row) throws SQLException {
    UUID check = row.getObject("screening_check_id", UUID.class);
    return check == null
        ? null
        : new ScreeningFacts(
            check, row.getBoolean("screening_hit"), codes(row.getString("screening_codes")));
  }

  private static List<String> codes(String written) {
    return Arrays.stream(written.split(",")).filter(code -> !code.isEmpty()).toList();
  }
}
