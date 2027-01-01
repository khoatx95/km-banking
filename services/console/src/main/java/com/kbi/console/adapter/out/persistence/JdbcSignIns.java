package com.kbi.console.adapter.out.persistence;

import com.kbi.console.application.model.SignInRequest;
import com.kbi.console.application.port.out.SignIns;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The sign-ins under way in the console database. */
public class JdbcSignIns implements SignIns {
  private final JdbcClient jdbc;
  private final ColumnCipher cipher;

  /** Creates the repository. */
  public JdbcSignIns(JdbcClient jdbc, ColumnCipher cipher) {
    this.jdbc = jdbc;
    this.cipher = cipher;
  }

  @Override
  public void create(String state, SignInRequest request, Instant at) {
    byte[] row = ColumnCipher.hash(state);
    jdbc.sql(
            """
            insert into sign_in_attempt (state_hash, verifier, nonce, started_at)
            values (:row, :verifier, :nonce, :at)
            """)
        .param("row", row)
        .param("verifier", cipher.seal(request.verifier(), row))
        .param("nonce", cipher.seal(request.nonce(), row))
        .param("at", Timestamp.from(at))
        .update();
  }

  @Override
  public Optional<SignInRequest> take(String state, Instant notBefore) {
    byte[] row = ColumnCipher.hash(state);
    // The delete makes a second use of the same state find nothing.
    return jdbc.sql(
            """
            delete from sign_in_attempt where state_hash = :row and started_at > :after
            returning verifier, nonce
            """)
        .param("row", row)
        .param("after", Timestamp.from(notBefore))
        .query((result, number) ->
            new SignInRequest(
                cipher.open(result.getBytes("verifier"), row),
                cipher.open(result.getBytes("nonce"), row)))
        .optional();
  }

  @Override
  public int removeStartedBefore(Instant time) {
    return jdbc.sql("delete from sign_in_attempt where started_at <= :time")
        .param("time", Timestamp.from(time))
        .update();
  }
}
