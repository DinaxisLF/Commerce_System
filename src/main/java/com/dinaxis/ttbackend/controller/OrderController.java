package com.dinaxis.ttbackend.controller;


import com.dinaxis.ttbackend.model.OrderStatus;
import com.dinaxis.ttbackend.model.dto.OrderRequestDTO;
import com.dinaxis.ttbackend.model.dto.OrderResponseDTO;
import com.dinaxis.ttbackend.model.dto.OrderSummaryDTO;
import com.dinaxis.ttbackend.model.dto.SubOrderResponseDTO;
import com.dinaxis.ttbackend.model.dto.SubOrderStatusRequestDTO;
import com.dinaxis.ttbackend.service.OrderService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
public class OrderController {

     @Autowired
     private OrderService orderService;

     @PostMapping("/orders")
     public ResponseEntity<OrderResponseDTO> createOrder(@Valid @RequestBody OrderRequestDTO newOrder){

         OrderResponseDTO placeOrder = orderService.createOrder(newOrder);

         return new ResponseEntity<OrderResponseDTO>(placeOrder, HttpStatus.CREATED);

    }

    @GetMapping("/orders")
    public ResponseEntity<List<OrderResponseDTO>> getAllOrders(){
         return new ResponseEntity<List<OrderResponseDTO>>(orderService.getAllOrders(), HttpStatus.OK);
    }

    @GetMapping("/orders/{id:[0-9]+}")
    public ResponseEntity<OrderSummaryDTO> getOrderDetail(@PathVariable int id){
        return new ResponseEntity<>(orderService.getOrderDetail(id), HttpStatus.OK);
    }

    @GetMapping("/orders/status")
    public ResponseEntity<List<OrderResponseDTO>> getOrdersByStatus(@RequestParam String status){

        List<OrderResponseDTO> ordersByStatus = orderService.getOrdersByStatus(status);

        return new ResponseEntity<List<OrderResponseDTO>>(ordersByStatus, HttpStatus.OK);
    }


    // Completing is open to cashiers; canceling has its own ADMIN-only endpoints below.
    @PatchMapping("/orders/{id}/status")
    public ResponseEntity<OrderResponseDTO> updateOrderStatus(@PathVariable int id, @RequestParam String status){
        requireCompleted(status);
        OrderResponseDTO updatedOrder = orderService.updateOrderStatus(id, status);

        return new ResponseEntity<OrderResponseDTO>(updatedOrder, HttpStatus.OK);
    }

    @PatchMapping("/orders/{id}/suborders/{subOrderId}/status")
    public ResponseEntity<SubOrderResponseDTO> updateSubOrderStatus(@PathVariable int id, @PathVariable int subOrderId, @Valid @RequestBody SubOrderStatusRequestDTO request){
        requireCompleted(request.getStatus());
        return new ResponseEntity<>(orderService.updateSubOrderStatus(id, subOrderId, request), HttpStatus.OK);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/orders/{id}/cancel")
    public ResponseEntity<OrderResponseDTO> cancelOrder(@PathVariable int id){
        return new ResponseEntity<>(orderService.updateOrderStatus(id, OrderStatus.CANCELED.name()), HttpStatus.OK);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/orders/{id}/suborders/{subOrderId}/cancel")
    public ResponseEntity<SubOrderResponseDTO> cancelSubOrder(@PathVariable int id, @PathVariable int subOrderId){
        SubOrderStatusRequestDTO cancel = new SubOrderStatusRequestDTO(OrderStatus.CANCELED.name(), null, null);
        return new ResponseEntity<>(orderService.updateSubOrderStatus(id, subOrderId, cancel), HttpStatus.OK);
    }

    private void requireCompleted(String status){
        if(!OrderStatus.COMPLETED.name().equalsIgnoreCase(status)){
            throw new HttpClientErrorException(HttpStatus.BAD_REQUEST, "Status can only be COMPLETED here, use the /cancel endpoint to cancel");
        }
    }

}
