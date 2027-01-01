package com.kbi.application.adapter.in.web;

import com.kbi.application.domain.ConsentPurpose;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

record ConsentBody(
    @NotNull ConsentPurpose purpose,
    @NotNull @Pattern(regexp = "[A-Za-z0-9_.-]{1,40}") String textVersion) {}
