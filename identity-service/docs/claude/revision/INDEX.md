# Identity Service — Revision Lessons (Hinglish)

> Sequential Hinglish revision series covering the identity-service's architecture, with heavy focus on the monolith→microservices shift (HS256→RS256). Each lesson is note-friendly: concept, code snippets, why we wrote each piece, interview framings, and pitfalls.

**Started:** 2026-11-03
**Audience:** user doing SDE2 prep; taking notes while reading.

---

## Reading order

| # | Topic | Status |
|---|---|---|
| 01 | [HS256 vs RS256 — monolith decision aur microservice ki majboori](01_hs256_vs_rs256.md) | ✅ |
| 02 | [RSA key pair generation + PEM file structure](02_rsa_key_generation.md) | ✅ |
| 03 | [`JwtService.initKeys()` — PEM to Java key loading](03_jwtservice_init_keys.md) | ✅ |
| 04 | [`JwtService.issueToken()` — JWT banane ka pura flow + har claim ka matlab](04_issue_token.md) | ✅ |
| 05 | [`JwksController` — public key ko kaise expose karte hain](05_jwks_controller.md) | 📖 reference only (controller removed 2026-11-13, lesson kept as design reference for rewrite) |
| 06 | [`SecurityConfig` — JWKS endpoint public + filter chain basics](06_security_config.md) | ✅ |
| 07 | [End-to-end login + verify flow — pura picture jodna](07_end_to_end_flow.md) | ✅ |

---

## How to use

- Pehle `01_hs256_vs_rs256.md` padho.
- Agar koi concept pe doubt → user ko bolo, deep dive before moving on.
- Har lesson self-contained hai but build karti hai previous ones pe.
- Interview framings har lesson ke end mein — zaroor pado.

## Related

- `../notes/MT31_jwks_rs256.md` — reference-style English note on same material.
- `../MASTER_PLAN.md` — overall project roadmap.
