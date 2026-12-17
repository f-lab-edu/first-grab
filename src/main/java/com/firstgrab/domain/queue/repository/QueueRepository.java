package com.firstgrab.domain.queue.repository;

import com.firstgrab.domain.queue.model.QueueStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@RequiredArgsConstructor
@Repository
public class QueueRepository {

    private static final String QUEUE_KEY_PREFIX = "queue:";
    private static final String ACTIVE_KEY_PREFIX = "active:";

    private final StringRedisTemplate stringRedisTemplate;
    private final RedisScript<List> queueStatusScript;
    private final RedisScript<List> queueEnterScript;

    public QueueStatus findStatus(Long eventId, Long userId, Instant now) {
        List<?> result = stringRedisTemplate.execute(
                queueStatusScript,
                createKeys(eventId),
                String.valueOf(userId),
                String.valueOf(now.toEpochMilli()));
        return QueueStatus.from(result);
    }

    public QueueStatus enter(Long eventId, Long userId, Instant now, Instant expireAt) {
        validateExpireAt(expireAt, now);

        List<?> result = stringRedisTemplate.execute(
                queueEnterScript,
                createKeys(eventId),
                String.valueOf(userId),
                String.valueOf(now.toEpochMilli()),
                String.valueOf(expireAt.toEpochMilli()));
        return QueueStatus.from(result);
    }

    public void addIfAbsent(Long eventId, Long userId, long enteredAt, Instant expireAt) {
        String key = createQueueKey(eventId);
        stringRedisTemplate.opsForZSet()
                .addIfAbsent(key, String.valueOf(userId), enteredAt);
        stringRedisTemplate.expireAt(key, expireAt);
    }

    // 3단계에서 제거
    public Optional<Long> findRank(Long eventId, Long userId) {
        return Optional.ofNullable(stringRedisTemplate.opsForZSet()
                .rank(createQueueKey(eventId), String.valueOf(userId)));
    }

    private void validateExpireAt(Instant expireAt, Instant now) {
        if (!expireAt.isAfter(now)) {
            throw new IllegalArgumentException(
                    "만료 시각은 현재 이후여야 합니다. expireAt=" + expireAt + ", now=" + now);
        }
    }

    private List<String> createKeys(Long eventId) {
        return List.of(createActiveKey(eventId), createQueueKey(eventId));
    }

    private String createActiveKey(Long eventId) {
        return ACTIVE_KEY_PREFIX + "{" + eventId + "}";
    }

    private String createQueueKey(Long eventId) {
        return QUEUE_KEY_PREFIX + "{" + eventId + "}";
    }
}
