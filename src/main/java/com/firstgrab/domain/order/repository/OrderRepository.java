package com.firstgrab.domain.order.repository;

import com.firstgrab.domain.order.entity.Order;
import com.firstgrab.domain.order.entity.OrderStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.Optional;

public interface OrderRepository extends JpaRepository<Order, Long> {

    boolean existsByOrderId(String orderId);

    @Query("""
            SELECT COALESCE(SUM(o.quantity), 0)
            FROM Order o
            WHERE o.eventId = :eventId
            AND o.userId = :userId
            AND o.status IN :statuses
            """)
    long sumQuantity(@Param("eventId") Long eventId,
                     @Param("userId") Long userId,
                     @Param("statuses") Collection<OrderStatus> statuses);

    Optional<Order> findByOrderId(String orderId);
}
