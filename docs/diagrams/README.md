# Diagrams

PNG diagrams of the onboarding services: how they work together, what each one stores, how each use
case runs, and in which order the use cases happen. Start with
[the order of the use cases](4-journey/01-order-of-use-cases.png); its IDs, such as `ONB-2`, name the
flows below.

## State of the diagrams

- They are a snapshot, made from the code, the migrations and the Compose file at commit `ff4f840`.
- They are explanations, not a source of rules. The approved [PRDs](../prd/README.md) and
  [architecture documents](../architecture/README.md) and the
  [C4 model](../../knowledge/architecture/c4/workspace.dsl) take precedence. No check compares the images
  with the code.
- The mobile app is not built. The diagrams mark it; in the local stack a test client does its steps.

## Architecture

| ID | Diagram |
|---|---|
| A-1 | [System landscape](1-architecture/01-system-landscape.png) |
| A-2 | [Who calls whom by REST](1-architecture/02-rest-calls.png) |
| A-3 | [Commands, results and events on Kafka](1-architecture/03-kafka-channels.png) |
| A-4 | [How an event leaves one service and reaches another](1-architecture/04-events-and-audit.png) |
| A-5 | [Local deployment](1-architecture/05-local-deployment.png) |
| A-6 | [Who may call, and how each caller proves it](1-architecture/06-callers-and-tokens.png) |
| S-1 | [onboarding: the orchestrator](1-architecture/07-service-onboarding.png) |
| S-2 | [identity: phone, device and passkey](1-architecture/08-service-identity.png) |
| S-3 | [application: consent and customer data](1-architecture/09-service-application.png) |
| S-4 | [document: files, grants and signing](1-architecture/10-service-document.png) |
| S-5 | [ekyc: the check of card, chip and face](1-architecture/11-service-ekyc.png) |
| S-6 | [screening: watchlists, blocklist and duplicates](1-architecture/12-service-screening.png) |
| S-7 | [risk: approve, review or reject](1-architecture/13-service-risk.png) |
| S-8 | [review: cases decided by two people](1-architecture/14-service-review.png) |
| S-9 | [integration: every outside system behind an adapter](1-architecture/15-service-integration.png) |
| S-10 | [audit: the log that shows every change](1-architecture/16-service-audit.png) |
| S-11 | [provisioning: the customer record and the account](1-architecture/17-service-provisioning.png) |
| S-12 | [notification: push, SMS and email](1-architecture/18-service-notification.png) |
| S-13 | [gateway: the only way in](1-architecture/19-service-gateway.png) |
| S-14 | [bff: the API of the mobile app](1-architecture/20-service-bff.png) |
| S-15 | [console: the pages for staff](1-architecture/21-service-console.png) |

## Entity relationship

| ID | Diagram |
|---|---|
| ER-0 | [How the data of the services fits together](2-entity-relationship/00-across-services.png) |
| ER-1 | [Onboarding database](2-entity-relationship/01-onboarding.png) |
| ER-2 | [Identity database](2-entity-relationship/02-identity.png) |
| ER-3 | [Application database](2-entity-relationship/03-application.png) |
| ER-4 | [Document database](2-entity-relationship/04-document.png) |
| ER-5 | [eKYC database](2-entity-relationship/05-ekyc.png) |
| ER-6 | [Screening database](2-entity-relationship/06-screening.png) |
| ER-7 | [Risk database](2-entity-relationship/07-risk.png) |
| ER-8 | [Review database](2-entity-relationship/08-review.png) |
| ER-9 | [Integration database](2-entity-relationship/09-integration.png) |
| ER-10 | [Audit database](2-entity-relationship/10-audit.png) |
| ER-11 | [Provisioning database](2-entity-relationship/11-provisioning.png) |
| ER-12 | [Notification database](2-entity-relationship/12-notification.png) |
| ER-13 | [Console database](2-entity-relationship/13-console.png) |

## Use case flows

### Common to the services

| ID | Diagram |
|---|---|
| COM-1 | [Publish an event](3-flows/00-common/COM-1-publish-an-event.png) |
| COM-2 | [Read an event, retry and set aside](3-flows/00-common/COM-2-read-an-event-retry-and-set-aside.png) |
| COM-3 | [Replay dead letters](3-flows/00-common/COM-3-replay-dead-letters.png) |
| COM-4 | [Upkeep of the event tables](3-flows/00-common/COM-4-upkeep-of-the-event-tables.png) |
| COM-5 | [Keep records, hold them and erase them](3-flows/00-common/COM-5-keep-records-hold-them-and-erase-them.png) |
| COM-6 | [Register a policy or the terms at start](3-flows/00-common/COM-6-register-a-policy-or-the-terms-at-start.png) |
| COM-7 | [Call another service](3-flows/00-common/COM-7-call-another-service.png) |

### identity

