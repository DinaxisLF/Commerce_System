package com.dinaxis.ttbackend.model.dto;

import com.dinaxis.ttbackend.model.Role;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

// Every field is optional: only the ones sent are changed.
@Data
@NoArgsConstructor
@AllArgsConstructor
public class UserUpdateDTO {

    @Size(min = 8, max = 72, message = "Password must be 8 to 72 characters")
    private String password;

    private Role role;

    private Boolean active;
}
