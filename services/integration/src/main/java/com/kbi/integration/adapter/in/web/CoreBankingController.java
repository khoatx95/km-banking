package com.kbi.integration.adapter.in.web;

import com.kbi.integration.application.port.in.CoreBankingUseCase;
import com.kbi.integration.domain.Banking;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Operations of the core banking system. */
@RestController
@RequestMapping("/v1/core-banking")
class CoreBankingController {
  private final CoreBankingUseCase bank;

  CoreBankingController(CoreBankingUseCase bank) {
    this.bank = bank;
  }

  @PostMapping("/customer-searches")
  ResponseEntity<Object> findCustomer(
      @Valid @RequestBody Requests.CallBody<Query> body, @AuthenticationPrincipal Jwt token) {
    Query data = body.data();
    return Results.of(
        bank.findCustomer(body.from(token), new Banking.CustomerQuery(data.identityNumber())));
  }

  @PostMapping("/reference-searches")
  ResponseEntity<Object> findByReference(
      @Valid @RequestBody Requests.PlainCallBody body, @AuthenticationPrincipal Jwt token) {
    return Results.of(bank.findByReference(body.from(token)));
  }

  @PostMapping("/customers")
  ResponseEntity<Object> createCustomer(
      @Valid @RequestBody Requests.CallBody<Customer> body, @AuthenticationPrincipal Jwt token) {
    Customer data = body.data();
    return Results.of(
        bank.createCustomer(
            body.from(token),
            new Banking.NewCustomer(
                data.fullName(), data.dateOfBirth(), data.identityNumber(), data.address())));
  }

  @PostMapping("/accounts")
  ResponseEntity<Object> createAccount(
      @Valid @RequestBody Requests.CallBody<Account> body, @AuthenticationPrincipal Jwt token) {
    Account data = body.data();
    return Results.of(
        bank.createAccount(
            body.from(token), new Banking.NewAccount(data.customerReference(), data.product())));
  }

  @PostMapping("/closures")
  ResponseEntity<Object> close(
      @Valid @RequestBody Requests.CallBody<Closing> body, @AuthenticationPrincipal Jwt token) {
    Closing data = body.data();
    return Results.of(
        bank.close(
            body.from(token),
            new Banking.Closure(data.customerReference(), data.accountReference())));
  }

  record Query(@NotNull @Pattern(regexp = "[0-9]{12}") String identityNumber) {}

  record Customer(
      @NotNull @Size(max = 200) @Pattern(regexp = Requests.LINE) String fullName,
      @NotNull @Past LocalDate dateOfBirth,
      @NotNull @Pattern(regexp = "[0-9]{12}") String identityNumber,
      @NotNull @Size(max = 300) @Pattern(regexp = Requests.LINE) String address) {}

  record Account(
      @NotNull @Pattern(regexp = Requests.KEY) String customerReference,
      @NotNull @Pattern(regexp = "[A-Z0-9_-]{1,30}") String product) {}

  record Closing(
      @NotNull @Pattern(regexp = Requests.KEY) String customerReference,
      @Nullable @Pattern(regexp = Requests.KEY) String accountReference) {}
}
