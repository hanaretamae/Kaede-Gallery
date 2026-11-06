# Documentation map

Each topic has one authoritative document. Link to it instead of copying its
content elsewhere.

| Document | Role |
| --- | --- |
| [`design.md`](design.md) | Requirements and specification: purpose, scope, architecture, behavior, privacy, security, phase boundaries, and deferred decisions. Authoritative for the project. |
| [`ffi.md`](ffi.md) | Specification of the Rust–Kotlin FFI contract and its change checks. |
| [`releasing.md`](releasing.md) / [`releasing.ja.md`](releasing.ja.md) | Build, release, publication-verification, and signing procedures. |
| [`performance-history.md`](performance-history.md) | Archive of dated measurements and acceptance observations. Not a statement of current status. |
| [`AI_DEVELOPMENT.md`](AI_DEVELOPMENT.md) | Detailed AI-assisted development policy. Read only the sections relevant to a task. |

Repository-level documents:

- [`../README.md`](../README.md): project entry point and usage.
- [`../CONTRIBUTING.md`](../CONTRIBUTING.md): development environment and checks.
- [`../AGENTS.md`](../AGENTS.md): common instructions for AI coding agents.
  Agent-specific files such as
  [`../.github/copilot-instructions.md`](../.github/copilot-instructions.md)
  only point to it.

Architecture decisions are currently recorded in `design.md`. Record a new
long-lived decision as an ADR under `docs/adr/` when one is needed; see
section 2.4 of `AI_DEVELOPMENT.md` for the required fields.
