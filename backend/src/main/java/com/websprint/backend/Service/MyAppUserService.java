package com.websprint.backend.Service;

import java.security.SecureRandom;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.security.core.authority.SimpleGrantedAuthority;

import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import com.websprint.backend.Model.MyAppUser;
import com.websprint.backend.Repository.MyAppUserRepository;
import com.websprint.backend.Security.AppUserDetails;

@Service
public class MyAppUserService implements UserDetailsService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final MyAppUserRepository repository;

    // The ONLY constructor. Spring calls it and passes in the repository.
    // (Do not add a second, empty constructor: when a class has more than one,
    // Spring picks the empty one and leaves `repository` null.)
    public MyAppUserService(MyAppUserRepository repository) {
        this.repository = repository;
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        Optional<MyAppUser> user = repository.findByEmail(username);

        if (user.isPresent()) {
            MyAppUser userObj = user.get();

            // Google-signup users have no real password. Spring Security's
            // User.builder() refuses a null password, so we hand it a
            // placeholder that will never actually be checked against
            // anything (JwtAuthFilter never compares credentials).
            String passwordForSecurity = userObj.getPassword_hash() != null
                    ? userObj.getPassword_hash()
                    : "OAUTH2_USER_NO_PASSWORD";

            return User.builder()
                .username(userObj.getEmail())
                .password(passwordForSecurity)
                .roles("USER")
                .build();
        } else {
            throw new UsernameNotFoundException("User not found with identifier: " + username);
        }
    }

    // ==================================================
    // PER-REQUEST USER LOOKUP (used by JwtAuthFilter)
    // ==================================================

    private record CachedUser(AppUserDetails details, long expiresAtMs) { }

    // How long a looked-up user is reused before the database is asked again.
    private static final long REQUEST_USER_TTL_MS = 60_000;

    private final Map<String, CachedUser> requestUserCache = new ConcurrentHashMap<>();

    /**
     * Looks the user up for an incoming request that already carries a valid JWT.
     * Remembers the result for a minute, so a page that fires several API calls
     * costs one database lookup instead of one per call. Nothing here is ever
     * compared against a password, so a stale entry can't let anyone log in
     * with the wrong password. Throws UsernameNotFoundException (never cached)
     * if the account no longer exists.
     */
    public AppUserDetails loadUserForRequest(String email) {
        long now = System.currentTimeMillis();

        CachedUser hit = requestUserCache.get(email);
        if (hit != null && hit.expiresAtMs() > now) {
            return hit.details();
        }

        MyAppUser user = repository.findByEmail(email)
                .orElseThrow(() -> new UsernameNotFoundException("User not found with identifier: " + email));

        AppUserDetails details = new AppUserDetails(
                user.getId(),
                user.getEmail(),
                "unused", // JwtAuthFilter never checks credentials
                List.of(new SimpleGrantedAuthority("ROLE_USER")));

        if (requestUserCache.size() > 10_000) {
            requestUserCache.clear(); // simple safety cap
        }
        requestUserCache.put(email, new CachedUser(details, now + REQUEST_USER_TTL_MS));
        return details;
    }

    /** Forget a user right away (call when the account is deleted). */
    public void evictCachedUser(String email) {
        if (email != null) {
            requestUserCache.remove(email);
        }
    }

    // ==================================================
    // USERNAME AVAILABILITY / DEFAULTS
    // ==================================================

    /**
     * True if nobody else is currently using this username.
     * Case-insensitive so "CodeMaster" and "codemaster" can't both exist.
     */
    public boolean isUsernameAvailable(String candidate) {
        if (candidate == null || candidate.isBlank()) {
            return false;
        }
        return repository.findByUsername(candidate.toLowerCase()).isEmpty();
    }

    /**
     * Builds a clean, unique username to hand a user by default —
     * either right after signup, or the first time an older account
     * (created before usernames existed) touches an endpoint that
     * needs one. Never throws for bad input; falls back to "user".
     */
    public String generateUniqueUsername(String seed) {

        String base = sanitize(seed);

        if (base.isBlank()) {
            base = "user";
        }

        if (base.length() > 20) {
            base = base.substring(0, 20);
        }

        // Try the clean base first — most people get exactly their name.
        if (isUsernameAvailable(base)) {
            return base;
        }

        // Then a few small numeric suffixes (codemaster2, codemaster3...).
        for (int suffix = 2; suffix <= 20; suffix++) {
            String candidate = base + suffix;
            if (isUsernameAvailable(candidate)) {
                return candidate;
            }
        }

        // Extremely unlikely fallback: a random 4-digit tag.
        for (int attempt = 0; attempt < 20; attempt++) {
            String candidate = base + (1000 + RANDOM.nextInt(9000));
            if (isUsernameAvailable(candidate)) {
                return candidate;
            }
        }

        // Should never get here, but guarantee *something* unique.
        return base + System.currentTimeMillis();
    }

    /**
     * Lowercases, strips anything that isn't a letter/digit/underscore,
     * and takes just the part before an "@" if an email slipped in.
     */
    private String sanitize(String raw) {
        if (raw == null) {
            return "";
        }
        String beforeAt = raw.contains("@") ? raw.substring(0, raw.indexOf('@')) : raw;
        return beforeAt
                .toLowerCase()
                .replaceAll("[^a-z0-9_]", "");
    }
}