package com.fundguard.lock;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.TimeUnit;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "fundguard.redis", name = "enabled", havingValue = "true")
public class RedisLuaDistributedLock implements DistributedLockPort {
    private static final DefaultRedisScript<Long> UNLOCK = new DefaultRedisScript<>("""
            if redis.call('get', KEYS[1]) == ARGV[1] then
                return redis.call('del', KEYS[1])
            else
                return 0
            end
            """, Long.class);
    private final StringRedisTemplate redis;

    @Override
    public boolean tryLock(String key, String token, long ttlMs) {
        return Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key, token, ttlMs, TimeUnit.MILLISECONDS));
    }

    @Override
    public boolean unlock(String key, String token) {
        return Long.valueOf(1).equals(redis.execute(UNLOCK, List.of(key), token));
    }
}
