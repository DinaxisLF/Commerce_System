package com.dinaxis.ttbackend.service;

import com.dinaxis.ttbackend.model.*;
import com.dinaxis.ttbackend.model.dto.StockAdjustmentRequestDTO;
import com.dinaxis.ttbackend.model.dto.StockMovementResponseDTO;
import com.dinaxis.ttbackend.repository.ProductRepository;
import com.dinaxis.ttbackend.repository.StockMovementRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.client.HttpClientErrorException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class InventoryServiceTest {

    @Mock ProductRepository productRepository;
    @Mock StockMovementRepository stockMovementRepository;
    @InjectMocks InventoryService inventoryService;

    Product torta;
    AppUser cashier;

    @BeforeEach
    void setUp() {
        cashier = TestAuth.loginAs(2, "maria", Role.CASHIER);
        torta = new Product(1, "Torta ahogada", Category.TORTA, new BigDecimal("85.00"), 10, true, null, null);
        lenient().when(productRepository.findById(1)).thenReturn(Optional.of(torta));
        lenient().when(stockMovementRepository.save(any(StockMovement.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @AfterEach
    void logout() {
        TestAuth.logout();
    }

    private StockMovement savedMovement() {
        ArgumentCaptor<StockMovement> m = ArgumentCaptor.forClass(StockMovement.class);
        verify(stockMovementRepository).save(m.capture());
        return m.getValue();
    }

    @Test
    void saleDecrementsAtomicallyAndLogsNegativeMovement() {
        SubOrder sub = new SubOrder();
        when(productRepository.decrementStock(1, 3)).thenReturn(1);

        inventoryService.change(torta, -3, StockMovementReason.SALE, null, sub);

        StockMovement m = savedMovement();
        assertEquals(-3, m.getDelta());
        assertEquals(StockMovementReason.SALE, m.getReason());
        assertSame(sub, m.getSubOrder());
        assertSame(cashier, m.getCreatedBy());
        verify(productRepository, never()).save(any());
    }

    @Test
    void linkedProductTakesStockFromTheSharedProduct() {
        Product conCarne = new Product(2, "Torta especial", Category.TORTA, new BigDecimal("95.00"), 0, true, 1, torta);
        when(productRepository.decrementStock(1, 3)).thenReturn(1).thenReturn(0);

        inventoryService.change(conCarne, -3, StockMovementReason.SALE, null, new SubOrder());

        assertSame(torta, savedMovement().getProduct());
        assertEquals(10, conCarne.getStock()); // shows the shared stock, not its own 0
        HttpClientErrorException ex = assertThrows(HttpClientErrorException.class,
                () -> inventoryService.change(conCarne, -3, StockMovementReason.SALE, null, new SubOrder()));
        assertEquals("Not enough stock for: Torta especial", ex.getStatusText()); // names what the customer ordered
    }

    @Test
    void notEnoughStockIsRejectedAndNothingIsLogged() {
        // The conditional update matched no row: stock < quantity, possibly because a concurrent order took it.
        when(productRepository.decrementStock(1, 3)).thenReturn(0);
        HttpClientErrorException ex = assertThrows(HttpClientErrorException.class,
                () -> inventoryService.change(torta, -3, StockMovementReason.SALE, null, new SubOrder()));
        assertEquals(400, ex.getStatusCode().value());
        verify(stockMovementRepository, never()).save(any());
    }

    @Test
    void cancelIncrementsAndLogsPositiveMovement() {
        when(productRepository.incrementStock(1, 2)).thenReturn(1);
        inventoryService.change(torta, 2, StockMovementReason.CANCEL, null, new SubOrder());
        StockMovement m = savedMovement();
        assertEquals(2, m.getDelta());
        assertEquals(StockMovementReason.CANCEL, m.getReason());
    }

    @Test
    void manualWasteStoresReasonAndTrimmedNote() {
        when(productRepository.decrementStock(1, 2)).thenReturn(1);

        StockMovementResponseDTO res = inventoryService.adjust(1, new StockAdjustmentRequestDTO(-2, StockMovementReason.WASTE, "  se quemaron  "));

        assertEquals(StockMovementReason.WASTE, res.getReason());
        assertEquals("se quemaron", res.getNote());
        assertEquals(-2, res.getDelta());
        assertNull(res.getSubOrderId());
        assertNull(savedMovement().getSubOrder());
    }

    @Test
    void manualAdjustmentBelowZeroIsRejected() {
        when(productRepository.decrementStock(1, 50)).thenReturn(0);
        assertThrows(HttpClientErrorException.class,
                () -> inventoryService.adjust(1, new StockAdjustmentRequestDTO(-50, StockMovementReason.ADJUSTMENT, null)));
        verify(stockMovementRepository, never()).save(any());
    }

    @Test
    void invalidManualAdjustmentsAreRejectedBeforeTouchingStock() {
        assertThrows(HttpClientErrorException.class, () -> inventoryService.adjust(1, new StockAdjustmentRequestDTO(5, StockMovementReason.SALE, null)));
        assertThrows(HttpClientErrorException.class, () -> inventoryService.adjust(1, new StockAdjustmentRequestDTO(5, StockMovementReason.CANCEL, null)));
        assertThrows(HttpClientErrorException.class, () -> inventoryService.adjust(1, new StockAdjustmentRequestDTO(0, StockMovementReason.ADJUSTMENT, null)));
        assertThrows(HttpClientErrorException.class, () -> inventoryService.adjust(1, new StockAdjustmentRequestDTO(-5, StockMovementReason.RESTOCK, null)));
        assertThrows(HttpClientErrorException.class, () -> inventoryService.adjust(1, new StockAdjustmentRequestDTO(5, StockMovementReason.WASTE, null)));
        verify(productRepository, never()).incrementStock(anyInt(), anyInt());
        verify(productRepository, never()).decrementStock(anyInt(), anyInt());
        verifyNoInteractions(stockMovementRepository);
    }

    @Test
    void unknownProductIsNotFound() {
        when(productRepository.findById(9)).thenReturn(Optional.empty());
        assertEquals(404, assertThrows(HttpClientErrorException.class,
                () -> inventoryService.adjust(9, new StockAdjustmentRequestDTO(5, StockMovementReason.RESTOCK, null))).getStatusCode().value());
        assertEquals(404, assertThrows(HttpClientErrorException.class, () -> inventoryService.getMovements(9)).getStatusCode().value());
    }

    @Test
    void movementsIncludeOrderAndSubOrderIds() {
        Order order = new Order();
        order.setId(7);
        SubOrder sub = new SubOrder();
        sub.setId(3);
        order.addSubOrder(sub);
        StockMovement sale = new StockMovement(1, torta, -2, StockMovementReason.SALE, null, sub, cashier, null);
        when(stockMovementRepository.findByProductOrderByCreateAtDescIdDesc(torta)).thenReturn(List.of(sale));

        StockMovementResponseDTO res = inventoryService.getMovements(1).get(0);

        assertEquals(7, res.getOrderId());
        assertEquals(3, res.getSubOrderId());
        assertEquals("Torta ahogada", res.getProductName());
        assertEquals("maria", res.getCreatedBy());
    }

    @Test
    void initialStockIsLoggedOnlyWhenPositive() {
        inventoryService.recordInitialStock(torta);
        StockMovement m = savedMovement();
        assertEquals(10, m.getDelta());
        assertEquals(StockMovementReason.RESTOCK, m.getReason());

        torta.setStock(0);
        inventoryService.recordInitialStock(torta);
        verifyNoMoreInteractions(stockMovementRepository);
    }

    @Test
    void negativeLowStockThresholdIsRejected() {
        assertThrows(HttpClientErrorException.class, () -> inventoryService.getLowStock(-1));
    }
}
