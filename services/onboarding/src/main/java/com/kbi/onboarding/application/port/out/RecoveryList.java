package com.kbi.onboarding.application.port.out;

import com.kbi.onboarding.application.model.Position;
import com.kbi.onboarding.application.model.RecoveryEntry;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** The applications that wait for an operator. */
public interface RecoveryList {
  /** At most {@code limit} of them after the position, the longest waiting first. */
  List<RecoveryEntry> waiting(@Nullable Position after, int limit);
}
