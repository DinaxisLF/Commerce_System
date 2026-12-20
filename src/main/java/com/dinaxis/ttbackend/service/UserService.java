package com.dinaxis.ttbackend.service;

import com.dinaxis.ttbackend.model.AppUser;
import com.dinaxis.ttbackend.model.Role;
import com.dinaxis.ttbackend.model.dto.UserRequestDTO;
import com.dinaxis.ttbackend.model.dto.UserResponseDTO;
import com.dinaxis.ttbackend.model.dto.UserUpdateDTO;
import com.dinaxis.ttbackend.repository.AppUserRepository;
import com.dinaxis.ttbackend.security.CurrentUser;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.HttpClientErrorException;

import java.util.List;

@Service
public class UserService {

    @Autowired
    private AppUserRepository appUserRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Transactional
    public UserResponseDTO create(UserRequestDTO request){
        String username = request.getUsername().trim();
        if(appUserRepository.existsByUsername(username)){
            throw new HttpClientErrorException(HttpStatus.CONFLICT, "Username already exists: " + username);
        }
        AppUser user = new AppUser();
        user.setUsername(username);
        user.setPasswordHash(passwordEncoder.encode(request.getPassword()));
        user.setRole(request.getRole());
        return toResponse(appUserRepository.save(user));
    }

    public List<UserResponseDTO> getAll(){
        return appUserRepository.findAllByOrderByUsernameAsc().stream().map(this::toResponse).toList();
    }

    // Only the fields sent change. An admin can't deactivate or demote themselves, so there is always at least one active admin.
    @Transactional
    public UserResponseDTO update(int id, UserUpdateDTO request){
        AppUser user = appUserRepository.findById(id)
                .orElseThrow(() -> new HttpClientErrorException(HttpStatus.NOT_FOUND, "User not found with id: " + id));
        boolean self = user.getId().equals(CurrentUser.get().getId());
        if(self && (Boolean.FALSE.equals(request.getActive()) || (request.getRole() != null && request.getRole() != Role.ADMIN))){
            throw new HttpClientErrorException(HttpStatus.BAD_REQUEST, "You can't deactivate or demote your own user");
        }
        if(request.getPassword() != null){
            user.setPasswordHash(passwordEncoder.encode(request.getPassword()));
        }
        if(request.getRole() != null){
            user.setRole(request.getRole());
        }
        if(request.getActive() != null){
            user.setActive(request.getActive());
        }
        return toResponse(appUserRepository.save(user));
    }

    // Runs at startup: with an empty users table nobody could log in, so the first admin comes from ADMIN_USERNAME/ADMIN_PASSWORD.
    @Transactional
    public boolean createInitialAdminIfNone(String username, String password){
        if(appUserRepository.count() > 0){
            return false;
        }
        if(username == null || username.isBlank() || password == null || password.length() < 8){
            throw new IllegalStateException("No users exist yet: set ADMIN_USERNAME and ADMIN_PASSWORD (at least 8 characters) to create the first admin");
        }
        AppUser admin = new AppUser();
        admin.setUsername(username.trim());
        admin.setPasswordHash(passwordEncoder.encode(password));
        admin.setRole(Role.ADMIN);
        appUserRepository.save(admin);
        return true;
    }

    private UserResponseDTO toResponse(AppUser user){
        return new UserResponseDTO(user.getId(), user.getUsername(), user.getRole(), user.getActive());
    }
}
