package com.txcoordinator.monitor.cluster;

import com.txcoordinator.common.config.TxCoordinatorProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import javax.annotation.PostConstruct;
import java.util.Collections;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

@Slf4j
@Service
@RequiredArgsConstructor
public class DistributedLock {

    private final TxCoordinatorProperties properties;
    private final ClusterManager clusterManager;
    private final RedisTemplate<String, String> redisTemplate;

    private final Map<String, LockHolder> heldLocks = new ConcurrentHashMap<>();
    private static final String LOCK_PREFIX = "tx:lock:";
    private static final long DEFAULT_EXPIRE_SECONDS = 30;
    private static final String UNLOCK_SCRIPT =
            "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end";

    private boolean useRedis = false;

    @PostConstruct
    public void init() {
        try {
            redisTemplate.hasKey(LOCK_PREFIX + "test");
            useRedis = true;
            log.info("Redis distributed lock enabled");
        } catch (Exception e) {
            useRedis = false;
            log.warn("Redis not available, using local lock instead");
        }
    }

    public Lock tryLock(String lockKey) {
        return tryLock(lockKey, DEFAULT_EXPIRE_SECONDS);
    }

    public Lock tryLock(String lockKey, long expireSeconds) {
        String lockValue = clusterManager.getNodeId() + ":" + UUID.randomUUID();
        String fullKey = LOCK_PREFIX + lockKey;

        if (useRedis) {
            try {
                Boolean locked = redisTemplate.opsForValue()
                        .setIfAbsent(fullKey, lockValue, expireSeconds, TimeUnit.SECONDS);
                if (Boolean.TRUE.equals(locked)) {
                    Lock lock = new Lock(fullKey, lockValue, true);
                    heldLocks.put(fullKey, new LockHolder(lock, System.currentTimeMillis()));
                    return lock;
                }
            } catch (Exception e) {
                log.warn("Redis lock failed, fallback to local lock: {}", lockKey);
            }
        }

        return tryLocalLock(lockKey, lockValue);
    }

    public Lock tryLock(String lockKey, long expireSeconds, long waitMillis) {
        long startTime = System.currentTimeMillis();
        while (System.currentTimeMillis() - startTime < waitMillis) {
            Lock lock = tryLock(lockKey, expireSeconds);
            if (lock.isAcquired()) {
                return lock;
            }
            try {
                Thread.sleep(100);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        return new Lock(lockKey, null, false);
    }

    public void unlock(Lock lock) {
        if (lock == null || !lock.isAcquired()) {
            return;
        }

        try {
            if (useRedis && lock.key.startsWith(LOCK_PREFIX)) {
                DefaultRedisScript<Long> script = new DefaultRedisScript<>();
                script.setScriptText(UNLOCK_SCRIPT);
                script.setResultType(Long.class);
                redisTemplate.execute(script, Collections.singletonList(lock.key), lock.value);
            }
        } catch (Exception e) {
            log.warn("Redis unlock failed: {}", lock.key, e);
        } finally {
            heldLocks.remove(lock.key);
            lock.release();
        }
    }

    private final Map<String, LocalLockHolder> localLocks = new ConcurrentHashMap<>();

    private Lock tryLocalLock(String lockKey, String lockValue) {
        LocalLockHolder holder = localLocks.get(lockKey);
        long now = System.currentTimeMillis();

        if (holder != null) {
            if (holder.isExpired(now)) {
                localLocks.remove(lockKey);
            } else if (!holder.value.equals(lockValue)) {
                return new Lock(lockKey, lockValue, false);
            }
        }

        LocalLockHolder newHolder = new LocalLockHolder(lockValue, now + DEFAULT_EXPIRE_SECONDS * 1000);
        localLocks.put(lockKey, newHolder);
        return new Lock(lockKey, lockValue, true);
    }

    @lombok.Data
    public static class Lock implements AutoCloseable {
        private final String key;
        private final String value;
        private final AtomicBoolean acquired;

        public Lock(String key, String value, boolean acquired) {
            this.key = key;
            this.value = value;
            this.acquired = new AtomicBoolean(acquired);
        }

        public boolean isAcquired() {
            return acquired.get();
        }

        public void release() {
            acquired.set(false);
        }

        @Override
        public void close() {
        }
    }

    @lombok.Data
    @lombok.AllArgsConstructor
    private static class LocalLockHolder {
        String value;
        long expireTime;

        boolean isExpired(long now) {
            return now > expireTime;
        }
    }

    @lombok.Data
    @lombok.AllArgsConstructor
    private static class LockHolder {
        Lock lock;
        long acquireTime;
    }
}
