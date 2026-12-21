package com.dinaxis.ttbackend.service;

import com.dinaxis.ttbackend.model.*;
import com.dinaxis.ttbackend.model.dto.CashSessionResponseDTO;
import com.dinaxis.ttbackend.model.dto.CloseSessionRequestDTO;
import com.dinaxis.ttbackend.model.dto.OpenSessionRequestDTO;
import com.dinaxis.ttbackend.repository.CashSessionRepository;
import com.dinaxis.ttbackend.repository.MoneyTransactionRepository;
import com.dinaxis.ttbackend.repository.OrderRepository;
import com.dinaxis.ttbackend.security.CurrentUser;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.HttpClientErrorException;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Service
public class CashSessionService {

    @Autowired
    private CashSessionRepository cashSessionRepository;

    @Autowired
    private MoneyTransactionRepository moneyTransactionRepository;

    @Autowired
    private OrderRepository orderRepository;

    // Every order, sale and outcome belongs to the open session.
    public CashSession requireOpen(){
        return cashSessionRepository.findFirstByStatus(CashSessionStatus.OPEN)
                .orElseThrow(() -> new HttpClientErrorException(HttpStatus.BAD_REQUEST, "No open cash session"));
    }

    // shortcut: two simultaneous opens could both pass the check, fine with a single admin; add a DB unique constraint if that changes.
    @Transactional
    public CashSessionResponseDTO open(OpenSessionRequestDTO request){
        if(cashSessionRepository.findFirstByStatus(CashSessionStatus.OPEN).isPresent()){
            throw new HttpClientErrorException(HttpStatus.BAD_REQUEST, "A cash session is already open, close it first");
        }
        CashSession session = new CashSession();
        session.setOpenedBy(CurrentUser.get());
        session.setOpeningCash(request.getOpeningCash());
        return toResponse(cashSessionRepository.save(session));
    }

    @Transactional(readOnly = true)
    public CashSessionResponseDTO getCurrent(){
        return toResponse(requireOpen());
    }

    @Transactional
    public CashSessionResponseDTO close(CloseSessionRequestDTO request){
        CashSession session = requireOpen();
        if(orderRepository.existsBySessionAndStatus(session, OrderStatus.PENDING)){
            throw new HttpClientErrorException(HttpStatus.BAD_REQUEST, "Session has pending orders, complete or cancel them before closing");
        }
        BigDecimal expected = expectedCash(session, moneyTransactionRepository.findBySession(session));
        session.setStatus(CashSessionStatus.CLOSED);
        session.setClosedBy(CurrentUser.get());
        session.setClosedAt(new Timestamp(System.currentTimeMillis()));
        session.setExpectedCash(expected);
        session.setCountedCash(request.getCountedCash());
        session.setDifference(request.getCountedCash().subtract(expected));
        session.setNotes(request.getNotes() == null ? null : request.getNotes().trim());
        return toResponse(cashSessionRepository.save(session));
    }

    @Transactional(readOnly = true)
    public List<CashSessionResponseDTO> getAll(){
        return cashSessionRepository.findAllByOrderByOpenedAtDesc().stream().map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public CashSessionResponseDTO getById(int id){
        return toResponse(findById(id));
    }

    public CashSession findById(int id){
        return cashSessionRepository.findById(id)
                .orElseThrow(() -> new HttpClientErrorException(HttpStatus.NOT_FOUND, "Cash session not found with id: " + id));
    }

    // Only CASH movements change what should be in the drawer.
    private BigDecimal expectedCash(CashSession session, List<MoneyTransaction> transactions){
        BigDecimal expected = session.getOpeningCash();
        for(MoneyTransaction t : transactions){
            if(t.getPaymentMethod() == PaymentMethod.CASH){
                expected = t.getType() == TransactionType.IN ? expected.add(t.getAmount()) : expected.subtract(t.getAmount());
            }
        }
        return expected;
    }

    private Map<PaymentMethod, BigDecimal> totalsByMethod(List<MoneyTransaction> transactions, TransactionType type){
        Map<PaymentMethod, BigDecimal> totals = new EnumMap<>(PaymentMethod.class);
        for(PaymentMethod method : PaymentMethod.values()){
            totals.put(method, BigDecimal.ZERO);
        }
        transactions.stream().filter(t -> t.getType() == type)
                .forEach(t -> totals.merge(t.getPaymentMethod(), t.getAmount(), BigDecimal::add));
        return totals;
    }

    private CashSessionResponseDTO toResponse(CashSession session){
        List<MoneyTransaction> transactions = moneyTransactionRepository.findBySession(session);
        CashSessionResponseDTO dto = new CashSessionResponseDTO();
        dto.setId(session.getId());
        dto.setStatus(session.getStatus());
        dto.setOpenedAt(session.getOpenedAt());
        dto.setClosedAt(session.getClosedAt());
        dto.setOpeningCash(session.getOpeningCash());
        dto.setSalesByPaymentMethod(totalsByMethod(transactions, TransactionType.IN));
        dto.setOutcomesByPaymentMethod(totalsByMethod(transactions, TransactionType.OUT));
        dto.setExpectedCash(session.getStatus() == CashSessionStatus.CLOSED ? session.getExpectedCash() : expectedCash(session, transactions));
        dto.setCountedCash(session.getCountedCash());
        dto.setDifference(session.getDifference());
        dto.setNotes(session.getNotes());
        dto.setOpenedBy(session.getOpenedBy() == null ? null : session.getOpenedBy().getUsername());
        dto.setClosedBy(session.getClosedBy() == null ? null : session.getClosedBy().getUsername());
        return dto;
    }
}
