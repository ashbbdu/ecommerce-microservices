# Lesson 2 — RSA Key Pair Generation + PEM File Structure

**Context:** RS256 switch (Lesson 1) ke baad identity ko do files chahiye — `private.pem` + `public.pem`. Yeh lesson explain karti hai kaise generate karte hain, PEM format kya hai, kahan rakhte hain.

**Depends on:** Lesson 1.

---

## 2.1 Tool — `openssl`

Industry-standard CLI tool. Linux/Mac pe pre-installed usually. Agar nahi → `brew install openssl`.

Crypto Swiss army knife — key gen, certs, encryption, hashing. Hamein sirf 2 commands chahiye.

---

## 2.2 Command 1 — Private key generate karo

```bash
openssl genpkey -algorithm RSA -out keys/private.pem -pkeyopt rsa_keygen_bits:2048
```

### Flag by flag

| Part | Meaning |
|---|---|
| `openssl genpkey` | "Generate a private key" subcommand |
| `-algorithm RSA` | RSA algorithm chuno (alternatives: EC, Ed25519) |
| `-out keys/private.pem` | Output file path |
| `-pkeyopt rsa_keygen_bits:2048` | Key size = 2048 bits |

### Yeh command internally kya karti hai

1. Do bade prime numbers choose karti hai (`p`, `q`), ~1024 bits each.
2. `n = p × q` compute karti hai (modulus).
3. Public exponent `e = 65537` (industry default).
4. Private exponent `d` derive karti hai from `p`, `q`, `e`.
5. Sab PKCS#8 format mein encode karti hai, PEM wrapper daalti hai, file mein save.

Yeh 1-2 seconds leti hai (random prime finding iterative).

### Output file

```
-----BEGIN PRIVATE KEY-----
MIIEvQIBADANBgkqhkiG9w0BAQEFAASCBKcwggSjAgEAAoIBAQC...
(long base64 block)
-----END PRIVATE KEY-----
```

---

## 2.3 Command 2 — Public key extract karo

```bash
openssl rsa -in keys/private.pem -pubout -out keys/public.pem
```

### Flag by flag

| Part | Meaning |
|---|---|
| `openssl rsa` | RSA-specific subcommand |
| `-in keys/private.pem` | Private key se padho |
| `-pubout` | Public key output |
| `-out keys/public.pem` | Save path |

**Important:** public key **derived** hai private key se. Private mein already `n`, `e` dono hote hain. Public key = sirf `n`, `e` extract karna.

### Output file

```
-----BEGIN PUBLIC KEY-----
MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAyFP...
(shorter base64 block)
-----END PUBLIC KEY-----
```

Public key file **private key file se bahut chhoti** hai. Private mein `p`, `q`, `d` sab. Public mein sirf `n`, `e`.

---

## 2.4 Key size kyun 2048?

| Bits | Status | Use |
|---|---|---|
| 1024 | **Deprecated** — breakable with enough compute | Avoid |
| **2048** | **Minimum today** — industry standard | ✅ |
| 3072 | More secure, slower | Overkill for most |
| 4096 | Very secure, slow signing | Highly sensitive |

**Trade-off:**
- Zyada bits = zyada secure, slower signing/verify.
- Signing on hot path (login + refresh). 2048 sweet spot.
- 4096 ~5x slower for signing.

**Interview framing:**
> *"2048-bit RSA is current baseline. 1024 is deprecated per NIST guidance since 2010. 4096 is for ultra-sensitive systems. For standard auth, 2048 is correct."*

---

## 2.5 PEM format kya hota hai

**PEM** = Privacy-Enhanced Mail. Originally for email, now a generic **ASCII wrapper around binary key material**.

### Structure

```
-----BEGIN PRIVATE KEY-----          ← ASCII header
<base64-encoded binary content>       ← Payload
-----END PRIVATE KEY-----             ← ASCII footer
```

### Why ASCII

- Binary copy-paste → encoding issues.
- Email/config/cert deployment all expect ASCII.
- Base64 = binary → printable chars (A-Z, a-z, 0-9, +, /).

**Base64 bloat:** binary → base64 ≈ 1.33x size.

### Headers tell you WHAT kind

| Header | Meaning |
|---|---|
| `-----BEGIN PRIVATE KEY-----` | PKCS#8-encoded private key (modern) |
| `-----BEGIN RSA PRIVATE KEY-----` | PKCS#1-encoded (older, legacy) |
| `-----BEGIN PUBLIC KEY-----` | X.509 SubjectPublicKeyInfo (modern public) |
| `-----BEGIN CERTIFICATE-----` | X.509 cert (public key + metadata) |

Hamare case:
- Private: `-----BEGIN PRIVATE KEY-----` → **PKCS#8**.
- Public: `-----BEGIN PUBLIC KEY-----` → **X.509 SubjectPublicKeyInfo**.

---

## 2.6 PKCS#8 vs X.509 — formats

