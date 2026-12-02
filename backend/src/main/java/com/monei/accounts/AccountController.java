package com.monei.accounts;

import com.monei.accounts.dto.AccountResponse;
import com.monei.accounts.dto.CreateAccountRequest;
import com.monei.auth.CurrentUserProvider;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoints privados para gestionar cuentas financieras del usuario autenticado.
 */
@RestController
@RequestMapping("/api/v1/accounts")
public class AccountController {

    private final AccountService accountService;
    private final CurrentUserProvider currentUserProvider;

    public AccountController(AccountService accountService, CurrentUserProvider currentUserProvider) {
        this.accountService = accountService;
        this.currentUserProvider = currentUserProvider;
    }

    @PostMapping
    public ResponseEntity<AccountResponse> createAccount(@Valid @RequestBody CreateAccountRequest request) {
        Long userId = currentUserProvider.requireUserId();
        AccountResponse created = accountService.createAccount(userId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }
}
