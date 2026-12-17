package com.firstgrab.domain.queue.repository;

import com.firstgrab.domain.queue.model.QueueStatus;
import com.firstgrab.global.config.RedisScriptConfig;
import com.firstgrab.support.RedisContainerConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.redis.test.autoconfigure.DataRedisTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataRedisTest
@Import({RedisContainerConfig.class, QueueRepository.class,
        RedisScriptConfig.class})
public class QueueRepositoryTest {

    private static final Long EVENT_ID = 1L;
    private static final Long USER_ID = 1L;
    private static final String ACTIVE_KEY = "active:{" + EVENT_ID + "}";
    private static final String QUEUE_KEY = "queue:{" + EVENT_ID + "}";
    private static final Instant EXPIRE_AT = Instant.now().plus(Duration.ofHours(1));

    @Autowired
    private QueueRepository queueRepository;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    private Instant now;
    private Instant expireAt;

    @BeforeEach
    void setUp() {
        stringRedisTemplate.execute((RedisCallback<Void>) connection -> {
            connection.serverCommands().flushDb();
            return null;
        });
        now = Instant.now();
        expireAt = now.plus(Duration.ofHours(1));
    }

    @Test
    @DisplayName("유효한 입장권이 있으면 ADMITTED와 입장 만료 시각 반환")
    void findStatusAdmitted() {
        long admitUntil = now.plus(Duration.ofMinutes(3)).toEpochMilli();
        admit(USER_ID, admitUntil);

        QueueStatus status = queueRepository.findStatus(EVENT_ID, USER_ID, now);

        assertThat(status).isEqualTo(QueueStatus.admitted(admitUntil));
    }

    @Test
    @DisplayName("입장 만료 시각이 현재와 같으면 ADMITTED")
    void findStatusAdmittedAtBoundary() {
        admit(USER_ID, now.toEpochMilli());

        QueueStatus status = queueRepository.findStatus(EVENT_ID, USER_ID, now);

        assertThat(status).isEqualTo(QueueStatus.admitted(now.toEpochMilli()));
    }

    @Test
    @DisplayName("입장권이 만료되고 대기열에도 없으면 NOT_FOUND")
    void findStatusExpiredTicket() {
        admit(USER_ID, now.minusMillis(1).toEpochMilli());

        QueueStatus status = queueRepository.findStatus(EVENT_ID, USER_ID, now);

        assertThat(status).isEqualTo(QueueStatus.notFound());
    }

    @Test
    @DisplayName("입장권이 만료됐지만 대기열에 있으면 WAITING")
    void findStatusExpiredTicketInQueue() {
        admit(USER_ID, now.minusMillis(1).toEpochMilli());
        stringRedisTemplate.opsForZSet().add(QUEUE_KEY,
                String.valueOf(USER_ID), now.toEpochMilli());

        QueueStatus status = queueRepository.findStatus(EVENT_ID, USER_ID, now);

        assertThat(status).isEqualTo(QueueStatus.waiting(0L));
    }

    @Test
    @DisplayName("대기열에 있으면 WAITING과 0부터 시작하는 순번 반환")
    void findStatusWaiting() {
        stringRedisTemplate.opsForZSet().add(QUEUE_KEY, "2", 1000);
        stringRedisTemplate.opsForZSet().add(QUEUE_KEY, String.valueOf(USER_ID), 2000);

        QueueStatus status = queueRepository.findStatus(EVENT_ID, USER_ID, now);

        assertThat(status).isEqualTo(QueueStatus.waiting(1L));
    }

    @Test
    @DisplayName("입장 목록과 대기열에 모두 없으면 NOT_FOUND")
    void findStatusNotFound() {
        QueueStatus status = queueRepository.findStatus(EVENT_ID, USER_ID, now);

        assertThat(status).isEqualTo(QueueStatus.notFound());
    }

