package com.dinaxis.ttbackend.security;

import com.dinaxis.ttbackend.model.AppUser;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.client.HttpClientErrorException;

// The user behind the current request, used for the createdBy/openedBy/closedBy audit fields.
public final class CurrentUser {

    private CurrentUser() {}

    public static AppUser get(){
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if(auth != null && auth.getPrincipal() instanceof AppUser user){
            return user;
        }
        throw new HttpClientErrorException(HttpStatus.UNAUTHORIZED, "Not authenticated");
    }
}
