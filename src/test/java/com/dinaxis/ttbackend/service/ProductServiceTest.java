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
        Product p = new Product(null, "Coca-Cola", Category.REFRESCO, new BigDecimal("30.00"), null, true, null, null);

        Product saved = productService.createProduct(p);

        assertEquals(0, saved.getStock());
        verify(inventoryService).recordInitialStock(saved);
    }

    @Test
    void createLinkedProductUsesTheSharedStock() {
        Product sencillo = new Product(5, "Taco Sencillo", Category.TACO, new BigDecimal("20.00"), 40, true, null, null);
        when(productRepository.findById(5)).thenReturn(Optional.of(sencillo));
        when(productRepository.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));

        Product saved = productService.createProduct(new Product(null, "Taco C/Carne", Category.TACO, new BigDecimal("30.00"), null, true, 5, null));

        assertEquals(5, saved.getStockProductId());
        assertEquals(40, saved.getStock());
    }

    @Test
    void createRejectsBadStockLinks() {
        Product sencillo = new Product(5, "Taco Sencillo", Category.TACO, new BigDecimal("20.00"), 40, true, null, null);
        Product conCarne = new Product(6, "Taco C/Carne", Category.TACO, new BigDecimal("30.00"), 0, true, 5, sencillo);
        when(productRepository.findById(5)).thenReturn(Optional.of(sencillo));
        when(productRepository.findById(6)).thenReturn(Optional.of(conCarne));
        when(productRepository.findById(99)).thenReturn(Optional.empty());
        BigDecimal price = new BigDecimal("30.00");

        assertEquals(400, statusOf(new Product(null, "Own stock", Category.TACO, price, 3, true, 5, null)));
        assertEquals(400, statusOf(new Product(null, "Chained", Category.TACO, price, 0, true, 6, null)));
        assertEquals(404, statusOf(new Product(null, "Unknown", Category.TACO, price, 0, true, 99, null)));
        verify(productRepository, never()).save(any());
    }

    private int statusOf(Product p) {
        return assertThrows(HttpClientErrorException.class, () -> productService.createProduct(p)).getStatusCode().value();
    }

    @Test
    void updateIgnoresStock() {
        Product existing = new Product(1, "Torta ahogada", Category.TORTA, new BigDecimal("85.00"), 10, true, null, null);
        when(productRepository.findById(1)).thenReturn(Optional.of(existing));
        when(productRepository.save(existing)).thenReturn(existing);

        productService.updateProduct(1, new Product(null, "Torta ahogada grande", Category.TORTA, new BigDecimal("95.00"), 999, null, null, null));

        assertEquals(10, existing.getStock());
        assertEquals("Torta ahogada grande", existing.getName());
        verifyNoInteractions(inventoryService);
    }

    @Test
    void createIgnoresClientSentIdSoItCannotOverwriteAProduct() {
        when(productRepository.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));
        Product p = new Product(1, "Intruso", Category.TORTA, new BigDecimal("1.00"), 0, true, null, null);

        assertNull(productService.createProduct(p).getId());
    }

    @Test
    void missingProductIs404ForGetUpdateAndDelete() {
        when(productRepository.findById(99)).thenReturn(Optional.empty());
        Product body = new Product(null, "X", Category.TACO, new BigDecimal("10.00"), null, null, null, null);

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
        Product existing = new Product(1, "Torta ahogada", Category.TORTA, new BigDecimal("85.00"), 10, true, null, null);
        when(productRepository.findById(1)).thenReturn(Optional.of(existing));
        when(productRepository.save(existing)).thenReturn(existing);

        assertFalse(productService.deleteProduct(1).getActive());
    }
}
