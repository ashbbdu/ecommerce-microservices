# TEMPLATE — Structure every tutorial follows

> This is a reference, not a tutorial. Copy its section skeleton when writing a new MTxx tutorial.

---

## Section skeleton

Each tutorial file must have these sections in this order:

### 1. Title + one-line summary
```markdown
# MTxx — <feature name>

**One-liner:** <what this MT ships, in a single sentence>

**Phase:** <1/2/3/.../6>  
**Depends on:** <list prior MTs required>  
**Enables:** <future MTs that build on this>
```

### 2. Context — where we are in the build
What the project should look like before you start. One short paragraph + a list of files/types that should already exist.

### 3. Why we need this
The problem being solved. 1-2 paragraphs. Keep it concrete — tie to a user-visible or interview-worthy outcome. Avoid abstract architectural handwaving.

### 4. Core concepts
Theory you must grok before coding. Tables, bullets, short definitions. **Skip anything that doesn't inform the code you're about to write.** This is not Wikipedia.

### 5. Your task
The **spec** for what to build:
- Files to create (with paths).
- Classes/methods/annotations required.
- Design decisions already made (so user doesn't have to invent them).
- Behavior requirements.

**End this section with:** *"Attempt to write the code before scrolling further. The hint and reveal sections below are for after your first attempt."*

Then a visible divider — big enough that a scanning reader can't accidentally skip past it:
```markdown
---

## 👇 Spoilers below. Attempt the task above first. 👇

---
```

### 6. Progressive hints — three tiers
Three collapsible-style hint tiers, each more specific:

```markdown
### Hint tier 1 — direction only
<1-2 sentences pointing at the right concept/API, without naming the exact class/method>

### Hint tier 2 — specific APIs
<name the classes/annotations/methods needed, in prose, without showing code structure>

### Hint tier 3 — pseudocode skeleton
<10-15 line pseudocode outline — control flow + method signatures, no real code>
```

**Design intent:** tier 1 unblocks "where do I even start"; tier 2 unblocks "which API"; tier 3 unblocks "how do I structure this." If tier 3 isn't enough, user reveals the code.

### 7. Code reveal
Full code of every file touched by this MT. One fenced code block per file, with path above the block.

**Rules:**
- Show the FINAL state (post all fixes). No "first attempt then correction" sequences — tutorials optimize for teaching the end state cleanly.
- No invented filler. Every line in the reveal came from shipped code (or a direct, documented variation).

### 8. Line-by-line explanation
For each file in the reveal, explain every meaningful line or block. Follow the MT28/MT31 note style:

- **Class-level annotations** → explain each.
- **Fields** → why they exist, why those types/modifiers.
- **Methods** → explain line-by-line, call out non-obvious API choices.
- **Imports** → mention only when the import is itself interesting (unusual package, deliberate choice).

Don't explain what a reader can read — explain **why**. "Why `@NotNull` instead of `@NotBlank` for Duration" is the shape. "Return type is String" is not.

### 9. Acceptance criteria
Checklist of concrete signals that the task is done:
- `mvn clean compile` passes.
- Boot succeeds.
- Specific endpoint/behavior works.
- No regressions on existing endpoints.

### 10. Verification
Exact commands to prove it works:
- `curl` examples with expected output.
- Database queries (if DB-touching).
- `openssl`, `jq`, `nc`, etc. where relevant.

### 11. Interview Q&A
5-10 questions a reviewer or interviewer would ask. Each with the answer in interview-ready prose (not bullet points — natural sentences).

### 12. Common pitfalls
Numbered list. Each pitfall = one sentence describing the mistake + one sentence on the fix/root cause.

### 13. What NOT to memorize
A list of the specific API names, exact snippets, and syntactic details that are IDE/Google-able and should NOT be rote-learned. Pair with a "what TO memorize" list of the concepts worth internalizing.

### 14. Related files + MASTER_PLAN pointer
Table of files touched by this MT, with roles.

Pointer to the MT entry in `MASTER_PLAN.md` so the user can mark it done.

### 15. (Optional) Known cleanup / deferred items
If this MT ships code with intentional dead ends (dead code to clean later, deferred follow-ups), list them here with a target week for return.

---

## Style rules across all tutorials

### Language
- Primary: **Hinglish** for explanations, English for code and interview answers.
- Interview Q&A answers must be in English (they're mock-interview rehearsal).
- Theory + spec + hint sections: Hinglish is fine (natural, matches teaching voice).

### Tone
- Direct. No "we might consider" — commit to decisions.
- Explicit about **tradeoffs**: whenever two approaches exist, state which was picked and why.
- Call out **security implications** where present.
- No "clean code sermons" — explain concrete reasons, not aesthetic preferences.

### Code conventions in reveals
- Match the shipping codebase. Package paths, Lombok usage, naming conventions all as-shipped.
- Don't invent "better" versions in the tutorial; teach the shipped shape.
- If shipped code has known issues, mark them in Section 15 (known cleanup).

### Length guidance
- Simple MT (one file, one method): ~300-400 lines of markdown.
- Medium MT (3-5 files): ~500-700 lines.
- Complex MT (10+ files like MT28, or crypto-heavy like MT31): 800-1200 lines.
- If exceeding 1200 lines, consider splitting into sub-tutorials.

### What NOT to put in a tutorial
- Current project status / ephemeral progress notes.
- Opinions or "I think" clauses.
- Historical "we used to have X" context — teach the end state only.
- Multi-paragraph digressions on unrelated concepts (link to notes/ instead).
- Future work that isn't yet shipped.

---

## Example citation

The best shipped reference for Section 8 (line-by-line explanation) style is the file-by-file section of:
- `../notes/MT28_refresh_tokens.md`
- `../notes/MT31_jwks_rs256.md`

Mimic that density and clarity in the Code Reveal + Line-by-Line sections.
