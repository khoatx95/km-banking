package com.kbi.notification.adapter.in.scheduling;

import com.kbi.notification.application.port.in.DispatchUseCase;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Sends what is due, every few seconds. */
@Component
public class DispatchScheduler {
  private final DispatchUseCase dispatch;

  /** Creates the scheduler. */
  public DispatchScheduler(DispatchUseCase dispatch) {
    this.dispatch = dispatch;
  }

  @Scheduled(fixedDelayString = "${notification.jobs.dispatch-interval:2s}")
  void dispatchDue() {
    while (dispatch.dispatchDue() > 0) {
      // The next batch: what was taken is due again only later.
    }
  }
}
