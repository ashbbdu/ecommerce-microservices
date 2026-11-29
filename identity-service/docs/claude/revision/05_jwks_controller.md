# Lesson 5 — `JwksController`: Public Key Ko JWKS Endpoint Pe Expose Karna

**Context:** Lesson 3 mein PEM → `RSAPublicKey` loaded. Lesson 4 mein private key se sign kiya. Ab doosri services ko public key chahiye. Yeh lesson: `RSAPublicKey` → JWKS JSON → HTTP endpoint.

**Depends on:** Lessons 1-4.

---

## 5.1 Problem

- Catalog ko identity ki public key chahiye JWT verification ke liye.
- PEM file sidha share karna bad (SCP, email, git — kuch bhi secure/scalable nahi).
- Solution: HTTP endpoint at `/.well-known/jwks.json`, JSON format.

---

## 5.2 Full code

```java
@RestController
@RequiredArgsConstructor
public class JwksController {

    private final JwtService jwtService;

    @GetMapping("/.well-known/jwks.json")
    public Map<String, Object> getJwks() {
        RSAPublicKey rsa = (RSAPublicKey) jwtService.getPublicKey();

        Map<String, Object> key = Map.of(
                "kty", "RSA",
                "kid", jwtService.getKeyId(),
                "use", "sig",
                "alg", "RS256",
                "n",   base64UrlUnsigned(rsa.getModulus()),
                "e",   base64UrlUnsigned(rsa.getPublicExponent())
        );

        return Map.of("keys", List.of(key));
    }

    private String base64UrlUnsigned(BigInteger value) {
        byte[] bytes = value.toByteArray();
        if (bytes.length > 1 && bytes[0] == 0) {
            byte[] stripped = new byte[bytes.length - 1];
            System.arraycopy(bytes, 1, stripped, 0, stripped.length);
            bytes = stripped;
        }
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
```

---

## 5.3 Direction compare — Lesson 3 vs 5

**Lesson 3** (`loadPublicKey()`):
```
PEM file → strip → base64 decode → bytes → X509EncodedKeySpec → RSAPublicKey
```
Direction: text → Java object.

**Lesson 5** (`JwksController`):
```
RSAPublicKey → BigInteger n, e → bytes → base64url → JSON
```
Direction: Java object → wire format.

**Exact reverse.** Full cycle:
```
openssl → PEM → JwtService (L3) → RSAPublicKey in identity
                                       ↓
                               JwksController (L5)
                                       ↓
                               JWKS JSON over HTTP
                                       ↓
                               JwksClient (catalog MT12)
                                       ↓
                               RSAPublicKey in catalog → JWT verification
```

---

## 5.4 Class-level

```java
@RestController
@RequiredArgsConstructor
public class JwksController {
```

- `@RestController` = `@Controller + @ResponseBody`. Return values → JSON via Jackson.
- `@RequiredArgsConstructor` — Lombok-generated constructor.
- No `@RequestMapping` prefix — endpoint lives at ROOT (`/.well-known/...`), not under API prefix.

---

## 5.5 JwtService injection

```java
private final JwtService jwtService;
```

**Why JwtService:**
- `getPublicKey()` and `getKeyId()` live there.
- Encapsulation: JwtService custodian, controller reader.

---

## 5.6 Endpoint URL

```java
@GetMapping("/.well-known/jwks.json")
```

- `/.well-known/` → RFC 8615 (HTTP metadata).
- `jwks.json` → RFC 7517 (JSON Web Key Set).

**Industry examples:**
- Google: `/oauth2/v3/certs`
- Auth0: `/.well-known/jwks.json` ✓
- Okta: `/oauth2/default/v1/keys`
- Microsoft: `/common/discovery/v2.0/keys`

---

## 5.7 Method body

### Step A — Cast

```java
RSAPublicKey rsa = (RSAPublicKey) jwtService.getPublicKey();
```

- `getPublicKey()` returns generic `PublicKey`.
- Need `getModulus()` + `getPublicExponent()` — RSA-specific.
- Safe cast since JwtService uses `KeyFactory.getInstance("RSA")`.

Alternative: `instanceof RSAPublicKey rsa` pattern matching.

### Step B — Build JWK map

```java
Map<String, Object> key = Map.of(
        "kty", "RSA",
        "kid", jwtService.getKeyId(),
        "use", "sig",
        "alg", "RS256",
        "n",   base64UrlUnsigned(rsa.getModulus()),
        "e",   base64UrlUnsigned(rsa.getPublicExponent())
);
```

`Map.of()` — Java 9+ immutable map factory, up to 10 entries.

