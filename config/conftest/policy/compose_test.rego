package kbi.compose_test

import rego.v1

import data.kbi.compose

service := {
	"image": "${APP_IMAGE:?set by the delivery script}",
	"environment": {"APP_DB_PASSWORD": "${APP_DB_PASSWORD:?required}", "APP_MODE": "local", "SPRING_MAIN_BANNER_MODE": "off"},
	"volumes": ["data:/var/lib/data"],
	"read_only": true,
	"security_opt": ["no-new-privileges:true"],
	"cap_drop": ["ALL"],
	"healthcheck": {"test": ["CMD", "probe"]},
	"deploy": {"resources": {"limits": {"memory": "256m", "cpus": "0.5"}}},
	"stop_grace_period": "30s",
}

with_service(changes) := {"services": {"app": object.union(service, changes)}}

without(key) := {"services": {"app": object.remove(service, [key])}}

test_compliant_service_passes if {
	count(compose.deny) == 0 with input as {"services": {"app": service}}
}

test_digest_pinned_image_passes if {
	count(compose.deny) == 0 with input as with_service({"image": "postgres:17@sha256:abcd"})
}

test_tag_only_image_is_denied if {
	compose.deny["app: pin the image by digest, or let the delivery script set it by digest (DEC-013 K24)"] with input as with_service({"image": "postgres:17"})
}

test_missing_healthcheck_is_denied if {
	compose.deny["app: declare a healthcheck (STD-OBS-07)"] with input as without("healthcheck")
}

test_missing_limits_are_denied if {
	compose.deny["app: set deploy.resources.limits.memory (STD-REL-10)"] with input as {"services": {"app": object.union(object.remove(service, ["deploy"]), {"deploy": {"resources": {"limits": {"cpus": "1"}}}})}}
	compose.deny["app: set deploy.resources.limits.cpus (STD-REL-10)"] with input as without("deploy")
}

test_hardening_is_required if {
	compose.deny["app: set read_only: true; give writable paths a tmpfs or a named volume (SEC-15)"] with input as without("read_only")
	compose.deny["app: add security_opt no-new-privileges:true (SEC-15)"] with input as without("security_opt")
	compose.deny["app: drop all capabilities (cap_drop: [ALL]) (SEC-15)"] with input as with_service({"cap_drop": ["NET_RAW"]})
	compose.deny["app: must not run privileged (SEC-15)"] with input as with_service({"privileged": true})
	compose.deny["app: must not use the host network (SEC-15)"] with input as with_service({"network_mode": "host"})
}

test_host_mounts_are_denied if {
	compose.deny["app: ./data:/var/lib/data mounts a host directory; use a named volume (DEC-013 K24)"] with input as with_service({"volumes": ["./data:/var/lib/data"]})
	compose.deny["app: bind mount of /srv; use a named volume (DEC-013 K24)"] with input as with_service({"volumes": [{"type": "bind", "source": "/srv", "target": "/srv"}]})
}

gateway(ports) := {"services": {"gateway": object.union(object.remove(service, ["environment"]), {"ports": ports, "networks": ["edge"]})}}

test_the_way_in_may_publish_on_this_machine if {
	count(compose.deny) == 0 with input as gateway(["127.0.0.1:18300:8080"])
}

test_a_core_service_publishes_no_port if {
	message := "audit: publishes a port; only gateway, jaeger, kafka, keycloak, mailpit, prometheus, registry may (PRD-004 AC-003)"
	compose.deny[message] with input as {"services": {"audit": object.union(service, {"ports": ["127.0.0.1:18201:8080"]})}}
}

test_ports_must_bind_localhost if {
	compose.deny["gateway: publish port 8080:8080 on 127.0.0.1 only (SEC-15)"] with input as gateway(["8080:8080"])
	compose.deny["gateway: publish port 8080 on host_ip 127.0.0.1 only (SEC-15)"] with input as gateway([{"published": 8080, "target": 8080}])
}

test_non_secret_names_may_be_literals if {
	count(compose.deny) == 0 with input as with_service({"environment": {"APP_TOKEN_ISSUER": "http://localhost", "APP_DB_PASSWORD": "${APP_DB_PASSWORD}"}})
}

test_literal_secrets_are_denied if {
	compose.deny["app: APP_DB_PASSWORD must come from a variable, not a literal (DEC-013 K24)"] with input as with_service({"environment": {"APP_DB_PASSWORD": "changeit"}})
	compose.deny["app: APP_SIGNING_KEY must come from a variable, not a literal (DEC-013 K24)"] with input as with_service({"environment": ["APP_SIGNING_KEY=abc="]})
	compose.deny["app: APP_RETIRED_KEYS must come from a variable, not a literal (DEC-013 K24)"] with input as with_service({"environment": {"APP_RETIRED_KEYS": "abc="}})
}

