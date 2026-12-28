package com.dinaxis.ttbackend.service;

import com.dinaxis.ttbackend.model.Product;
import com.dinaxis.ttbackend.model.StockMovement;
import com.dinaxis.ttbackend.model.StockMovementReason;
import com.dinaxis.ttbackend.model.SubOrder;
import com.dinaxis.ttbackend.model.dto.StockAdjustmentRequestDTO;
import com.dinaxis.ttbackend.model.dto.StockMovementResponseDTO;
import com.dinaxis.ttbackend.repository.ProductRepository;
import com.dinaxis.ttbackend.repository.StockMovementRepository;
import com.dinaxis.ttbackend.security.CurrentUser;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.HttpClientErrorException;

import java.util.List;

// The only code that changes stock: every change is an atomic DB update plus a StockMovement row.
@Service
public class InventoryService {

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private StockMovementRepository stockMovementRepository;

    // Removing stock only succeeds if enough is left, so two cashiers can't both sell the last unit.
    @Transactional
    public StockMovement change(Product product, int delta, StockMovementReason reason, String note, SubOrder subOrder){
        Product source = stockSource(product);
        int updated = delta < 0
                ? productRepository.decrementStock(source.getId(), -delta)
                : productRepository.incrementStock(source.getId(), delta);
        if(updated == 0){
            throw new HttpClientErrorException(HttpStatus.BAD_REQUEST, "Not enough stock for: " + product.getName());
        }
        return log(source, delta, reason, note, subOrder);
    }

    // A new product's starting stock, already saved with the product.
    public void recordInitialStock(Product product){
        if(product.getStock() != null && product.getStock() > 0){
            log(product, product.getStock(), StockMovementReason.RESTOCK, "Initial stock", null);
        }
    }

    @Transactional
    public StockMovementResponseDTO adjust(int productId, StockAdjustmentRequestDTO request){
        Product product = findProduct(productId);
        int delta = request.getDelta();
        StockMovementReason reason = request.getReason();
        if(reason == StockMovementReason.SALE || reason == StockMovementReason.CANCEL){
            throw new HttpClientErrorException(HttpStatus.BAD_REQUEST, reason + " is recorded by orders, use RESTOCK, WASTE or ADJUSTMENT");
        }
        if(delta == 0){
            throw new HttpClientErrorException(HttpStatus.BAD_REQUEST, "Delta cannot be zero");
        }
        if(reason == StockMovementReason.RESTOCK && delta < 0){
            throw new HttpClientErrorException(HttpStatus.BAD_REQUEST, "RESTOCK must add stock (positive delta)");
        }
        if(reason == StockMovementReason.WASTE && delta > 0){
            throw new HttpClientErrorException(HttpStatus.BAD_REQUEST, "WASTE must remove stock (negative delta)");
        }
        String note = request.getNote() == null || request.getNote().isBlank() ? null : request.getNote().trim();
        return toResponse(change(product, delta, reason, note, null));
    }

    @Transactional(readOnly = true)
    public List<StockMovementResponseDTO> getMovements(int productId){
        return stockMovementRepository.findByProductOrderByCreateAtDescIdDesc(stockSource(findProduct(productId)))
                .stream().map(this::toResponse).toList();
    }

    public List<Product> getLowStock(int threshold){
        if(threshold < 0){
            throw new HttpClientErrorException(HttpStatus.BAD_REQUEST, "Threshold cannot be negative");
        }
        return productRepository.findByActiveTrueAndStockProductIdIsNullAndStockLessThanEqualOrderByStockAsc(threshold);
    }

    // The product that holds the stock: another one when they share it.
    private static Product stockSource(Product product){
        return product.getStockProduct() == null ? product : product.getStockProduct();
    }

    private StockMovement log(Product product, int delta, StockMovementReason reason, String note, SubOrder subOrder){
        StockMovement movement = new StockMovement();
        movement.setProduct(product);
        movement.setDelta(delta);
        movement.setReason(reason);
        movement.setNote(note);
        movement.setSubOrder(subOrder);
        movement.setCreatedBy(CurrentUser.get());
        return stockMovementRepository.save(movement);
    }

    private Product findProduct(int id){
        return productRepository.findById(id)
                .orElseThrow(() -> new HttpClientErrorException(HttpStatus.NOT_FOUND, "Product not found with id: " + id));
    }

    private StockMovementResponseDTO toResponse(StockMovement m){
        SubOrder sub = m.getSubOrder();
        return new StockMovementResponseDTO(m.getId(), m.getProduct().getId(), m.getProduct().getName(), m.getDelta(),
                m.getReason(), m.getNote(), sub == null ? null : sub.getOrder().getId(), sub == null ? null : sub.getId(), m.getCreateAt(),
                m.getCreatedBy() == null ? null : m.getCreatedBy().getUsername());
    }
}
