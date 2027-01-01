package com.kbi.identity.adapter.in.web;

import com.kbi.identity.application.port.in.PublicKeysUseCase;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** The public keys of the step tokens; anyone may read them. */
@RestController
class KeysController {
  private final PublicKeysUseCase keys;

  KeysController(PublicKeysUseCase keys) {
    this.keys = keys;
  }

  @GetMapping("/v1/keys")
  Map<String, Object> keys() {
    return keys.keySet();
  }
}
