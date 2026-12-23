package com.firstgrab.domain.queue.scheduler;

import com.firstgrab.domain.event.entity.Event;
import com.firstgrab.domain.event.repository.EventRepository;
import com.firstgrab.domain.queue.repository.QueueRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@RequiredArgsConstructor
@Component
public class AdmissionScheduler {

    private static final Duration ACTIVE_TTL_BUFFER = Duration.ofHours(1);

    private final EventRepository eventRepository;
    private final QueueRepository queueRepository;
    private final AdmissionProperties admissionProperties;
    private final Clock clock;

    @Scheduled(fixedDelayString = "${admission.fixed-delay}")
    public void admitWaitingUsers() {
        LocalDateTime roundStartedAt = LocalDateTime.now(clock);
        List<Event> openEvents = eventRepository.findOpenEvents(roundStartedAt);

        for (Event event : openEvents) {
            admit(event);
        }
    }

    private void admit(Event event) {
        try {
            Instant now = Instant.now(clock);
            Instant endAt = event.getEndAt().atZone(clock.getZone()).toInstant();
            if (!now.isBefore(endAt)) {
                return;
            }

            Instant admitUntil = min(now.plus(admissionProperties.ttl()), endAt);
            Instant expireAt = endAt.plus(ACTIVE_TTL_BUFFER);

            long admitted = queueRepository.admit(
                    event.getId(), now, admitUntil, admissionProperties.batchSize(), expireAt);
            if (admitted > 0) {
                log.debug("Users admitted, eventId={}, admitted={}", event.getId(), admitted);
            }
        } catch (RuntimeException e) {
            log.error("Admission failed, eventId={}", event.getId(), e);
        }
    }

    private Instant min(Instant a, Instant b) {
        return a.isBefore(b) ? a : b;
    }
}
