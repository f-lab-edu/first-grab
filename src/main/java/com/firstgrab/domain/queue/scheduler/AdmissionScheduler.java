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
        Instant now = Instant.now(clock);
        List<Event> openEvents = eventRepository.findOpenEvents(LocalDateTime.ofInstant(now, clock.getZone()));

        for (Event event : openEvents) {
            admit(event, now);
        }
    }

    private void admit(Event event, Instant now) {
        try {
            Instant admitUntil = now.plus(admissionProperties.ttl());
            Instant expireAt = event.getEndAt().plus(ACTIVE_TTL_BUFFER).atZone(clock.getZone()).toInstant();

            long admitted = queueRepository.admit(
                    event.getId(), now, admitUntil, admissionProperties.batchSize(), expireAt);
            if (admitted > 0) {
                log.debug("Users admitted, eventId={}, admitted={}", event.getId(), admitted);
            }
        } catch (RuntimeException e) {
            log.error("Admission failed, eventId={}", event.getId(), e);
        }
    }
}
