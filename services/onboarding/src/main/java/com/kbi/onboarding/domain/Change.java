package com.kbi.onboarding.domain;

import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * What one event does to an application. When there are transitions, every open command and timer
 * of the application ends, and those listed here replace them. All of it is committed together
 * (PRD-001 FR-003).
 *
 * @param workflow the application after the event
 * @param transitions the status changes, in order; none when only progress within a status was made
 * @param commands the commands to send
 * @param timers the timers to start
 * @param answered the step whose command this result closes, if it closes one
 * @param ignored why the event had no effect, or nothing when it had one
 */
public record Change(
    Workflow workflow,
    List<Transition> transitions,
    Set<Step> commands,
    List<Timer> timers,
    @Nullable Step answered,
    @Nullable String ignored) {

  /** Keeps unchangeable copies. */
  public Change {
    transitions = List.copyOf(transitions);
    commands = Set.copyOf(commands);
    timers = List.copyOf(timers);
  }

  /** An event that changes nothing, and why. */
  public static Change none(Workflow workflow, String why) {
    return new Change(workflow, List.of(), Set.of(), List.of(), null, why);
  }

  /** Progress within the status: a command is answered and others may follow. */
  static Change progress(Workflow workflow, Step answered, Set<Step> commands) {
    return new Change(workflow, List.of(), commands, List.of(), answered, null);
  }
}
