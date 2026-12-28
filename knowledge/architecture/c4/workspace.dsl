/*
 * C4 model of KM Banking's services (DEC-013 K8, STD-ARCH-08, STD-DOC-03).
 * Validated by scripts/check-c4.py with the Structurizr CLI; every application under services/ must be
 * a container here, with the identifier of its directory. Whether it is accurate is a review question.
 */
workspace "KM Banking" "The services of KM Banking and how they relate." {

    model {
        developer = person "Developer" "Builds services and delivers them locally (scripts/deliver-local.py)."

        kbi = softwareSystem "KM Banking services" "The services run locally with Docker Compose (DEC-013 K24). Each service is a container here, with its database and relationships." {
            kafka = container "Kafka" "Carries the services' events; one KRaft node, no authentication until a hosted environment exists (DEC-010 Q5, Q7)." "Apache Kafka 4.4" "Infrastructure"
            jaeger = container "Jaeger" "Collects and shows the services' traces (DEC-013 K26 Q3)." "Jaeger 2" "Infrastructure"
            prometheus = container "Prometheus" "Receives the services' metrics over OTLP and evaluates their SLO rules (DEC-013 K38 Q2)." "Prometheus 3" "Infrastructure"
            mailpit = container "Mailpit" "Keeps every mail the services send; nothing leaves the machine." "Mailpit" "Infrastructure"
            registry = container "Local registry" "Holds the signed images that delivery deploys by digest (DEC-013 K24 Q3)." "OCI registry" "Infrastructure"
        }

        developer -> registry "Pushes signed images through local delivery" "OCI"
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
