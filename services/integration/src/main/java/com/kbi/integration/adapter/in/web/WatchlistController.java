package com.kbi.integration.adapter.in.web;

import com.kbi.integration.application.port.in.WatchlistUseCase;
import com.kbi.integration.domain.Watchlists;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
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

/** Searches of the watchlists. */
@RestController
@RequestMapping("/v1/watchlist")
class WatchlistController {
  private final WatchlistUseCase watchlist;

  WatchlistController(WatchlistUseCase watchlist) {
    this.watchlist = watchlist;
  }

  @PostMapping("/searches")
  ResponseEntity<Object> search(
      @Valid @RequestBody Requests.CallBody<Subject> body, @AuthenticationPrincipal Jwt token) {
    Subject data = body.data();
    return Results.of(
        watchlist.search(
            body.from(token),
            new Watchlists.Person(data.fullName(), data.dateOfBirth(), data.nationality())));
  }

  record Subject(
      @NotNull @Size(max = 200) @Pattern(regexp = Requests.LINE) String fullName,
      @Nullable LocalDate dateOfBirth,
      @NotNull @Pattern(regexp = "[A-Z]{2}") String nationality) {}
}