| Field | Value | Meaning |
|---|---|---|
| `kty` | `"RSA"` | Key type |
| `kid` | from config | Key ID (matches JWT header's kid) |
| `use` | `"sig"` | Signing vs encryption |
| `alg` | `"RS256"` | Algorithm |
| `n` | base64url | Modulus |
| `e` | base64url | Public exponent |

### Step C — Wrap in "keys" array

```java
return Map.of("keys", List.of(key));
```

JWKS spec: `keys` array required even with 1 key. Supports rotation.

---

## 5.8 `base64UrlUnsigned(BigInteger)` — 3 operations

```java
byte[] bytes = value.toByteArray();              // Step A
if (bytes.length > 1 && bytes[0] == 0) {         // Step B — strip sign byte
    byte[] stripped = new byte[bytes.length - 1];
    System.arraycopy(bytes, 1, stripped, 0, stripped.length);
    bytes = stripped;
}
return Base64.getUrlEncoder()                    // Step C
        .withoutPadding()
        .encodeToString(bytes);
```

### Step A — `toByteArray()`

BigInteger → signed two's-complement bytes. For positive numbers with high bit set (all 2048-bit RSA moduli), Java prepends `0x00` sign byte.

### Step B — Strip sign byte

**Why:** JWK spec expects UNSIGNED representation. Extra 0x00 → verifier decodes wrong modulus → silent verification failure.

**Classic bug.** No logging signal. Must strip.

### Step C — Base64URL encode

| Standard base64 | URL-safe base64 |
|---|---|
| `+` `/` | `-` `_` |
| `=` padding | No padding |

JWS/JWK spec mandates URL-safe, no padding.

---

## 5.9 Response example

```http
GET /.well-known/jwks.json HTTP/1.1

HTTP/1.1 200 OK
Content-Type: application/json

{
  "keys": [
    {
      "kty": "RSA",
      "kid": "identity-key-2026-10-29",
      "use": "sig",
      "alg": "RS256",
      "n": "sXchDaQebHnPiGvyDOAN4FeKzrEzcY7mz_hJvQKbSo5...",
      "e": "AQAB"
    }
  ]
}
```

---

## 5.10 Why `AQAB`?

- `e = 65537` (industry-standard RSA public exponent).
- Binary: `0x010001` = bytes `[0x01, 0x00, 0x01]`.
- Base64url → `"AQAB"`.

Pattern-recognize `AQAB` in JWKS logs → "yep, standard exponent."

**Why 65537:** prime, only 2 bits set (fast exponentiation), big enough for security.

---

## 5.11 SecurityConfig permit

```java
.requestMatchers("/.well-known/jwks.json").permitAll()
```

**Without this:** JWKS returns 401, downstream services can't fetch.

**Why public:** public key is public by design. Security = private-key secrecy, not network ACL.

---

## 5.12 Common pitfalls

1. **Forgot sign-byte strip** → silent verification fails everywhere.
2. **Standard base64 instead of URL-safe** → JWS non-compliance.
3. **Padding left on** → non-spec.
4. **Returned raw `PublicKey` object** → Jackson can't serialize.
5. **Forgot `keys` wrapper** → non-spec, verifiers reject.
6. **Missing SecurityConfig permit** → 401.
7. **Case wrong** (`"rsa"` instead of `"RSA"`) → spec case-sensitive.
8. **Dynamic `kid` across requests** → downstream caching broken.

---

## 5.13 Why PUBLIC key only — no private key exposed?

- Private key = signing power. Public = catastrophic.
- JwtService has NO `getPrivateKey()` method.
- Even a careless JwksController can't accidentally expose it.
- Hardest encapsulation of the secret.

---

## 5.14 Interview Q&A

**Q: Why JWKS endpoint?**
> *"Downstream services need public key for verification. Hardcoding means re-deploy on rotation. `/.well-known/jwks.json` lets services fetch dynamically at boot, cache, pick up rotations. OpenID Connect / RFC 7517 standard pattern (Google, Auth0, Okta)."*

**Q: Why strip leading zero before base64url?**
> *"BigInteger uses signed two's-complement. Positive numbers with high bit set (all RSA moduli) get a prepended 0x00 sign byte. JWK spec expects unsigned. Without stripping, verifiers decode one byte longer than mine → wrong modulus → silent verification failure. No logging signal, very hard to debug."*

**Q: Why URL-safe base64?**
> *"JWTs travel in URLs, headers, cookies. Standard base64's `+/=` need URL-encoding to `%2B%2F%3D`. Base64URL uses `-_` and omits padding. JWS/JWK specs mandate it for interoperability."*

**Q: What's `AQAB`?**
> *"Base64url encoding of 65537, the standard RSA public exponent. 65537 = 0x010001 = bytes [0x01, 0x00, 0x01]; base64url-encoded = AQAB. Almost universal in JWKS responses."*

**Q: Why no private key getter?**
> *"Defense in depth. Private key accessed only within `issueToken()`. No public method to retrieve it = no code path to leak it. Secrecy enforced at API surface, not discipline."*

---

## 5.15 Yaad rakhne wali 8 lines

1. **JwksController = Java → JSON.** Reverse of Lesson 3's loading.
2. **`/.well-known/jwks.json`** — RFC 8615 + RFC 7517.
3. **`keys` array wrapper mandatory** — supports rotation.
4. **6 fields:** `kty`, `kid`, `use`, `alg`, `n`, `e`.
5. **Sign-byte strip** — JWK expects unsigned.
6. **`Base64.getUrlEncoder().withoutPadding()`** — URL-safe, no padding.
7. **`e = "AQAB"` = 65537** — industry standard exponent.
8. **SecurityConfig permit required** — endpoint must be public.

---

## Next

**Lesson 6** — `SecurityConfig`: JWKS public kaise rakhte hain, filter chain, permit-all patterns, stateless session. Yeh is series ka infra piece hai.
