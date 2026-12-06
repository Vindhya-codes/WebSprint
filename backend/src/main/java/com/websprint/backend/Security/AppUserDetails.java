package com.websprint.backend.Security;

import java.util.Collection;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.User;

// The logged-in user as Spring Security sees it, plus the database id.
// Carrying the id here means controllers can read it straight from the
// Authentication object instead of running another "find user by email"
// query on every request.
public class AppUserDetails extends User {

    private final Long id;

    public AppUserDetails(Long id,
                          String email,
                          String password,
                          Collection<? extends GrantedAuthority> authorities) {
        super(email, password, authorities);
        this.id = id;
    }

    public Long getId() {
        return id;
    }
}