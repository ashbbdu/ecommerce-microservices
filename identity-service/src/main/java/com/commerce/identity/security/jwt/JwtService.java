package com.commerce.identity.security.jwt;

import com.commerce.identity.config.JwtProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.Date;
import java.util.function.Function;

@Service
@RequiredArgsConstructor
public class JwtService {
    private final JwtProperties jwtProperties;
    private SecretKey secretKey;
    private PrivateKey privateKey;
    private PublicKey publicKey;

//    @PostConstruct
//    private void initKey() {
//        byte[] keyBytes = jwtProperties.secret().getBytes(StandardCharsets.UTF_8);
//        this.secretKey = Keys.hmacShaKeyFor(keyBytes);
//    }


//    for microservice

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
//        System.out.println(Arrays.toString(decoded) + " decoded private key");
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
//    for microservice

    public String issueToken (UserDetails user) {
        Instant now = Instant.now();
        Instant expiry = now.plus(jwtProperties.expiration());
        String role = user.getAuthorities().iterator().next().getAuthority();
        return Jwts
                .builder()
                .header().keyId(jwtProperties.keyId()).and() // => new  {"kid":"identity-key-2026-10-29","alg":"RS256","typ":"JWT"}
                .subject(user.getUsername())
                .issuer(jwtProperties.issuer())
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiry))
                .claim("role" , role)
//                .signWith(secretKey)
                .signWith(privateKey , Jwts.SIG.RS256)
                .compact();
    }

//    Step 1 — Why we even want the helper
//
//    Without the helper, every "extract X from a token" method looks like this:
//
//    public String extractSubject(String token) {
//        Claims claims = Jwts.parser().verifyWith(secretKey).build()
//                .parseSignedClaims(token).getPayload();
//        return claims.getSubject();          // ← only this line differs
//    }
//
//    public Date extractExpiration(String token) {
//        Claims claims = Jwts.parser().verifyWith(secretKey).build()
//                .parseSignedClaims(token).getPayload();
//        return claims.getExpiration();       // ← only this line differs
//    }
//
//    public String extractRole(String token) {
//        Claims claims = Jwts.parser().verifyWith(secretKey).build()
//                .parseSignedClaims(token).getPayload();
//        return claims.get("role", String.class);  // ← only this line differs
//    }
//
//  90% of each method is identical. Only the last line changes. Classic duplication → classic DRY opportunity.
//
//            Step 2 — What varies between those three methods?
//
//            - The return type varies: String, Date, String.
//  - The operation on claims varies: getSubject(), getExpiration(), get("role", String.class).
//
//    To factor out the duplication, we need a method that:
//            - Does the parsing once (identical for everyone).
//            - Takes a "what should I pull from Claims?" as a parameter.
//  - Returns whatever that pull returned.

//    to

//    to understand this read above
    private <T> T extractClaim(String token, Function<Claims, T> resolver) {
        Claims claims = Jwts.parser()
//                .verifyWith(secretKey)
                .verifyWith(publicKey)
                .build()
                .parseSignedClaims(token).getPayload();
        return resolver.apply(claims);   // ← runs the lambda the caller passed in
    }

//    we can skip the below functions as well and directly call extractSubject from where we need but we are keeping for now
//    usage
    public String extractSubject (String token) {
       return extractClaim(token , Claims::getSubject);
    }

    public Date extractExpiration (String token) {
        return extractClaim(token , Claims::getExpiration);
    }

    public boolean isTokenValid(String token, UserDetails user) {
        String subject = extractSubject(token);
        return subject.equals(user.getUsername());
    }


    public PublicKey getPublicKey() {
        return publicKey;
    }

    public String getKeyId() {
        return jwtProperties.keyId();
    }
}
