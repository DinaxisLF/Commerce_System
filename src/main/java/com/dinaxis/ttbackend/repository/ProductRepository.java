package com.dinaxis.ttbackend.repository;

import com.dinaxis.ttbackend.model.Product;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ProductRepository extends JpaRepository<Product, Integer> {

    // Locks the products, and the ones whose stock they share, until the transaction ends, always in id order, so transactions that change several products wait for each other instead of deadlocking.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select p from Product p
            where p.id in :ids or p.id in (select v.stockProductId from Product v where v.id in :ids)
            order by p.id""")
    List<Product> lockAllByIds(@Param("ids") List<Integer> ids);

    // Atomic check-and-decrement: two cashiers selling the last unit can't both succeed. Returns 0 when stock is insufficient.
    @Modifying
    @Query("update Product p set p.stock = p.stock - :quantity where p.id = :id and p.stock >= :quantity")
    int decrementStock(@Param("id") int id, @Param("quantity") int quantity);

    @Modifying
    @Query("update Product p set p.stock = p.stock + :quantity where p.id = :id")
    int incrementStock(@Param("id") int id, @Param("quantity") int quantity);

    List<Product> findByActiveTrueAndStockProductIdIsNullAndStockLessThanEqualOrderByStockAsc(int threshold);
}
