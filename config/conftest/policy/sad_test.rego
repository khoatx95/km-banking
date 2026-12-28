package kbi.sad

import rego.v1

sections := [
	"Overview", "Constraints", "Building Blocks", "Contracts", "Data", "Runtime View", "Security",
	"Failure Handling", "Deployment", "Requirement Coverage", "Risks and Trade-offs", "Open Questions",
]

document := {
	"path": "docs/architecture/SAD-001-orders.md",
	"filename": "SAD-001-orders.md",
	"h1": "SAD-001: Orders Architecture",
	"sections": sections,
	"frontmatter": {
		"id": "SAD-001",
		"title": "Orders Architecture",
		"prd": "PRD-001",
		"status": "approved",
		"owner": "@team-orders",
		"reviewers": ["@security-lead"],
		"approvers": ["@product-lead"],
		"approved_at": "2026-12-28",
		"security_impact": true,
		"data_classification": "restricted",
		"related_decisions": ["DEC-001"],
	},
	"diagrams": 1,
	"coverage": ["FR-001", "NFR-001"],
	"duplicateCoverage": [],
	"emptyCoverage": [],
	"placeholders": [],
	"unresolvedQuestions": [],
}

inventory := {
	"sads": [document],
	"prds": {"PRD-001": {
		"status": "approved",
		"security_impact": true,
		"data_classification": "restricted",
		"requirements": ["FR-001", "NFR-001"],
	}},
	"decisions": {"DEC-001": "decided", "DEC-002": "pending"},
}

# The findings after one JSON patch operation on the valid inventory.
findings(op, path, value) := messages if {
	patched := json.patch(inventory, [{"op": op, "path": path, "value": value}])
	messages := deny with input as patched
}

mentions(messages, text) if {
	some message in messages
	contains(message, text)
}

test_valid_document if count(deny) == 0 with input as inventory

test_filename if mentions(findings("replace", "/sads/0/filename", "SAD-002-orders.md"), "filename must start with SAD-001-")

test_heading if mentions(findings("replace", "/sads/0/h1", "SAD-001: Other"), "H1 heading must be")

test_sections if mentions(findings("remove", "/sads/0/sections/3", null), "second-level sections must be")

test_diagram if mentions(findings("replace", "/sads/0/diagrams", 0), "at least one Mermaid diagram")

test_duplicate_id if mentions(findings("add", "/sads/1", object.union(document, {"path": "b"})), "Duplicate SAD id SAD-001")

successor(extra) := object.union(document, {
	"path": "docs/architecture/SAD-002-orders.md",
	"filename": "SAD-002-orders.md",
	"h1": "SAD-002: Orders Architecture",
	"frontmatter": object.union({"id": "SAD-002"}, extra),
})

test_second_document_must_supersede if mentions(findings("add", "/sads/1", successor({})), "must list the older one in supersedes")

test_superseding_document if count(findings("add", "/sads/1", successor({"supersedes": ["SAD-001"]}))) == 0

test_unknown_superseded if mentions(findings("add", "/sads/0/frontmatter/supersedes", ["SAD-009"]), "superseded document SAD-009 does not exist")

test_unknown_prd if mentions(findings("replace", "/sads/0/frontmatter/prd", "PRD-009"), "PRD-009 does not exist")

test_missing_requirement if mentions(findings("replace", "/sads/0/coverage", ["FR-001"]), "NFR-001 of PRD-001 is missing")

test_invented_requirement if mentions(findings("add", "/sads/0/coverage/-", "FR-009"), "lists FR-009, which PRD-001 does not define")

test_duplicate_coverage if mentions(findings("add", "/sads/0/duplicateCoverage/-", "FR-001"), "lists FR-001 more than once")

test_empty_coverage if mentions(findings("add", "/sads/0/emptyCoverage/-", "FR-001"), "does not say how FR-001 is met")

test_classification_of_prd if mentions(findings("replace", "/sads/0/frontmatter/data_classification", "internal"), "data_classification must be restricted")

test_security_impact_of_prd if mentions(findings("replace", "/sads/0/frontmatter/security_impact", false), "security_impact must be true")

test_unknown_decision if mentions(findings("replace", "/sads/0/frontmatter/related_decisions", ["DEC-009"]), "related decision DEC-009 does not exist")

test_unapproved_prd if mentions(findings("replace", "/prds/PRD-001/status", "draft"), "requires an approved PRD-001")

test_reviewers if mentions(findings("replace", "/sads/0/frontmatter/reviewers", []), "at least one reviewer")

test_security_reviewer if mentions(findings("replace", "/sads/0/frontmatter/reviewers", ["@eng-lead"]), "requires a security reviewer")

test_placeholders if mentions(findings("add", "/sads/0/placeholders/-", "TBD"), "forbids unresolved placeholders")

test_approvers if mentions(findings("replace", "/sads/0/frontmatter/approvers", []), "at least one approver")

test_approval_date if mentions(findings("remove", "/sads/0/frontmatter/approved_at", null), "requires frontmatter.approved_at")

test_open_question if mentions(findings("add", "/sads/0/unresolvedQuestions/-", "Which?"), "forbids unresolved Open Questions")

test_pending_decision if mentions(findings("replace", "/sads/0/frontmatter/related_decisions", ["DEC-002"]), "requires related decision DEC-002 to be decided")

test_open_points_allowed_in_review if {
	review := json.patch(inventory, [
		{"op": "replace", "path": "/sads/0/frontmatter/status", "value": "in-review"},
		{"op": "replace", "path": "/sads/0/frontmatter/related_decisions", "value": ["DEC-002"]},
		{"op": "add", "path": "/sads/0/unresolvedQuestions/-", "value": "Which?"},
	])
	count(deny) == 0 with input as review
}
