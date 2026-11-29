# Lesson 3 — `JwtService.initKeys()`: PEM Files → Java Key Objects

**Context:** Lesson 2 mein `private.pem` + `public.pem` ban gayi. Lekin yeh ASCII files hain. Java ki `Jwts.builder().signWith(...)` ko `PrivateKey`/`PublicKey` **objects** chahiye. Yeh conversion kaise hoti hai.

**Depends on:** Lessons 1 + 2.

---

## 3.1 Problem — ek line mein

```
On disk:  keys/private.pem (ASCII text)
Chahiye: java.security.PrivateKey (object)

initKeys() yahi gap bharti hai.
```

---

## 3.2 Full code

```java
@Service
@RequiredArgsConstructor
public class JwtService {
    private final JwtProperties jwtProperties;
    private PrivateKey privateKey;
    private PublicKey publicKey;

    @PostConstruct
    private void initKeys() {
        try {
            this.privateKey = loadPrivateKey(jwtProperties.privateKeyPath());
            this.publicKey = loadPublicKey(jwtProperties.publicKeyPath());
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load RSA keys from PEM files", e);
        }
    }

    private PrivateKey loadPrivateKey(String path) throws Exception {
        String content = Files.readString(Paths.get(path));
        String base64 = content
                .replace("-----BEGIN PRIVATE KEY-----", "")
                .replace("-----END PRIVATE KEY-----", "")
                .replaceAll("\\s", "");
        byte[] decoded = Base64.getDecoder().decode(base64);
        PKCS8EncodedKeySpec spec = new PKCS8EncodedKeySpec(decoded);
        return KeyFactory.getInstance("RSA").generatePrivate(spec);
    }

    private PublicKey loadPublicKey(String path) throws Exception {
        String content = Files.readString(Paths.get(path));
        String base64 = content
                .replace("-----BEGIN PUBLIC KEY-----", "")
                .replace("-----END PUBLIC KEY-----", "")
                .replaceAll("\\s", "");
        byte[] decoded = Base64.getDecoder().decode(base64);
        X509EncodedKeySpec spec = new X509EncodedKeySpec(decoded);
        return KeyFactory.getInstance("RSA").generatePublic(spec);
    }
}
```

---

## 3.3 `@PostConstruct` — Spring lifecycle hook

### Kyun yeh, constructor nahi?

**Constructor problem:**
```java
public JwtService(JwtProperties props) {
    this.privateKey = loadPrivateKey(props.privateKeyPath());  // props bound?
}
```
Spring context mein `@ConfigurationProperties` binding timing complicated. Constructor time pe `props.privateKeyPath()` null ya empty ho sakta hai.

**`@PostConstruct` guarantees:**
- Spring saari injection complete karne ke BAAD call karti hai.
- Bean fully wired, properties fully bound.
- Safe time for external resources.

### Lifecycle order

```
1. Spring instantiates JwtService (constructor runs)
2. @ConfigurationProperties binding complete
3. @PostConstruct initKeys() fires  ← safe
4. Bean ready
```

**Rule:** external resource loading (files, HTTP, DB probes) at startup → use `@PostConstruct`, not constructor.

---

## 3.4 try/catch — fail-fast at boot

```java
try {
    this.privateKey = loadPrivateKey(...);
    this.publicKey = loadPublicKey(...);
} catch (Exception e) {
    throw new IllegalStateException("Failed to load RSA keys from PEM files", e);
}
```

**Why `catch (Exception e)` — broad:**
- 5+ checked exceptions can fire (`IOException`, `NoSuchAlgorithmException`, `InvalidKeySpecException`, etc.).
- Caller differentiate nahi karna. All mean "boot cannot proceed."

**Rethrow as `IllegalStateException`:**
- Unchecked — no `throws` ceremony.
- Clear semantic: system in unusable state.
- Boot aborts loudly via Spring context failure.

### Interview framing

> *"Fail-fast on boot. If PEM files are missing or corrupted, the service cannot sign tokens — serving requests while broken is worse than not serving. Wrap checked exceptions in `IllegalStateException` with cause preserved so the stack trace shows the root failure."*

---

## 3.5 `loadPrivateKey()` — 6-step pipeline

```java
String content = Files.readString(Paths.get(path));
String base64 = content
        .replace("-----BEGIN PRIVATE KEY-----", "")
        .replace("-----END PRIVATE KEY-----", "")
        .replaceAll("\\s", "");
byte[] decoded = Base64.getDecoder().decode(base64);
PKCS8EncodedKeySpec spec = new PKCS8EncodedKeySpec(decoded);
return KeyFactory.getInstance("RSA").generatePrivate(spec);
```

### Pipeline visual

```
PEM file on disk
    ↓ Files.readString()
One big String with headers + base64 + newlines
    ↓ .replace(header, "")
    ↓ .replace(footer, "")
    ↓ .replaceAll("\\s", "")
Pure base64 string
    ↓ Base64.getDecoder().decode()
Raw bytes (DER-encoded PKCS#8)
    ↓ new PKCS8EncodedKeySpec(bytes)
KeySpec object
    ↓ KeyFactory.generatePrivate(spec)
PrivateKey object (ready for signing)
```

### Step-by-step

