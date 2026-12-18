package com.firstgrab.domain.queue.service;

import com.firstgrab.domain.event.entity.Event;
import com.firstgrab.domain.event.repository.EventRepository;
import com.firstgrab.domain.queue.model.QueueState;
import com.firstgrab.domain.queue.model.QueueStatus;
import com.firstgrab.domain.queue.repository.QueueRepository;
import com.firstgrab.domain.queue.service.dto.QueueEntryResult;
import com.firstgrab.global.exception.BadRequestException;
import com.firstgrab.global.exception.NotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;

import static com.firstgrab.global.exception.ErrorMessage.EVENT_NOT_FOUND;
import static com.firstgrab.global.exception.ErrorMessage.EVENT_NOT_OPEN;
import static com.firstgrab.global.exception.ErrorMessage.NOT_IN_QUEUE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;


@ExtendWith(MockitoExtension.class)
public class QueueServiceTest {

    private static final Long EVENT_ID = 1L;
    private static final Long USER_ID = 1L;
    private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 10, 10, 10, 30);
    private static final Instant NOW_INSTANT = NOW.atZone(ZONE).toInstant();
    private static final Instant EXPIRE_AT = NOW.plusMinutes(90).atZone(ZONE).toInstant();

    @Mock
    private EventRepository eventRepository;

    @Mock
    private QueueRepository queueRepository;

    private QueueService queueService;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW_INSTANT, ZONE);
        queueService = new QueueService(clock, eventRepository, queueRepository);
    }

    @Test
    @DisplayName("대기열에 진입하면 WAITING과 1부터 시작하는 순번 반환")
    void enterWaiting() {
        when(eventRepository.findById(EVENT_ID)).thenReturn(Optional.of(openEvent()));
        when(queueRepository.enter(EVENT_ID, USER_ID, NOW_INSTANT, EXPIRE_AT))
                .thenReturn(QueueStatus.waiting(0L));

        QueueEntryResult result = queueService.enter(EVENT_ID, USER_ID);

        assertThat(result.getStatus()).isEqualTo(QueueState.WAITING);
        assertThat(result.getPosition()).isEqualTo(1L);
        assertThat(result.getPollIntervalSeconds()).isEqualTo(1);
        assertThat(result.getAdmitRemainingSeconds()).isNull();
    }

    @Test
    @DisplayName("존재하지 않는 이벤트면 진입 실패")
    void enterEventNotFound() {
        when(eventRepository.findById(EVENT_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> queueService.enter(EVENT_ID, USER_ID))
                .isInstanceOf(NotFoundException.class)
                .hasMessage(EVENT_NOT_FOUND);

        verifyNoInteractions(queueRepository);
    }

    @Test
    @DisplayName("열리지 않은 이벤트면 진입 실패")
    void enterEventNotOpen() {
        Event event = notStartedEvent();
        when(eventRepository.findById(EVENT_ID)).thenReturn(Optional.of(event));

        assertThatThrownBy(() -> queueService.enter(EVENT_ID, USER_ID))
                .isInstanceOf(BadRequestException.class)
                .hasMessage(EVENT_NOT_OPEN);

        verifyNoInteractions(queueRepository);
    }

    @Test
    @DisplayName("대기 중이면 WAITING과 순번, 폴링 간격 반환")
    void getPositionWaiting() {
        when(queueRepository.findStatus(EVENT_ID, USER_ID, NOW_INSTANT))
                .thenReturn(QueueStatus.waiting(10L));

        QueueEntryResult result = queueService.getPosition(EVENT_ID, USER_ID);

        assertThat(result.getStatus()).isEqualTo(QueueState.WAITING);
        assertThat(result.getPosition()).isEqualTo(11L);
        assertThat(result.getPollIntervalSeconds()).isEqualTo(3);
        assertThat(result.getAdmitRemainingSeconds()).isNull();
    }

    @Test
    @DisplayName("대기열에 없으면 조회 실패")
    void getPositionNotInQueue() {
        when(queueRepository.findStatus(EVENT_ID, USER_ID, NOW_INSTANT))
                .thenReturn(QueueStatus.notFound());

        assertThatThrownBy(() -> queueService.getPosition(EVENT_ID, USER_ID))
                .isInstanceOf(NotFoundException.class)
                .hasMessage(NOT_IN_QUEUE);
    }

    @Test
    @DisplayName("유효한 입장권이 있으면 ADMITTED와 남은 입장 시간 반환")
    void enterAdmitted() {
        long admitUntil = NOW_INSTANT.plus(Duration.ofMinutes(3)).toEpochMilli();
        when(eventRepository.findById(EVENT_ID)).thenReturn(Optional.of(openEvent()));
        when(queueRepository.enter(EVENT_ID, USER_ID, NOW_INSTANT, EXPIRE_AT))
                .thenReturn(QueueStatus.admitted(admitUntil));

        QueueEntryResult result = queueService.enter(EVENT_ID, USER_ID);

        assertThat(result.getStatus()).isEqualTo(QueueState.ADMITTED);
        assertThat(result.getAdmitRemainingSeconds()).isEqualTo(180L);
        assertThat(result.getPosition()).isNull();
        assertThat(result.getPollIntervalSeconds()).isNull();
    }

    @Test
    @DisplayName("진입 후 상태가 없으면 예외")
    void enterNotFoundState() {
        when(eventRepository.findById(EVENT_ID)).thenReturn(Optional.of(openEvent()));
        when(queueRepository.enter(EVENT_ID, USER_ID, NOW_INSTANT, EXPIRE_AT))
                .thenReturn(QueueStatus.notFound());

        assertThatThrownBy(() -> queueService.enter(EVENT_ID, USER_ID))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("입장했으면 ADMITTED와 올림한 남은 초 반환")
    void getPositionAdmittedRoundsUp() {
        long admitUntil = NOW_INSTANT.toEpochMilli() + 2_500L;
        when(queueRepository.findStatus(EVENT_ID, USER_ID, NOW_INSTANT))
                .thenReturn(QueueStatus.admitted(admitUntil));

        QueueEntryResult result = queueService.getPosition(EVENT_ID, USER_ID);

        assertThat(result.getStatus()).isEqualTo(QueueState.ADMITTED);
        assertThat(result.getAdmitRemainingSeconds()).isEqualTo(3L);
    }


    private Event openEvent() {
        return Event.createEvent("test event", 100_000L, 100, 1,
                NOW.minusMinutes(30), NOW.plusMinutes(30), NOW.minusHours(1));
    }

    private Event notStartedEvent() {
        return Event.createEvent("test event", 100_000L, 100, 1,
                NOW.plusHours(1), NOW.plusHours(2), NOW);
    }
}
