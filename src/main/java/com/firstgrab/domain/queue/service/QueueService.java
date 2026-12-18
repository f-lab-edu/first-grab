package com.firstgrab.domain.queue.service;

import com.firstgrab.domain.event.entity.Event;
import com.firstgrab.domain.event.repository.EventRepository;
import com.firstgrab.domain.queue.model.QueueState;
import com.firstgrab.domain.queue.model.QueueStatus;
import com.firstgrab.domain.queue.repository.QueueRepository;
import com.firstgrab.domain.queue.service.dto.QueueEntryResult;
import com.firstgrab.global.exception.BadRequestException;
import com.firstgrab.global.exception.NotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;

import static com.firstgrab.global.exception.ErrorMessage.EVENT_NOT_FOUND;
import static com.firstgrab.global.exception.ErrorMessage.EVENT_NOT_OPEN;
import static com.firstgrab.global.exception.ErrorMessage.NOT_IN_QUEUE;

@Slf4j
@RequiredArgsConstructor
@Service
public class QueueService {

    private static final Duration QUEUE_TTL_BUFFER = Duration.ofHours(1);

    private final Clock clock;
    private final EventRepository eventRepository;
    private final QueueRepository queueRepository;

    public QueueEntryResult enter(Long eventId, Long userId) {
        Instant now = Instant.now(clock);

        Event event = findEvent(eventId);
        validateOpen(event, LocalDateTime.ofInstant(now, clock.getZone()));
        Instant expireAt = event.getEndAt().plus(QUEUE_TTL_BUFFER).atZone(clock.getZone()).toInstant();

        QueueStatus status = queueRepository.enter(eventId, userId, now, expireAt);
        if (status.state() == QueueState.NOT_FOUND) {
            throw new IllegalStateException(
                    "대기열 진입 직후 상태를 찾을 수 없습니다. eventId=" + eventId + ", userId" + userId);
        }

        QueueEntryResult result = toResult(status, now);
        log.debug("User entered queue, eventId={}, userId={}, status={}, position={}",
                eventId, userId, result.getStatus(), result.getPosition());
        return result;
    }

    public QueueEntryResult getPosition(Long eventId, Long userId) {
        Instant now = Instant.now(clock);

        QueueStatus status = queueRepository.findStatus(eventId, userId, now);
        if (status.state() == QueueState.NOT_FOUND) {
            throw new NotFoundException(NOT_IN_QUEUE);
        }
        return toResult(status, now);
    }

    private Event findEvent(Long eventId) {
        return eventRepository.findById(eventId)
                .orElseThrow(() -> new NotFoundException(EVENT_NOT_FOUND));
    }

    private void validateOpen(Event event, LocalDateTime nowDateTime) {
        if (!event.isOpen(nowDateTime)) {
            throw new BadRequestException(EVENT_NOT_OPEN);
        }
    }

    private QueueEntryResult toResult(QueueStatus status, Instant now) {
        return switch (status.state()) {
            case ADMITTED -> QueueEntryResult.admitted(
                    calculateRemainingSeconds(status.admitUntil(), now));
            case WAITING -> {
                long position = status.rank() + 1;
                yield QueueEntryResult.waiting(position, calculatePollInterval(position));
            }
            case NOT_FOUND -> throw new IllegalStateException("NOT_FOUND는 호출 전에 처리되어야 합니다.");
        };
    }

    private long calculateRemainingSeconds(long admitUntil, Instant now) {
        return Math.ceilDiv(admitUntil - now.toEpochMilli(), 1000L);
    }

    private int calculatePollInterval(long position) {
        if (position <= 10L) {
            return 1;
        }
        if (position <= 100L) {
            return 3;
        }
        if (position <= 1000L) {
            return 5;
        }
        return 10;
    }
}
