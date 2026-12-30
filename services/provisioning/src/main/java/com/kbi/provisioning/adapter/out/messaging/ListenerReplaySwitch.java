package com.kbi.provisioning.adapter.out.messaging;

import com.kbi.provisioning.application.port.out.ReplaySwitch;
import java.util.Objects;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;

/** Starts the listener container that reads the dead letters. */
public class ListenerReplaySwitch implements ReplaySwitch {
  private final KafkaListenerEndpointRegistry listeners;
  private final String listenerId;

  /** Creates the listener replay switch from its collaborators. */
  public ListenerReplaySwitch(KafkaListenerEndpointRegistry listeners, String listenerId) {
    this.listeners = listeners;
    this.listenerId = listenerId;
  }

  @Override
  public void start() {
    Objects.requireNonNull(listeners.getListenerContainer(listenerId), listenerId).start();
  }
}
