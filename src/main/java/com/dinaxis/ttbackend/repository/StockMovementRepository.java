package com.dinaxis.ttbackend.repository;

import com.dinaxis.ttbackend.model.Product;
import com.dinaxis.ttbackend.model.StockMovement;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface StockMovementRepository extends JpaRepository<StockMovement, Integer> {

    List<StockMovement> findByProductOrderByCreateAtDescIdDesc(Product product);
}
