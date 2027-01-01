package com.kbi.notification.application.model;

import com.kbi.notification.domain.Channel;
import com.kbi.notification.domain.Message;

/** A try to send that is due and now held by this instance. */
public record DueSend(Message message, Channel channel, int number) {}
