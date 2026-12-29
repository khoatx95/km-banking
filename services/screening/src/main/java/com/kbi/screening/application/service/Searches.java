package com.kbi.screening.application.service;

import com.kbi.screening.application.model.Applicant;
import com.kbi.screening.application.model.WatchlistResult;
import com.kbi.screening.application.port.out.CoreBankingGateway;
import com.kbi.screening.application.port.out.CustomerDataGateway;
import com.kbi.screening.application.port.out.WatchlistGateway;
import com.kbi.screening.domain.ScreeningPolicy;
import java.util.Optional;
import java.util.UUID;

/**
 * What a screening asks other services, outside any transaction. A service that cannot be used
 * gives no result, never a clear one.
 */
public class Searches {
  private final CustomerDataGateway customerData;
  private final WatchlistGateway watchlists;
  private final CoreBankingGateway coreBanking;
  private final ScreeningPolicy policy;

  /** Creates the searches from their collaborators. */
  public Searches(
      CustomerDataGateway customerData,
      WatchlistGateway watchlists,
      CoreBankingGateway coreBanking,
      ScreeningPolicy policy) {
    this.customerData = customerData;
    this.watchlists = watchlists;
    this.coreBanking = coreBanking;
    this.policy = policy;
  }

  /** Everything found outside this service. */
  record Findings(Applicant applicant, WatchlistResult watchlist, boolean customer) {}

  Optional<Findings> search(UUID applicationId, UUID commandId) {
    String reference = commandId.toString();
    return customerData
        .applicant(applicationId)
        .flatMap(applicant ->
            watchlists
                .search(applicationId, reference, applicant)
                .flatMap(watchlist ->
                    coreBanking
                        .isCustomer(applicationId, reference, applicant.identityNumber())
                        .map(customer -> new Findings(applicant, watchlist, customer))));
  }

  ScreeningPolicy policy() {
    return policy;
  }
}
