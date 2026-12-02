# MT16 — JwtAuthenticationFilter: Validation Branches (Hinglish)

> **Status:** ✅ COMPLETE — all 11 branches (a-k) implemented. JWT authentication fully functional end-to-end.
> **Scope:** 11 sub-tasks (a-k) building complete JWT validation inside `JwtAuthenticationFilter.doFilterInternal`. One sub-task per failure mode + final happy path.
> **File:** `src/main/java/com/commerce/identity/security/jwt/JwtAuthenticationFilter.java`

---

## Why 11 branches instead of one big try-catch?

JWT validation mein har failure mode ka alag diagnostic + response strategy hai:
- Null header ≠ malformed token ≠ expired token ≠ user-deleted
- Attacker ko minimal info dena hai, legit client ko actionable hint dena hai
- Each branch = separate interview-worthy decision

**Industry pattern:** fail-fast with specific status codes/messages. Spring Security's own filter chain follows same granularity.

---

## MT16a — Null / blank Authorization header → pass-through

### Problem solved
Request mein `Authorization` header hi nahi hai (public endpoint like `/register`, `/health`, `/login`).

### Why at this stage
Entry condition. Agar header nahi hai to JWT parse karna hi nahi — straight pass to next filter. Downstream `AuthorizationFilter` decide karega public hai ya 403.

### What breaks without
Har request pe JWT parse try karoge → `NullPointerException` ya meaningless error → `/register` jaise public endpoint bhi break.

### Code
```java
String authHeader = request.getHeader("Authorization");

if(authHeader == null || authHeader.isBlank()) {
    filterChain.doFilter(request, response);
    return;
}
```

### Key decisions
1. **`isBlank()` not `isEmpty()`** — `"   "` (whitespace-only) bhi reject karna hai. `isEmpty()` sirf length-zero catch karta, `isBlank()` whitespace bhi.
2. **Pass-through, not 401** — hum yahan "token missing = unauthorized" assume nahi karte. Public endpoints ka decision authorization layer ka hai, authentication filter ka nahi. Separation of concerns.
3. **`return` after `doFilter`** — critical. Warna neeche ke branches (MT16b-k) bhi execute honge → NullPointerException on `authHeader.startsWith(...)`.

### Flow after pass-through
```
Our filter → AnonymousAuthenticationFilter (marks principal = anonymous)
           → AuthorizationFilter (checks URL rules)
              ├─ permitAll match → controller runs → 2xx
              └─ authenticated() required → 403 Forbidden
```

### Interview framing
> *"MT16a treats missing/blank Authorization header as a pass-through, not a failure. Authentication filter's job is to extract/validate credentials when present; authorization filter decides if the endpoint needs them. Separation of concerns — same filter serves both public and protected endpoints."*

---

## MT16b — Non-Bearer scheme → 401 "Unsupported Authorization scheme"

### Problem solved
Header present but scheme is not `Bearer` — e.g., `Basic dXNlcjpwYXNz`, `Digest ...`, or just `Bearer` (no space after).

### Why at this stage
Fail-fast on wrong scheme. Attempting to `substring(7)` on `"Basic xyz"` would corrupt parsing. Explicit scheme check = defensive programming.

### What breaks without
- `"Basic ..."` → tries to parse Basic auth creds as JWT → malformed JWT exception leaks downstream
- `"Bearer"` (no space) → `substring(7)` fails with `StringIndexOutOfBoundsException` (string too short)

### Code
```java
if(!authHeader.startsWith("Bearer ")) {
    errorResponseWriter.write(
            response,
            HttpStatus.UNAUTHORIZED,
            "Unsupported Authorization scheme",
            request.getRequestURI()
    );
    return;
}
```

### Key decisions
1. **`"Bearer "` with trailing space** — covers both wrong-scheme AND "Bearer alone with no token" cases in one check.
2. **Case-sensitive** — RFC 6750 says Bearer scheme is case-insensitive in theory, but industry convention is `Bearer` exact. Lowercase `bearer` rejected = acceptable strictness.
3. **401 not 400** — scheme mismatch is auth failure, not request syntax error. `Authorization` header is semantically wrong for our service.
4. **"Unsupported Authorization scheme" message** — tells legit integration dev to fix client; doesn't leak what schemes we accept.

### Testing gotcha
Postman trims trailing whitespace from header values. So `"Bearer "` typed in Postman arrives as `"Bearer"` at server → MT16b fires correctly (by accident — right outcome, different path than expected).

### Interview framing
> *"MT16b enforces scheme strictness. HTTP clients might retry with cached Basic auth or send malformed Bearer headers. Rejecting non-Bearer early prevents meaningless JWT-parse attempts downstream and gives integrators a clear error signal."*

---

## MT16c — Empty Bearer token → 401 "Empty Bearer token"

### Problem solved
Header is `Authorization: Bearer ` (Bearer scheme + whitespace + nothing). Edge case — rare in production because HTTP clients normalize trailing whitespace.

### Why at this stage
Defense in depth. If we skip this check and call `jwtService.extractSubject("")`, jjwt throws a confusing `MalformedJwtException` with technical stack trace. Clean-upfront 401 > messy downstream exception.

### What breaks without
- Empty string reaches jjwt parser → `MalformedJwtException` → caught later as generic "Invalid Token" → user gets vague error instead of actionable "token missing"
- Ambiguity in logs: did token parse fail due to tampering vs. was token just empty?

### Code
```java
String token = authHeader.substring(7).trim();

if(token.isEmpty()) {
    errorResponseWriter.write(
            response,
            HttpStatus.UNAUTHORIZED,
            "Empty Bearer token",
            request.getRequestURI()
    );
    return;
}
```

### Key decisions
1. **`substring(7)`** — "Bearer " is 7 chars. Safe because MT16b guaranteed header starts with "Bearer " (length ≥ 7).
2. **`.trim()`** — defense against trailing whitespace that survives HTTP client normalization (e.g., `"Bearer   "` from custom clients).
3. **`isEmpty()` not `isBlank()`** — after `.trim()` already removed whitespace, just checking length. `isBlank()` would be redundant.
4. **Clear "Empty Bearer token" message** — distinguishes from "Invalid Token" (MT16e). Frontend can show "Missing credentials" vs "Session corrupted".

### Testing challenge
Can't reliably trigger via Postman/curl because HTTP clients trim trailing whitespace. Three ways:
- Temporary hardcode `token = "";` in filter (manual verify, then remove)
- Raw HTTP via `nc` (netcat)
- Unit test with `MockHttpServletRequest` (MT20)