**1. `Files.readString(Paths.get(path))`:**
- Java 11+ API.
- Path relative to CWD when Spring Boot runs. For `mvn spring-boot:run`, project root.

**2. `.replace("-----BEGIN PRIVATE KEY-----", "")`:**
- PEM header is ASCII decoration, not key data.
- Literal match (not regex). Count the dashes: 5 each side.

**3. `.replace("-----END PRIVATE KEY-----", "")`:**
- Same for footer.

**4. `.replaceAll("\\s", "")`:**
- Regex replace (`replaceAll` != `replace`).
- `\s` = whitespace (space, tab, newline, CR).
- PEM has line breaks every ~64 chars. Base64 decoder needs contiguous.

**5. `Base64.getDecoder().decode(base64)`:**
- **Standard base64** (uses `+`/`/`), NOT URL-safe (`-`/`_`).
- openssl generates standard. JWKS uses URL-safe — different decoder (Lesson 7).

**6. `PKCS8EncodedKeySpec` + `KeyFactory`:**
- `PKCS8EncodedKeySpec(decoded)` = "yeh bytes PKCS#8 format mein encoded hain."
- `KeyFactory.getInstance("RSA").generatePrivate(spec)` — parses PKCS#8 bytes → `n`, `d`, `p`, `q` → constructs `RSAPrivateKey`.

---

## 3.6 `loadPublicKey()` — same, 1 difference

```java
String content = Files.readString(Paths.get(path));
String base64 = content
        .replace("-----BEGIN PUBLIC KEY-----", "")
        .replace("-----END PUBLIC KEY-----", "")
        .replaceAll("\\s", "");
byte[] decoded = Base64.getDecoder().decode(base64);
X509EncodedKeySpec spec = new X509EncodedKeySpec(decoded);  // ← different
return KeyFactory.getInstance("RSA").generatePublic(spec);  // ← different
```

| Private | Public |
|---|---|
| `-----BEGIN PRIVATE KEY-----` | `-----BEGIN PUBLIC KEY-----` |
| `PKCS8EncodedKeySpec` | **`X509EncodedKeySpec`** |
| `.generatePrivate(spec)` | **`.generatePublic(spec)`** |

**Why different KeySpec:**
- Private → PKCS#8 standard.
- Public → X.509 SubjectPublicKeyInfo standard.
- openssl ne decide kiya (Lesson 2). Java ko match karna padta hai.

### DRY opportunity?

2 methods 95% same. Rule of three: 3+ variants → abstract. 2 variants → direct duplication clearer.

---

## 3.7 Field design

```java
private PrivateKey privateKey;
private PublicKey publicKey;
```

**Observations:**
- Package: `java.security.*`. Both are **interfaces**.
- No `final` — set in `@PostConstruct`, not constructor.
- No `@Setter` — external code shouldn't swap keys.
- `getPublicKey()` exposed; **NO `getPrivateKey()`** — hardest encapsulation of the secret.

### Interview framing

> *"I expose `getPublicKey()` for JwksController but no `getPrivateKey()`. Private key accessed only within `issueToken()`. No code path by which it can leak via serialization, logs, or Jackson. Defense in depth."*

---

## 3.8 Common errors

| Error | Cause |
|---|---|
| `IOException: No such file or directory` | File path wrong relative to CWD |
| `IllegalArgumentException: Illegal base64 character` | Headers not stripped, or URL-safe vs standard base64 mismatch |
| `InvalidKeySpecException` | Format mismatch (PKCS#8 bytes with X.509 spec) or old openssl command (`genrsa` → PKCS#1) |
| `NoSuchAlgorithmException` | Impossible on standard JVM; broken JDK |

---

## 3.9 Alternative approaches

**A. Nimbus JOSE JWT:**
```java
RSAKey key = RSAKey.parseFromPEMEncodedObjects(Files.readString(...));
```
Simpler. Extra dependency.

**B. BouncyCastle PEMParser:**
```java
PEMParser parser = new PEMParser(new FileReader("keys/private.pem"));
```
Powerful (handles encrypted keys). Heavy dep.

**C. Spring Security OAuth2 Resource Server:**
Config-driven, no code. Best for prod.

**Why manual here:** educational depth. Prod → use Nimbus / Spring Security built-in.

---

## 3.10 Yaad rakhne wali 8 lines

1. **`@PostConstruct` for resource loading at startup** — not constructor.
2. **Broad `catch (Exception)` + `IllegalStateException` rethrow** — fail-fast on boot.
3. **PEM parsing = 4 ops:** read → strip headers → strip whitespace → base64 decode.
4. **`PKCS8EncodedKeySpec` for private; `X509EncodedKeySpec` for public**.
5. **`KeyFactory.getInstance("RSA").generatePrivate/Public(spec)`** — bytes → key.
6. **No `getPrivateKey()` method** — hardest encapsulation.
7. **openssl PEM uses standard base64 (`+/`); JWKS uses URL-safe (`-_`)** — different decoders.
8. **Non-final fields set in `@PostConstruct`** — immutability by convention.

---

## Next

**Lesson 4** — `JwtService.issueToken()`: pura JWT generation flow, har claim ka matlab (sub, iss, iat, exp, kid, role), signing step, aur compact() ka output.
