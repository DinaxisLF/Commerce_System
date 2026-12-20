package com.dinaxis.ttbackend.controller;

import com.dinaxis.ttbackend.model.dto.LoginRequestDTO;
import com.dinaxis.ttbackend.model.dto.LoginResponseDTO;
import com.dinaxis.ttbackend.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AuthController {

    @Autowired
    private AuthService authService;

    // The only public endpoint.
    @PostMapping("/auth/login")
    public ResponseEntity<LoginResponseDTO> login(@Valid @RequestBody LoginRequestDTO request){
        return new ResponseEntity<>(authService.login(request), HttpStatus.OK);
    }
}