### Interview framing
> *"MT16c handles the theoretical edge case of Bearer scheme with empty token after whitespace trim. HTTP clients normalize trailing whitespace so this rarely manifests over the wire, but the defensive branch exists for programmatic clients constructing headers directly, raw HTTP (misconfigured proxies), and future refactoring safety. Fail-fast with specific diagnostic > confusing MalformedJwtException downstream."*

---

## MT16d — ExpiredJwtException → 401 "Token Expired"

### Problem solved
Token well-formed and correctly signed, but `exp` claim is in the past. Legitimate user whose session expired.

### Why at this stage
First real JWT validation. Expiry is the most common failure in production (users leave tabs open, come back after lunch). Specific message enables frontend refresh-token flow (MT28).

### What breaks without
- jjwt's `ExpiredJwtException` bubbles to servlet container → generic 500 error
- Stack trace leaks in response (shows jjwt internals, maybe secret references) — security concern (OWASP A05 Security Misconfiguration)
- Client can't distinguish "expired, use refresh token" from "invalid, force re-login"

### Code
```java
String subject;
try {
    subject = jwtService.extractSubject(token);
} catch (ExpiredJwtException e) {
    errorResponseWriter.write(
            response,
            HttpStatus.UNAUTHORIZED,
            "Token Expired",
            request.getRequestURI()
    );
    return;
}
```

### Key decisions

1. **`String subject;` declared OUTSIDE try** — Java scope rule: variables declared inside `try {}` are not visible after. MT16f (subject null/blank check), MT16h (load user by subject), MT16j (subject-user mismatch) all need `subject`. Pattern: declare outside, assign inside.

2. **Catch specific exception first** — `ExpiredJwtException extends JwtException`. Java catch rules require specific-first. MT16e will catch generic `JwtException` for malformed/signature/unsupported. Writing superclass first → compile error "unreachable catch block".

3. **Return after errorResponseWriter.write** — write method only populates response body, does NOT stop filter chain automatically. Without `return`, execution continues → downstream filters run → `IllegalStateException: response already committed` when controller tries to write.

4. **Message "Token Expired" (not "Invalid Token")** — non-leaky but specific enough. Frontend logic:
   ```js
   if (error.message === "Token Expired") {
       tryRefreshToken();  // use refresh token to get new access token
   } else if (error.status === 401) {
       forceLogout();  // other 401s → re-authenticate
   }
   ```

### The big "why not extractExpiration()?" question

**Q:** Why catch ExpiredJwtException instead of calling `jwtService.extractExpiration(token)` and comparing with current time?

**A:** Because it's impossible — `extractExpiration` itself throws `ExpiredJwtException`.

Look at the method:
```java
public Date extractExpiration(String token) {
    Claims claims = Jwts.parser()
            .verifyWith(secretKey)
            .build()
            .parseSignedClaims(token)   // ← throws ExpiredJwtException HERE
            .getPayload();
    return claims.getExpiration();       // ← never reached if token expired
}
```

jjwt's `parseSignedClaims()` **auto-validates `exp` during parsing** (atomic with signature verify). Expired token → exception before claims are accessible. `claims.getExpiration()` line is dead code for expired tokens.

**Anti-patterns to avoid:**

| Attempt | Why bad |
|---|---|
| Disable jjwt's exp check via fake `.clock()` + manual `exp.before(now())` | Bypasses library's battle-tested validation, loses clock-skew tolerance, duplicates logic, security anti-pattern |
| Call `extractExpiration` then check | Impossible — same exception thrown from within |
| Rely on controller @PreAuthorize | Too late, exception already happened at filter layer |

**Correct mental model:**
```
┌─────────────────────────────────────────────┐
│ jjwt (parseSignedClaims)                    │
│  ├─ Signature verify                        │
│  ├─ exp validation  → throws if expired     │
│  ├─ nbf validation  → throws if not-yet     │
│  └─ Claims extraction                       │
└──────────────┬──────────────────────────────┘
               │ throws on failure
               ▼
┌─────────────────────────────────────────────┐
│ Our filter (MT16d, e, f...)                 │
│  └─ Catch → translate to HTTP 401 JSON      │
└─────────────────────────────────────────────┘
```

**Library = crypto + structural validation. Our code = HTTP translation + business authorization.**

**extractExpiration's legitimate uses** (keep the method):
- Post-successful-parse logging/auditing ("token for X expires at Y")
- Refresh-token flow (MT28): if token valid but <5min remaining, proactively issue new
- Client hint headers (`X-Token-Expires`)
- Unit tests verifying issuance

### Testing procedure

**Step 1:** `application-dev.properties` or yml:
```properties
jwt.expiration=10s
```
(temporarily reduce from 1h)

**Step 2:** Restart app.

**Step 3:** Login, grab accessToken:
```bash
curl -s -X POST http://localhost:8081/api/v1/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"ashish111@example.com","password":"YourPassword123"}'
```

**Step 4:** Wait 15 seconds (real clock).

**Step 5:** Hit protected endpoint:
```bash
curl -i http://localhost:8081/api/v1/users/me \
  -H "Authorization: Bearer <expired_token>"
```

**Expected:**
```json
{
  "timestamp": "...",
  "status": 401,
  "error": "Unauthorized",
  "message": "Token Expired",
  "path": "/api/v1/users/me",
  "fieldErrors": null
}
```

**Step 6:** Restore `jwt.expiration` to original (1h).

### Interview framing
> *"MT16d catches ExpiredJwtException thrown by jjwt during `parseSignedClaims`. jjwt atomically validates `exp` with signature verification — expired tokens throw before any claim access. Catching specific-first (ExpiredJwtException before generic JwtException) gives a distinct '401 Token Expired' response that frontend can route to refresh-token flow vs force-logout. Attempting manual expiry check via `extractExpiration()` is impossible — the method itself throws for expired tokens. Rolling our own validation (fake clock to skip library check + manual date compare) violates the 'don't reimplement crypto library guarantees' principle and loses built-in clock-skew tolerance."*

---

## MT16e — Generic JwtException / IllegalArgumentException → 401 "Invalid Token"

### Problem solved
Token Bearer scheme ke saath aaya, non-empty hai, expired nahi hai — lekin **structurally/cryptographically broken** hai:
- **Malformed JWT** — base64 decode fail, not 3-dot segments, corrupt payload (`MalformedJwtException`)
- **Signature mismatch** — tampered token or signed with different key (`SignatureException`)
- **Unsupported algorithm** — `alg: none` attack, HS256 token when we expect HS512 (`UnsupportedJwtException`)
- **Missing/incorrect required claims** — `MissingClaimException`, `IncorrectClaimException`
- **Null/empty passed to parser internally** — defensive catch (`IllegalArgumentException`)

