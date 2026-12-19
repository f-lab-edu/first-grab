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
    private static final int BATCH_SIZE = 10;
    private static final String ACTIVE_KEY = "active:{" + EVENT_ID + "}";
    private static final String QUEUE_KEY = "queue:{" + EVENT_ID + "}";

    @Autowired
    private QueueRepository queueRepository;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    private Instant now;
    private Instant expireAt;
    private Instant admitUntil;

    @BeforeEach
    void setUp() {
        stringRedisTemplate.execute((RedisCallback<Void>) connection -> {
            connection.serverCommands().flushDb();
            return null;
        });
        now = Instant.now();
        expireAt = now.plus(Duration.ofHours(1));
        admitUntil = now.plus(Duration.ofMinutes(3));
    }

    @Test
    @DisplayName("유효한 입장권이 있으면 ADMITTED와 입장 만료 시각 반환")
    void findStatusAdmitted() {
        addTicket(USER_ID, admitUntil.toEpochMilli());

        QueueStatus status = queueRepository.findStatus(EVENT_ID, USER_ID, now);

        assertThat(status).isEqualTo(QueueStatus.admitted(admitUntil.toEpochMilli()));
    }

    @Test
    @DisplayName("입장 만료 시각이 현재와 같으면 ADMITTED")
    void findStatusAdmittedAtBoundary() {
        addTicket(USER_ID, now.toEpochMilli());

        QueueStatus status = queueRepository.findStatus(EVENT_ID, USER_ID, now);

        assertThat(status).isEqualTo(QueueStatus.admitted(now.toEpochMilli()));
    }

    @Test
    @DisplayName("입장권이 만료되고 대기열에도 없으면 NOT_FOUND")
    void findStatusExpiredTicket() {
        addTicket(USER_ID, now.minusMillis(1).toEpochMilli());

        QueueStatus status = queueRepository.findStatus(EVENT_ID, USER_ID, now);

        assertThat(status).isEqualTo(QueueStatus.notFound());
    }

    @Test
    @DisplayName("입장권이 만료됐지만 대기열에 있으면 WAITING")
    void findStatusExpiredTicketInQueue() {
        addTicket(USER_ID, now.minusMillis(1).toEpochMilli());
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
        addTicket(USER_ID, admitUntil.toEpochMilli());

        QueueStatus status = queueRepository.enter(EVENT_ID, USER_ID, now, expireAt);

        assertThat(status).isEqualTo(QueueStatus.admitted(admitUntil.toEpochMilli()));
        assertThat(stringRedisTemplate.hasKey(QUEUE_KEY)).isFalse();
    }

    @Test
    @DisplayName("입장권이 만료됐으면 대기열에 등록하고 WAITING 반환")
    void enterExpiredTicket() {
        addTicket(USER_ID, now.minusMillis(1).toEpochMilli());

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
    @DisplayName("진입 순서대로 입장시키고 입장 만료 시각을 score로 저장")
    void admitMovesUsersInOrder() {
        enqueue(3L, 1000);
        enqueue(1L, 2000);
        enqueue(2L, 3000);

        long admitted = queueRepository.admit(EVENT_ID, now, admitUntil, 2, expireAt);

        assertThat(admitted).isEqualTo(2);
        assertThat(stringRedisTemplate.opsForZSet().score(ACTIVE_KEY, "3"))
                .isEqualTo((double) admitUntil.toEpochMilli());
        assertThat(stringRedisTemplate.opsForZSet().score(ACTIVE_KEY, "1"))
                .isEqualTo((double) admitUntil.toEpochMilli());
        assertThat(stringRedisTemplate.opsForZSet().score(ACTIVE_KEY, "2")).isNull();
        assertThat(stringRedisTemplate.opsForZSet().range(QUEUE_KEY, 0, -1)).containsExactly("2");
    }

    @Test
    @DisplayName("batchSize만큼만 입장시키고 나머지는 대기열에 남김")
    void admitBatchSizeLimit() {
        for (long userId = 1; userId <= 15; userId++) {
            enqueue(userId, userId * 1000);
        }

        long admitted = queueRepository.admit(EVENT_ID, now, admitUntil, BATCH_SIZE, expireAt);

        assertThat(admitted).isEqualTo(BATCH_SIZE);
        assertThat(stringRedisTemplate.opsForZSet().zCard(ACTIVE_KEY)).isEqualTo(10L);
        assertThat(stringRedisTemplate.opsForZSet().range(QUEUE_KEY, 0, -1))
                .containsExactly("11", "12", "13", "14", "15");
    }

    @Test
    @DisplayName("대기열이 비어 있으면 0 반환, active 키를 만들지 않음")
    void admitEmptyQueue() {
        long admitted = queueRepository.admit(EVENT_ID, now, admitUntil, BATCH_SIZE, expireAt);

        assertThat(admitted).isZero();
        assertThat(stringRedisTemplate.hasKey(ACTIVE_KEY)).isFalse();
    }

    @Test
    @DisplayName("만료된 입장권만 삭제하고 만료 시각이 현재와 같은 입장권은 유지")
    void admitRemovesExpired() {
        addTicket(1L, now.minusMillis(1).toEpochMilli());
        addTicket(2L, now.toEpochMilli());
        addTicket(3L, now.plus(Duration.ofMinutes(1)).toEpochMilli());

        long admitted = queueRepository.admit(EVENT_ID, now, admitUntil, BATCH_SIZE, expireAt);

        assertThat(admitted).isZero();
        assertThat(stringRedisTemplate.opsForZSet().range(ACTIVE_KEY, 0, -1))
                .containsExactly("2", "3");
    }

    @Test
    @DisplayName("입장시키면 active 키 만료 시각을 expireAt으로 설정")
    void admitSetsExpireAt() {
        enqueue(USER_ID, 1000);

        queueRepository.admit(EVENT_ID, now, admitUntil, BATCH_SIZE, expireAt);

        assertThat(expireTime(ACTIVE_KEY)).isEqualTo(expireAt.toEpochMilli());
    }

    @Test
    @DisplayName("유효한 입장권이 있는 사용자는 대기열에서만 제거하고 입장 인원에 세지 않음")
    void admitSkipsAlreadyAdmitted() {
        long existingAdmitUntil = now.plus(Duration.ofMinutes(1)).toEpochMilli();
        addTicket(1L, existingAdmitUntil);
        enqueue(1L, 1000);
        enqueue(2L, 2000);

        long admitted = queueRepository.admit(EVENT_ID, now, admitUntil, BATCH_SIZE, expireAt);

        assertThat(admitted).isEqualTo(1);
        assertThat(stringRedisTemplate.opsForZSet().score(ACTIVE_KEY, "1"))
                .isEqualTo((double) existingAdmitUntil);
        assertThat(stringRedisTemplate.opsForZSet().score(ACTIVE_KEY, "2"))
                .isEqualTo((double) admitUntil.toEpochMilli());
        assertThat(stringRedisTemplate.hasKey(QUEUE_KEY)).isFalse();
    }

    @Test
    @DisplayName("만료된 입장권이 남은 사용자는 새 입장 만료 시각으로 입장")
    void admitExpiredTicketInQueue() {
        addTicket(1L, now.minusMillis(1).toEpochMilli());
        enqueue(1L, 1000);

        long admitted = queueRepository.admit(EVENT_ID, now, admitUntil, BATCH_SIZE, expireAt);

        assertThat(admitted).isEqualTo(1);
        assertThat(stringRedisTemplate.opsForZSet().score(ACTIVE_KEY, "1"))
                .isEqualTo((double) admitUntil.toEpochMilli());
        assertThat(stringRedisTemplate.hasKey(QUEUE_KEY)).isFalse();
    }

    private void addTicket(long userId, long admitUntil) {
        stringRedisTemplate.opsForZSet().add(ACTIVE_KEY, String.valueOf(userId), admitUntil);
    }

    private void enqueue(long userId, long enteredAt) {
        stringRedisTemplate.opsForZSet().add(QUEUE_KEY, String.valueOf(userId), enteredAt);
    }

    private Long expireTime(String key) {
        return stringRedisTemplate.execute(RedisScript.of("return redis.call('PEXPIRETIME', KEYS[1])", Long.class),
                List.of(key));
    }
}
