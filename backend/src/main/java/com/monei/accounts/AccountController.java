package com.monei.accounts;

import com.monei.accounts.dto.AccountResponse;
import com.monei.accounts.dto.AccountWithBalanceResponse;
import com.monei.accounts.dto.AccountsListResponse;
import com.monei.accounts.dto.CreateAccountRequest;
import com.monei.accounts.dto.DeleteAccountResponse;
import com.monei.accounts.dto.UpdateAccountRequest;
import com.monei.auth.CurrentUserProvider;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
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

    @GetMapping
    public ResponseEntity<AccountsListResponse> listAccounts(
            @RequestParam(name = "includeArchived", defaultValue = "false") boolean includeArchived) {
        Long userId = currentUserProvider.requireUserId();
        return ResponseEntity.ok(accountService.listAccounts(userId, includeArchived));
    }

    @PostMapping
    public ResponseEntity<AccountResponse> createAccount(@Valid @RequestBody CreateAccountRequest request) {
        Long userId = currentUserProvider.requireUserId();
        AccountResponse created = accountService.createAccount(userId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PatchMapping("/{id}")
    public ResponseEntity<AccountWithBalanceResponse> updateAccount(
            @PathVariable Long id,
            @RequestBody UpdateAccountRequest request) {
        Long userId = currentUserProvider.requireUserId();
        return ResponseEntity.ok(accountService.updateAccount(userId, id, request));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<DeleteAccountResponse> deleteAccount(@PathVariable Long id) {
        Long userId = currentUserProvider.requireUserId();
        return accountService.deleteOrArchiveAccount(userId, id)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping("/{id}/unarchive")
    public ResponseEntity<AccountWithBalanceResponse> unarchiveAccount(@PathVariable Long id) {
        Long userId = currentUserProvider.requireUserId();
        return ResponseEntity.ok(accountService.unarchiveAccount(userId, id));
    }

    @PostMapping("/{id}/default")
    public ResponseEntity<AccountWithBalanceResponse> setDefaultAccount(@PathVariable Long id) {
        Long userId = currentUserProvider.requireUserId();
        return ResponseEntity.ok(accountService.setDefaultAccount(userId, id));
    }
}
