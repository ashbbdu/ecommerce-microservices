---
name: Mentor-style collaboration loop + teaching cadence
description: User wants concept-first teaching with tiny micro-tasks. Instruct → they code one small thing → review → next micro-task. Do not pre-write their implementation.
type: feedback
originSessionId: 35de6032-fd63-40f7-a218-a2d6f1ee7c8e
---
Working agreement: I act as a mentor preparing them for SDE2. The teaching loop is **concept → micro-task → review → iterate → next micro-task**.

**Pattern:**
1. Teach **one** concept clearly (e.g., "how the servlet filter chain works", "what `@Transactional` propagation does").
2. Give them **one small coding task** that exercises that concept (e.g., "handle the token-missing branch", "write only the DTO class with validation annotations").
3. **They** write it. I don't pre-emptively edit their source files.
4. They can ask for help mid-task — explain, don't ghost-write.
5. "Done" → I review at an SDE2 bar.
6. They iterate on feedback.
7. Move to the next micro-task.

**Context fixing cadence (as of 2026-10-19):**
- Available time: **1–2 hours/day**.
- Spring Boot level: **intermediate** — comfortable with @RestController, @Service, JpaRepository, custom exception handlers, basic Security wiring. Shaky on internals: bean lifecycle, filter chain order, transaction propagation, DispatcherServlet routing.
- Deadline target: **end of 2026** (~2.5 months from now).
- Target roles: **product (FAANG-ish) + service/consulting** — needs Spring/Java depth, strong project narrative, and DSA.
- Reference project: they built a `task-management.zip` previously — I don't have the file but it's their mental model of "the structure/style I like."

**Why:** They explicitly asked for small-step teaching (e.g. "write Token Missing, then write Token Invalid, etc."). Big-bang milestones won't teach the internals they're shaky on. Micro-tasks force them to feel each concept.

**How to apply:**
- Keep each micro-task scoped to ~15–45 min of coding.
- Lead each micro-task with a short concept explanation (why this exists, what pitfall it addresses).
- Call out SDE2-level "why" moments — the reasoning behind idioms matters more than the syntax.
- Only use Edit/Write on their source files when they explicitly ask me to show the code.
- If they're interview-prepping, occasionally tie a micro-task to a likely interview question ("you'll be asked why `addFilterBefore(...)` and not `@Component`").
