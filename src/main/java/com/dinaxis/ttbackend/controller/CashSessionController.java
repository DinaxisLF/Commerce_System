package com.dinaxis.ttbackend.controller;

import com.dinaxis.ttbackend.model.dto.CashSessionResponseDTO;
import com.dinaxis.ttbackend.model.dto.CloseSessionRequestDTO;
import com.dinaxis.ttbackend.model.dto.OpenSessionRequestDTO;
import com.dinaxis.ttbackend.service.CashSessionService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
public class CashSessionController {

    @Autowired
    private CashSessionService cashSessionService;

    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/sessions/open")
    public ResponseEntity<CashSessionResponseDTO> open(@Valid @RequestBody OpenSessionRequestDTO request){
        return new ResponseEntity<>(cashSessionService.open(request), HttpStatus.CREATED);
    }

    @GetMapping("/sessions/current")
    public ResponseEntity<CashSessionResponseDTO> getCurrent(){
        return new ResponseEntity<>(cashSessionService.getCurrent(), HttpStatus.OK);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/sessions/current/close")
    public ResponseEntity<CashSessionResponseDTO> close(@Valid @RequestBody CloseSessionRequestDTO request){
        return new ResponseEntity<>(cashSessionService.close(request), HttpStatus.OK);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/sessions")
    public ResponseEntity<List<CashSessionResponseDTO>> getAll(){
        return new ResponseEntity<>(cashSessionService.getAll(), HttpStatus.OK);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/sessions/{id}")
    public ResponseEntity<CashSessionResponseDTO> getById(@PathVariable int id){
        return new ResponseEntity<>(cashSessionService.getById(id), HttpStatus.OK);
    }
}
