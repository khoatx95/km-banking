package com.kbi.screening.adapter.out.persistence;

import com.kbi.screening.application.port.out.Policies;
import com.kbi.screening.domain.ScreeningPolicy;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The policy files that the service has run with. */
public class JdbcPolicies implements Policies {
  private final JdbcClient jdbc;

  /** Creates the repository. */
  public JdbcPolicies(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public boolean register(ScreeningPolicy policy) {
    jdbc.sql(
            "insert into policy_version (policy_version, content_hash, approver, approved_at)"
                + " values (:version, :hash, :approver, :approved) on conflict (policy_version) do"
                + " nothing")
        .param("version", policy.version())
        .param("hash", policy.contentHash())
        .param("approver", policy.approver())
        .param("approved", Columns.timestamp(policy.approvedAt()))
        .update();
    return jdbc.sql("select content_hash from policy_version where policy_version = :version")
        .param("version", policy.version())
        .query(String.class)
        .single()
        .equals(policy.contentHash());
  }
}
