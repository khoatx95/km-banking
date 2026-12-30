package com.kbi.notification.application.port.in;

import java.util.UUID;

/** What the customer's app tells about push messages. */
public interface ReceiptUseCase {
  /** The app received the message, so no SMS follows; repeating it changes nothing. */
  void received(UUID applicationId, UUID messageId);

  /** Where push messages of the application go from now on. */
  void pushTarget(UUID applicationId, String deviceToken);
}
