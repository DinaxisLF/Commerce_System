package com.dinaxis.ttbackend.repository;

import com.dinaxis.ttbackend.model.CashSession;
import com.dinaxis.ttbackend.model.Order;
import com.dinaxis.ttbackend.model.OrderStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;

@Repository
public interface OrderRepository extends JpaRepository<Order, Integer> {

    // Locks the order row until the transaction ends, so two status changes on the same order (pay, cancel, complete) run one after the other.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from Order o where o.id = :id")
    Optional<Order> findByIdForUpdate(@Param("id") int id);

    public List<Order> findByStatus(OrderStatus status);

    boolean existsBySessionAndStatus(CashSession session, OrderStatus status);

    List<Order> findBySessionOrderByCreateAtDesc(CashSession session);

    List<Order> findByCreateAtBetweenOrderByCreateAtDesc(Timestamp from, Timestamp to);

}
