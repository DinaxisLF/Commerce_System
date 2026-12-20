package com.dinaxis.ttbackend.repository;

import com.dinaxis.ttbackend.model.CashSession;
import com.dinaxis.ttbackend.model.CashSessionStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CashSessionRepository extends JpaRepository<CashSession, Integer> {

    Optional<CashSession> findFirstByStatus(CashSessionStatus status);

    List<CashSession> findAllByOrderByOpenedAtDesc();
}