    @Test
    @DisplayName("처음 진입하면 대기열에 진입 시각으로 등록하고 만료 시각 설정")
    void enterNew() {
        QueueStatus status = queueRepository.enter(EVENT_ID, USER_ID, now, expireAt);

        assertThat(status).isEqualTo(QueueStatus.waiting(0L));
        assertThat(stringRedisTemplate.opsForZSet().score(QUEUE_KEY, String.valueOf(USER_ID)))
                .isEqualTo((double) now.toEpochMilli());
        assertThat(expireTime(QUEUE_KEY)).isEqualTo(expireAt.toEpochMilli());
    }

    @Test
    @DisplayName("유효한 입장권이 있으면 대기열에 등록하지 않고 ADMITTED 반환")
    void enterAlreadyAdmitted() {
        long admitUntil = now.plus(Duration.ofMinutes(3)).toEpochMilli();
        admit(USER_ID, admitUntil);

        QueueStatus status = queueRepository.enter(EVENT_ID, USER_ID, now, expireAt);

        assertThat(status).isEqualTo(QueueStatus.admitted(admitUntil));
        assertThat(stringRedisTemplate.hasKey(QUEUE_KEY)).isFalse();
    }

    @Test
    @DisplayName("입장권이 만료됐으면 대기열에 등록하고 WAITING 반환")
    void enterExpiredTicket() {
        admit(USER_ID, now.minusMillis(1).toEpochMilli());

        QueueStatus status = queueRepository.enter(EVENT_ID, USER_ID, now, expireAt);

        assertThat(status).isEqualTo(QueueStatus.waiting(0L));
        assertThat(stringRedisTemplate.opsForZSet().score(QUEUE_KEY, String.valueOf(USER_ID))).isNotNull();
    }

    @Test
    @DisplayName("이미 대기 중인 사용자가 다시 진입하면 순번과 진입 시각 유지")
    void enterTwice() {
        queueRepository.enter(EVENT_ID, USER_ID, now, expireAt);
        queueRepository.enter(EVENT_ID, 2L, now.plusMillis(1), expireAt);

        QueueStatus status = queueRepository.enter(EVENT_ID, USER_ID, now.plusMillis(2), expireAt);

        assertThat(status).isEqualTo(QueueStatus.waiting(0L));
        assertThat(stringRedisTemplate.opsForZSet().score(QUEUE_KEY, String.valueOf(USER_ID)))
                .isEqualTo((double) now.toEpochMilli());
    }

    @Test
    @DisplayName("만료 시각이 현재 이후가 아니면 진입 실패")
    void enterInvalidExpireAt() {
        assertThatThrownBy(() -> queueRepository.enter(EVENT_ID, USER_ID, now, now))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("만료 시각");
    }

    @Test
    @DisplayName("이미 진입한 사용자가 다시 진입하면 순번 유지")
    void addIfAbsentAlreadyEntered() {
        queueRepository.addIfAbsent(EVENT_ID, 1L, 1000L, EXPIRE_AT);
        queueRepository.addIfAbsent(EVENT_ID, 2L, 2000L, EXPIRE_AT);

        queueRepository.addIfAbsent(EVENT_ID, 1L, 3000L, EXPIRE_AT);

        assertThat(queueRepository.findRank(EVENT_ID, 1L)).contains(0L);
    }

    @Test
    @DisplayName("대기열에 없으면 empty를 반환")
    void findRankNotInQueue() {
        assertThat(queueRepository.findRank(EVENT_ID, 1L)).isEmpty();
    }

    @Test
    @DisplayName("진입하면 대기열 키에 만료 시각 설정")
    void addIfAbsentSetExpireAt() {
        queueRepository.addIfAbsent(EVENT_ID, 1L, 1000L, EXPIRE_AT);

        Long ttl = stringRedisTemplate.getExpire("queue:{" + EVENT_ID + "}");
        assertThat(ttl).isPositive().isLessThanOrEqualTo(Duration.ofHours(1).toSeconds());
    }

    private void admit(long userId, long admitUntil) {
        stringRedisTemplate.opsForZSet().add(ACTIVE_KEY, String.valueOf(userId), admitUntil);
    }

    private Long expireTime(String key) {
        return stringRedisTemplate.execute(RedisScript.of("return redis.call('PEXPIRETIME', KEYS[1])", Long.class),
                List.of(key));
    }
}
