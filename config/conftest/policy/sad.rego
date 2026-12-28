# Structure, traceability and lifecycle policies for architecture documents (DEC-018)
# (scripts/check-sad.py builds the inventory JSON and runs Conftest in namespace kbi.sad).
package kbi.sad

import rego.v1

required_sections := [
	"Overview",
	"Constraints",
	"Building Blocks",
	"Contracts",
	"Data",
	"Runtime View",
	"Security",
	"Failure Handling",
	"Deployment",
	"Requirement Coverage",
	"Risks and Trade-offs",
	"Open Questions",
]

deny contains message if {
	some i, j
	i < j
	input.sads[i].frontmatter.id == input.sads[j].frontmatter.id
	message := sprintf("Duplicate SAD id %s in %s and %s", [input.sads[i].frontmatter.id, input.sads[i].path, input.sads[j].path])
}

deny contains message if {
	some sad in input.sads
	startswith(sad.filename, "SAD-")
	not startswith(sad.filename, sprintf("%s-", [sad.frontmatter.id]))
	message := sprintf("%s: filename must start with %s- to match frontmatter id", [sad.path, sad.frontmatter.id])
}

deny contains message if {
	some sad in input.sads
	expected := sprintf("%s: %s", [sad.frontmatter.id, sad.frontmatter.title])
	sad.h1 != expected
	message := sprintf("%s: H1 heading must be '# %s'; found '%s'", [sad.path, expected, sad.h1])
}

deny contains message if {
	some sad in input.sads
	sad.sections != required_sections
	message := sprintf("%s: second-level sections must be %s in order; found %s", [
		sad.path,
		concat(", ", required_sections),
		concat(", ", sad.sections),
	])
}

deny contains message if {
	some sad in input.sads
	sad.diagrams == 0
	message := sprintf("%s: include at least one Mermaid diagram", [sad.path])
}

# One current architecture document per PRD: another one must supersede it.
superseded contains id if {
	some sad in input.sads
	some id in object.get(sad.frontmatter, "supersedes", [])
}

deny contains message if {
	some i, j
	i < j
	first := input.sads[i]
	second := input.sads[j]
	first.frontmatter.prd == second.frontmatter.prd
	not first.frontmatter.id in superseded
	not second.frontmatter.id in superseded
	message := sprintf("%s and %s both describe %s; the newer one must list the older one in supersedes", [first.path, second.path, first.frontmatter.prd])
}

deny contains message if {
	some sad in input.sads
	some id in object.get(sad.frontmatter, "supersedes", [])
	not id in {other.frontmatter.id | some other in input.sads; other.path != sad.path}
	message := sprintf("%s: superseded document %s does not exist", [sad.path, id])
}

# Traceability: the document covers exactly the requirements of its PRD.
deny contains message if {
	some sad in input.sads
	not input.prds[sad.frontmatter.prd]
	message := sprintf("%s: %s does not exist", [sad.path, sad.frontmatter.prd])
}

deny contains message if {
	some sad in input.sads
	some requirement in input.prds[sad.frontmatter.prd].requirements
	not requirement in sad.coverage
	message := sprintf("%s: %s of %s is missing from Requirement Coverage", [sad.path, requirement, sad.frontmatter.prd])
}

deny contains message if {
	some sad in input.sads
	prd := input.prds[sad.frontmatter.prd]
	some requirement in sad.coverage
	not requirement in prd.requirements
	message := sprintf("%s: Requirement Coverage lists %s, which %s does not define", [sad.path, requirement, sad.frontmatter.prd])
}

deny contains message if {
	some sad in input.sads
	some requirement in sad.duplicateCoverage
	message := sprintf("%s: Requirement Coverage lists %s more than once", [sad.path, requirement])
}

deny contains message if {
	some sad in input.sads
	some requirement in sad.emptyCoverage
	message := sprintf("%s: Requirement Coverage does not say how %s is met", [sad.path, requirement])
}

deny contains message if {
	some sad in input.sads
	prd := input.prds[sad.frontmatter.prd]
	some field in ["security_impact", "data_classification"]
	sad.frontmatter[field] != prd[field]
	message := sprintf("%s: %s must be %v, as in %s", [sad.path, field, prd[field], sad.frontmatter.prd])
}

deny contains message if {
	some sad in input.sads
	some decision in object.get(sad.frontmatter, "related_decisions", [])
	not input.decisions[decision]
	message := sprintf("%s: related decision %s does not exist under knowledge/decisions/", [sad.path, decision])
}

# Lifecycle: in review and approved.
is_gated(sad) if sad.frontmatter.status in {"in-review", "approved"}

deny contains message if {
	some sad in input.sads
	is_gated(sad)
	prd := input.prds[sad.frontmatter.prd]
	prd.status != "approved"
	message := sprintf("%s: status '%s' requires an approved %s; it is '%s'", [
		sad.path,
		sad.frontmatter.status,
		sad.frontmatter.prd,
		prd.status,
	])
}

deny contains message if {
	some sad in input.sads
	is_gated(sad)
	count(object.get(sad.frontmatter, "reviewers", [])) == 0
	message := sprintf("%s: status '%s' requires at least one reviewer in frontmatter.reviewers", [sad.path, sad.frontmatter.status])
}

deny contains message if {
	some sad in input.sads
	is_gated(sad)
	count(sad.placeholders) > 0
	message := sprintf("%s: status '%s' forbids unresolved placeholders (%s)", [sad.path, sad.frontmatter.status, concat(", ", sad.placeholders)])
}

sensitive(frontmatter) if frontmatter.security_impact == true

sensitive(frontmatter) if frontmatter.data_classification in {"confidential", "restricted"}

security_reviewed(frontmatter) if {
	some reviewer in object.get(frontmatter, "reviewers", [])
	regex.match(`(?i)(security|appsec|secops|infosec)`, reviewer)
}

deny contains message if {
	some sad in input.sads
	is_gated(sad)
	sensitive(sad.frontmatter)
	not security_reviewed(sad.frontmatter)
	message := sprintf("%s: security_impact or %s data requires a security reviewer in frontmatter.reviewers", [sad.path, sad.frontmatter.data_classification])
}

# Approval locks the file, so nothing in it may still be open.
deny contains message if {
	some sad in input.sads
	sad.frontmatter.status == "approved"
	count(object.get(sad.frontmatter, "approvers", [])) == 0
	message := sprintf("%s: status 'approved' requires at least one approver in frontmatter.approvers", [sad.path])
}

deny contains message if {
	some sad in input.sads
	sad.frontmatter.status == "approved"
	not sad.frontmatter.approved_at
	message := sprintf("%s: status 'approved' requires frontmatter.approved_at", [sad.path])
}

deny contains message if {
	some sad in input.sads
	sad.frontmatter.status == "approved"
	count(sad.unresolvedQuestions) > 0
	message := sprintf("%s: status 'approved' forbids unresolved Open Questions (%d remaining)", [sad.path, count(sad.unresolvedQuestions)])
}

deny contains message if {
	some sad in input.sads
	sad.frontmatter.status == "approved"
	some decision in object.get(sad.frontmatter, "related_decisions", [])
	status := input.decisions[decision]
	status != "decided"
	message := sprintf("%s: status 'approved' requires related decision %s to be decided; it is '%s'", [sad.path, decision, status])
}