| ID | Diagram |
|---|---|
| IDN-1 | [Send a one-time password](3-flows/01-identity/IDN-1-send-a-one-time-password.png) |
| IDN-2 | [Confirm the one-time password](3-flows/01-identity/IDN-2-confirm-the-one-time-password.png) |
| IDN-3 | [Bind the device to the application](3-flows/01-identity/IDN-3-bind-the-device-to-the-application.png) |
| IDN-4 | [Get a step token](3-flows/01-identity/IDN-4-get-a-step-token.png) |
| IDN-5 | [Register the passkey](3-flows/01-identity/IDN-5-register-the-passkey.png) |
| IDN-6 | [Check who owns the SIM](3-flows/01-identity/IDN-6-check-who-owns-the-sim.png) |
| IDN-7 | [Activate or disable the passkey](3-flows/01-identity/IDN-7-activate-or-disable-the-passkey.png) |
| IDN-8 | [Answer other services](3-flows/01-identity/IDN-8-answer-other-services.png) |

### onboarding

| ID | Diagram |
|---|---|
| ONB-1 | [Pass on the phone verification](3-flows/02-onboarding/ONB-1-pass-on-the-phone-verification.png) |
| ONB-2 | [Start an application](3-flows/02-onboarding/ONB-2-start-an-application.png) |
| ONB-3 | [Do a draft step](3-flows/02-onboarding/ONB-3-do-a-draft-step.png) |
| ONB-4 | [Show status and next action](3-flows/02-onboarding/ONB-4-show-status-and-next-action.png) |
| ONB-5 | [Submit the application](3-flows/02-onboarding/ONB-5-submit-the-application.png) |
| ONB-6 | [Cancel the application](3-flows/02-onboarding/ONB-6-cancel-the-application.png) |
| ONB-7 | [Take in a result](3-flows/02-onboarding/ONB-7-take-in-a-result.png) |
| ONB-8 | [Run due timers and resend commands](3-flows/02-onboarding/ONB-8-run-due-timers-and-resend-commands.png) |
| ONB-9 | [Retry or abandon after a failure](3-flows/02-onboarding/ONB-9-retry-or-abandon-after-a-failure.png) |
| ONB-10 | [Show and accept the terms](3-flows/02-onboarding/ONB-10-show-and-accept-the-terms.png) |
| ONB-11 | [List stopped applications](3-flows/02-onboarding/ONB-11-list-stopped-applications.png) |

### application

| ID | Diagram |
|---|---|
| APP-1 | [Record a consent](3-flows/03-application/APP-1-record-a-consent.png) |
| APP-2 | [Change customer data](3-flows/03-application/APP-2-change-customer-data.png) |
| APP-3 | [Read data, consents or history](3-flows/03-application/APP-3-read-data-consents-or-history.png) |

### document

| ID | Diagram |
|---|---|
| DOC-1 | [Upload a file](3-flows/04-document/DOC-1-upload-a-file.png) |
| DOC-2 | [Grant and read a file](3-flows/04-document/DOC-2-grant-and-read-a-file.png) |
| DOC-3 | [Start signing the terms](3-flows/04-document/DOC-3-start-signing-the-terms.png) |
| DOC-4 | [Finish the signing](3-flows/04-document/DOC-4-finish-the-signing.png) |
| DOC-5 | [Void the signed terms](3-flows/04-document/DOC-5-void-the-signed-terms.png) |
| DOC-6 | [Erase the files](3-flows/04-document/DOC-6-erase-the-files.png) |
| DOC-7 | [Show the terms](3-flows/04-document/DOC-7-show-the-terms.png) |

### ekyc

| ID | Diagram |
|---|---|
| EKY-1 | [Check the captures](3-flows/05-ekyc/EKY-1-check-the-captures.png) |
| EKY-2 | [Assess the findings](3-flows/05-ekyc/EKY-2-assess-the-findings.png) |
| EKY-3 | [Read a check](3-flows/05-ekyc/EKY-3-read-a-check.png) |

### screening

| ID | Diagram |
|---|---|
| SCR-1 | [Screen an applicant](3-flows/06-screening/SCR-1-screen-an-applicant.png) |
| SCR-2 | [Change the blocklist](3-flows/06-screening/SCR-2-change-the-blocklist.png) |
| SCR-3 | [Read a check](3-flows/06-screening/SCR-3-read-a-check.png) |

### risk

| ID | Diagram |
|---|---|
| RSK-1 | [Decide about an application](3-flows/07-risk/RSK-1-decide-about-an-application.png) |
| RSK-2 | [Apply the rules](3-flows/07-risk/RSK-2-apply-the-rules.png) |
| RSK-3 | [Read a decision](3-flows/07-risk/RSK-3-read-a-decision.png) |

### review

