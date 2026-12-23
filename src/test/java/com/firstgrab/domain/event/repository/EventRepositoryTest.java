package com.firstgrab.domain.event.repository;

import com.firstgrab.domain.event.entity.Event;
import com.firstgrab.global.config.JpaConfig;
import com.firstgrab.support.MySqlContainerConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=create-drop")
@Import({MySqlContainerConfig.class, JpaConfig.class})
class EventRepositoryTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 21, 12, 0);

    @Autowired
    private EventRepository eventRepository;

    @Test
    @DisplayName("시작 시각이 현재와 같으면 포함하고 종료 시각이 현재와 같으면 제외")
    void findOpenEventsBoundary() {
        Event startsNow = createEvent(NOW, NOW.plusHours(1));
        Event endsNow = createEvent(NOW.minusHours(1), NOW);
        Event notStarted = createEvent(NOW.plusSeconds(1), NOW.plusHours(1));

        eventRepository.saveAll(List.of(startsNow, endsNow, notStarted));

        List<Event> events = eventRepository.findOpenEvents(NOW);

        assertThat(events).extracting(Event::getId).containsExactly(startsNow.getId());
    }

    @Test
    @DisplayName("삭제된 이벤트는 제외")
    void findOpenEventsExcludesDeleted() {
        Event open = createEvent(NOW.minusHours(1), NOW.plusHours(1));
        Event deleted = createEvent(NOW.minusHours(1), NOW.plusHours(1));
        ReflectionTestUtils.setField(deleted, "deletedAt", NOW.minusMinutes(1));
        eventRepository.saveAll(List.of(open, deleted));

        List<Event> events = eventRepository.findOpenEvents(NOW);

        assertThat(events).extracting(Event::getId).containsExactly(open.getId());
    }

    private Event createEvent(LocalDateTime startAt, LocalDateTime endAt) {
        return Event.createEvent("이벤트", 1000L, 100, 1, startAt, endAt, startAt);
    }

}