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
import java.time.Instant;
import java.util.Date;

@Service
@RequiredArgsConstructor
public class JwtService {
    private final JwtProperties jwtProperties;
    private SecretKey secretKey; // computed from jwtProperties.secret() in @PostConstruct

//    Runs AFTER constructor + all dependencies injected
//  - Perfect for derived state initialization (secretKey from jwtProperties.secret())
//  - Alternative: put in constructor → circular dep risk + constructor should be side-effect-free
    @PostConstruct
    private void initKeys () {
        byte[] keyBytes = jwtProperties.secret().getBytes(StandardCharsets.UTF_8);
        // Validates ≥ 32 bytes (HS256 requirement); wraps as SecretKey
        this.secretKey = Keys.hmacShaKeyFor(keyBytes);

    }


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
                .subject(user.getUsername())
//                .claim("firstName" , userEntity.getFirstName())
//                .claim("lastName" , userEntity.getLastName())
                .issuedAt(Date.from(now))
                .issuer(jwtProperties.issuer())
                .expiration(Date.from(expiry))
                .claim("role" , role)
                .signWith(secretKey)
                .compact();

    }

    public String extractSubject(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(secretKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
        return claims.getSubject();
    }

    public Date extractExpiration(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(secretKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
        return claims.getExpiration();
    }

    public String extractRole(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(secretKey)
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
