package com.fundguard.lock;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

@Component
@ConditionalOnProperty(prefix = "fundguard.redis", name = "enabled", havingValue = "false", matchIfMissing = true)
public class LocalDistributedLock implements DistributedLockPort {
    private record Lease(String token, long expiresAt) {}
    private final ConcurrentHashMap<String, Lease> leases = new ConcurrentHashMap<>();

    @Override
    public boolean tryLock(String key, String token, long ttlMs) {
        long now = System.nanoTime();
        var lease = new Lease(token, now + TimeUnit.MILLISECONDS.toNanos(ttlMs));
        var owner = leases.putIfAbsent(key, lease);
        return owner == null || (now - owner.expiresAt() >= 0 && leases.replace(key, owner, lease));
    }

    @Override
    public boolean unlock(String key, String token) {
        var owner = leases.get(key);
        return owner != null && owner.token().equals(token) && leases.remove(key, owner);
    }
}
