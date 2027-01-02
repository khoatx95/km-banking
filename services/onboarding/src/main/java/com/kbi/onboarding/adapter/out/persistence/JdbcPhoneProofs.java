package com.kbi.onboarding.adapter.out.persistence;

import com.kbi.onboarding.application.port.out.PhoneProofs;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The used phone verifications, each kept with the application it started. */
public class JdbcPhoneProofs implements PhoneProofs {
  private final JdbcClient jdbc;

  /** Creates the jdbc phone proofs from its collaborators. */
  public JdbcPhoneProofs(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public boolean spent(UUID verificationId) {
    return jdbc.sql(
                "select count(*) from application_workflow where phone_verification_id ="
                    + " :verification")
            .param("verification", verificationId)
            .query(Long.class)
            .single()
        > 0;
  }

  @Override
  public void spend(UUID verificationId, UUID applicationId) {
    jdbc.sql(
            "update application_workflow set phone_verification_id = :verification where"
                + " application_id = :id")
        .param("verification", verificationId)
        .param("id", applicationId)
        .update();
  }
}
