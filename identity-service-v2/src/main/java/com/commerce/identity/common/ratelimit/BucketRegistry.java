package com.commerce.identity.common.ratelimit;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Manages per-endpoint Caffeine caches that map client IP -> Bucket4j Bucket.
 * Three separate caches (one per rate-limited endpoint) so login/register/refresh
 * throttles stay independent. Buckets are created lazily on first access per IP
 * and evicted after 1 hour of inactivity to prevent unbounded memory growth.
 */
@Component
public class BucketRegistry {

    private static final int MAX_TRACKED_IPS = 10_000;
    private static final Duration IDLE_TTL = Duration.ofHours(1);

    private final RateLimitProperties properties;
    private final Cache<String, Bucket> loginBuckets;
    private final Cache<String, Bucket> registerBuckets;
    private final Cache<String, Bucket> refreshBuckets;

    public BucketRegistry(RateLimitProperties properties) {
        this.properties = properties;
        this.loginBuckets = newIpCache();
        this.registerBuckets = newIpCache();
        this.refreshBuckets = newIpCache();
    }

    public Bucket getLoginBucket(String ip) {
        return loginBuckets.get(ip, key -> createBucket(properties.login()));
    }

    public Bucket getRegisterBucket(String ip) {
        return registerBuckets.get(ip, key -> createBucket(properties.register()));
    }

    public Bucket getRefreshBucket(String ip) {
        return refreshBuckets.get(ip, key -> createBucket(properties.refresh()));
    }

    private Cache<String, Bucket> newIpCache() {
        return Caffeine.newBuilder()
                .maximumSize(MAX_TRACKED_IPS)
                .expireAfterAccess(IDLE_TTL)
                .build();
    }

    private Bucket createBucket(RateLimitProperties.Limit config) {
        Bandwidth bandwidth = Bandwidth.builder()
                .capacity(config.capacity())
                .refillGreedy(config.refillTokens(), config.refillDuration())
                .build();
        return Bucket.builder()
                .addLimit(bandwidth)
                .build();
    }
}
