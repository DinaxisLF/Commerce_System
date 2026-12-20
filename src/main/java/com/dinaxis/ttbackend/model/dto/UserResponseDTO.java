package com.dinaxis.ttbackend.model.dto;

import com.dinaxis.ttbackend.model.Role;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class UserResponseDTO {

    private Integer id;
    private String username;
    private Role role;
    private Boolean active;
}
