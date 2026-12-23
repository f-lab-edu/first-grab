package com.firstgrab.domain.queue.repository;

import com.firstgrab.domain.queue.model.QueueStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;

@RequiredArgsConstructor
@Repository
public class QueueRepository {

    private static final String QUEUE_KEY_PREFIX = "queue:";
    private static final String ACTIVE_KEY_PREFIX = "active:";

    private final StringRedisTemplate stringRedisTemplate;
    private final RedisScript<List> queueStatusScript;
    private final RedisScript<List> queueEnterScript;
    private final RedisScript<Long> queueAdmitScript;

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

    public long admit(Long eventId, Instant now, Instant admitUntil, int batchSize, Instant expireAt) {
        validateBatchSize(batchSize);
        validateAdmitUntil(admitUntil, now);
        validateExpireAtAfterAdmitUntil(expireAt, admitUntil);

        Long admitted = stringRedisTemplate.execute(
                queueAdmitScript,
                createKeys(eventId),
                String.valueOf(now.toEpochMilli()),
                String.valueOf(admitUntil.toEpochMilli()),
                String.valueOf(batchSize),
                String.valueOf(expireAt.toEpochMilli()));
        if (admitted == null) {
            throw new IllegalStateException("입장 처리 결과가 없습니다. eventId=" + eventId);
        }
        return admitted;
    }

    private void validateExpireAt(Instant expireAt, Instant now) {
        if (!expireAt.isAfter(now)) {
            throw new IllegalArgumentException(
                    "만료 시각은 현재 이후여야 합니다. expireAt=" + expireAt + ", now=" + now);
        }
    }

    private void validateBatchSize(int batchSize) {
        if (batchSize <= 0) {
            throw new IllegalArgumentException("입장 인원은 0보다 커야 합니다. batchSize=" + batchSize);
        }
    }

    private void validateAdmitUntil(Instant admitUntil, Instant now) {
        if (!admitUntil.isAfter(now)) {
            throw new IllegalArgumentException(
                    "입장 만료 시각은 현재 이후여야 합니다. admitUntil=" + admitUntil + ", now=" + now);
        }
    }

    private void validateExpireAtAfterAdmitUntil(Instant expireAt, Instant admitUntil) {
        if (!expireAt.isAfter(admitUntil)) {
            throw new IllegalArgumentException(
                    "키 만료 시각은 입장 만료 시각 이후여야 합니다. expireAt=" + expireAt + ", admitUntil=" + admitUntil);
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
