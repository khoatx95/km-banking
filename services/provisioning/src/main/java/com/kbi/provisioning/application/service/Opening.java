package com.kbi.provisioning.application.service;

import com.kbi.provisioning.application.model.BankCall;
import com.kbi.provisioning.application.port.out.Applicants;
import com.kbi.provisioning.application.port.out.CoreBank;
import com.kbi.provisioning.domain.Applicant;
import com.kbi.provisioning.domain.BankRecords;
import com.kbi.provisioning.domain.ProvisioningRequest;
import com.kbi.provisioning.domain.Refusal;
import com.kbi.provisioning.domain.RefusedException;
import java.util.Locale;

/**
 * The calls of one try to open an account. It always looks up the application's records first, so
 * that nothing is created a second time (PRD-001 FR-036, AC-022).
 */
public class Opening {
  private final Applicants applicants;
  private final CoreBank bank;

  /** Creates the calls from their collaborators. */
  public Opening(Applicants applicants, CoreBank bank) {
    this.applicants = applicants;
    this.bank = bank;
  }

  /**
   * How a try ended.
   *
   * @param outcome {@code account-created}, or why not
   * @param found the records it knows of
   * @param unanswered whether a creation got no definite answer
   */
  record Tried(String outcome, BankRecords found, boolean unanswered) {
    static final String CREATED = "account-created";

    static Tried failed(String why) {
      return new Tried(why, BankRecords.NONE, false);
    }

    boolean created() {
      return outcome.equals(CREATED);
    }
  }

  /** Looks up, creates what is missing and says how it went. */
  Tried run(ProvisioningRequest request) {
    var progress = new Progress();
    try {
      BankRecords found = bank.lookUp(call(request, "lookup"));
      progress.records = found.or(request.records());
      String customer = progress.records.customer();
      if (customer == null) {
        customer = customer(request, progress);
        progress.records = new BankRecords(customer, progress.records.account());
      }
      if (progress.records.account() == null) {
        progress.creating = true;
        String account = bank.createAccount(call(request, "account"), customer);
        progress.records = new BankRecords(customer, account);
      }
      return new Tried(Tried.CREATED, progress.records, false);
    } catch (RefusedException refused) {
      return new Tried(code(refused), progress.records, progress.unanswered(refused));
    }
  }

  /** An existing customer is used and never created a second time (PRD-001 AC-018). */
  private String customer(ProvisioningRequest request, Progress progress) {
    Applicant applicant = applicants.read(request.applicationId());
    String existing = bank.findCustomer(call(request, "search"), applicant.identityNumber());
    if (existing != null) {
      return existing;
    }
    progress.creating = true;
    String created = bank.createCustomer(call(request, "customer"), applicant);
    progress.creating = false;
    return created;
  }

  static BankCall call(ProvisioningRequest request, String step) {
    return new BankCall(
        request.applicationId(),
        request.applicationId() + ":" + request.progress().attempts() + ":" + step);
  }

  static String code(RefusedException refused) {
    return refused.refusal().name().toLowerCase(Locale.ROOT);
  }

  /** What a try knows when it fails halfway. */
  private static final class Progress {
    BankRecords records = BankRecords.NONE;
    boolean creating;

    /** A creation that was not clearly refused may have happened. */
    boolean unanswered(RefusedException refused) {
      return creating && refused.refusal() == Refusal.UNAVAILABLE;
    }
  }
}
