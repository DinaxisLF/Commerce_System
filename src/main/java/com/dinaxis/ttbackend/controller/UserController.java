package com.dinaxis.ttbackend.controller;

import com.dinaxis.ttbackend.model.dto.UserRequestDTO;
import com.dinaxis.ttbackend.model.dto.UserResponseDTO;
import com.dinaxis.ttbackend.model.dto.UserUpdateDTO;
import com.dinaxis.ttbackend.service.UserService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@PreAuthorize("hasRole('ADMIN')")
public class UserController {

    @Autowired
    private UserService userService;

    @PostMapping("/users")
    public ResponseEntity<UserResponseDTO> create(@Valid @RequestBody UserRequestDTO request){
        return new ResponseEntity<>(userService.create(request), HttpStatus.CREATED);
    }

    @GetMapping("/users")
    public ResponseEntity<List<UserResponseDTO>> getAll(){
        return new ResponseEntity<>(userService.getAll(), HttpStatus.OK);
    }

    // Change password, role or active flag. Deactivating is the delete.
    @PatchMapping("/users/{id}")
    public ResponseEntity<UserResponseDTO> update(@PathVariable int id, @Valid @RequestBody UserUpdateDTO request){
        return new ResponseEntity<>(userService.update(id, request), HttpStatus.OK);
    }
}