### Why at this stage
Immediately after MT16d (expired). jjwt exception hierarchy: `ExpiredJwtException extends JwtException`. We caught the specific one; now catch the parent for everything else in one shot.

### What breaks without
| Scenario | Without MT16e | With MT16e |
|---|---|---|
| Tampered signature | `SignatureException` → 500 → stack trace leak | 401 "Invalid Token" |
| Malformed base64 | `MalformedJwtException` → 500 → request looks like server bug | 401, client re-auth |
| `alg: none` attack | `UnsupportedJwtException` → 500 OR accepted if buggy | 401, attack blocked |
| Null token (defensive) | NullPointerException → 500 | 401 |

Without catch: **any malformed JWT = 500 + stack trace leak** → OWASP A05 (Security Misconfiguration).

### Code
```java
String subject;
try {
    subject = jwtService.extractSubject(token);
} catch (ExpiredJwtException e) {               // MT16d — specific first
    errorResponseWriter.write(response, HttpStatus.UNAUTHORIZED,
            "Token Expired", request.getRequestURI());
    return;
} catch (JwtException | IllegalArgumentException e) {   // MT16e — catch-all
    errorResponseWriter.write(response, HttpStatus.UNAUTHORIZED,
            "Invalid Token", request.getRequestURI());
    return;
}
```

**Import added:** `import io.jsonwebtoken.JwtException;`

### Key decisions

1. **Multi-catch `|` syntax (Java 7+)** — one catch body for two distinct hierarchies, DRY. `e` type = common ancestor (Throwable/RuntimeException), unused here.

2. **Order strict: ExpiredJwtException MUST come first** — `ExpiredJwtException extends JwtException`. Java requires subclass-before-superclass in catch chain. Reverse order → compile error "unreachable catch block".

3. **Why include `IllegalArgumentException`** — jjwt throws it for `parseSignedClaims(null)` or `("")`. Technically MT16c prevents empty and `token` can't be null from `substring().trim()`, but defensive catch costs nothing and prevents future regression.

4. **Generic "Invalid Token" message — NOT per-subclass granularity**
   - Telling attacker "signature was wrong" vs "token malformed" aids attack refinement
   - Frontend UX: all these cases → force-logout + re-login, no granular handling needed
   - Future jjwt version adding new subclass = auto-handled (forward-compatible)
   - **Security principle: verbose internally (logs), terse externally (response)**

5. **`return` after write** — SAME CRITICAL RULE as MT16d. Writing response doesn't stop filter chain automatically. Without `return`, execution continues → `filterChain.doFilter(request, response)` at bottom → double-write or `IllegalStateException`.

### Carry-forward bug discovered & fixed

During MT16e implementation, MT16d's `return;` was accidentally deleted when adding the second catch block. Caught in review — expired token would've caused double-write. Lesson: when modifying multi-catch chains, verify ALL existing catches still have `return`.

### Exception coverage count

**`JwtException` hierarchy (all caught except ExpiredJwtException):**
```
JwtException (base)
├── ClaimJwtException
│   ├── ExpiredJwtException          ← MT16d handles this one
│   ├── PrematureJwtException        ← nbf claim in future
│   ├── IncorrectClaimException      ← required claim wrong value
│   └── MissingClaimException        ← required claim absent
├── MalformedJwtException            ← base64 fail, not 3 segments
├── UnsupportedJwtException          ← alg not supported
├── RequiredTypeException            ← claim type mismatch
├── CompressionException             ← zip header invalid
└── security.SecurityException
    ├── SignatureException           ← TAMPERED TOKEN
    ├── WeakKeyException
    ├── InvalidKeyException
    └── KeyException
```

**~11-13 concrete exception types** caught via `JwtException` + unlimited `IllegalArgumentException` subclasses (NumberFormat, IllegalFormat, etc.) via the parent.

### Testing procedure

**Test 1 — Tampered signature (MOST EDUCATIONAL)**
1. Login, get valid accessToken
2. Change ONE char in signature segment (after 3rd dot)
3. `curl -i -H "Authorization: Bearer <tampered>"` → expected `401 "Invalid Token"`

**Test 2 — Malformed structure**
```bash
curl -i -H "Authorization: Bearer abc.def.ghi" ...
```
Expected: `401 "Invalid Token"` (base64 decode fails)

**Test 3 — Not 3 segments**
```bash
curl -i -H "Authorization: Bearer onlyonesegment" ...
```
Expected: `401 "Invalid Token"` (MalformedJwtException)

**Test 4 — Regression check for MT16d**
Expired token → still `401 "Token Expired"` (NOT "Invalid Token"). Confirms order: specific catch wins.

### Interview framing
> *"MT16e catches ~12 concrete exception types via `JwtException` parent (MalformedJwt, SignatureException, UnsupportedJwt, MissingClaim, IncorrectClaim, etc.) plus IllegalArgumentException as defense. Deliberately generic '401 Invalid Token' response — per-subclass messages would leak attack intel ('signature was wrong' helps attacker refine). Catch at hierarchy root = forward-compatible with future jjwt versions adding new exception subclasses. Multi-catch `|` syntax deduplicates body across two distinct hierarchies. Order enforced: ExpiredJwtException (specific, MT16d) before JwtException (parent, MT16e) — reverse causes compile error. For observability, exception class name should be logged server-side (deferred to Phase 5) while response stays terse — security principle: verbose internally, terse externally."*

---

## MT16f — Subject null/blank defense → 401 "Invalid JWT subject"

### Problem solved
Token parsed successfully (passed d + e) but `sub` claim is **null, empty, or whitespace-only**. Well-signed but semantically broken token.

Scenarios:
- Token from buggy service that forgot `.subject(...)` in builder
- Token from sibling microservice with different claim naming (e.g., `userId` instead of `sub`)
- Attacker with leaked key crafting a token without `sub` hoping downstream NPE
- Our own `JwtService.issueToken` regression

### Why at this stage
After parse success (MT16d/e passed), `subject` has a value — but we must validate it's **usable** before MT16h calls `loadUserByUsername(subject)`. Null subject → NPE in MT16h. Blank → `UsernameNotFoundException` with wrong user-facing message.

### What breaks without
| Scenario | Without MT16f | With MT16f |
|---|---|---|
| `subject == null` | MT16h: `loadUserByUsername(null)` → NPE → 500 | 401 "Invalid JWT subject" |
| `subject == ""` or `"  "` | MT16h: empty email query → UsernameNotFoundException → user gets wrong "User not found" message | Correct "Invalid JWT subject" — distinguishes token-bug from user-missing |

