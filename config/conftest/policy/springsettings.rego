# Required Spring settings of each service's default configuration (scripts/check-policies.sh runs
# Conftest with --combine over every src/main/resources/application.{yml,yaml,properties}; documents
# that activate a profile are ignored):
# - only the health endpoint is exposed, with liveness and readiness probes (DEC-013 K11 Q1);
# - console logs are structured in Elastic Common Schema (DEC-013 K11 Q2);
# - shutdown is graceful, with a phase of at most 20 seconds, inside the 30 seconds that
#   compose.rego gives a container to stop (STD-REL-07, STC-015, DEC-013 K28 Q2);
# - a service that depends on spring-boot-starter-mail (its pom.xml is in the combined input) sets
#   SMTP connect, read and write timeouts of at most 5, 10 and 10 seconds (STD-REL-01, DEC-013 K4);
# - a service that an upload passes through reads the rest of a refused one, up to the largest upload
#   (DEC-044, REGR-03): one whose contract (its openapi.yaml is in the combined input) accepts bytes,
#   or that forwards requests (spring-cloud-gateway). The size is the largest maxLength of the
#   contracts; the setting is server.tomcat.max-swallow-size.
package kbi.springsettings

import rego.v1

normalized(path) := lower(replace(replace(concat(".", [sprintf("%v", [p]) | some p in path]), "-", ""), "_", ""))

service_of(path) := name if {
	groups := regex.find_all_string_submatch_n(`([^/]+)/src/main/resources/application\.(ya?ml|properties)$`, path, 1)
	count(groups) == 1
	name := groups[0][1]
}

documents(contents) := contents if is_array(contents)

documents(contents) := [contents] if not is_array(contents)

activates_profile(document) if {
	walk(document, [path, _])
	normalized(path) == "spring.config.activate.onprofile"
}

# service name -> values of a normalized setting in the default documents
values[service][key] contains text if {
	some file in input
	service := service_of(file.path)
	some document in documents(file.contents)
	is_object(document)
	not activates_profile(document)
	walk(document, [path, value])
	not is_object(value)
	not is_array(value)
	raw := normalized(path)
	key := regex.replace(raw, `\.[0-9]+$`, "")
	text := lower(trim_space(sprintf("%v", [value])))
}

services contains service if {
	some file in input
	service := service_of(file.path)
}

required := {
	"management.endpoints.web.exposure.include": {"health"},
	"management.endpoint.health.probes.enabled": {"true"},
	"logging.structured.format.console": {"ecs"},
	"server.shutdown": {"graceful"},
}

reasons := {
	"management.endpoints.web.exposure.include": "expose only the health endpoint (DEC-013 K11 Q1)",
	"management.endpoint.health.probes.enabled": "enable the liveness and readiness probes (DEC-013 K11 Q1)",
	"logging.structured.format.console": "write console logs in Elastic Common Schema (DEC-013 K11 Q2)",
	"server.shutdown": "let requests in flight finish before stopping (STD-REL-07)",
}

deny contains message if {
	some service in services
	some key, allowed in required
	found := object.get(object.get(values, service, {}), key, set())
	not valid(found, allowed)
	message := sprintf("services/%s: default configuration must set %s to %s: %s", [service, key, concat(", ", sort(allowed)), reasons[key]])
}

valid(found, allowed) if {
	count(found) > 0
	count(found - allowed) == 0
}

shutdown_phase := "spring.lifecycle.timeoutpershutdownphase"

maximum_shutdown_phase := time.parse_duration_ns("20s")

short_enough(found) if {
	count(found) == 1
	some text in found
	time.parse_duration_ns(text) <= maximum_shutdown_phase
}

deny contains message if {
	some service in services
	found := object.get(object.get(values, service, {}), shutdown_phase, set())
	not short_enough(found)
	message := sprintf("services/%s: default configuration must set spring.lifecycle.timeout-per-shutdown-phase to a duration of at most 20s, within the container's 30s stop grace period (STD-REL-07)", [service])
}

