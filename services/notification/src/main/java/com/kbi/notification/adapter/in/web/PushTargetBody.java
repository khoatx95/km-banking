package com.kbi.notification.adapter.in.web;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** The token of the device that push messages go to. */
record PushTargetBody(@NotNull @Pattern(regexp = "[A-Za-z0-9:_-]{1,300}") String deviceToken) {}
