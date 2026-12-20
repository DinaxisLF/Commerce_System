package com.dinaxis.ttbackend.security;

import com.dinaxis.ttbackend.service.UserService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

// Creates the first ADMIN when the users table is empty. Does nothing once any user exists.
@Component
public class AdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final UserService userService;
    private final String username;
    private final String password;

    public AdminBootstrap(UserService userService,
                          @Value("${app.admin.username:}") String username,
                          @Value("${app.admin.password:}") String password){
        this.userService = userService;
        this.username = username;
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args){
        if(userService.createInitialAdminIfNone(username, password)){
            log.info("Created the first admin user '{}'", username.trim());
        }
    }
}
