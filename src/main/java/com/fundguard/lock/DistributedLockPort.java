package com.fundguard.lock;

public interface DistributedLockPort {
    boolean tryLock(String key, String token, long ttlMs);

    boolean unlock(String key, String token);
}