| ID | Diagram |
|---|---|
| REV-1 | [Open a case](3-flows/08-review/REV-1-open-a-case.png) |
| REV-2 | [See the queue and a case](3-flows/08-review/REV-2-see-the-queue-and-a-case.png) |
| REV-3 | [Take, propose and confirm](3-flows/08-review/REV-3-take-propose-and-confirm.png) |
| REV-4 | [Open the identity number or a file](3-flows/08-review/REV-4-open-the-identity-number-or-a-file.png) |
| REV-5 | [Close a case and measure late ones](3-flows/08-review/REV-5-close-a-case-and-measure-late-ones.png) |

### integration

| ID | Diagram |
|---|---|
| INT-1 | [Call a provider](3-flows/09-integration/INT-1-call-a-provider.png) |
| INT-2 | [Take in a signing result](3-flows/09-integration/INT-2-take-in-a-signing-result.png) |
| INT-3 | [Resolve calls without an outcome](3-flows/09-integration/INT-3-resolve-calls-without-an-outcome.png) |

### audit

| ID | Diagram |
|---|---|
| AUD-1 | [Record audit events](3-flows/10-audit/AUD-1-record-audit-events.png) |
| AUD-2 | [Find lost or silent sources](3-flows/10-audit/AUD-2-find-lost-or-silent-sources.png) |
| AUD-3 | [Sign the chain](3-flows/10-audit/AUD-3-sign-the-chain.png) |
| AUD-4 | [Verify the chain](3-flows/10-audit/AUD-4-verify-the-chain.png) |
| AUD-5 | [Search the log](3-flows/10-audit/AUD-5-search-the-log.png) |
| AUD-6 | [Place or lift a legal hold](3-flows/10-audit/AUD-6-place-or-lift-a-legal-hold.png) |
| AUD-7 | [Watch the erasures](3-flows/10-audit/AUD-7-watch-the-erasures.png) |
| AUD-8 | [Remove ended months](3-flows/10-audit/AUD-8-remove-ended-months.png) |
| AUD-9 | [Check a restored backup](3-flows/10-audit/AUD-9-check-a-restored-backup.png) |

### provisioning

| ID | Diagram |
|---|---|
| PRV-1 | [Open the account](3-flows/11-provisioning/PRV-1-open-the-account.png) |
| PRV-2 | [Keep and check the evidence](3-flows/11-provisioning/PRV-2-keep-and-check-the-evidence.png) |
| PRV-3 | [Close the account](3-flows/11-provisioning/PRV-3-close-the-account.png) |
| PRV-4 | [Show the state of an opening](3-flows/11-provisioning/PRV-4-show-the-state-of-an-opening.png) |

### notification

| ID | Diagram |
|---|---|
| NTF-1 | [Plan the messages of a status](3-flows/12-notification/NTF-1-plan-the-messages-of-a-status.png) |
| NTF-2 | [Send what is due](3-flows/12-notification/NTF-2-send-what-is-due.png) |
| NTF-3 | [Register the push target and confirm a push](3-flows/12-notification/NTF-3-register-the-push-target-and-confirm-a-push.png) |

### gateway

| ID | Diagram |
|---|---|
| GTW-1 | [Admit a request](3-flows/13-gateway/GTW-1-admit-a-request.png) |
| GTW-2 | [Route a request](3-flows/13-gateway/GTW-2-route-a-request.png) |

### bff

| ID | Diagram |
|---|---|
| BFF-1 | [Pass on a step](3-flows/14-bff/BFF-1-pass-on-a-step.png) |
| BFF-2 | [Show the terms](3-flows/14-bff/BFF-2-show-the-terms.png) |
| BFF-3 | [Show the consent texts and check a consent](3-flows/14-bff/BFF-3-show-the-consent-texts-and-check-a-consent.png) |

### console

| ID | Diagram |
|---|---|
| CON-1 | [Sign in](3-flows/15-console/CON-1-sign-in.png) |
| CON-2 | [Call a service as the person](3-flows/15-console/CON-2-call-a-service-as-the-person.png) |
| CON-3 | [End a session](3-flows/15-console/CON-3-end-a-session.png) |
| CON-4 | [Work on a case](3-flows/15-console/CON-4-work-on-a-case.png) |
| CON-5 | [Recover a stopped application](3-flows/15-console/CON-5-recover-a-stopped-application.png) |
| CON-6 | [Search the log and handle legal holds](3-flows/15-console/CON-6-search-the-log-and-handle-legal-holds.png) |
| CON-7 | [Propose and approve a blocklist](3-flows/15-console/CON-7-propose-and-approve-a-blocklist.png) |

## Order of the use cases in practice

| ID | Diagram |
|---|---|
| J-1 | [Order of the use cases when all goes well](4-journey/01-order-of-use-cases.png) |
| J-2 | [One application across all services](4-journey/02-end-to-end-sequence.png) |
| J-3 | [Status of an application](4-journey/03-status-of-an-application.png) |
| J-4 | [When an application takes another path](4-journey/04-when-it-goes-differently.png) |
| J-5 | [Jobs that run without a request](4-journey/05-jobs-in-a-day.png) |
| J-6 | [After the application has ended](4-journey/06-after-the-application.png) |