**UX distinction:** "User not found" (MT16h) = user deleted/doesn't exist. "Invalid JWT subject" = token itself broken. Different root causes, different remediation.

### Code
```java
if (subject == null || subject.isBlank()) {
    errorResponseWriter.write(
            response,
            HttpStatus.UNAUTHORIZED,
            "Invalid JWT subject",
            request.getRequestURI()
    );
    return;
}
```

### Key decisions

1. **`null` check first (short-circuit)** — prevents NPE on `.isBlank()`. Standard Java null-safety pattern. Same as MT16a's header check.

2. **`isBlank()` not `isEmpty()`** — catches `""`, `"   "`, `"\t\n"`. If someone crafted token with `{"sub": " "}` (whitespace), `isEmpty()` would return false but subject is unusable.

3. **Why jjwt returns null is realistic** — RFC 7519 defines `sub` as **OPTIONAL**. jjwt doesn't enforce it. `claims.getSubject()` returns `null` if absent or `null` in payload JSON. Not paranoia.

4. **No new imports** — pure Java null/blank check.

5. **Position in chain — first post-parse semantic validation**
```
parse ok (d, e) → subject assigned
    ↓
MT16f: subject valid?       ← YOU ARE HERE
    ↓
MT16g: exp sanity defense
    ↓
MT16h: loadUserByUsername(subject)
    ↓ ...
```

### Testing procedure

Hard to trigger through normal login (our `JwtService.issueToken` always sets subject). Options:

- **Option 1 — Comment out subject in issuer (destructive quick test):** Temporarily comment `.subject(user.getUsername())` in `JwtService.issueToken`. Login → crafted token has no sub → MT16f fires. **Revert immediately.**
- **Option 2 — Craft via jwt.io:** Create payload without `sub`, sign with our HS512 secret, send via curl.
- **Option 3 — Unit test in MT20:** MockMvc with crafted token. Realistic for CI.

### Interview framing
> *"MT16f is defensive post-parse validation. jjwt returns null for `sub` claim if absent — RFC 7519 defines `sub` as OPTIONAL. Without this check, downstream `loadUserByUsername(null)` NPEs → 500. Specific 'Invalid JWT subject' message distinguishes four root causes MT16d/e/h can't: expiry vs structural parse failure vs user-deleted vs THIS (token valid but semantically broken). Catches sibling-service regressions, crafted-token attacks assuming downstream null-safety, and our own issuer bugs."*

---

## MT16g — Expiration policy defense (null-exp) → 401 "Invalid Token"

### Problem solved
Token parses OK, signature valid, subject valid — but **`exp` claim missing entirely** from payload. `ExpiredJwtException` fires only when `exp` IS PRESENT and past. Missing `exp` = jjwt treats token as **never expiring** = perpetual credential.

### Why this matters
RFC 7519 defines `exp` as **OPTIONAL**. Per-spec valid, but our business policy: all access tokens MUST expire. Without expiration:
- Leaked token = forever-valid credential
- No natural key-rotation window
- Can't revoke without blacklist infrastructure
- OWASP A01:2021 (Broken Access Control) violation

### Why at this stage
After subject validation (MT16f), before user lookup (MT16h). Token structurally valid + has usable subject → enforce **business security policy** (expiration required).

### What breaks without
| Attack scenario | Impact |
|---|---|
| Attacker with leaked HS512 secret crafts token with `{sub, role: ADMIN}` but no exp | Works forever, unrevokable without blacklist infra |
| Sibling buggy service issues tokens missing exp | Our service accepts them indefinitely |
| Our own regression (someone comments `.expiration(...)`) | New tokens perpetual |

Without MT16g, all three scenarios pass remaining checks → MT16k happy-path authentication.

### Code
```java
Date expiration = jwtService.extractExpiration(token);
if (expiration == null) {
    errorResponseWriter.write(
            response,
            HttpStatus.UNAUTHORIZED,
            "Invalid Token",
            request.getRequestURI()
    );
    return;
}
```

**Import added:** `import java.util.Date;`

### Key decisions

1. **Message "Invalid Token" (NOT "Missing expiration")**
   - Attacker recon: "Missing expiration" tells them our policy → regenerate with dummy exp, retry
   - Generic message = zero intel leak
   - Trade-off: diagnostic value → compensate via server-side logging (Phase 5)

2. **ONLY null check — NOT manual past-date comparison**
   - MT16d already owns "exp in past" via `ExpiredJwtException`
   - Duplicate check would lose jjwt's clock-skew tolerance + race condition
   - Separation of concerns: MT16d = temporal, MT16g = presence policy

3. **`extractExpiration` safe to call here (no exception risk)**
   - At MT16g entry: token parse already succeeded in MT16d/e
   - If exp present & future → returns Date
   - If exp absent → `claims.getExpiration()` returns null, no throw
   - **Trade-off (interview note):** parse runs twice (once in extractSubject, once in extractExpiration). Refactor opportunity — parse once, cache Claims. Deferred; micro-optimization.

4. **`Date` not `Instant`**
   - jjwt's `claims.getExpiration()` returns legacy `java.util.Date`
   - Only null-checking anyway — no need to convert

### Testing procedure

**Option 1 — Temporary issuer modification (quick):**
In `JwtService.issueToken`, comment out `.expiration(...)`. Login → send to protected endpoint → MT16g fires. **Revert immediately.**

**Option 2 — Craft via jwt.io:** Token with sub/iss/iat but no exp, sign with secret.

**Option 3 — Unit test (MT20).**

### Interview framing
> *"MT16g enforces business policy: `exp` is required even though RFC 7519 marks it OPTIONAL. jjwt's ExpiredJwtException fires only when exp IS present and past — missing exp passes silently as a perpetual token. This branch catches that gap. Generic 'Invalid Token' response avoids leaking our policy ('Missing expiration' would help attacker regenerate with dummy exp). Defense against leaked-key attacks, sibling service misconfigurations, and own-code regressions. OWASP A01 (Broken Access Control) defense."*

---

## MT16h — Load user by subject + UsernameNotFoundException → 401 "User not found"

### Problem solved
Token fully validated (parse OK, subject usable, exp present). Now actually **look up the user from database** to confirm they still exist. Two scenarios:
1. **Normal:** User exists → load `UserDetails` → MT16k uses for SecurityContext
2. **User deleted after token issued:** Admin deleted account; token is crypto-valid but user gone → reject

