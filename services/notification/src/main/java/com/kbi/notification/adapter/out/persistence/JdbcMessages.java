package com.kbi.notification.adapter.out.persistence;

import com.kbi.notification.application.model.DueSend;
import com.kbi.notification.application.port.out.Messages;
import com.kbi.notification.domain.Channel;
import com.kbi.notification.domain.Message;
import com.kbi.notification.domain.MessageKind;
import com.kbi.notification.domain.SendResult;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The messages and their tries in PostgreSQL. */
public class JdbcMessages implements Messages {
  private final JdbcClient jdbc;

  /** Creates the messages from the database. */
  public JdbcMessages(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Optional<String> moved(UUID applicationId, String status, long sequence) {
    Optional<Known> known =
        jdbc.sql(
                "select status, status_sequence from application_status"
                    + " where application_id = :application for update")
            .param("application", applicationId)
            .query(
                (row, number) -> new Known(row.getString("status"), row.getLong("status_sequence")))
            .optional();
    if (known.isPresent() && known.get().sequence() >= sequence) {
      return Optional.of(status);
    }
    jdbc.sql(
            "insert into application_status (application_id, status, status_sequence) values"
                + " (:application, :status, :sequence) on conflict (application_id) do update set"
                + " status = :status, status_sequence = :sequence, updated_at = now()")
        .param("application", applicationId)
        .param("status", status)
        .param("sequence", sequence)
        .update();
    return known.map(Known::status);
  }

  @Override
  public void add(Message message) {
    jdbc.sql(
            "insert into message (id, application_id, kind, created_at, recovery_id,"
                + " all_at_once) values (:id, :application, :kind, :at,"
                + " cast(:recovery as uuid), :atOnce)")
        .param("id", message.id())
        .param("application", message.applicationId())
        .param("kind", message.kind().name())
        .param("at", Columns.timestamp(message.createdAt()))
        .param("recovery", message.recoveryId())
        .param("atOnce", message.kind().security())
        .update();
  }

  @Override
  public void plan(UUID messageId, Channel channel, int number, Instant due) {
    jdbc.sql(
            "insert into delivery_attempt (message_id, channel, attempt_number, state, due_at)"
                // A message the app received meanwhile gets no further SMS.
                + " select id, :channel, :number,"
                + " case when :channel = 'SMS' and receipt_at is not null and not all_at_once"
                + " then 'RECEIVED' else 'DUE' end, :due from message where id = :message")
        .param("message", messageId)
        .param("channel", channel.name())
        .param("number", number)
        .param("due", Columns.timestamp(due))
        .update();
  }

  @Override
  public List<DueSend> claim(Instant now, Instant holdUntil, int most) {
    return jdbc.sql(
            "with due as (select message_id, channel, attempt_number from delivery_attempt"
                + " where state = 'DUE' and due_at <= :now order by due_at limit :most"
                + " for update skip locked)"
                + " update delivery_attempt a set due_at = :hold, updated_at = now()"
                + " from due, message m where a.message_id = due.message_id"
                + " and a.channel = due.channel and a.attempt_number = due.attempt_number"
                + " and m.id = a.message_id"
                + " returning a.channel, a.attempt_number, m.id, m.application_id, m.kind,"
                + " m.created_at, m.recovery_id")
        .param("now", Columns.timestamp(now))
        .param("hold", Columns.timestamp(holdUntil))
        .param("most", most)
        .query((row, number) ->
            new DueSend(
                new Message(
                    row.getObject("id", UUID.class),
                    row.getObject("application_id", UUID.class),
                    MessageKind.valueOf(row.getString("kind")),
                    Columns.instant(row.getTimestamp("created_at")),
                    row.getObject("recovery_id", UUID.class)),
                Channel.valueOf(row.getString("channel")),
                row.getInt("attempt_number")))
        .list();
  }

  @Override
  public void finished(DueSend send, SendResult result, Instant at) {
    jdbc.sql(
            "update delivery_attempt set state = :state, finished_at = :at, updated_at = now()"
                + " where message_id = :message and channel = :channel"
                + " and attempt_number = :number")
        .param("state", result.name())
        .param("at", Columns.timestamp(at))
        .param("message", send.message().id())
        .param("channel", send.channel().name())
        .param("number", send.number())
        .update();
  }

  @Override
  public boolean received(UUID applicationId, UUID messageId, Instant at) {
    int known =
        jdbc.sql(
                "update message set receipt_at = coalesce(receipt_at, :at), updated_at = now()"
                    + " where id = :message and application_id = :application")
            .param("at", Columns.timestamp(at))
            .param("message", messageId)
            .param("application", applicationId)
            .update();
    if (known == 0) {
      return false;
    }
    jdbc.sql(
            "update delivery_attempt set state = 'RECEIVED', finished_at = :at,"
                + " updated_at = now() where message_id = :message and channel = 'SMS'"
                + " and state = 'DUE' and message_id not in"
                // A security message goes on every channel, whatever the app confirms.
                + " (select id from message where id = :message and all_at_once)")
        .param("at", Columns.timestamp(at))
        .param("message", messageId)
        .update();
    return true;
  }

  @Override
  public Optional<String> pushTarget(UUID applicationId) {
    return jdbc.sql("select device_token from push_target where application_id = :application")
        .param("application", applicationId)
        .query(String.class)
        .optional();
  }

  @Override
  public void pushTarget(UUID applicationId, String deviceToken) {
    jdbc.sql(
            "insert into push_target (application_id, device_token) values (:application, :token)"
                + " on conflict (application_id) do update set device_token = :token,"
                + " updated_at = now()")
        .param("application", applicationId)
        .param("token", deviceToken)
        .update();
  }

  @Override
  public void forgetPushTarget(UUID applicationId) {
    jdbc.sql("delete from push_target where application_id = :application")
        .param("application", applicationId)
        .update();
  }

  @Override
  public void dropDuePushes(UUID applicationId) {
    jdbc.sql(
            "update delivery_attempt set state = 'DROPPED', finished_at = now(),"
                + " updated_at = now() where channel = 'PUSH' and state = 'DUE' and message_id in"
                + " (select id from message where application_id = :application)")
        .param("application", applicationId)
        .update();
  }

  private record Known(String status, long sequence) {}
}
