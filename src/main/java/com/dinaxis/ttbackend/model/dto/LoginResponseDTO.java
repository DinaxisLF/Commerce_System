package com.dinaxis.ttbackend.model.dto;

import com.dinaxis.ttbackend.model.Role;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class LoginResponseDTO {

    // Send as "Authorization: Bearer <token>".
    private String token;
    private String username;
    private Role role;
    private Instant expiresAt;
}
