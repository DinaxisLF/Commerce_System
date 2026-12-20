package com.dinaxis.ttbackend.service;

import com.dinaxis.ttbackend.model.AppUser;
import com.dinaxis.ttbackend.model.Role;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;

// Puts a user in the SecurityContext the way the JWT filter does, so services can read CurrentUser.get().
final class TestAuth {

    private TestAuth() {}

    static AppUser loginAs(int id, String username, Role role) {
        AppUser user = new AppUser(id, username, "hash", role, true);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, List.of(new SimpleGrantedAuthority("ROLE_" + role.name()))));
        return user;
    }

    static void logout() {
        SecurityContextHolder.clearContext();
    }
}
