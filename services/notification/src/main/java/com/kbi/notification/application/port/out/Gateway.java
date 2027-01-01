package com.kbi.notification.application.port.out;

import com.kbi.notification.domain.Message;
import com.kbi.notification.domain.SendResult;

/** The messaging operations of integration; the message ID is the reference. */
public interface Gateway {
  /** Sends a push message to the device. */
  SendResult push(Message message, String deviceToken);

  /** Sends an SMS to the number. */
  SendResult sms(Message message, String phoneNumber);

  /** Sends an email to the address. */
  SendResult email(Message message, String address);
}
