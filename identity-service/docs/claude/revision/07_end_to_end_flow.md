# Lesson 7 — End-to-End Flow: All Pieces Jodke Pura Picture

**Context:** Lessons 1-6 mein har component individually dekha. Ab sab ek saath kaise chalti hain — service boot, user login, protected API call across services.

**Depends on:** Lessons 1-6.

---

## 7.1 Actors

- 👤 Client (browser / mobile / postman)
- 🏛️ Identity service (port 8081)
- 🏪 Catalog service (port 8082)
- 🔑 `keys/private.pem` + `keys/public.pem`
- 📂 MySQL database

Tin phases: service boot, user login, protected API call.

---

## 7.2 Phase A — Service boot

### Identity boot

```
1. Spring Boot starts, reads config
2. @ConfigurationProperties binding (JwtProperties validated)
3. DB pool + Flyway migrations
4. @PostConstruct:
   → JwtService.initKeys() reads PEM files
     - strip headers → base64 decode → KeyFactory → RSAPrivateKey + RSAPublicKey
5. SecurityFilterChain built:
   → JwtAuthenticationFilter manually instantiated (not @Component)
   → URL permit rules + STATELESS session
6. Controllers register endpoints (auth, users, jwks)
7. Tomcat on 8081. READY.
```

### Catalog boot

```
1. Spring Boot starts
2. JwtVerificationProperties validated
3. @PostConstruct:
   → JwksClient.init() fetches /.well-known/jwks.json from identity
     - RestClient GET, parse JSON, base64url-decode n+e, build RSAPublicKey
     - Cache ConcurrentHashMap<String, PublicKey> by kid
4. Catalog's SecurityConfig wired
5. Tomcat on 8082. READY.
```

**Critical:** catalog boot FAILS if identity unreachable. Real microservice dependency.

---

## 7.3 Phase B — User login

### B1 — Client sends login
```http
POST http://localhost:8081/api/v1/auth/login
{ "email": "alice@example.com", "password": "secret123" }
```

### B2 — Security filter chain (identity)
```
SecurityContextHolderFilter → empty context
JwtAuthenticationFilter → no Authorization header → pass through anonymously
AuthorizationFilter → /api/v1/auth/** is permitAll ✓
→ AuthController.login()
```

### B3 — Controller delegates
```java
@PostMapping("/login")
public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
    return ResponseEntity.ok(authService.login(request));
}
```
`@Valid` triggers Jakarta validation; failure → 400 via GlobalExceptionHandler.

### B4 — Service verifies credentials
```java
Authentication auth = authenticationManager.authenticate(
    UsernamePasswordAuthenticationToken.unauthenticated(email, password));
```
Internally: UserDetailsService loads user → DaoAuthenticationProvider does BCrypt match → isEnabled check. Mismatch → BadCredentialsException.

### B5 — Issue JWT
```java
String token = jwtService.issueToken(user);
```
Private key used here. Jwts.builder() chain → signWith(privateKey, Jwts.SIG.RS256) → compact().

### B6 — Issue refresh token
```java
String refreshToken = refreshTokenService.issueFor(userId);
```
UUID generated + SHA-256 hashed + stored in DB.

### B7 — Response
```json
{
  "accessToken": "eyJhbGciOi...",
  "refreshToken": "550e8400-...",
  "user": { "id": 42, "email": "alice@example.com", "role": "ROLE_ADMIN" }
}
```

### B8 — Client stores both tokens

**Identity's work done.**

---

## 7.4 Phase C — Protected API call

### C1 — Client → catalog (not identity!)
```http
POST http://localhost:8082/api/v1/products
Authorization: Bearer eyJhbGciOi...
```

### C2 — Catalog's filter chain
```
SecurityContextHolderFilter → empty
JwtAuthenticationFilter → sees Authorization header
```

### C3 — JWT verification (local, no network call)
```
1. Strip "Bearer " prefix → raw JWT
2. Parse header → extract kid = "identity-key-2026-10-29"
3. jwksClient.getKey(kid) → cached PublicKey from JWKS fetch
4. Jwts.parser().verifyWith(publicKey).parseSignedClaims(rawJwt)
   - Verifies RSA signature using cached public key
   - Checks exp vs now
   - If signature fails → JwtException → 401
   - If expired → ExpiredJwtException → 401
5. Extract claims:
   - sub = "alice@example.com"
   - role = "ROLE_ADMIN"
   - iss = "identity-service" (matches our config)
6. Set SecurityContext with UsernamePasswordAuthenticationToken + [ROLE_ADMIN]
7. chain.doFilter → continue
```

**Zero network calls to identity.** Pure in-memory crypto.

### C4 — AuthorizationFilter checks URL rule
```java
.requestMatchers(POST, "/api/v1/products").hasRole("ADMIN")
```
Current auth has ROLE_ADMIN → pass.

### C5 — Controller + @PreAuthorize
```java
@PostMapping
@PreAuthorize("hasRole('ADMIN')")
public ResponseEntity<ProductResponse> create(...) { ... }
```

### C6 — Service + DB
- `productRepository.existsByName()` check.
- Map DTO → entity → save.
- Map entity → response.

### C7 — 201 Created
```http
HTTP/1.1 201 Created
Location: /api/v1/products/1
{ "id": 1, "name": "Widget", ... }
```

---

## 7.5 Failure scenarios

### D1 — No Authorization header
Anonymous auth → AuthorizationFilter rejects → 401 (EntryPoint) or 403 (AccessDeniedHandler).

