package com.kbi.risk.adapter.out.persistence;

import com.kbi.risk.application.port.out.Policies;
import com.kbi.risk.domain.RiskPolicy;
import com.kbi.risk.domain.Rules;
import java.util.HashMap;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The policy files that the service has run with, with the rules of each (FR-029 replay). */
public class JdbcPolicies implements Policies {
  private final JdbcClient jdbc;

  /** Creates the repository. */
  public JdbcPolicies(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public boolean register(RiskPolicy policy) {
    Rules rules = policy.rules();
    Map<String, Object> values = new HashMap<>();
    values.put("version", policy.version());
    values.put("hash", policy.contentHash());
    values.put("approver", policy.approver());
    values.put("approved", policy.approvedAt().atOffset(java.time.ZoneOffset.UTC));
    values.put("facecomfort", rules.faceComfort());
    values.put("attackcomfort", rules.attackComfort());
    values.put("textcomfort", rules.textComfort());
    values.put("facepoints", rules.facePoints());
    values.put("attackpoints", rules.attackPoints());
    values.put("textpoints", rules.textPoints());
    values.put("review", rules.reviewScore());
    values.put("reject", rules.rejectScore());
    jdbc.sql(
            "insert into policy_version (policy_version, content_hash, approver, approved_at,"
                + " face_comfort, attack_comfort, text_comfort, face_points, attack_points,"
                + " text_points, review_score, reject_score) values (:version, :hash, :approver,"
                + " :approved, :facecomfort, :attackcomfort, :textcomfort, :facepoints,"
                + " :attackpoints, :textpoints, :review, :reject) on conflict (policy_version) do"
                + " nothing")
        .params(values)
        .update();
    return jdbc.sql("select content_hash from policy_version where policy_version = :version")
        .param("version", policy.version())
        .query(String.class)
        .single()
        .equals(policy.contentHash());
  }
}
