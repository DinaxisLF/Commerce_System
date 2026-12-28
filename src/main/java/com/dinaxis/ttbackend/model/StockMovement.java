package com.dinaxis.ttbackend.model;

import jakarta.persistence.*;
import lombok.*;

import java.sql.Timestamp;

// One row per stock change, so the stock of a product can always be explained.
@Entity
@Table(name = "stock_movements", indexes = @Index(name = "idx_stock_movements_product_id", columnList = "product_id"))
@Data
@NoArgsConstructor
@AllArgsConstructor
public class StockMovement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private Product product;

    // Positive adds stock, negative removes it.
    @Column(nullable = false)
    private Integer delta;

    @Column(nullable = false)
    @Enumerated(EnumType.STRING)
    private StockMovementReason reason;

    private String note;

    // Set for SALE and CANCEL, null for manual adjustments.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sub_order_id")
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private SubOrder subOrder;

    @ManyToOne(optional = false)
    @JoinColumn(name = "created_by", nullable = false)
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private AppUser createdBy;

    @Column(nullable = false, name = "created_at")
    private Timestamp createAt = new Timestamp(System.currentTimeMillis());
}