### D2 — Expired JWT
`ExpiredJwtException` on parse → 401 → client triggers refresh flow.

### D3 — Tampered JWT
Attacker modifies payload. Signature was over original. Verification fails → 401. Attacker CANNOT re-sign (no private key).

### D4 — Fake JWT from attacker's identity
Attacker runs fake service, own keys. Signs JWT. Sends to catalog. Catalog's cache has OUR public key — attacker's signature fails verification → 401.

### D5 — Wrong role
Alice has ROLE_USER. Endpoint needs ROLE_ADMIN. `@PreAuthorize` fails → AccessDeniedException → 403.

---

## 7.6 Timeline

```
TIME ──────────────────────────────────────────────────→

BOOT:
  [Identity starts]──[loads PEM]──[serves JWKS]──[READY]
  [Catalog starts]──[fetches JWKS]──[caches]──[READY]

LOGIN:
  Client ──POST /login──→ Identity
                             [verify password]
                             [sign JWT w/ private]
  Client ←──200 OK + tokens── Identity
  [stores tokens]

PROTECTED:
  Client ──POST /products + Bearer──→ Catalog  (NOT identity!)
                                         [verify w/ cached public]
                                         [extract role]
                                         [@PreAuthorize check]
                                         [save to catalog DB]
  Client ←──201 Created── Catalog

(Identity never called during protected request.)
```

---

## 7.7 Interview Q&A — all pieces

**Q: Walk me through login + protected call on another microservice.**
> *"Login: client POSTs email+password to identity. Identity verifies via AuthenticationManager (BCrypt). Signs JWT with private key, sets kid header, embeds role claim. Client stores accessToken + refreshToken.*
> *Protected request: client sends Bearer JWT to catalog — NOT identity. Catalog's filter extracts JWT, reads kid, looks up cached public key (fetched from identity's JWKS at catalog boot), verifies signature via RSA, extracts claims, populates SecurityContext. Controller's @PreAuthorize checks role. Request proceeds. Zero network calls to identity during protected request — JWT+JWKS architecture's main win."*

**Q: How does catalog know it can trust tokens from identity?**
> *"Cryptographic guarantee. Catalog's SecurityConfig points to a specific JWKS URL at boot. Catalog fetches public keys ONLY from there. A JWT is trustworthy iff its signature verifies against one of those cached keys. RSA math: only the matching private key produces valid signatures. Attacker with their own key pair CAN'T forge tokens that verify against our cached public key. The iss claim is a secondary sanity check; the primary guarantee is signature verification."*

**Q: Key rotation flow?**
> *"Identity generates new RSA pair with new kid. JWKS publishes BOTH old + new. Identity continues signing with OLD for a cutover window (= one access-token-lifetime, ~1h). Downstream services on next JWKS fetch get both keys. After window, identity switches signing to NEW. Old tokens still verify (old key still cached). After old tokens naturally expire, remove old key from JWKS. Zero coordinated restart, zero downtime."*

**Q: Why not centralize auth with identity verifying every request?**
> *"Three reasons: latency (every request = extra round-trip), scalability (identity becomes bottleneck at 1000 req/sec × 6 services), failure isolation (identity down → all services down). Local JWT verification + JWKS gives stateless fast verification, zero runtime dependency on identity post-boot, horizontal scaling. JWT's whole purpose: distributed verification + centralized issuance."*

**Q: Private key storage?**
> *"Identity only, keys/private.pem (gitignored) in dev. Prod: secret manager (Vault, AWS SM, K8s Secrets), mounted or fetched by container at startup. Access only by JwtService.issueToken() — no getter method anywhere, no code path for leakage via serialization, logs, or misconfigured endpoint. Defense in depth."*

---

## 7.8 Mental model — 3 rules

1. **Issuance = centralized.** Only identity has private key.
2. **Verification = distributed.** Every service has cached public key.
3. **Shared = protocol only** (JWT format + JWKS endpoint). Runtime independent.

---

## 7.9 Series summary

| Lesson | Concept | Code |
|---|---|---|
| L1 | Symmetric → Asymmetric shift | HS256 → RS256 |
| L2 | RSA key material + PEM | openssl |
| L3 | PEM → Java keys | `JwtService.initKeys()` |
| L4 | JWT structure + signing | `JwtService.issueToken()` |
| L5 | Public key → wire format | `JwksController` |
| L6 | Policy layer | `SecurityConfig` |
| L7 | Integration | Phase A → B → C |

---

## 7.10 10 things to remember forever

1. **Private key = signing power.** Only identity. Never leaves.
2. **Public key = verification power.** Distributed via JWKS.
3. **RSA math guarantees** only matching private key signs validly.
4. **JWT = header.payload.signature.** Self-contained, stateless.
5. **`kid` enables rotation** without coordination.
6. **JWKS fetched at boot, cached.** Zero runtime calls to issuer.
7. **STATELESS session policy** mandatory for JWT.
8. **Each service has own SecurityConfig.** Enforcement is local.
9. **Shared protocol, independent enforcement.**
10. **Identity down → existing tokens still work.** New logins break, that's it.

---

## Series complete

Revision ka maqsad: har piece ka "why" samajhna + interview-ready framings yaad karna. Ab tumhari paas:
- Theory solid.
- Code line-by-line understanding.
- Mental models for the architecture.
- Interview answers rehearse-able.

Agar kuch bhi dubious — koi bhi lesson wapas kholo. Ya mujhe bolo specific topic pe deeper dive.
