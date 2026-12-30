/*
 * C4 model of KM Banking's services (DEC-013 K8, STD-ARCH-08, STD-DOC-03).
 * Validated by scripts/check-c4.py with the Structurizr CLI; every application under services/ must be
 * a container here, with the identifier of its directory. Whether it is accurate is a review question.
 */
workspace "KM Banking" "The services of KM Banking and how they relate." {

    model {
        developer = person "Developer" "Builds services and delivers them locally (scripts/deliver-local.py)."

        staff = person "Staff" "Auditors, compliance officers and operators (PRD-003)."

        kbi = softwareSystem "KM Banking services" "The services run locally with Docker Compose (DEC-013 K24). Each service is a container here, with its database and relationships." {
            audit = container "audit" "Keeps the signed audit log of every service; search and legal holds for staff (PRD-003, SAD-003)." "Java 21, Spring Boot"
            auditDb = container "Audit database" "The hash chain, legal holds, record periods and the outbox of audit." "PostgreSQL 17" "Database"
            application = container "application" "Keeps the consent and the encrypted, versioned customer data of each onboarding application (PRD-001, SAD-001)." "Java 21, Spring Boot"
            applicationDb = container "Application database" "Consent, data versions, record periods and the outbox of application." "PostgreSQL 17" "Database"
            onboarding = container "onboarding" "Runs the workflow of each onboarding application and is the only writer of its status (PRD-001, SAD-001)." "Java 21, Spring Boot"
            onboardingDb = container "Onboarding database" "Workflow state, timers, commands, record periods and the outbox of onboarding." "PostgreSQL 17" "Database"
            identity = container "identity" "Verifies phone numbers, binds a device and a passkey to each application and issues step tokens (PRD-001, SAD-001)." "Java 21, Spring Boot"
            identityDb = container "Identity database" "Subjects, verifications, devices, passkeys, record periods and the outbox of identity." "PostgreSQL 17" "Database"
            screening = container "screening" "Checks each applicant against the watchlists, the blocklist, the existing customers and the open applications (PRD-001, SAD-001)." "Java 21, Spring Boot"
            screeningDb = container "Screening database" "Checks, possible matches, keyed identity numbers, the blocklist, policies and the outbox of screening." "PostgreSQL 17" "Database"
            ekyc = container "ekyc" "Checks the captured identity card and face of each applicant and reports scores and reason codes (PRD-001, SAD-001)." "Java 21, Spring Boot"
            ekycDb = container "eKYC database" "Checks, scores, counted captures, policies and the outbox of ekyc." "PostgreSQL 17" "Database"
            risk = container "risk" "Decides about each application from the eKYC, screening and number owner results, by approved rules (PRD-001, SAD-001)." "Java 21, Spring Boot"
            riskDb = container "Risk database" "Decisions, what each was decided from, rule versions and the outbox of risk." "PostgreSQL 17" "Database"
            review = container "review" "Queues the applications sent to people and reports what two reviewers decided, opening masked values with an audit entry (PRD-001, SAD-001)." "Java 21, Spring Boot"
            reviewDb = container "Review database" "Cases, assignments, proposals and the outbox of review." "PostgreSQL 17" "Database"
            provisioning = container "provisioning" "Opens and closes the customer record and account of an approved, signed application, creating nothing twice (PRD-001, SAD-001)." "Java 21, Spring Boot"
            provisioningDb = container "Provisioning database" "Requests, tries, evidence and the outbox of provisioning." "PostgreSQL 17" "Database"
            document = container "document" "Keeps the files of each application, encrypted, hands out one-time read grants and has the terms signed (PRD-001, SAD-001)." "Java 21, Spring Boot"
            documentDb = container "Document database" "File records, wrapped application keys, read grants, signings, record periods and the outbox of document." "PostgreSQL 17" "Database"
            documentObjects = container "Document object store" "The encrypted files of the applications; only document holds its credential (DEC-029)." "SeaweedFS, S3 API" "Database"
            integration = container "integration" "Puts every outside system behind an adapter with limits, breakers and a fixed set of outcomes (PRD-002, SAD-002)." "Java 21, Spring Boot"
            integrationDb = container "Integration database" "Provider operations and callbacks without their data, record periods and the outbox of integration." "PostgreSQL 17" "Database"
            simulator = container "Provider simulator" "Answers for the outside systems that have no client yet (DEC-024); local stack and tests only." "Python" "Infrastructure"
            kafka = container "Kafka" "Carries the services' events; one KRaft node, TLS and a SCRAM identity per service (DEC-010 Q7, DEC-017 Q1)." "Apache Kafka 4.4" "Infrastructure"
            connect = container "Kafka Connect" "Publishes each service's outbox with a Debezium connector (DEC-019 Q3)." "Kafka Connect with Debezium" "Infrastructure"
            keycloak = container "Keycloak" "Issues staff and service tokens over TLS (DEC-019 Q2)." "Keycloak 26" "Infrastructure"
            keycloakDb = container "Keycloak database" "Users, clients and sessions of Keycloak." "PostgreSQL 17" "Database"
            bao = container "OpenBao" "Holds the signing and wrapping keys and performs their operations (DEC-020)." "OpenBao Transit" "Infrastructure"
            jaeger = container "Jaeger" "Collects and shows the services' traces (DEC-013 K26 Q3)." "Jaeger 2" "Infrastructure"
            prometheus = container "Prometheus" "Receives the services' metrics over OTLP and evaluates their SLO rules (DEC-013 K38 Q2)." "Prometheus 3" "Infrastructure"
            mailpit = container "Mailpit" "Keeps every mail the services send; nothing leaves the machine." "Mailpit" "Infrastructure"
            registry = container "Local registry" "Holds the signed images that delivery deploys by digest (DEC-013 K24 Q3)." "OCI registry" "Infrastructure"
        }

        developer -> registry "Pushes signed images through local delivery" "OCI"
        connect -> kafka "Publishes the services' events" "Kafka protocol, TLS, SCRAM"
        keycloak -> keycloakDb "Reads and writes" "JDBC, TLS"
        staff -> audit "Searches the log, asks for and confirms legal holds, replays dead letters" "HTTPS, JSON, token"
        staff -> keycloak "Signs in" "OIDC over HTTPS"
        audit -> auditDb "Reads and writes; appends to the hash chain" "JDBC, TLS"
        kafka -> audit "Delivers audit events, checkpoints and account events" "Kafka protocol, TLS, SCRAM"
        audit -> kafka "Writes dead letters" "Kafka protocol, TLS, SCRAM"
        connect -> auditDb "Reads the outbox changes of audit" "Logical replication, TLS"
        audit -> bao "Signs and verifies the daily hash" "HTTPS"
        audit -> keycloak "Reads the token signing keys" "HTTPS"
        audit -> jaeger "Sends traces" "OTLP over HTTP"
        audit -> prometheus "Sends metrics" "OTLP over HTTP"
        application -> applicationDb "Reads and writes consent and data versions" "JDBC, TLS"
        kafka -> application "Delivers status, account and legal hold events" "Kafka protocol, TLS, SCRAM"
        application -> kafka "Writes dead letters" "Kafka protocol, TLS, SCRAM"
        connect -> applicationDb "Reads the outbox changes of application" "Logical replication, TLS"
        application -> keycloak "Reads the token signing keys" "HTTPS"
        application -> jaeger "Sends traces" "OTLP over HTTP"
        application -> prometheus "Sends metrics" "OTLP over HTTP"
        staff -> application "Replays dead letters" "HTTPS, token"
        onboarding -> onboardingDb "Reads and writes the workflow" "JDBC, TLS"
        kafka -> onboarding "Delivers results, account and legal hold events" "Kafka protocol, TLS, SCRAM"
        onboarding -> kafka "Writes dead letters" "Kafka protocol, TLS, SCRAM"
        connect -> onboardingDb "Reads the outbox changes of onboarding" "Logical replication, TLS"
        onboarding -> application "Records consent and customer data" "HTTPS, JSON, token"
        onboarding -> identity "Verifies phone numbers, binds devices and reads step token keys" "HTTPS, JSON, token"
        onboarding -> keycloak "Gets its tokens and reads the token signing keys" "HTTPS"
        onboarding -> jaeger "Sends traces" "OTLP over HTTP"
        onboarding -> prometheus "Sends metrics" "OTLP over HTTP"
        staff -> onboarding "Retries and abandons applications, replays dead letters" "HTTPS, token"
        screening -> screeningDb "Reads and writes checks and the blocklist" "JDBC, TLS"
        kafka -> screening "Delivers commands, status, account and legal hold events" "Kafka protocol, TLS, SCRAM"
        screening -> kafka "Writes dead letters" "Kafka protocol, TLS, SCRAM"
        connect -> screeningDb "Reads the outbox changes of screening" "Logical replication, TLS"
        screening -> application "Reads the data of an applicant" "HTTPS, JSON, token"
        screening -> integration "Searches the watchlists and the existing customers" "HTTPS, JSON, token"
        screening -> keycloak "Gets its tokens and reads the token signing keys" "HTTPS"
        screening -> jaeger "Sends traces" "OTLP over HTTP"
        screening -> prometheus "Sends metrics" "OTLP over HTTP"
        staff -> screening "Proposes and approves the blocklist, replays dead letters" "HTTPS, JSON, token"
        ekyc -> ekycDb "Reads and writes checks and captures" "JDBC, TLS"
        kafka -> ekyc "Delivers commands, status, account and legal hold events" "Kafka protocol, TLS, SCRAM"
        ekyc -> kafka "Writes dead letters" "Kafka protocol, TLS, SCRAM"
        connect -> ekycDb "Reads the outbox changes of ekyc" "Logical replication, TLS"
        ekyc -> document "Reads the captured files with one-time grants" "HTTPS, JSON, token"
        ekyc -> application "Reads consents and writes the chip data of an applicant" "HTTPS, JSON, token"
        ekyc -> integration "Checks the chip, the national record, the text, the face and attacks" "HTTPS, JSON, token"
        ekyc -> keycloak "Gets its tokens and reads the token signing keys" "HTTPS"
        ekyc -> jaeger "Sends traces" "OTLP over HTTP"
        ekyc -> prometheus "Sends metrics" "OTLP over HTTP"
        staff -> ekyc "Replays dead letters" "HTTPS, token"
        risk -> riskDb "Reads and writes decisions" "JDBC, TLS"
        kafka -> risk "Delivers commands, status, account and legal hold events" "Kafka protocol, TLS, SCRAM"
        risk -> kafka "Writes dead letters" "Kafka protocol, TLS, SCRAM"
        connect -> riskDb "Reads the outbox changes of risk" "Logical replication, TLS"
        risk -> ekyc "Reads the eKYC check of an application" "HTTPS, JSON, token"
        risk -> screening "Reads the screening of an application" "HTTPS, JSON, token"
        risk -> identity "Reads the number owner result" "HTTPS, JSON, token"
        risk -> keycloak "Gets its tokens and reads the token signing keys" "HTTPS"
        risk -> jaeger "Sends traces" "OTLP over HTTP"
        risk -> prometheus "Sends metrics" "OTLP over HTTP"
        staff -> risk "Replays dead letters" "HTTPS, token"
        review -> reviewDb "Reads and writes cases" "JDBC, TLS"
        kafka -> review "Delivers commands, status, account and legal hold events" "Kafka protocol, TLS, SCRAM"
        review -> kafka "Writes dead letters" "Kafka protocol, TLS, SCRAM"
        connect -> reviewDb "Reads the outbox changes of review" "Logical replication, TLS"
        review -> risk "Reads the decision behind a case" "HTTPS, JSON, token"
        review -> ekyc "Reads the eKYC findings of a case" "HTTPS, JSON, token"
        review -> screening "Reads the possible matches of a case" "HTTPS, JSON, token"
        review -> document "Lists files and reads them once with a grant" "HTTPS, token"
        review -> keycloak "Gets its tokens and reads the token signing keys" "HTTPS"
        review -> jaeger "Sends traces" "OTLP over HTTP"
        review -> prometheus "Sends metrics" "OTLP over HTTP"
        staff -> review "Decides cases and replays dead letters" "HTTPS, token"
        provisioning -> provisioningDb "Reads and writes requests" "JDBC, TLS"
        kafka -> provisioning "Delivers provisioning and closure commands, decisions, signatures and lifecycle events" "Kafka protocol, TLS, SCRAM"
        provisioning -> kafka "Writes dead letters" "Kafka protocol, TLS, SCRAM"
        connect -> provisioningDb "Reads the outbox changes of provisioning" "Logical replication, TLS"
        provisioning -> application "Reads the applicant data" "HTTPS, JSON, token"
        provisioning -> integration "Creates and closes core banking records" "HTTPS, JSON, token"
        provisioning -> keycloak "Gets its tokens and reads the token signing keys" "HTTPS"
        provisioning -> jaeger "Sends traces" "OTLP over HTTP"
        provisioning -> prometheus "Sends metrics" "OTLP over HTTP"
        staff -> provisioning "Reads account openings and replays dead letters" "HTTPS, token"
        document -> documentDb "Reads and writes file records, grants and signings" "JDBC, TLS"
        document -> documentObjects "Writes, reads and deletes encrypted files" "S3 API over TLS"
        kafka -> document "Delivers commands, e-signature results, status, account and legal hold events" "Kafka protocol, TLS, SCRAM"
        document -> kafka "Writes dead letters" "Kafka protocol, TLS, SCRAM"
        connect -> documentDb "Reads the outbox changes of document" "Logical replication, TLS"
        document -> bao "Creates and unwraps the data keys of applications" "HTTPS"
        document -> application "Reads the data of an applicant" "HTTPS, JSON, token"
        document -> integration "Asks for the signature of the terms" "HTTPS, JSON, token"
        document -> identity "Reads the step token signing keys" "HTTPS"
        document -> keycloak "Gets its tokens and reads the token signing keys" "HTTPS"
        document -> jaeger "Sends traces" "OTLP over HTTP"
        document -> prometheus "Sends metrics" "OTLP over HTTP"
        integration -> document "Reads images with a one-time grant" "HTTPS, token"
        staff -> document "Replays dead letters" "HTTPS, token"
        identity -> identityDb "Reads and writes subjects, devices and passkeys" "JDBC, TLS"
        kafka -> identity "Delivers commands, status, account and legal hold events" "Kafka protocol, TLS, SCRAM"
        identity -> kafka "Writes dead letters" "Kafka protocol, TLS, SCRAM"
        connect -> identityDb "Reads the outbox changes of identity" "Logical replication, TLS"
        identity -> application "Reads the identity number and name of an applicant" "HTTPS, JSON, token"
        identity -> integration "Sends codes and asks who a number is registered to" "HTTPS, JSON, token"
        identity -> keycloak "Gets its tokens and reads the token signing keys" "HTTPS"
        identity -> jaeger "Sends traces" "OTLP over HTTP"
        identity -> prometheus "Sends metrics" "OTLP over HTTP"
        staff -> identity "Replays dead letters" "HTTPS, token"
        integration -> integrationDb "Reads and writes provider operations and callbacks" "JDBC, TLS"
        kafka -> integration "Delivers status, account and legal hold events" "Kafka protocol, TLS, SCRAM"
        integration -> kafka "Writes dead letters" "Kafka protocol, TLS, SCRAM"
        connect -> integrationDb "Reads the outbox changes of integration" "Logical replication, TLS"
        integration -> simulator "Calls the providers" "HTTPS, JSON"
        simulator -> integration "Sends signing results" "HTTPS, signed callback"
        integration -> mailpit "Sends email" "SMTP"
        integration -> keycloak "Reads the token signing keys" "HTTPS"
        integration -> jaeger "Sends traces" "OTLP over HTTP"
        integration -> prometheus "Sends metrics" "OTLP over HTTP"
        staff -> integration "Replays dead letters" "HTTPS, token"
    }

    views {
        systemContext kbi "Context" "The people who use the KM Banking services." {
            include *
            autoLayout lr
        }

        container kbi "Containers" "The services, their databases and the infrastructure they use." {
            include *
            autoLayout lr
        }

        styles {
            element "Person" {
                shape Person
            }
            element "Database" {
                shape Cylinder
            }
        }
    }

    configuration {
        scope softwaresystem
    }
}
