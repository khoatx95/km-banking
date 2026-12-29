package com.kbi.application.adapter.in.web;

import com.kbi.application.domain.DataSource;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

record DataChangeBody(@NotNull DataSource source, @NotNull @Valid DataValuesBody values) {}
