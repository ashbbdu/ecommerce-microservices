package com.commerce.identity.security.jwt;

import com.commerce.identity.config.JwtProperties;
import com.commerce.identity.security.CustomUserDetails;
import com.commerce.identity.user.UserEntity;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Date;

@Service
@RequiredArgsConstructor
public class JwtService {
    private final JwtProperties jwtProperties;
    private SecretKey secretKey; // computed from jwtProperties.secret() in @PostConstruct

    private final RSAPrivateKey rsaPrivateKey;
    private final RSAPublicKey rsaPublicKey;

//    Runs AFTER constructor + all dependencies injected
//  - Perfect for derived state initialization (secretKey from jwtProperties.secret())
//  - Alternative: put in constructor → circular dep risk + constructor should be side-effect-free
//    @PostConstruct
//    private void initKeys () {
//        byte[] keyBytes = jwtProperties.secret().getBytes(StandardCharsets.UTF_8);
//        // Validates ≥ 32 bytes (HS256 requirement); wraps as SecretKey
//        this.secretKey = Keys.hmacShaKeyFor(keyBytes);
//
//    }


//    microservice

//Jwts.builder()                    ← MAIN builder (payload-focused)
//      │
//      ├── .subject(...)             ← payload method
//      ├── .claim(...)               ← payload method
//      ├── .expiration(...)          ← payload method
//      ├── .issuer(...)              ← payload method
//      │
//      ├── .header()                 ← ENTER header sub-builder
//      │       │
//      │       ├── .keyId(...)       ← header method
//      │       ├── .type(...)        ← header method
//      │       ├── .contentType(...)  ← header method
//      │       │
//      │       └── .and()            ← EXIT back to main builder
//      │
//      ├── .signWith(...)            ← main builder method
//      └── .compact()                ← finalize, returns String

    public String issueToken (UserDetails user) { //public String issueToken (
        // UserDetails user)  here we can also accept CustomUserDetails because we are using fistName and lastName ,
//        Dono methods UserDetails interface mein hain. Koi bhi CustomUserDetails-specific method (like getUser()) use nahi ho raha. Toh interface sufficient hai — concrete
//        class par depend karna over-coupling hoga.
        Instant now = Instant.now();
        Instant expiry = now.plus(jwtProperties.expiration());
        String role = user.getAuthorities().iterator().next().getAuthority();

//        CustomUserDetails userDetails = (CustomUserDetails) user;
//        UserEntity userEntity = userDetails.getUser();
      return  Jwts
                .builder()
                .header().keyId(jwtProperties.kid()).and()
                .subject(user.getUsername())

//                .claim("firstName" , userEntity.getFirstName())
//                .claim("lastName" , userEntity.getLastName())
                .issuedAt(Date.from(now))
                .issuer(jwtProperties.issuer())
                .expiration(Date.from(expiry))
                .claim("role" , role)
//                .signWith(secretKey)
              .signWith(rsaPrivateKey , Jwts.SIG.RS256)
                .compact();

    }

    public String extractSubject(String token) {
        Claims claims = Jwts.parser()
//                .verifyWith(secretKey)
                .verifyWith(rsaPublicKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
        return claims.getSubject();
    }

    public Date extractExpiration(String token) {
        Claims claims = Jwts.parser()
//                .verifyWith(secretKey)
                .verifyWith(rsaPublicKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
        return claims.getExpiration();
    }

    public String extractRole(String token) {
        Claims claims = Jwts.parser()
//                .verifyWith(secretKey)
                .verifyWith(rsaPublicKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
        return claims.get("role", String.class);
    }

    public boolean isTokenValid(String token, UserDetails user) {
        String subject = extractSubject(token);
        return subject.equals(user.getUsername());
    }
}
