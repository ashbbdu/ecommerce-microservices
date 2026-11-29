package com.commerce.identity.common;

import jakarta.persistence.*;
import lombok.Getter;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.Instant;

//@EnableJpaAuditing (main class pe)
//
//  Global switch ON karta hai. Spring ko bolta hai "JPA auditing feature activate kar do poore app ke liye." Yeh boot pe ek baar chalta hai — auditing infrastructure
//  (listener + handler beans) context mein register kar deta hai. Agar yeh nahi laga, saari auditing dead hai — @CreatedDate, @LastModifiedDate sab bas decoration ban
//  ke reh jaati hain, kuch nahi hota.
//
//  Scope: App-wide. Ek baar lagao, sab entities ke liye kaam karta hai.
//
//  ---
//  @EntityListeners(AuditingEntityListener.class) (BaseEntity pe)
//
//  Per-entity opt-in. Is specific entity (aur uski child entities) ko bolta hai: "jab tum insert/update hoge, AuditingEntityListener ko callback bhejo." Listener fir
//  @CreatedDate/@LastModifiedDate fields ko auto-populate karta hai.
//
//  Scope: Jis class pe laga, sirf usme. BaseEntity pe laga → saari child entities inherit karti hain (Product, Order, etc.).
@Getter
@MappedSuperclass
@EntityListeners(AuditingEntityListener.class)
public abstract class BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @CreatedDate
    @Column(name = "created_at" , nullable = false , updatable = false)
    private Instant createdAt;

    @LastModifiedDate
    @Column(name = "updated_at" , nullable = false)
    private Instant updatedAt;

}
