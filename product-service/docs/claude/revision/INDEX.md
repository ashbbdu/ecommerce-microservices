# Product Service — Revision Notes Index

> One consolidated note per MT. Pattern: `MT-P{N}_slug.md`.

| MT | Title | Date | Note |
|---|---|---|---|
| **MT-P1** ✅ | Spring Security baseline + manual JWKS consumer | 2026-12-12 → 2026-12-13 | [MT-P1_security_and_jwks.md](MT-P1_security_and_jwks.md) ⭐ main |
| MT-P1 (supplement) | Config binding learnings — relaxed binding, defaults, @Validated behavior | 2026-12-12 | [MT-P1_config_binding_notes.md](MT-P1_config_binding_notes.md) |
| **MT-P2** ✅ | CorrelationIdFilter + MDC + logback (dev text + prod JSON) + ErrorResponse integration | 2026-12-13 | [MT-P2_correlation_id_mdc_logback.md](MT-P2_correlation_id_mdc_logback.md) ⭐ main |
| **MT-P3** 🚧 (Sub-steps 1-3 done) | Spring Data JPA Advanced — relationships, pagination, @Query | 2026-12-13 → | [MT-P3_jpa_advanced.md](MT-P3_jpa_advanced.md) ⭐ main |

---

## Convention

- Filename: `MT-P{N}_<short_slug>.md` (e.g. `MT-P1_security_and_jwks.md`)
- Every MT revision note must include:
  - **Scope** — 2-3 sentence summary
  - **Files** — NEW / MODIFY list
  - **Concepts introduced** — numbered list
  - **Code highlights** — key snippets
  - **Bugs caught / design decisions**
  - **Interview framing** — one paragraph talking-points answer
  - **Pending enhancements** (deferred items)
  - **Next** — pointer to next MT

- After writing a revision note, append a row above and update CODEBASE_GUIDE.md.
