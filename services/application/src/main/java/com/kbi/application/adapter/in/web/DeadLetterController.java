package com.kbi.application.adapter.in.web;

import com.kbi.application.application.port.in.ReplayDeadLettersUseCase;
import java.security.Principal;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The operator's replay of dead letters. */
@RestController
class DeadLetterController {
  private final ReplayDeadLettersUseCase replay;

  DeadLetterController(ReplayDeadLettersUseCase replay) {
    this.replay = replay;
  }

  @PostMapping("/v1/dead-letter-replays")
  @ResponseStatus(HttpStatus.ACCEPTED)
  void replay(Principal operator) {
    replay.replay(operator.getName());
  }
}
