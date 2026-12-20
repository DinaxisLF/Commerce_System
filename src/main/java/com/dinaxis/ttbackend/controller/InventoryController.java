package com.dinaxis.ttbackend.controller;

import com.dinaxis.ttbackend.model.Product;
import com.dinaxis.ttbackend.model.dto.StockAdjustmentRequestDTO;
import com.dinaxis.ttbackend.model.dto.StockMovementResponseDTO;
import com.dinaxis.ttbackend.service.InventoryService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
public class InventoryController {

    @Autowired
    private InventoryService inventoryService;

    @PostMapping("/products/{id}/stock-adjustments")
    public ResponseEntity<StockMovementResponseDTO> adjustStock(@PathVariable int id, @Valid @RequestBody StockAdjustmentRequestDTO request){
        return new ResponseEntity<>(inventoryService.adjust(id, request), HttpStatus.CREATED);
    }

    @GetMapping("/products/{id}/stock-movements")
    public ResponseEntity<List<StockMovementResponseDTO>> getMovements(@PathVariable int id){
        return new ResponseEntity<>(inventoryService.getMovements(id), HttpStatus.OK);
    }

    @GetMapping("/products/low-stock")
    public ResponseEntity<List<Product>> getLowStock(@RequestParam(defaultValue = "5") int threshold){
        return new ResponseEntity<>(inventoryService.getLowStock(threshold), HttpStatus.OK);
    }
}
