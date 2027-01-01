package com.kbi.notification.adapter.in.web;

import com.kbi.notification.application.port.in.ReplayDeadLettersUseCase;
import java.security.Principal;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** The operator's replay of dead letters. */
@RestController
class DeadLetterController {
  private final ReplayDeadLettersUseCase replay;

  DeadLetterController(ReplayDeadLettersUseCase replay) {
    this.replay = replay;
  }

  @PostMapping("/v1/dead-letter-replays")
  @ResponseStatus(HttpStatus.ACCEPTED)
  void replay(Principal operator, @RequestBody(required = false) @Nullable String body) {
    if (body != null && !body.isEmpty()) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The operation takes no body.");
    }
    replay.replay(operator.getName());
  }
}
