package com.kbi.application.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class DataSourceTest {

  @Test
  void eachSourceNeedsItsOwnConsent() {
    assertThat(DataSource.CUSTOMER.requiredConsent()).isEqualTo(ConsentPurpose.DATA_PROCESSING);
    assertThat(DataSource.CHIP.requiredConsent()).isEqualTo(ConsentPurpose.IDENTITY_DOCUMENT);
    assertThat(DataSource.OCR.requiredConsent()).isEqualTo(ConsentPurpose.IDENTITY_DOCUMENT);
  }
}
