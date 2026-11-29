# Phase 4 — Testing (MT19 – MT22)

> **Status:** Starting 2026-10-24
> **Scope:** Unit tests → `@WebMvcTest` → `@DataJpaTest` with Testcontainers → End-to-end integration tests.
> **Why this phase matters:** FAANG SDE2 bar explicitly requires tested code. Everything we built in Phases 1-3 becomes **verifiable** here. Tests also freeze your current understanding — if a future refactor breaks behavior, tests fail loudly.

---

## The four micro-tasks

### MT19 — Unit tests (Mockito)
- `UserServiceImpl` — register happy path, duplicate email, map correctness.
- `AuthServiceImpl` — login happy path, `AuthenticationManager` wiring.
- `JwtService` — issue + extract round-trip, bad signature, expired, missing claims.
- All with mocked collaborators (repository, encoder, manager). **No Spring context, no DB.**

### MT20 — `@WebMvcTest` controller tests (MockMvc + jsonPath)
- `UserController.register` — 201 happy, 400 validation, 409 duplicate email.
- `UserController.getMe` — 200 with `@AuthenticationPrincipal` injection via `@WithMockUser`.
- `AuthController.login` — 200 happy, 401 bad credentials.
- Tests load **only** the web layer + the controller — fast, focused.

### MT21 — `@DataJpaTest` repository tests (Testcontainers MySQL)
- `UserRepository.findByEmail` + `existsByEmail` against **real MySQL via Testcontainers**.
- Spring runs Flyway on the test container before each test.
- Catches real-DB behaviors: UNIQUE constraints, case sensitivity, `DATETIME(6)` precision.

### MT22 — Full end-to-end integration test (Testcontainers)
- One `@SpringBootTest` that boots the full app against Testcontainers MySQL.
- Scenario: register → admin approves → login → `/me` → bad token rejected.
- The ultimate "nothing is broken end-to-end" test.

---

## The testing pyramid for this project

```
                           /\
                          /  \     MT22 — ~1 E2E (slowest, highest confidence)
                         /────\
                        /      \
                       /        \   MT20 + MT21 — ~10-15 slice tests (medium speed, medium confidence)
                      /──────────\
                     /            \
                    /              \  MT19 — ~20-30 unit tests (fast, isolated)
                   /────────────────\
```

**Rule:** write unit tests freely (cheap, fast). Write slice tests moderately. Write E2E sparingly (slow, flaky, but confidence is high).

---

## Mocking boundaries — a cheat sheet

| Testing | Mock | Don't mock | Why |
|---|---|---|---|
| **MT19 Unit (`UserServiceImpl`)** | `UserRepository`, `UserMapper`, `PasswordEncoder` | — | Service logic in isolation; no DB |
| **MT19 Unit (`JwtService`)** | — | — | Pure function tests; just assert outputs |
| **MT20 `@WebMvcTest`** | `UserService`, `AuthService` | Controller + MockMvc | Only the web layer under test |
| **MT21 `@DataJpaTest`** | — | Real MySQL via Testcontainers | Repository hits real DB |
| **MT22 E2E** | — | **Everything real** | Catches integration bugs |

---

## Why we use JUnit 5 + Mockito (both pulled in by `spring-boot-starter-test`)

- **JUnit 5** — the test runner. Discovers `@Test` methods, provides `@BeforeEach`/`@AfterEach`, parameterized tests.
- **Mockito** — the mock framework. `@Mock`, `@InjectMocks`, `when(x).thenReturn(y)`, `verify(x).method()`.
- **AssertJ** — fluent assertions. `assertThat(user).hasFieldOrPropertyWithValue("email", "foo@x.com")`.
- **MockMvc** — the Spring MVC test helper. Fakes servlet requests without starting Tomcat.

All already on your classpath — no new dependencies for MT19-20. MT21-22 add Testcontainers.

---

## Rules going forward in this phase

1. **Each MT ends with the test suite GREEN.** Not "passes most of the time" — green on every run.
2. **Flaky test = broken test.** Fix or delete. Flakes compound.
3. **Tests document behavior.** Name tests like English sentences: `register_shouldThrow_whenEmailAlreadyExists`.
4. **One assertion per concept per test.** Don't test seven things in one `@Test` method.
5. **No test touches real state across tests.** Each `@Test` is independent.

---

## Decisions to lock

**Testcontainers vs H2 for MT21:**
- H2 → in-memory, fast, but has subtly different behavior from MySQL (constraint names, case sensitivity, column types).
- **Testcontainers MySQL** → real MySQL in Docker. Catches real behaviors.

**Choice: Testcontainers.** Matches your master plan ("Testcontainers for integration tests (real MySQL, not H2)"). Also what FAANG does.

**Trade-off:** slower test startup (~15s for the container). Acceptable — only `@DataJpaTest` and `@SpringBootTest` tests boot it.

---

## Phase 4 quiz (coming at phase end)

Will cover:
- `@Mock` vs `@MockBean` vs `@Spy` — when each.
- `@WebMvcTest` vs `@SpringBootTest` — scope difference.
- Testcontainers vs H2 trade-offs.
- Mockito strict stubbing — why `UnnecessaryStubbingException`.
- `MockMvc.perform(get("/users")).andExpect(status().isOk())` — what each piece does.
- Why we `.andReturn()` the response for debugging.

---

## Next up — MT19 teach-out

Starting with `UserServiceImpl` tests — simplest, uses Mockito to mock three dependencies, exercises the register flow in isolation.
