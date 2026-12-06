package com.websprint.backend.Controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.websprint.backend.Repository.MyAppUserRepository;
import com.websprint.backend.Security.AppUserDetails;
import com.websprint.backend.Service.AccountService;
import com.websprint.backend.Service.MyAppUserService;

@RestController
@RequestMapping("/api/account")
public class AccountController {

    public record ConfirmRequest(String confirmation) { }

    private final AccountService accountService;
    private final MyAppUserRepository userRepository;
    private final MyAppUserService userService;

    public AccountController(AccountService accountService,
                             MyAppUserRepository userRepository,
                             MyAppUserService userService) {
        this.accountService = accountService;
        this.userRepository = userRepository;
        this.userService = userService;
    }

    @PostMapping("/delete")
    public ResponseEntity<Void> deleteAccount(@RequestBody ConfirmRequest body, Authentication auth) {
        if (body == null || !"DELETE".equals(body.confirmation())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Type DELETE to confirm");
        }
        Long userId = (auth.getPrincipal() instanceof AppUserDetails details)
                ? details.getId()
                : userRepository.findByEmail(auth.getName())
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED))
                        .getId();
        accountService.deleteAccount(userId);
        // Stop accepting this account's token immediately, not a minute from now.
        userService.evictCachedUser(auth.getName());
        return ResponseEntity.noContent().build();
    }
}