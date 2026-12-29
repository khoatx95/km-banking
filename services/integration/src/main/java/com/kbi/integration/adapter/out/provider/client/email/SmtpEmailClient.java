package com.kbi.integration.adapter.out.provider.client.email;

import com.kbi.integration.domain.Answer;
import com.kbi.integration.domain.Failure;
import com.kbi.integration.domain.Messages;
import com.kbi.integration.domain.ProviderCall;
import com.kbi.integration.domain.ProviderFailureException;
import jakarta.mail.MessagingException;
import jakarta.mail.SendFailedException;
import jakarta.mail.internet.MimeMessage;
import java.net.ConnectException;
import java.net.UnknownHostException;
import java.util.List;
import org.springframework.mail.MailException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;

/** Sends email to an SMTP server, with the caller's reference as a header (PRD-002 FR-025). */
public class SmtpEmailClient implements EmailClient {
  /**
   * The mail implementation's "could not connect"; a runtime dependency, so named, not imported.
   */
  private static final Class<?> CONNECT_FAILED =
      implementation("org.eclipse.angus.mail.util.MailConnectException");

  private final JavaMailSender mail;
  private final String from;

  /** Creates the client of the configured server. */
  public SmtpEmailClient(JavaMailSender mail, String from) {
    this.mail = mail;
    this.from = from;
  }

  @Override
  public Answer<Void> send(ProviderCall call, Messages.Email email) {
    try {
      MimeMessage message = mail.createMimeMessage();
      var content = new MimeMessageHelper(message, false, "UTF-8");
      content.setFrom(from);
      content.setTo(email.to());
      content.setSubject(email.subject());
      content.setText(email.body());
      message.setHeader("X-Message-Reference", call.reference());
      mail.send(message);
      return new Answer<>(false, null, null, List.of());
    } catch (MessagingException unbuildable) {
      throw new ProviderFailureException(Failure.REJECTED, unbuildable);
    } catch (MailException failed) {
      return refused(failed);
    }
  }

  /** A refused recipient is an answer; anything else is a failure of the server or the line. */
  private static Answer<Void> refused(MailException failed) {
    if (failed instanceof MailSendException sending
        && sending.getFailedMessages().values().stream()
            .anyMatch(cause -> cause instanceof SendFailedException)) {
      return new Answer<>(true, null, null, List.of("recipient-refused"));
    }
    throw new ProviderFailureException(
        connectionFailed(failed) ? Failure.NOT_CONNECTED : Failure.CONNECTION_LOST);
  }

  private static boolean connectionFailed(Throwable failed) {
    for (Throwable cause = failed; cause != null; cause = cause.getCause()) {
      if (cause instanceof ConnectException
          || cause instanceof UnknownHostException
          || CONNECT_FAILED.isInstance(cause)) {
        return true;
      }
    }
    return false;
  }

  private static Class<?> implementation(String name) {
    try {
      return Class.forName(name, false, SmtpEmailClient.class.getClassLoader());
    } catch (ClassNotFoundException absent) {
      throw new IllegalStateException("no mail implementation: " + name, absent);
    }
  }
}