### Why database hit (anti-stateless-JWT argument)
**Interview trap:** "Why hit DB? Defeats stateless JWT performance."
**Answer:** Pure stateless (trust everything in claims) means can't revoke tokens, role changes don't propagate, deleted users keep accessing. Our hybrid approach:
- **JWT = authentication fact** (who claims to be who)
- **DB = authorization fact** (do they still exist + current state)

Industry standard (Netflix, Google, AWS). Cost: ~1 DB query per authenticated request → mitigate via Redis cache (Phase 5).

### What breaks without
1. **Deleted users keep accessing** until token expiry
2. **Role tampering undetectable** — attacker with leaked key can forge admin tokens; DB load = authoritative state
3. **No UserDetails for SecurityContext** — MT16k needs it to build authenticated token

### Code
```java
UserDetails userDetails;
try {
    userDetails = userDetailsService.loadUserByUsername(subject);
} catch (UsernameNotFoundException ex) {
    errorResponseWriter.write(
            response,
            HttpStatus.UNAUTHORIZED,
            "User not found",
            request.getRequestURI()
    );
    return;
}
```

**Imports added:**
```java
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
```

### Key decisions

1. **`UserDetails` interface, NOT `CustomUserDetails` concrete**
   - DIP (SOLID's D): depend on abstractions
   - Future-proof: adding OAuth2/SSO/SAML UserDetails impls requires no filter changes
   - Testability: easier to mock interface
   - Filter only needs standard methods (isEnabled, getUsername, getAuthorities) — all on interface
   - Controllers (MT18) can use `CustomUserDetails` via `@AuthenticationPrincipal` where `getUser()` is needed

2. **Reuse `subject` variable — don't re-extract**
   - `subject` already available from MT16d (declared outside try specifically for reuse)
   - Re-calling `jwtService.extractSubject(token)` here = wasteful double parse + uncaught exception risk (outside MT16d/e try-catch)
   - Carry-forward bug caught in review: user initially wrote `extractSubject(token)` again — fixed on second pass

3. **Declare `userDetails` outside try** — needed in MT16i (account status), MT16j (username match), MT16k (SecurityContext). Same pattern as `subject` in MT16d.

4. **Catch specifically `UsernameNotFoundException`**
   - `CustomUserDetailsService.loadUserByUsername` contract (MT12): throws this when email not in DB
   - No other expected exception. Unexpected RuntimeException → bubble as 500 → investigate

5. **Message "User not found" — enumeration trade-off (interview nuance)**
   - Theoretical risk: attacker tries tokens with various emails to see "User not found" vs "Invalid JWT subject" → enumeration
   - **BUT:** requires attacker to sign tokens → requires leaked secret → bigger problem than enumeration
   - Trade transparency (operational debugging) for enumeration exposure
   - Alternative: "Invalid Token" (stricter, no info leak) — valid choice, no wrong answer
   - Login flow (MT12) uses enumeration-safe `BadCredentialsException` masking because login is pre-secret-leak surface

### Testing procedure

**Test 1 — User exists (happy case):**
- Login → get token → send to protected endpoint
- Expected: 403 (MT16k not done yet — SecurityContext not set; proves user lookup worked, not 401)

**Test 2 — User deleted mid-session:**
1. Register user, `UPDATE users SET enabled=true WHERE email=...`
2. Login → get token
3. `DELETE FROM users WHERE email=...`
4. Send old token
5. Expected: `401 "User not found"`

### Interview framing
> *"MT16h is where stateless JWT meets stateful authorization. Even with crypto-valid token, we hit DB via loadUserByUsername to confirm user still exists and get current UserDetails. This catches deleted-user scenarios whose tokens remain crypto-valid until expiry. Price: ~1 query per request, mitigated with Redis cache. Pattern: JWT = authentication fact, DB = authorization fact. `UserDetails` typed as interface for DIP + future OAuth2/SSO compat — filter code unchanged when adding new auth sources. `subject` reused from MT16d to avoid double-parse overhead and uncaught exception risk."*

---

## MT16i — Account status checks → 401 for disabled / locked / expired / creds-expired

### Problem solved
User exists in DB (passed MT16h), but **current account state** may prevent login:
1. **Disabled** (`!isEnabled()`) — admin suspended account; our registration default `enabled=false` until admin approves
2. **Locked** (`!isAccountNonLocked()`) — brute-force detection locked temporarily (future feature)
3. **Account expired** (`!isAccountNonExpired()`) — time-based revocation (contractors, trials)
4. **Credentials expired** (`!isCredentialsNonExpired()`) — password rotation forced reset

Token crypto-valid, user exists — but current state says "deny."

### Why at this stage
After MT16h loaded `UserDetails` object. Before building `SecurityContext` (MT16k), confirm account usable. Uses already-loaded object — no extra DB query.

### Why continuous state check (not just at login)
**Key insight:** login flow via `AuthenticationManager` checks these same booleans (throws DisabledException etc. — MT17 wires handlers). But if user was enabled at login, admin later disables them, their valid pre-disable token would still work until expiry **without this filter check**. MT16i = real-time revocation power.

### What breaks without
1. Admin-suspended user keeps accessing until token expires — defeats "disable" admin action
2. Locked account bypass — brute-forcer locked you? Use pre-lock token
3. Password rotation enforcement useless if old token works

### Code
```java
if (!userDetails.isEnabled()) {
    errorResponseWriter.write(response, HttpStatus.UNAUTHORIZED,
            "Account disabled", request.getRequestURI());
    return;
}
if (!userDetails.isAccountNonLocked()) {
    errorResponseWriter.write(response, HttpStatus.UNAUTHORIZED,
            "Account locked", request.getRequestURI());
    return;
}
if (!userDetails.isAccountNonExpired()) {
    errorResponseWriter.write(response, HttpStatus.UNAUTHORIZED,
            "Account expired", request.getRequestURI());
    return;
}
if (!userDetails.isCredentialsNonExpired()) {
    errorResponseWriter.write(response, HttpStatus.UNAUTHORIZED,
            "Credentials expired", request.getRequestURI());
    return;
}
```

### Key decisions

1. **The "Non" naming convention (Spring's trap)**
   - `isAccountNonLocked() == true` means account is OK (NOT locked)
   - `isAccountNonLocked() == false` means account IS locked
   - Why: positive case returns true — safe default = allow
   - `isEnabled` is the exception — returns true when enabled (no "Non")

2. **4 separate `if`s, NOT compound `&&`**
   - Distinct error messages for ops debugging
   - Easier per-check logging
   - Future-extensibility: could change locked → 423 Locked status
   - Readable: intent clear per line
   - Cost: 4x verbosity. Worth it.

3. **Specific messages ("Account disabled" vs generic "Account not accessible")**
   - User already passed MT16h → attacker knows account exists
   - Specific state info is mild leak vs "exists" leak
   - User UX > marginal security gain
   - Alternative: generic message = valid stricter choice per threat model

4. **Order: enabled → locked → expired → creds-expired**
   - Most-common first (enabled = admin-approval flow)
   - Transient states next
   - Password policy last
   - Technically any order works (all booleans on same loaded object)

5. **Reuse `userDetails` — don't re-query DB**
   - All 4 methods = in-memory boolean reads on already-loaded object

6. **Why we didn't use `AccountStatusUserDetailsChecker` (interview depth)**
   - Spring provides `new AccountStatusUserDetailsChecker().check(userDetails)` that does all 4 checks + throws typed exceptions (DisabledException, LockedException, AccountExpiredException, CredentialsExpiredException)
   - Our manual impl: explicit control over response format pre-MT17
   - Production: would use checker + global exception handler via MT17 CustomAuthenticationEntryPoint

### Testing procedure (realistic: disabled flow)

1. Register user (`enabled=false` default)
2. Temporarily `UPDATE users SET enabled=true` → login → get token
3. `UPDATE users SET enabled=false WHERE email='...'`
4. Send protected request with old token
5. Expected: `401 "Account disabled"`

**Proves token-level continuous enforcement** — not point-of-login snapshot.

Locked/expired/creds-expired: can't test without implementing those features (hardcoded `true` in CustomUserDetails). Branches exist for future-proofing.

### Interview framing
> *"MT16i enforces account state continuously — not just at login. Login-time check happens in AuthenticationManager; token-level re-check in filter gives admins real-time revocation power: disable user in DB → valid-token requests fail immediately on next call, no wait for token expiry. Four separate checks rather than compound `&&` for operational debugging — each produces a distinct 401 message identifying the blocking flag. Naming convention: `isAccountNonLocked() == true` means account is OK; the `Non` prefix makes the safe default `true`. Spring's `AccountStatusUserDetailsChecker` does the same logic; I did it manually for explicit response-format control pre-MT17 ExceptionHandler infrastructure."*

---

## MT16j — Subject vs userDetails.getUsername() mismatch → 401 "Invalid principal"

### Problem solved
Token subject says `alice@example.com`, we loaded a user → `userDetails.getUsername()` returns something different. Possible causes:
- **Case normalization** — DB `alice@...` vs token `Alice@...` (most real cause)
- **UserDetailsService bug** — future refactor adds fuzzy matching
- **Email alias stripping** — `+tag` stripped in service but not token
- **DB manipulation** — identity swap without token invalidation (worst case)

### Why at this stage
After MT16i account checks, before MT16k SecurityContext build. Final sanity: "Did we load the user the token actually claimed?" Mismatch → structurally wrong → reject.

### What breaks without
1. SecurityContext principal differs from token subject → inconsistent audit logs
2. If UserDetailsService has subtle bug (fuzzy match returning wrong user), attacker could claim A, auth as A's admin variant
3. Interface contract gap — `UserDetailsService` doesn't guarantee `loadUserByUsername(X).getUsername() == X`

### Code
```java
if (!subject.equals(userDetails.getUsername())) {
    errorResponseWriter.write(
            response,
            HttpStatus.UNAUTHORIZED,
            "Invalid principal",
            request.getRequestURI()
    );
    return;
}
```

### Key decisions

1. **`.equals()` not `==`** — reference vs content comparison. Classic Java trap.

2. **Case-sensitive (not `equalsIgnoreCase`)** — strict by design. We enforce lowercase at registration; any mismatch = real bug worth surfacing. Alternative: `equalsIgnoreCase` for more forgiveness — valid if registration doesn't normalize.

3. **Message "Invalid principal" (not "Subject mismatch")** — conventional security term, doesn't leak internals.

4. **Cost ≈ 0** — no DB query, single string compare. Pure defense-in-depth.

5. **Argument order: `subject.equals(userDetails.getUsername())`** — expected first, actual second. Null-safety: subject non-null guaranteed by MT16f; getUsername contract guarantees non-null. If paranoid: `Objects.equals(subject, userDetails.getUsername())`.

### Real-world precedent (interview)
**CVE-2020-9484** — Tomcat case-insensitive session ID exploit. Case-normalization divergence is a real attack surface. MT16j defends against this class of bugs for free.

### Testing procedure
Hard to trigger in practice. Options:
- **Temporary CustomUserDetailsService normalization** — artificially uppercase the returned username; login → mismatch fires. Revert.
- **Unit test (MT20)** — mock UserDetailsService to return UserDetails with different username than query. Best approach.
- **Trust the code** — defensive branch, CI regression suffices.

### Interview framing
> *"MT16j is final sanity before authenticating: did I load the user the token actually claimed? Catches case-normalization divergence (DB vs token), UserDetailsService drift, email alias stripping, and DB identity swaps. Single string compare — zero cost — but blocks an entire class of implementation-drift bugs. Case-sensitive deliberate: we enforce lowercase at registration, any mismatch is a bug to surface. Message 'Invalid principal' uses conventional security terminology. Interview-adjacent CVE: CVE-2020-9484 Tomcat case-insensitive session ID — case-normalization is a real attack surface."*

---

## MT16k — HAPPY PATH: Build Authentication + Set SecurityContext

### Problem solved
All 10 validation branches (a-j) passed. Token is valid, user exists and is usable. Now tell Spring Security: **"This request is authenticated as this user with these roles."** Without MT16k, even a perfect token → 403 Forbidden (SecurityContext still anonymous).

### The Spring Security authentication model

```
┌─────────────────────────────────────────────┐
│  SecurityContextHolder  (thread-local, static access)
│    └─ SecurityContext
│         └─ Authentication  ← MT16k sets THIS
│               ├─ Principal (UserDetails)
│               ├─ Credentials (null for JWT)
│               ├─ Authorities (ROLE_USER / ROLE_ADMIN)
│               └─ isAuthenticated() == true
```

**Writer:** our filter (one-time per request).
**Readers:** `AuthorizationFilter` (URL rules), `@PreAuthorize` / `@PostAuthorize` (method rules), `@AuthenticationPrincipal` (controller injection), `SecurityContextHolder.getContext().getAuthentication()` (direct business logic access).

### Full downstream flow after setAuthentication

1. `filterChain.doFilter` → next filter in Spring Security chain
2. `AnonymousAuthenticationFilter` → sees auth exists, SKIPS (doesn't overwrite)
3. `ExceptionTranslationFilter` → wraps downstream in try-catch for AccessDeniedException/AuthenticationException handling
4. **`AuthorizationFilter`** → reads SecurityContext → `isAuthenticated=true` → matches URL rules → PASS
5. `DispatcherServlet` → routes to `@RestController`
6. Controller method → `@PreAuthorize` reads context (method-level); `@AuthenticationPrincipal` extracts principal and injects
7. Response returned
8. `SecurityContextPersistenceFilter` clears thread-local at request end — auto-cleanup

### Code
```java
UsernamePasswordAuthenticationToken authentication =
        UsernamePasswordAuthenticationToken.authenticated(
                userDetails,                   // principal
                null,                           // credentials (null for JWT — no password)
                userDetails.getAuthorities()   // authorities (ROLE_USER, ROLE_ADMIN, etc.)
        );

authentication.setDetails(
        new WebAuthenticationDetailsSource().buildDetails(request)
);

SecurityContextHolder.getContext().setAuthentication(authentication);

filterChain.doFilter(request, response);
```

**Imports added:**
```java
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
```

### Key decisions

1. **`.authenticated()` static factory (3-arg), NOT `.unauthenticated()` (2-arg)**
   - `.authenticated(principal, credentials, authorities)` → `isAuthenticated() == true`
   - `.unauthenticated(principal, credentials)` → false; used by MT13 login to ask AuthenticationManager to verify
   - MT16k already verified via MT16a-j → use `.authenticated()`
   - Spring 5.7+ static factories preferred over `new UsernamePasswordAuthenticationToken(...)` constructor for semantic clarity

2. **Credentials = `null`, NOT the token**
   - Post-auth credentials are meaningful only during verification
   - Spring's `CredentialsContainer.eraseCredentials()` wipes them
   - Putting token as credentials = anti-pattern (leaks into logs, debugger)
   - JWT was the credential, already verified upstream

3. **Authorities from `userDetails.getAuthorities()`**
   - Returns `Collection<? extends GrantedAuthority>` from our `CustomUserDetails.getAuthorities()` (MT12)
   - Each authority: `"ROLE_" + role.name()` → `ROLE_USER`, `ROLE_ADMIN`
   - `@PreAuthorize("hasRole('ADMIN')")` strips prefix → checks against authority — that's why MT12 added "ROLE_"

4. **`setDetails(WebAuthenticationDetailsSource().buildDetails(request))`**
   - Attaches remote IP + session ID to Authentication object
   - Use cases: audit logging, Spring Security success events, debugging
   - Factory pattern (`WebAuthenticationDetailsSource`) allows custom details sources later (e.g., correlation IDs)
   - Optional-ish but industry standard, 1 line, zero cost

5. **`SecurityContextHolder.getContext().setAuthentication(auth)`**
   - `SecurityContextHolder` uses `ThreadLocal<SecurityContext>` by default
   - Per-request, per-thread; Tomcat thread pool → each request gets own context
   - No cross-request pollution
   - **No manual cleanup** — `SecurityContextPersistenceFilter` clears at request end

6. **No `return` after `filterChain.doFilter` in MT16k**
   - Previous branches use `return` to prevent falling through to MT16k
   - MT16k IS the terminal path — method ends naturally after doFilter

7. **Why skip `if (SecurityContextHolder.getContext().getAuthentication() == null)` check**
   - `OncePerRequestFilter` guarantees single execution per request
   - No earlier filter in our chain sets authentication
   - Overwriting would still be correct behavior
   - Skip the branch for less noise; safe to include if paranoid

### Testing — THE BIG MOMENT

**Full end-to-end:**
```bash
# 1. Login
TOKEN=$(curl -s -X POST http://localhost:8081/api/v1/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"ashish111@example.com","password":"YourPassword123"}' \
  | jq -r .accessToken)

# 2. Hit protected URL that doesn't exist
curl -i http://localhost:8081/api/v1/users/42 -H "Authorization: Bearer $TOKEN"
```
**Expected: 404 Not Found** (NOT 403!) — 404 proves auth succeeded; URL just lacks handler.

**Negative regression:**
```bash
curl -i http://localhost:8081/api/v1/users/42
# Expected: 403 Forbidden (anonymous principal)
```

**All MT16a-j still fire** (run each with crafted inputs; distinct 401 messages).

### Interview framing
> *"MT16k completes authentication. Builds `UsernamePasswordAuthenticationToken` via `.authenticated()` 3-arg factory (vs `.unauthenticated()` 2-arg for login flow). Principal = UserDetails, credentials = null (post-auth; putting token here is anti-pattern because Spring wipes credentials and JWT was already verified upstream), authorities from UserDetails.getAuthorities() with ROLE_ prefix convention for @PreAuthorize. `.setDetails()` attaches request metadata (IP, session ID) via WebAuthenticationDetailsSource — audit log essential. `SecurityContextHolder.getContext().setAuthentication()` places it in the per-request thread-local ThreadLocal<SecurityContext>. Downstream readers: AuthorizationFilter (URL rules), @PreAuthorize (method rules), @AuthenticationPrincipal (controller injection). No manual cleanup — SecurityContextPersistenceFilter clears thread-local at request end. This is the bridge from stateless JWT verification to Spring's stateful per-request authentication model."*

---

## Final branch summary (all 11 complete)

| Branch | Trigger | Response | Why |
|---|---|---|---|
| MT16a | No/blank header | Pass-through | Authentication layer defers to authorization |
| MT16b | Non-Bearer scheme | 401 "Unsupported Authorization scheme" | Scheme strictness, prevents bad parses |
| MT16c | Bearer + empty token | 401 "Empty Bearer token" | Fail-fast with clear diagnostic |
| MT16d | Valid structure, expired `exp` | 401 "Token Expired" | Distinguish for refresh-token UX |
| MT16e | Malformed/tampered/unsupported/null-arg | 401 "Invalid Token" | Generic: ~12 jjwt exception types, no attack intel leak |
| MT16f | Null/blank subject after parse | 401 "Invalid JWT subject" | Prevents downstream NPE; distinguishes token-bug from user-missing |
| MT16g | exp claim absent (perpetual-token defense) | 401 "Invalid Token" | Enforces business policy; RFC 7519 marks exp OPTIONAL but we require it |
| MT16h | User not in DB (deleted / never existed) | 401 "User not found" | Stateless JWT + stateful authorization hybrid; catches deleted users |
| MT16i | Account disabled/locked/expired/creds-expired | 401 (4 distinct messages) | Continuous state enforcement (not just at login); real-time admin revocation |
| MT16j | subject ≠ userDetails.getUsername() | 401 "Invalid principal" | Final sanity check; catches case-normalization + UserDetailsService drift bugs |
| **MT16k** | **All checks pass** | **Authenticated — SecurityContext populated, filter chain continues** | **THE authentication step — bridge from stateless JWT to Spring's per-request model** |

---

## Current filter code (post-MT16k — COMPLETE)

```java
package com.commerce.identity.security.jwt;

import com.commerce.identity.security.SecurityErrorResponseWriter;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import java.util.Date;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {
    private final JwtService jwtService;
    private final UserDetailsService userDetailsService;
    private final SecurityErrorResponseWriter errorResponseWriter;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain)
            throws ServletException, IOException {
        String authHeader = request.getHeader("Authorization");

        // MT16a — no/blank header → let authorization layer decide
        if (authHeader == null || authHeader.isBlank()) {
            filterChain.doFilter(request, response);
            return;
        }

        // MT16b — non-Bearer scheme → 401
        if (!authHeader.startsWith("Bearer ")) {
            errorResponseWriter.write(response, HttpStatus.UNAUTHORIZED,
                    "Unsupported Authorization scheme", request.getRequestURI());
            return;
        }

        // MT16c — empty token after Bearer → 401
        String token = authHeader.substring(7).trim();
        if (token.isEmpty()) {
            errorResponseWriter.write(response, HttpStatus.UNAUTHORIZED,
                    "Empty Bearer token", request.getRequestURI());
            return;
        }

        // MT16d — expired token → 401 "Token Expired"
        // MT16e — any other jjwt failure (malformed, tampered signature, unsupported alg, missing claim, etc.)
        //         + IllegalArgumentException defense → 401 "Invalid Token"
        String subject;
        try {
            subject = jwtService.extractSubject(token);
        } catch (ExpiredJwtException e) {
            errorResponseWriter.write(response, HttpStatus.UNAUTHORIZED,
                    "Token Expired", request.getRequestURI());
            return;
        } catch (JwtException | IllegalArgumentException e) {
            errorResponseWriter.write(response, HttpStatus.UNAUTHORIZED,
                    "Invalid Token", request.getRequestURI());
            return;
        }

        // MT16f — null/blank subject defense → 401 "Invalid JWT subject"
        if (subject == null || subject.isBlank()) {
            errorResponseWriter.write(response, HttpStatus.UNAUTHORIZED,
                    "Invalid JWT subject", request.getRequestURI());
            return;
        }

        // MT16g — exp absent (perpetual-token defense) → 401 "Invalid Token"
        Date expiration = jwtService.extractExpiration(token);
        if (expiration == null) {
            errorResponseWriter.write(response, HttpStatus.UNAUTHORIZED,
                    "Invalid Token", request.getRequestURI());
            return;
        }

        // MT16h — load user from DB; catch missing user → 401 "User not found"
        //   Reuses `subject` from MT16d (don't re-extract — wasteful + uncaught exception risk)
        //   UserDetails interface type for DIP + future OAuth2 compat
        UserDetails userDetails;
        try {
            userDetails = userDetailsService.loadUserByUsername(subject);
        } catch (UsernameNotFoundException ex) {
            errorResponseWriter.write(response, HttpStatus.UNAUTHORIZED,
                    "User not found", request.getRequestURI());
            return;
        }

        // MT16i — account status checks (continuous enforcement, not just at login)
        if (!userDetails.isEnabled()) {
            errorResponseWriter.write(response, HttpStatus.UNAUTHORIZED,
                    "Account disabled", request.getRequestURI());
            return;
        }
        if (!userDetails.isAccountNonLocked()) {
            errorResponseWriter.write(response, HttpStatus.UNAUTHORIZED,
                    "Account locked", request.getRequestURI());
            return;
        }
        if (!userDetails.isAccountNonExpired()) {
            errorResponseWriter.write(response, HttpStatus.UNAUTHORIZED,
                    "Account expired", request.getRequestURI());
            return;
        }
        if (!userDetails.isCredentialsNonExpired()) {
            errorResponseWriter.write(response, HttpStatus.UNAUTHORIZED,
                    "Credentials expired", request.getRequestURI());
            return;
        }

        // MT16j — subject vs loaded username mismatch → 401 "Invalid principal"
        //   Final sanity before authenticating; catches case-norm/fuzzy-match/DB-swap drift
        if (!subject.equals(userDetails.getUsername())) {
            errorResponseWriter.write(response, HttpStatus.UNAUTHORIZED,
                    "Invalid principal", request.getRequestURI());
            return;
        }

        // MT16k — HAPPY PATH: build Authentication + set SecurityContext
        //   Bridge from stateless JWT verification to Spring's per-request authentication model
        UsernamePasswordAuthenticationToken authentication =
                UsernamePasswordAuthenticationToken.authenticated(
                        userDetails,
                        null,                          // credentials = null (JWT already verified upstream)
                        userDetails.getAuthorities()
                );
        authentication.setDetails(
                new WebAuthenticationDetailsSource().buildDetails(request)
        );
        SecurityContextHolder.getContext().setAuthentication(authentication);

        filterChain.doFilter(request, response);
    }
}
```

---

## Next (post-MT16)
- **MT17** — `CustomAuthenticationEntryPoint` (401 JSON when no auth) + `CustomAccessDeniedHandler` (403 JSON when authenticated but lacks role). Wires with HttpSecurity `.exceptionHandling(...)`. Handles cases where MT16 passes but downstream rejects.
- **MT18** — First real protected endpoint: `GET /api/v1/users/me` with `@AuthenticationPrincipal CustomUserDetails`. Admin approve endpoint with `@PreAuthorize("hasRole('ADMIN')")`. **This is where you actually test MT16k end-to-end with 200 OK.**

- **MT16j** — Subject mismatch (edge case) → 401
- **MT16k** — Happy path: build `UsernamePasswordAuthenticationToken(authenticated)`, set `SecurityContext`, call `filterChain.doFilter` — THE authentication actually happens here

---

## Related

- MT14 revision — JWT service methods (`extractSubject`, `extractExpiration`, `extractRole`)
- MT15 revision — Filter skeleton + why no `@Component`, why `OncePerRequestFilter`
- MT17 (upcoming) — `CustomAuthenticationEntryPoint` + `CustomAccessDeniedHandler`: what Spring Security does with the 401/403 after our filter returns
