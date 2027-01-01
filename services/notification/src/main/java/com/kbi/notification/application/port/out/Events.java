package com.kbi.notification.application.port.out;

import com.kbi.notification.application.model.DueSend;

/** The events the service publishes. */
public interface Events {
  /** A provider accepted the message on the channel. */
  void messageSent(DueSend send);
}
