package com.dinaxis.ttbackend.service;

import com.dinaxis.ttbackend.model.Category;
import com.dinaxis.ttbackend.model.Product;
import com.dinaxis.ttbackend.repository.ProductRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    @Mock ProductRepository productRepository;
    @Mock InventoryService inventoryService;
    @InjectMocks ProductService productService;

    @Test
    void createLogsInitialStockAndDefaultsMissingStockToZero() {
        when(productRepository.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));
        Product p = new Product(null, "Coca-Cola", Category.REFRESCO, new BigDecimal("30.00"), null, true);

        Product saved = productService.createProduct(p);

        assertEquals(0, saved.getStock());
        verify(inventoryService).recordInitialStock(saved);
    }

    @Test
    void updateIgnoresStock() {
        Product existing = new Product(1, "Torta ahogada", Category.TORTA, new BigDecimal("85.00"), 10, true);
        when(productRepository.findById(1)).thenReturn(Optional.of(existing));
        when(productRepository.save(existing)).thenReturn(existing);

        productService.updateProduct(1, new Product(null, "Torta ahogada grande", Category.TORTA, new BigDecimal("95.00"), 999, null));

        assertEquals(10, existing.getStock());
        assertEquals("Torta ahogada grande", existing.getName());
        verifyNoInteractions(inventoryService);
    }

    @Test
    void createIgnoresClientSentIdSoItCannotOverwriteAProduct() {
        when(productRepository.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));
        Product p = new Product(1, "Intruso", Category.TORTA, new BigDecimal("1.00"), 0, true);

        assertNull(productService.createProduct(p).getId());
    }

    @Test
    void missingProductIs404ForGetUpdateAndDelete() {
        when(productRepository.findById(99)).thenReturn(Optional.empty());
        Product body = new Product(null, "X", Category.TACO, new BigDecimal("10.00"), null, null);

        for (Runnable call : new Runnable[]{
                () -> productService.getProductById(99),
                () -> productService.updateProduct(99, body),
                () -> productService.deleteProduct(99)}) {
            HttpClientErrorException e = assertThrows(HttpClientErrorException.class, call::run);
            assertEquals(HttpStatus.NOT_FOUND, e.getStatusCode());
        }
        verify(productRepository, never()).save(any());
    }

    @Test
    void deleteDeactivatesAndReturnsTheProduct() {
        Product existing = new Product(1, "Torta ahogada", Category.TORTA, new BigDecimal("85.00"), 10, true);
        when(productRepository.findById(1)).thenReturn(Optional.of(existing));
        when(productRepository.save(existing)).thenReturn(existing);

        assertFalse(productService.deleteProduct(1).getActive());
    }
}
