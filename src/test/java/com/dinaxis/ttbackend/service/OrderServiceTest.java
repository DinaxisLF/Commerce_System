package com.dinaxis.ttbackend.service;

import com.dinaxis.ttbackend.model.*;
import com.dinaxis.ttbackend.model.dto.*;
import com.dinaxis.ttbackend.repository.MoneyTransactionRepository;
import com.dinaxis.ttbackend.repository.OrderRepository;
import com.dinaxis.ttbackend.repository.ProductRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.client.HttpClientErrorException;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock OrderRepository orderRepository;
    @Mock ProductRepository productRepository;
    @Mock MoneyTransactionRepository moneyTransactionRepository;
    @Mock CashSessionService cashSessionService;
    @Mock InventoryService inventoryService;
    @InjectMocks OrderService orderService;

    CashSession session = new CashSession();
    AppUser cashier;
    Product torta;
    Order order;
    SubOrder sub1, sub2;

    @BeforeEach
    void setUp() {
        cashier = TestAuth.loginAs(2, "maria", Role.CASHIER);
        torta = new Product(1, "Torta ahogada", Category.TORTA, new BigDecimal("85.00"), 10, true, null, null);
        order = new Order();
        order.setId(1);
        sub1 = subOrder(1, 2);
        sub2 = subOrder(2, 1);
        order.addSubOrder(sub1);
        order.addSubOrder(sub2);
        order.setTotalAmount(new BigDecimal("255.00"));
        // Only the locking lookup is stubbed: a status change that reads the order without the lock fails with 404.
        lenient().when(orderRepository.findByIdForUpdate(1)).thenReturn(Optional.of(order));
        lenient().when(cashSessionService.requireOpen()).thenReturn(session);
    }

    @AfterEach
    void logout() {
        TestAuth.logout();
    }

    private SubOrder subOrder(int id, int qty) {
        SubOrder s = new SubOrder();
        s.setId(id);
        s.setCustomerName("Cliente " + id);
        SubOrderItems item = new SubOrderItems();
        item.setProduct(torta);
        item.setQuantity(qty);
        item.setUnitPrice(torta.getPrice());
        item.setTotalPrice(torta.getPrice().multiply(BigDecimal.valueOf(qty)));
        s.addItem(item);
        s.setSubtotalAmount(item.getTotalPrice());
        return s;
    }

    @Test
    void cannotCompleteOrderWithPendingSubOrders() {
        sub1.setStatus(OrderStatus.COMPLETED);
        assertThrows(HttpClientErrorException.class, () -> orderService.updateOrderStatus(1, "completed"));
        assertEquals(OrderStatus.PENDING, order.getStatus());
    }

    @Test
    void completesOrderWhenEveryActiveSubOrderIsDone() {
        sub1.setStatus(OrderStatus.COMPLETED);
        sub2.setStatus(OrderStatus.CANCELED);
        assertEquals(OrderStatus.COMPLETED, orderService.updateOrderStatus(1, "COMPLETED").getStatus());
    }

    @Test
    void cannotCompleteOrderWhenAllSubOrdersCanceled() {
        sub1.setStatus(OrderStatus.CANCELED);
        sub2.setStatus(OrderStatus.CANCELED);
        assertThrows(HttpClientErrorException.class, () -> orderService.updateOrderStatus(1, "COMPLETED"));
    }

    @Test
    void cancelingSubOrderRestoresStockAndLowersTotal() {
        orderService.updateSubOrderStatus(1, 1, req("CANCELED", null, null));
        verify(inventoryService).change(torta, 2, StockMovementReason.CANCEL, null, sub1);
        assertEquals(0, new BigDecimal("85.00").compareTo(order.getTotalAmount()));
        assertEquals(OrderStatus.CANCELED, sub1.getStatus());
    }

    @Test
    void cancelingOrderRestoresStockOfNonCanceledSubOrdersOnly() {
        sub1.setStatus(OrderStatus.CANCELED); // its stock was already restored when it was canceled
        orderService.updateOrderStatus(1, "CANCELED");
        verify(inventoryService).change(torta, 1, StockMovementReason.CANCEL, null, sub2); // sub2 only
        verify(inventoryService, never()).change(torta, 2, StockMovementReason.CANCEL, null, sub1);
        assertEquals(OrderStatus.CANCELED, sub2.getStatus());
    }

    @Test
    void finalOrderCannotChange() {
        order.setStatus(OrderStatus.COMPLETED);
        assertThrows(HttpClientErrorException.class, () -> orderService.updateOrderStatus(1, "CANCELED"));
        assertThrows(HttpClientErrorException.class, () -> orderService.updateSubOrderStatus(1, 2, req("COMPLETED", PaymentMethod.CARD, null)));
    }

    @Test
    void unknownSubOrderIsNotFound() {
        HttpClientErrorException ex = assertThrows(HttpClientErrorException.class, () -> orderService.updateSubOrderStatus(1, 99, req("COMPLETED", PaymentMethod.CARD, null)));
        assertEquals(404, ex.getStatusCode().value());
    }

    // --- payments ---

    private SubOrderStatusRequestDTO req(String status, PaymentMethod method, String received) {
        return new SubOrderStatusRequestDTO(status, method, received == null ? null : new BigDecimal(received));
    }

    @Test
    void completingSubOrderRequiresPaymentMethod() {
        assertThrows(HttpClientErrorException.class, () -> orderService.updateSubOrderStatus(1, 1, req("COMPLETED", null, null)));
        assertEquals(OrderStatus.PENDING, sub1.getStatus());
        verifyNoInteractions(moneyTransactionRepository);
    }

    @Test
    void cashBelowSubtotalIsRejected() {
        // sub1 subtotal is 170.00
        assertThrows(HttpClientErrorException.class, () -> orderService.updateSubOrderStatus(1, 1, req("COMPLETED", PaymentMethod.CASH, "169.99")));
        assertThrows(HttpClientErrorException.class, () -> orderService.updateSubOrderStatus(1, 1, req("COMPLETED", PaymentMethod.CASH, null)));
        verifyNoInteractions(moneyTransactionRepository);
    }

    @Test
    void cashPaymentRecordsSaleAndReturnsChange() {
        SubOrderResponseDTO res = orderService.updateSubOrderStatus(1, 1, req("COMPLETED", PaymentMethod.CASH, "200"));

        ArgumentCaptor<MoneyTransaction> sale = ArgumentCaptor.forClass(MoneyTransaction.class);
        verify(moneyTransactionRepository).save(sale.capture());
        assertEquals(TransactionType.IN, sale.getValue().getType());
        assertEquals(TransactionCategory.SALE, sale.getValue().getCategory());
        assertEquals(PaymentMethod.CASH, sale.getValue().getPaymentMethod());
        assertEquals(0, new BigDecimal("170.00").compareTo(sale.getValue().getAmount()));
        assertSame(sub1, sale.getValue().getSubOrder());
        assertSame(session, sale.getValue().getSession());
        assertSame(cashier, sale.getValue().getCreatedBy());

        assertEquals(OrderStatus.COMPLETED, res.getStatus());
        assertEquals(0, new BigDecimal("30.00").compareTo(res.getChange()));
    }

    @Test
    void cardPaymentIgnoresAmountReceived() {
        SubOrderResponseDTO res = orderService.updateSubOrderStatus(1, 2, req("COMPLETED", PaymentMethod.CARD, "500"));
        assertNull(res.getAmountReceived());
        assertNull(res.getChange());
        verify(moneyTransactionRepository).save(any(MoneyTransaction.class));
    }

    @Test
    void orderWithPaidSubOrderCannotBeCanceled() {
        sub1.setStatus(OrderStatus.COMPLETED);
        assertThrows(HttpClientErrorException.class, () -> orderService.updateOrderStatus(1, "CANCELED"));
        verifyNoInteractions(inventoryService);
        assertEquals(OrderStatus.PENDING, order.getStatus());
    }

    // --- stock concurrency ---

    private OrderRequestDTO orderOf(int productId, int qty) {
        OrderItemRequestDTO item = new OrderItemRequestDTO();
        item.setProductId(productId);
        item.setQuantity(qty);
        SubOrderDTO sub = new SubOrderDTO();
        sub.setCustomerName("Sara");
        sub.setItems(List.of(item));
        OrderRequestDTO request = new OrderRequestDTO();
        request.setSubOrders(List.of(sub));
        return request;
    }

    @Test
    void createOrderTakesStockAsSaleLinkedToSubOrder() {
        when(productRepository.findById(1)).thenReturn(Optional.of(torta));

        OrderResponseDTO res = orderService.createOrder(orderOf(1, 3));

        ArgumentCaptor<SubOrder> sub = ArgumentCaptor.forClass(SubOrder.class);
        verify(inventoryService).change(eq(torta), eq(-3), eq(StockMovementReason.SALE), isNull(), sub.capture());
        assertEquals("Sara", sub.getValue().getCustomerName());
        verify(productRepository, never()).save(any());
        assertEquals(0, new BigDecimal("255.00").compareTo(res.getTotalAmount()));
    }

    @Test
    void createOrderFailsWhenAnotherOrderTookTheStock() {
        // The inventory's atomic update matched no row: a concurrent order got there first. The exception rolls the order back.
        when(productRepository.findById(1)).thenReturn(Optional.of(torta));
        when(inventoryService.change(any(), anyInt(), any(), any(), any()))
                .thenThrow(new HttpClientErrorException(org.springframework.http.HttpStatus.BAD_REQUEST, "Not enough stock for: Torta ahogada"));

        HttpClientErrorException ex = assertThrows(HttpClientErrorException.class, () -> orderService.createOrder(orderOf(1, 3)));
        assertEquals(400, ex.getStatusCode().value());
    }

    @Test
    void createOrderLocksProductsBeforeSaving() {
        when(productRepository.findById(1)).thenReturn(Optional.of(torta));
        orderService.createOrder(orderOf(1, 1));

        InOrder calls = inOrder(productRepository, orderRepository);
        calls.verify(productRepository).lockAllByIds(List.of(1));
        calls.verify(orderRepository).save(any());
    }

    @Test
    void cancelingLocksProductsBeforeRestoringStock() {
        orderService.updateSubOrderStatus(1, 1, req("CANCELED", null, null));
        orderService.updateOrderStatus(1, "CANCELED");

        InOrder calls = inOrder(productRepository, inventoryService);
        calls.verify(productRepository).lockAllByIds(List.of(1));
        calls.verify(inventoryService).change(any(), anyInt(), any(), any(), eq(sub1));
        calls.verify(productRepository).lockAllByIds(List.of(1, 1));
        calls.verify(inventoryService).change(any(), anyInt(), any(), any(), eq(sub2));
    }

    @Test
    void createOrderAttachesOpenSession() {
        when(productRepository.findById(1)).thenReturn(Optional.of(torta));
        orderService.createOrder(orderOf(1, 1));

        ArgumentCaptor<Order> saved = ArgumentCaptor.forClass(Order.class);
        verify(orderRepository).save(saved.capture());
        assertSame(session, saved.getValue().getSession());
        assertSame(cashier, saved.getValue().getCreatedBy());
    }

    @Test
    void createOrderFailsWithoutOpenSession() {
        when(cashSessionService.requireOpen()).thenThrow(new HttpClientErrorException(org.springframework.http.HttpStatus.BAD_REQUEST, "No open cash session"));
        assertThrows(HttpClientErrorException.class, () -> orderService.createOrder(orderOf(1, 1)));
        verifyNoInteractions(inventoryService);
        verify(orderRepository, never()).save(any());
    }

    @Test
    void inactiveProductIsRejectedBeforeTouchingStock() {
        torta.setActive(false);
        when(productRepository.findById(1)).thenReturn(Optional.of(torta));
        assertThrows(HttpClientErrorException.class, () -> orderService.createOrder(orderOf(1, 1)));
        verifyNoInteractions(inventoryService);
    }

    @Test
    void listsOrdersOfOneSessionFilteredByStatus() {
        Order done = new Order();
        done.setId(2);
        done.setStatus(OrderStatus.COMPLETED);
        when(cashSessionService.findById(7)).thenReturn(session);
        when(orderRepository.findBySessionOrderByCreateAtDesc(session)).thenReturn(List.of(order, done));

        assertEquals(2, orderService.getOrders(7, null, null).size());
        List<OrderResponseDTO> pending = orderService.getOrders(7, null, "pending");
        assertEquals(List.of(1), pending.stream().map(OrderResponseDTO::getOrderId).toList());
    }

    @Test
    void listsOneDayFromMidnightToMidnightAndDefaultsToToday() {
        ArgumentCaptor<Timestamp> from = ArgumentCaptor.forClass(Timestamp.class);
        ArgumentCaptor<Timestamp> to = ArgumentCaptor.forClass(Timestamp.class);
        when(orderRepository.findByCreateAtBetweenOrderByCreateAtDesc(from.capture(), to.capture())).thenReturn(List.of(order));

        assertEquals(1, orderService.getOrders(null, LocalDate.of(2026, 12, 20), null).size());
        assertEquals(Timestamp.valueOf("2026-12-20 00:00:00"), from.getValue());
        assertEquals(LocalDate.of(2026, 12, 20), to.getValue().toLocalDateTime().toLocalDate());

        orderService.getOrders(null, null, null);
        assertEquals(LocalDate.now(), from.getValue().toLocalDateTime().toLocalDate());
        verify(orderRepository, never()).findAll();
    }

    @Test
    void rejectsSessionAndDateTogetherAndBadStatus() {
        assertThrows(HttpClientErrorException.class, () -> orderService.getOrders(1, LocalDate.now(), null));
        when(orderRepository.findByCreateAtBetweenOrderByCreateAtDesc(any(), any())).thenReturn(List.of());
        assertThrows(HttpClientErrorException.class, () -> orderService.getOrders(null, null, "nope"));
    }
}
