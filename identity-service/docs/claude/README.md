# Claude mentoring context

This folder is the **canonical home** for the mentoring plan and the standing rules Claude uses while coaching you through the e-commerce microservices SDE2-prep build.

| File | Purpose |
|---|---|
| **`MASTER_PLAN.md`** | **The main one.** 10-week schedule, 6-core service plan, Jan 2027 extensions, full micro-task checklist for identity-service, current state, session log. Updated at the end of every session. |
| `USER_PROFILE.md` | Who the user is + the goal (SDE2 by Dec 31). |
| `MENTOR_CONTRACT.md` | Teaching cadence rules: concept → micro-task → user codes → review → iterate. 2–2.5 h/day. No ghost-writing. |
| `REVIEW_RULES.md` | When reviewing code: judge only what's shipped. Missing features ≠ demerits. |
| `REFERENCE_TASK_MANAGEMENT.md` | Style/structure notes from the user's prior `task-management.zip` project — the pattern we mirror. |

## How this interacts with Claude's memory system

Claude's memory system auto-loads from `~/.claude/projects/<project-slug>/memory/`. Those files are now short **pointer stubs** that reference this folder as the source of truth. When Claude updates the plan, it updates **this folder** — the memory stubs just redirect.

**Why this folder is canonical:**
- You can see it in your editor and file browser.
- You can version-control it with the project when you add git.
- No duplication / drift risk.

## If you ever need Claude to re-sync

If something drifts (file edited by hand, memory pointers out of date), tell Claude:
> "re-sync claude context from docs/claude"

Claude will re-read every file in this folder and update memory stubs accordingly.
