package com.dinaxis.ttbackend.model;


import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;

import java.math.BigDecimal;
import jakarta.validation.constraints.NotNull;
import lombok.*;
import org.hibernate.annotations.DynamicUpdate;

@Entity
@Table(name = "products")
@DynamicUpdate // only write changed columns, so editing a product can't overwrite stock changed by a concurrent sale
@Data
@NoArgsConstructor
@AllArgsConstructor
public class Product {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;
    @Column(nullable = false)
    @NotNull
    private String name;
    @Enumerated(EnumType.STRING)
    @NotNull
    private Category category;
    @Column(nullable = false, precision = 10, scale = 2)
    @NotNull
    @DecimalMin(value = "0.01", message = "Price must be greater than zero")
    private BigDecimal price;
    // Optional on create (defaults to 0), ignored on update: use stock adjustments.
    @Column(nullable = false)
    @Min(value = 0, message = "Stock must be non-negative")
    private Integer stock = 0;
    @Column(name = "is_active")
    private Boolean active = true;
    // The product whose stock this one uses (Taco C/Carne uses Taco Sencillo's), null when it has its own. Set on create only.
    @Column(name = "stock_product_id", updatable = false)
    private Integer stockProductId;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "stock_product_id", insertable = false, updatable = false)
    @JsonIgnore
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private Product stockProduct;

    // The stock available to sell: the shared product's when linked.
    public Integer getStock() {
        return stockProduct == null ? stock : stockProduct.getStock();
    }

    @PrePersist
    protected void onCreate() {
        if (this.active == null) {
            this.active = true;
        }
    }

}
