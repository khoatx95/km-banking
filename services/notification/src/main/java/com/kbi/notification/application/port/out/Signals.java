package com.kbi.notification.application.port.out;

import com.kbi.notification.domain.Channel;
import com.kbi.notification.domain.SendResult;

/** What is counted. */
public interface Signals {
  /** A try ended. */
  void tried(Channel channel, SendResult result);

  /** An application was erased. */
  void erased();

  /** A wait is told again, because no channel accepted it. */
  void waitUnreached();
}