pom_service(path) := name if {
	groups := regex.find_all_string_submatch_n(`([^/]+)/pom\.xml$`, path, 1)
	count(groups) == 1
	name := groups[0][1]
}

as_list(value) := value if is_array(value)

as_list(value) := [value] if is_object(value)

mail_services contains service if {
	some file in input
	service := pom_service(file.path)
	some dependency in as_list(object.get(object.get(file.contents.project, "dependencies", {}), "dependency", []))
	dependency.artifactId == "spring-boot-starter-mail"
}

# Jakarta Mail timeouts in milliseconds, and the most each may be (DEC-013 K4).
mail_timeouts := {
	"spring.mail.properties.mail.smtp.connectiontimeout": 5000,
	"spring.mail.properties.mail.smtp.timeout": 10000,
	"spring.mail.properties.mail.smtp.writetimeout": 10000,
}

bounded(found, maximum) if {
	count(found) == 1
	some text in found
	regex.match(`^[0-9]+$`, text)
	to_number(text) > 0
	to_number(text) <= maximum
}

deny contains message if {
	some service in mail_services
	some key, maximum in mail_timeouts
	found := object.get(object.get(values, service, {}), key, set())
	not bounded(found, maximum)
	message := sprintf("services/%s: sends mail, so the default configuration must set %s to at most %d milliseconds: Jakarta Mail waits forever otherwise (STD-REL-01, DEC-013 K4)", [service, key, maximum])
}

contract_service(path) := name if {
	groups := regex.find_all_string_submatch_n(`([^/]+)/api/openapi[^/]*\.(ya?ml|json)$`, path, 1)
	count(groups) == 1
	name := groups[0][1]
}

request_bodies(contract) := bodies if {
	operations := {body |
		some route in contract.paths
		some operation in route
		body := operation.requestBody
	}
	shared := {body | some body in contract.components.requestBodies}
	bodies := operations | shared
}

upload_type(media) if startswith(media, "image/")

upload_type("application/octet-stream")

# [service, media, maxLength or null] of each request body of bytes
uploads contains [service, media, limit] if {
	some file in input
	service := contract_service(file.path)
	some body in request_bodies(file.contents)
	some media, content in body.content
	bytes_body(media, content)
	limit := object.get(content, ["schema", "maxLength"], null)
}

bytes_body(media, _) if upload_type(media)

bytes_body(_, content) if content.schema.contentMediaType == "application/octet-stream"

deny contains message if {
	some [service, media, null] in uploads
	message := sprintf("services/%s: the contract accepts bytes as %s, so its schema must give a maxLength (DEC-044)", [service, media])
}

largest_upload := max({limit | some [_, _, limit] in uploads; is_number(limit)})

forwarding contains service if {
	some file in input
	service := pom_service(file.path)
	some dependency in as_list(object.get(object.get(file.contents.project, "dependencies", {}), "dependency", []))
	startswith(dependency.artifactId, "spring-cloud-gateway")
}

upload_path contains service if {
	some [service, _, _] in uploads
}

upload_path contains service if {
	some service in forwarding
}

units := {"": 1, "b": 1, "kb": 1024, "mb": 1048576, "gb": 1073741824}

size_bytes(text) := to_number(parts[1]) * units[parts[2]] if {
	groups := regex.find_all_string_submatch_n(`^([0-9]+)(b|kb|mb|gb)?$`, text, 1)
	count(groups) == 1
	parts := groups[0]
}

swallows(found, needed) if {
	count(found) == 1
	some text in found
	size_bytes(text) >= needed
}

deny contains message if {
	some service in upload_path
	service in services
	found := object.get(object.get(values, service, {}), "server.tomcat.maxswallowsize", set())
	not swallows(found, largest_upload)
	message := sprintf("services/%s: an upload passes through, so server.tomcat.max-swallow-size must be at least %d bytes, the largest upload of the contracts; otherwise the caller of a refused upload sees a closed connection, not the refusal (DEC-044, REGR-03)", [service, largest_upload])
}
