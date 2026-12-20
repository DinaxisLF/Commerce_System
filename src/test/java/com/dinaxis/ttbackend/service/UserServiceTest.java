package com.dinaxis.ttbackend.service;

import com.dinaxis.ttbackend.model.AppUser;
import com.dinaxis.ttbackend.model.Role;
import com.dinaxis.ttbackend.model.dto.UserRequestDTO;
import com.dinaxis.ttbackend.model.dto.UserResponseDTO;
import com.dinaxis.ttbackend.model.dto.UserUpdateDTO;
import com.dinaxis.ttbackend.repository.AppUserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.client.HttpClientErrorException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock AppUserRepository appUserRepository;
    @Mock PasswordEncoder passwordEncoder;
    @InjectMocks UserService userService;

    AppUser admin;

    @BeforeEach
    void setUp() {
        admin = TestAuth.loginAs(1, "admin", Role.ADMIN);
        lenient().when(passwordEncoder.encode(anyString())).thenAnswer(inv -> "bcrypt:" + inv.getArgument(0));
        lenient().when(appUserRepository.save(any(AppUser.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @AfterEach
    void logout() {
        TestAuth.logout();
    }

    private AppUser savedUser() {
        ArgumentCaptor<AppUser> u = ArgumentCaptor.forClass(AppUser.class);
        verify(appUserRepository).save(u.capture());
        return u.getValue();
    }

    @Test
    void firstAdminIsCreatedWhenThereAreNoUsers() {
        when(appUserRepository.count()).thenReturn(0L);

        assertTrue(userService.createInitialAdminIfNone(" owner ", "supersecret"));

        AppUser created = savedUser();
        assertEquals("owner", created.getUsername());
        assertEquals(Role.ADMIN, created.getRole());
        assertEquals("bcrypt:supersecret", created.getPasswordHash());
    }

    @Test
    void firstAdminIsSkippedOnceUsersExist() {
        when(appUserRepository.count()).thenReturn(3L);
        assertFalse(userService.createInitialAdminIfNone("owner", "supersecret"));
        verify(appUserRepository, never()).save(any());
    }

    @Test
    void emptyDatabaseWithoutAdminEnvVarsFailsStartup() {
        when(appUserRepository.count()).thenReturn(0L);
        assertThrows(IllegalStateException.class, () -> userService.createInitialAdminIfNone("", ""));
        assertThrows(IllegalStateException.class, () -> userService.createInitialAdminIfNone("owner", "short"));
    }

    @Test
    void createHashesPasswordAndRejectsDuplicateUsername() {
        UserResponseDTO res = userService.create(new UserRequestDTO("maria", "tortas123", Role.CASHIER));
        assertEquals("bcrypt:tortas123", savedUser().getPasswordHash());
        assertEquals(Role.CASHIER, res.getRole());

        when(appUserRepository.existsByUsername("maria")).thenReturn(true);
        assertEquals(409, assertThrows(HttpClientErrorException.class,
                () -> userService.create(new UserRequestDTO("maria", "tortas123", Role.CASHIER))).getStatusCode().value());
    }

    @Test
    void adminCannotDeactivateOrDemoteThemselves() {
        when(appUserRepository.findById(1)).thenReturn(Optional.of(admin));
        assertThrows(HttpClientErrorException.class, () -> userService.update(1, new UserUpdateDTO(null, null, false)));
        assertThrows(HttpClientErrorException.class, () -> userService.update(1, new UserUpdateDTO(null, Role.CASHIER, null)));
        verify(appUserRepository, never()).save(any());
    }

    @Test
    void updateChangesOnlyTheFieldsSent() {
        AppUser maria = new AppUser(2, "maria", "old-hash", Role.CASHIER, true);
        when(appUserRepository.findById(2)).thenReturn(Optional.of(maria));

        userService.update(2, new UserUpdateDTO("newpass123", null, false));

        assertEquals("bcrypt:newpass123", maria.getPasswordHash());
        assertEquals(Role.CASHIER, maria.getRole());
        assertFalse(maria.getActive());
    }
}
