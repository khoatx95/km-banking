package com.kbi.identity.application.model;

import com.kbi.identity.domain.RecoveryWork;
import java.util.UUID;

/** A command of a recovery that is not answered, and how often it was sent. */
public record OpenRecoveryCommand(UUID commandId, RecoveryWork.Step step, int sent) {}
