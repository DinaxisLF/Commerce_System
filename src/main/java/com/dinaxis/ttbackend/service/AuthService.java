package com.dinaxis.ttbackend.service;

import com.dinaxis.ttbackend.model.AppUser;
import com.dinaxis.ttbackend.model.dto.LoginRequestDTO;
import com.dinaxis.ttbackend.model.dto.LoginResponseDTO;
import com.dinaxis.ttbackend.repository.AppUserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Service
public class AuthService {

    @Autowired
    private AppUserRepository appUserRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtEncoder jwtEncoder;

    @Value("${app.jwt.expiration-hours:12}")
    private long expirationHours = 12; // one shift

    // Same 401 for unknown user, wrong password and inactive user, so the response doesn't reveal which usernames exist.
    public LoginResponseDTO login(LoginRequestDTO request){
        AppUser user = appUserRepository.findByUsername(request.getUsername().trim())
                .filter(AppUser::getActive)
                .filter(u -> passwordEncoder.matches(request.getPassword(), u.getPasswordHash()))
                .orElseThrow(() -> new HttpClientErrorException(HttpStatus.UNAUTHORIZED, "Invalid username or password"));

        Instant now = Instant.now();
        Instant expiresAt = now.plus(expirationHours, ChronoUnit.HOURS);
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("tt-backend")
                .subject(user.getUsername())
                .issuedAt(now)
                .expiresAt(expiresAt)
                .claim("role", user.getRole().name()) // for the frontend; the backend reads the role from the DB
                .build();
        String token = jwtEncoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
        return new LoginResponseDTO(token, user.getUsername(), user.getRole(), expiresAt);
    }
}
