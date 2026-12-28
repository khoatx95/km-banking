---
id: SAD-000
title: Template Architecture
prd: PRD-000
status: approved
owner: "@team-platform"
reviewers:
  - "@eng-lead"
approvers:
  - "@product-lead"
approved_at: "2026-12-28"
security_impact: false
data_classification: internal
related_decisions:
  - DEC-018
tags:
  - template
---

# SAD-000: Template Architecture

## Overview

State which PRD this document covers and the central idea of the solution. Copy this file to
`docs/architecture/SAD-NNN-short-slug.md`, start with status `draft`, and replace the sample content.

```mermaid
flowchart LR
  Client["Client"] --> Orders["orders"]
  Orders --> Database["PostgreSQL"]
```

## Constraints

| Constraint | Source |
| --- | --- |
| Hexagonal structure in each service | [Code architecture](../../knowledge/architecture/01-code-architecture.md) |

## Building Blocks

List each service or component with its one responsibility.

## Contracts

Name the REST resources, channels and their users. The contract files own the fields.

## Data

Name the stored data, its owner and the constraints that protect it.

## Runtime View

Show the main path and each path where the order of steps matters.

## Security

Name the callers, how they prove who they are, and what each one is refused.

## Failure Handling

Name each failure, its effect and the reaction. Say which layer repeats a call and its limit.

## Deployment

Name the containers, the settings that change, and the order of delivery.

## Requirement Coverage

| Requirement | How it is met |
| --- | --- |
| FR-001 | Ownership check in the use case |
| FR-002 | One transaction for the status and the audit entry |
| NFR-001 | Indexed read and one write |
| NFR-002 | SLO of the service |

## Risks and Trade-offs

Name what the solution makes harder and what limits the damage.

## Open Questions

None.
