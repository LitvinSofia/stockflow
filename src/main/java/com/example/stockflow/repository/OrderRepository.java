package com.example.stockflow.repository;

import com.example.stockflow.domain.Order;
import com.example.stockflow.domain.OrderStatus;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface OrderRepository extends JpaRepository<Order, Long> {

    @EntityGraph(attributePaths = "items")
    Optional<Order> findWithItemsById(Long id);

    /**
     * Атомарно меняет статус, только если текущий статус равен {@code from}.
     * Возвращает 1, если статус изменён, и 0, если заказа нет или он уже в другом статусе.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE com.example.stockflow.domain.Order o SET o.status = :to "
            + "WHERE o.id = :id AND o.status = :from")
    int updateStatus(@Param("id") Long id,
                     @Param("from") OrderStatus from,
                     @Param("to") OrderStatus to);
}