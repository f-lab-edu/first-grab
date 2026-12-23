package com.firstgrab.domain.event.repository;

import com.firstgrab.domain.event.entity.Event;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface EventRepository extends JpaRepository<Event, Long> {

    @Modifying(clearAutomatically = true)
    @Query("""
            UPDATE Event e
            SET e.sold = e.sold + :quantity
            WHERE e.id = :eventId
              AND e.deletedAt IS NULL
              AND e.sold + :quantity <= e.totalStock
            """)
    int increaseSoldIfAvailable(@Param("eventId") Long eventId, @Param("quantity") int quantity);

    Optional<Event> findByIdAndDeletedAtIsNull(Long id);

    @Query("""
            SELECT e
            FROM Event e
            WHERE e.startAt <= :now
              AND e.endAt > :now
              AND e.deletedAt IS NULL
            """)
    List<Event> findOpenEvents(@Param("now") LocalDateTime now);
}
