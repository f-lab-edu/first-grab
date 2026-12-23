package com.firstgrab.domain.queue.scheduler;

import com.firstgrab.domain.event.entity.Event;
import com.firstgrab.domain.event.repository.EventRepository;
import com.firstgrab.domain.queue.repository.QueueRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdmissionSchedulerTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 10, 10, 10, 30);
    private static final Instant NOW_INSTANT = NOW.atZone(ZONE).toInstant();
    private static final int BATCH_SIZE = 7;
    private static final Duration TTL = Duration.ofMinutes(5);
    private static final Instant ADMIT_UNTIL = NOW_INSTANT.plus(TTL);

    @Mock
    private EventRepository eventRepository;

    @Mock
    private QueueRepository queueRepository;

    private AdmissionScheduler admissionScheduler;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW_INSTANT, ZONE);
        admissionScheduler = new AdmissionScheduler(
                eventRepository, queueRepository, new AdmissionProperties(BATCH_SIZE, TTL), clock);
    }

    @Test
    @DisplayName("진행 중인 이벤트마다 설정값과 이벤트 종료 시각으로 입장 처리")
    void admitWaitingUsersForEachEvent() {
        Event first = openEvent(1L, NOW.plusMinutes(30));
        Event second = openEvent(2L, NOW.plusHours(2));
        when(eventRepository.findOpenEvents(NOW)).thenReturn(List.of(first, second));

        admissionScheduler.admitWaitingUsers();

        Instant firstExpireAt = NOW.plusMinutes(90).atZone(ZONE).toInstant();
        Instant secondExpireAt = NOW.plusHours(3).atZone(ZONE).toInstant();
        verify(queueRepository).admit(1L, NOW_INSTANT, ADMIT_UNTIL, BATCH_SIZE, firstExpireAt);
        verify(queueRepository).admit(2L, NOW_INSTANT, ADMIT_UNTIL, BATCH_SIZE, secondExpireAt);
    }

    @Test
    @DisplayName("이벤트 하나가 실패해도 다음 이벤트 처리")
    void admitWaitingUsersContinuesAfterFailure() {
        Event failing = openEvent(1L, NOW.plusMinutes(30));
        Event next = openEvent(2L, NOW.plusMinutes(30));
        Instant expireAt = NOW.plusMinutes(90).atZone(ZONE).toInstant();
        when(eventRepository.findOpenEvents(NOW)).thenReturn(List.of(failing, next));
        when(queueRepository.admit(1L, NOW_INSTANT, ADMIT_UNTIL, BATCH_SIZE, expireAt))
                .thenThrow(new IllegalStateException("redis error"));

        admissionScheduler.admitWaitingUsers();

        verify(queueRepository).admit(2L, NOW_INSTANT, ADMIT_UNTIL, BATCH_SIZE, expireAt);
    }

    @Test
    @DisplayName("진행 중인 이벤트가 없으면 입장 처리하지 않음")
    void admitWaitingUsersNoOpenEvents() {
        when(eventRepository.findOpenEvents(NOW)).thenReturn(List.of());

        admissionScheduler.admitWaitingUsers();

        verifyNoInteractions(queueRepository);
    }

    @Test
    @DisplayName("종료까지 입장 유효 시간보다 적게 남았으면 입장 만료 시각을 종료 시각으로 제한")
    void admitWaitingUsersLimitsAdmitUntilToEndAt() {
        LocalDateTime endAt = NOW.plusMinutes(2);
        when(eventRepository.findOpenEvents(NOW)).thenReturn(List.of(openEvent(1L, endAt)));

        admissionScheduler.admitWaitingUsers();

        Instant endAtInstant = endAt.atZone(ZONE).toInstant();
        verify(queueRepository).admit(1L, NOW_INSTANT, endAtInstant, BATCH_SIZE,
                endAtInstant.plus(Duration.ofHours(1)));
    }

    @Test
    @DisplayName("처리 시점에 이미 종료된 이벤트는 입장 처리하지 않음")
    void admitWaitingUsersSkipsEndedEvent() {
        when(eventRepository.findOpenEvents(NOW)).thenReturn(List.of(openEvent(1L, NOW)));

        admissionScheduler.admitWaitingUsers();

        verifyNoInteractions(queueRepository);
    }

    private Event openEvent(Long id, LocalDateTime endAt) {
        Event event = Event.createEvent("test event", 100_000L, 100, 1,
                NOW.minusMinutes(30), endAt, NOW.minusHours(1));
        ReflectionTestUtils.setField(event, "id", id);
        return event;
    }

}