| Format | For | Standard | Why |
|---|---|---|---|
| **PKCS#8** | Private keys | PKCS #8 | Modern universal private key container |
| **X.509 SubjectPublicKeyInfo** | Public keys | ITU X.509 | Modern universal public key container |
| PKCS#1 | RSA-specific private keys | PKCS #1 | Older, RSA-only |

**openssl defaults:**
- `openssl genpkey -algorithm RSA` → PKCS#8 private key.
- `openssl rsa -pubout` → X.509 SubjectPublicKeyInfo public key.

**Avoid:** `openssl genrsa` — generates PKCS#1 (older, less portable).

**Why format matters for Java:**
- Private → `PKCS8EncodedKeySpec`.
- Public → `X509EncodedKeySpec`.

(Lesson 3 mein yeh code dekhenge.)

---

## 2.7 File location aur `.gitignore`

### Where files go

```
identity-service/
├── keys/
│   ├── private.pem       ← SECRET, never commit
│   └── public.pem        ← public, but still don't commit
├── .gitignore
└── src/...
```

### `.gitignore` mandatory

```
# .gitignore
keys/
```

**CRITICAL ordering:**
1. Pehle `.gitignore` set karo.
2. `git status` run karo → confirm `keys/` not showing.
3. Phir openssl commands run karo.

Agar galti se private key commit ho gayi:
- Delete + recommit se **git history retains forever**.
- Public repo mein push ho gaya → **key compromised, rotation mandatory**.
- GitHub secret scanner bots within minutes detect kar lete hain.

### Interview framing

> *"Private keys never go in version control. `.gitignore` is non-negotiable. If it leaks to git history, the key is effectively compromised — git history is append-only, deletion is useless."*

---

## 2.8 Production mein kahan rakhte hain

Local dev → file in `keys/`. **Prod → NAHI.**

| Approach | How it works |
|---|---|
| **HashiCorp Vault** | Vault stores; app fetches via API at boot |
| **AWS Secrets Manager** | AWS-managed; fetch via SDK or IAM role |
| **Kubernetes Secrets** | Base64 YAML, mounted as volume or env var |
| **GCP Secret Manager** | GCP equivalent |
| **Azure Key Vault** | HSM-backed |

**Pattern:**
1. Private key uploaded to secret store once, out-of-band.
2. App container boots → fetches secret → loads as PublicKey.
3. Restart → re-fetches. Never persisted to image.

**Hamara portfolio project** (Jan 2027 K8s week): K8s Secrets volume at `/etc/secrets/private.pem`.

### Interview framing

> *"Production: private keys in a secrets manager — Vault, AWS Secrets Manager, K8s Secrets backed by cloud KMS. Service fetches at boot via runtime identity (IAM role, service account token). Keys never persist in container images or source. Rotation is secret-manager-managed with versioning for rollback."*

---

## 2.9 Hamare case mein — kya generate hua

```bash
cd ~/Documents/Personal/ecommerce-microservice/identity-service
mkdir -p keys
echo "keys/" >> .gitignore          # before generation!
openssl genpkey -algorithm RSA -out keys/private.pem -pkeyopt rsa_keygen_bits:2048
openssl rsa -in keys/private.pem -pubout -out keys/public.pem
```

Verify:
```bash
ls -la keys/
# -rw------- 1 you  staff  1704 ... private.pem
# -rw------- 1 you  staff   451 ... public.pem

cat keys/public.pem
```

**File permissions:** `chmod 600` ideally (owner read/write only).

---

## 2.10 Rotation strategy preview

(Full detail in Lesson 7.)

```
Day 1: signing with private-v1
       JWKS publishes: public-v1 (kid: "key-2026-10-29")

Day 2: generate NEW key pair
       JWKS now has BOTH: public-v1 + public-v2
       Signing still uses v1.

Day 3: Switch signing to v2.
       Old tokens (v1-signed) still valid.
       JWKS still has both.

Day 4: After 1h, all v1-signed tokens expired.
       Remove v1 from JWKS.

Zero coordinated downtime. Verifiers pick up on next JWKS fetch.
```

**Key insight:** `kid` claim in JWT header = which key signed it.

---

## 2.11 Yaad rakhne wali 8 lines

1. **`openssl genpkey` + `openssl rsa -pubout`** = key pair.
2. **2048 bits minimum** today. 4096 for ultra-sensitive.
3. **PEM = base64 binary + ASCII headers**. Human-readable wrapper.
4. **PKCS#8 for private, X.509 SubjectPublicKeyInfo for public**.
5. **`.gitignore` BEFORE generating keys.** Never commit private.
6. **Private key leak to git = rotate.** Append-only history.
7. **Prod → secret managers** (Vault, AWS SM, K8s Secrets).
8. **Rotation via JWKS republish + `kid` disambiguation**.

---

## Next

**Lesson 3** — `JwtService.initKeys()` — PEM files ko Java mein `PrivateKey` + `PublicKey` objects mein kaise load karte hain. PKCS#8 vs X.509 spec classes, KeyFactory, aur why we strip the PEM headers.