test_environment_names_follow_the_service_or_a_framework if {
	count(compose.deny) == 0 with input as {"services": {"app-db": object.union(object.remove(service, ["environment"]), {"environment": {"APP_DB_MODE": "x", "POSTGRES_DB": "app", "OTEL_SERVICE_NAME": "app", "JAVA_TOOL_OPTIONS": "-Xss1m"}, "networks": ["app-data"]})}, "networks": {"app-data": {"internal": true}}}
	compose.deny["app: DB_URL must be named APP_<NAME> or start with a framework prefix (SPRING_, MANAGEMENT_, OTEL_, POSTGRES_, JAVA_TOOL_OPTIONS, KC_) (STD-CFG-03)"] with input as with_service({"environment": {"DB_URL": "x"}})
	compose.deny["app: OTHER_MODE must be named APP_<NAME> or start with a framework prefix (SPRING_, MANAGEMENT_, OTEL_, POSTGRES_, JAVA_TOOL_OPTIONS, KC_) (STD-CFG-03)"] with input as with_service({"environment": ["OTHER_MODE=x"]})
	compose.deny["app: app_mode must be upper snake case (STD-CFG-03)"] with input as with_service({"environment": {"app_mode": "x"}})
}

test_stop_grace_period_covers_the_shutdown_phase if {
	count(compose.deny) == 0 with input as with_service({"stop_grace_period": "1m"})
	compose.deny["app: set stop_grace_period to at least 30s (STD-REL-07)"] with input as without("stop_grace_period")
	compose.deny["app: stop_grace_period 10s is shorter than 30s (STD-REL-07)"] with input as with_service({"stop_grace_period": "10s"})
}

database := object.union(object.remove(service, ["image", "environment", "ports"]), {"image": "postgres:17@sha256:abcd", "networks": ["app-data"]})

owned := {
	"services": {
		"app": object.union(service, {"environment": {"SPRING_DATASOURCE_URL": "jdbc:postgresql://app-db:5432/app"}, "networks": ["services", "app-data"]}),
		"app-db": database,
		"other": object.union(object.remove(service, ["environment"]), {"environment": {"OTHER_MODE": "local"}, "networks": ["services"]}),
	},
	"networks": {"services": {}, "app-data": {"internal": true}},
}

test_database_reached_only_by_its_owner_passes if {
	count(compose.deny) == 0 with input as owned
}

test_database_on_another_network_is_denied if {
	compose.deny["app-db: join only the network app-data, so that only app reaches it (DEC-013 K9)"] with input as json.patch(owned, [{"op": "replace", "path": "/services/app-db/networks", "value": ["app-data", "services"]}])
	compose.deny["app-db: join only the network app-data, so that only app reaches it (DEC-013 K9)"] with input as json.patch(owned, [{"op": "remove", "path": "/services/app-db/networks"}])
}

test_data_network_must_be_internal if {
	compose.deny["app-db: declare the network app-data with internal: true (DEC-013 K9)"] with input as json.patch(owned, [{"op": "replace", "path": "/networks/app-data", "value": {}}])
}

test_another_service_on_the_data_network_is_denied if {
	compose.deny["other: must not join app-data, the network of app's database (DEC-013 K9)"] with input as json.patch(owned, [{"op": "replace", "path": "/services/other/networks", "value": {"services": {}, "app-data": {}}}])
}

test_another_service_naming_the_database_is_denied if {
	compose.deny["other: SPRING_DATASOURCE_URL names app-db, which belongs to app (DEC-013 K9)"] with input as json.patch(owned, [{"op": "add", "path": "/services/other/environment", "value": {"SPRING_DATASOURCE_URL": "jdbc:postgresql://app-db:5432/app"}}])
}

test_no_service_mounts_the_engine_socket if {
	some message in compose.deny with input as with_service({"volumes": ["/var/run/docker.sock:/var/run/docker.sock"]})
	contains(message, "mounts a host directory")
}

relayed := {
	"services": {
		"audit": object.union(service, {"networks": ["audit-data"]}),
		"connect": object.union(service, {"networks": ["events", "audit-data"]}),
		"audit-db": object.union(database, {"networks": ["audit-data"]}),
	},
	"networks": {"events": {}, "audit-data": {"internal": true}},
}

test_connect_reaches_an_onboarding_database if {
	count({m | some m in compose.deny; contains(m, "must not join")}) == 0 with input as relayed
}

test_connect_must_not_reach_another_database if {
	compose.deny["connect: must not join app-data, the network of app's database (DEC-013 K9)"] with input as json.patch(owned, [{"op": "add", "path": "/services/connect", "value": object.union(service, {"networks": ["app-data"]})}])
}

test_keycloak_variables_of_the_image_pass if {
	count({m | some m in compose.deny; contains(m, "STD-CFG-03")}) == 0 with input as with_service({"environment": {"KC_DB": "postgres"}})
}

# The gateway as a service of its own, on the given networks.
with_gateway(joined) := json.patch(owned, [{"op": "add", "path": "/services/gateway", "value": object.union(object.remove(service, ["environment"]), {"environment": {"GATEWAY_APP_URL": "https://bff:8080"}, "networks": joined})}])

test_gateway_on_the_edge_alone_passes if {
	count(compose.deny) == 0 with input as with_gateway(["edge"])
}

test_gateway_that_reaches_the_services_is_denied if {
	compose.deny["gateway: join only the network edge, so that it reaches no core service (SAD-004)"] with input as with_gateway(["edge", "services"])
}
