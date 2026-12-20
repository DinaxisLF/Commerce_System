package com.dinaxis.ttbackend.service;

import com.dinaxis.ttbackend.model.AppUser;
import com.dinaxis.ttbackend.model.Role;
import com.dinaxis.ttbackend.model.dto.LoginRequestDTO;
import com.dinaxis.ttbackend.model.dto.LoginResponseDTO;
import com.dinaxis.ttbackend.repository.AppUserRepository;
import com.dinaxis.ttbackend.security.SecurityConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.HttpClientErrorException;

import javax.crypto.SecretKey;
import java.time.Duration;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

// Uses the real encoder/decoder beans from SecurityConfig, so a token issued here is one the API would accept.
@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    static final String SECRET = "test-secret-that-is-at-least-32-bytes-long!!";

    @Mock AppUserRepository appUserRepository;

    SecurityConfig config = new SecurityConfig();
    PasswordEncoder passwordEncoder = new BCryptPasswordEncoder(4); // low cost keeps the test fast
    JwtDecoder decoder;
    AuthService authService;
    AppUser maria;

    @BeforeEach
    void setUp() {
        SecretKey key = config.jwtSecretKey(SECRET);
        decoder = config.jwtDecoder(key);
        authService = new AuthService();
        ReflectionTestUtils.setField(authService, "appUserRepository", appUserRepository);
        ReflectionTestUtils.setField(authService, "passwordEncoder", passwordEncoder);
        ReflectionTestUtils.setField(authService, "jwtEncoder", config.jwtEncoder(key));
        maria = new AppUser(2, "maria", passwordEncoder.encode("tortas123"), Role.CASHIER, true);
    }

    @Test
    void loginIssuesSignedTokenWithUsernameRoleAndExpiry() {
        when(appUserRepository.findByUsername("maria")).thenReturn(Optional.of(maria));

        LoginResponseDTO res = authService.login(new LoginRequestDTO("  maria ", "tortas123"));

        Jwt jwt = decoder.decode(res.getToken());
        assertEquals("maria", jwt.getSubject());
        assertEquals("CASHIER", jwt.getClaimAsString("role"));
        assertEquals(Role.CASHIER, res.getRole());
        assertEquals(Duration.ofHours(12), Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt()));
    }

    @Test
    void wrongPasswordUnknownUserAndInactiveUserAllGet401() {
        when(appUserRepository.findByUsername("maria")).thenReturn(Optional.of(maria));
        when(appUserRepository.findByUsername("nobody")).thenReturn(Optional.empty());

        assertEquals(401, assertThrows(HttpClientErrorException.class,
                () -> authService.login(new LoginRequestDTO("maria", "wrong-pass"))).getStatusCode().value());
        assertEquals(401, assertThrows(HttpClientErrorException.class,
                () -> authService.login(new LoginRequestDTO("nobody", "tortas123"))).getStatusCode().value());

        maria.setActive(false);
        assertEquals(401, assertThrows(HttpClientErrorException.class,
                () -> authService.login(new LoginRequestDTO("maria", "tortas123"))).getStatusCode().value());
    }

    @Test
    void tokenSignedWithAnotherSecretIsRejected() {
        when(appUserRepository.findByUsername("maria")).thenReturn(Optional.of(maria));
        String token = authService.login(new LoginRequestDTO("maria", "tortas123")).getToken();

        JwtDecoder otherDecoder = config.jwtDecoder(config.jwtSecretKey("another-secret-that-is-at-least-32-bytes!!"));
        assertThrows(JwtException.class, () -> otherDecoder.decode(token));
    }

    @Test
    void shortSecretFailsStartup() {
        assertThrows(IllegalStateException.class, () -> config.jwtSecretKey("too-short"));
    }
}
