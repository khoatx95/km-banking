package com.kbi.identity.bootstrap;

import com.kbi.identity.adapter.out.crypto.EcDeviceSignatures;
import com.kbi.identity.adapter.out.crypto.HmacSecrets;
import com.kbi.identity.adapter.out.crypto.SignedStepTokens;
import com.kbi.identity.adapter.out.crypto.WebAuthnCeremony;
import com.kbi.identity.application.port.out.DeviceSignatures;
import com.kbi.identity.application.port.out.OneTimeSecrets;
import com.kbi.identity.application.port.out.PasskeyCeremony;
import com.kbi.identity.application.port.out.StepTokens;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

/** Chooses the implementations of hashes, signatures, tokens and the passkey ceremony. */
@Configuration(proxyBeanMethods = false)
class CryptoConfig {
  @Bean
  OneTimeSecrets oneTimeSecrets(ServiceProperties properties) {
    return new HmacSecrets(properties.keys().hash());
  }

  @Bean
  DeviceSignatures deviceSignatures() {
    return new EcDeviceSignatures();
  }

  @Bean
  StepTokens stepTokens(ServiceProperties properties) {
    var keys = properties.keys();
    return new SignedStepTokens(
        new Es256Signer(keys.stepPrivate(), keys.stepPublic()), properties.stepAudiences());
  }

  @Bean
  PasskeyCeremony passkeyCeremony(ServiceProperties properties, JsonMapper json) {
    var party = properties.passkey();
    return new WebAuthnCeremony(
        new WebAuthnCeremony.RelyingParty(party.id(), party.origins()), json);
  }
}
