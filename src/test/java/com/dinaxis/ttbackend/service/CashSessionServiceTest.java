package com.dinaxis.ttbackend.service;

import com.dinaxis.ttbackend.model.*;
import com.dinaxis.ttbackend.model.dto.CashSessionResponseDTO;
import com.dinaxis.ttbackend.model.dto.CloseSessionRequestDTO;
import com.dinaxis.ttbackend.model.dto.OpenSessionRequestDTO;
import com.dinaxis.ttbackend.repository.CashSessionRepository;
import com.dinaxis.ttbackend.repository.MoneyTransactionRepository;
import com.dinaxis.ttbackend.repository.OrderRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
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
class CashSessionServiceTest {

    @Mock CashSessionRepository cashSessionRepository;
    @Mock MoneyTransactionRepository moneyTransactionRepository;
    @Mock OrderRepository orderRepository;
    @InjectMocks CashSessionService cashSessionService;

    CashSession session;
    AppUser admin;

    @BeforeEach
    void setUp() {
        admin = TestAuth.loginAs(1, "admin", Role.ADMIN);
        session = new CashSession();
        session.setId(1);
        session.setOpeningCash(new BigDecimal("500.00"));
        lenient().when(cashSessionRepository.save(any(CashSession.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @AfterEach
    void logout() {
        TestAuth.logout();
    }

    private void sessionIsOpen() {
        when(cashSessionRepository.findFirstByStatus(CashSessionStatus.OPEN)).thenReturn(Optional.of(session));
    }

    private MoneyTransaction tx(TransactionType type, PaymentMethod method, String amount) {
        MoneyTransaction t = new MoneyTransaction();
        t.setType(type);
        t.setPaymentMethod(method);
        t.setAmount(new BigDecimal(amount));
        return t;
    }

    // Opening 500 + cash sales 170 + 85 - cash outcome 100 = 655. Card sale and transfer outcome don't touch the drawer.
    private void mixedTransactions() {
        when(moneyTransactionRepository.findBySession(session)).thenReturn(List.of(
                tx(TransactionType.IN, PaymentMethod.CASH, "170.00"),
                tx(TransactionType.IN, PaymentMethod.CASH, "85.00"),
                tx(TransactionType.IN, PaymentMethod.CARD, "255.00"),
                tx(TransactionType.OUT, PaymentMethod.CASH, "100.00"),
                tx(TransactionType.OUT, PaymentMethod.TRANSFER, "40.00")));
    }

    @Test
    void requireOpenFailsWithoutOpenSession() {
        when(cashSessionRepository.findFirstByStatus(CashSessionStatus.OPEN)).thenReturn(Optional.empty());
        assertEquals(400, assertThrows(HttpClientErrorException.class, () -> cashSessionService.requireOpen()).getStatusCode().value());
    }

    @Test
    void openingSecondSessionFails() {
        sessionIsOpen();
        assertThrows(HttpClientErrorException.class, () -> cashSessionService.open(new OpenSessionRequestDTO(new BigDecimal("300"))));
        verify(cashSessionRepository, never()).save(any());
    }

    @Test
    void openCreatesOpenSessionWithOpeningCash() {
        when(cashSessionRepository.findFirstByStatus(CashSessionStatus.OPEN)).thenReturn(Optional.empty());
        CashSessionResponseDTO res = cashSessionService.open(new OpenSessionRequestDTO(new BigDecimal("300.00")));
        assertEquals(CashSessionStatus.OPEN, res.getStatus());
        assertEquals("admin", res.getOpenedBy());
        assertEquals(0, new BigDecimal("300.00").compareTo(res.getExpectedCash()));
    }

    @Test
    void currentSummaryComputesExpectedCashAndTotalsByMethod() {
        sessionIsOpen();
        mixedTransactions();

        CashSessionResponseDTO res = cashSessionService.getCurrent();

        assertEquals(0, new BigDecimal("655.00").compareTo(res.getExpectedCash()));
        assertEquals(0, new BigDecimal("255.00").compareTo(res.getSalesByPaymentMethod().get(PaymentMethod.CASH)));
        assertEquals(0, new BigDecimal("255.00").compareTo(res.getSalesByPaymentMethod().get(PaymentMethod.CARD)));
        assertEquals(0, BigDecimal.ZERO.compareTo(res.getSalesByPaymentMethod().get(PaymentMethod.TRANSFER)));
        assertEquals(0, new BigDecimal("40.00").compareTo(res.getOutcomesByPaymentMethod().get(PaymentMethod.TRANSFER)));
    }

    @Test
    void closingWithPendingOrdersFails() {
        sessionIsOpen();
        when(orderRepository.existsBySessionAndStatus(session, OrderStatus.PENDING)).thenReturn(true);
        assertThrows(HttpClientErrorException.class, () -> cashSessionService.close(new CloseSessionRequestDTO(new BigDecimal("655"), null)));
        assertEquals(CashSessionStatus.OPEN, session.getStatus());
    }

    @Test
    void closingStoresExpectedCountedAndDifference() {
        sessionIsOpen();
        mixedTransactions();

        CashSessionResponseDTO res = cashSessionService.close(new CloseSessionRequestDTO(new BigDecimal("650.00"), "  short 5  "));

        assertEquals(CashSessionStatus.CLOSED, session.getStatus());
        assertNotNull(session.getClosedAt());
        assertEquals(0, new BigDecimal("655.00").compareTo(session.getExpectedCash()));
        assertEquals(0, new BigDecimal("-5.00").compareTo(res.getDifference()));
        assertEquals("short 5", res.getNotes());
        assertSame(admin, session.getClosedBy());
    }

    @Test
    void unknownSessionIsNotFound() {
        when(cashSessionRepository.findById(9)).thenReturn(Optional.empty());
        assertEquals(404, assertThrows(HttpClientErrorException.class, () -> cashSessionService.getById(9)).getStatusCode().value());
    }
}
