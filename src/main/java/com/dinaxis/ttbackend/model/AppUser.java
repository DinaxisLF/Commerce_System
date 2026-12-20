package com.dinaxis.ttbackend.model;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "app_users")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AppUser {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(nullable = false, unique = true, length = 50)
    private String username;

    // BCrypt hash, never returned by the API.
    @Column(nullable = false, name = "password_hash")
    @ToString.Exclude
    private String passwordHash;

    @Column(nullable = false)
    @Enumerated(EnumType.STRING)
    private Role role;

    // Soft delete: users are referenced by the audit fields of orders, transactions and sessions.
    @Column(nullable = false, name = "is_active")
    private Boolean active = true;
}
