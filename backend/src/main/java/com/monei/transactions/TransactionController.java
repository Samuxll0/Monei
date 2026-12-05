package com.monei.transactions;

import com.monei.auth.CurrentUserProvider;
import com.monei.common.error.ApiException;
import com.monei.transactions.dto.CreateTransactionRequest;
import com.monei.transactions.dto.PagedTransactionsResponse;
import com.monei.transactions.dto.TransactionResponse;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoints privados para registrar y consultar movimientos del usuario autenticado.
 */
@RestController
@RequestMapping("/api/v1/transactions")
public class TransactionController {

    private static final Pattern STRICT_FILTER_AMOUNT_PATTERN = Pattern.compile("^\\d+(?:\\.\\d{1,2})?$");

    private final TransactionService transactionService;
    private final CurrentUserProvider currentUserProvider;

    public TransactionController(
            TransactionService transactionService, CurrentUserProvider currentUserProvider) {
        this.transactionService = transactionService;
        this.currentUserProvider = currentUserProvider;
    }

    @PostMapping
    public ResponseEntity<TransactionResponse> createTransaction(
            @Valid @RequestBody(required = false) CreateTransactionRequest request) {
        Long userId = currentUserProvider.requireUserId();
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(transactionService.createTransaction(userId, request));
    }

    @GetMapping
    public ResponseEntity<PagedTransactionsResponse> listTransactions(
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size,
            @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(name = "categoryIds", required = false) List<Long> categoryIds,
            @RequestParam(name = "accountIds", required = false) List<Long> accountIds,
            @RequestParam(name = "type", required = false) TransactionType type,
            @RequestParam(name = "minAmount", required = false) String minAmount,
            @RequestParam(name = "maxAmount", required = false) String maxAmount,
            @RequestParam(name = "q", required = false) String q) {
        Long userId = currentUserProvider.requireUserId();
        TransactionFilter filter = new TransactionFilter(
                from,
                to,
                categoryIds,
                accountIds,
                type,
                parseOptionalAmount(minAmount, "minAmount"),
                parseOptionalAmount(maxAmount, "maxAmount"),
                q);
        return ResponseEntity.ok(transactionService.listTransactions(userId, page, size, filter));
    }

    @GetMapping("/{id}")
    public ResponseEntity<TransactionResponse> getTransaction(@PathVariable Long id) {
        Long userId = currentUserProvider.requireUserId();
        return ResponseEntity.ok(transactionService.getTransactionById(userId, id));
    }

    @PutMapping("/{id}")
    public ResponseEntity<TransactionResponse> updateTransaction(
            @PathVariable Long id,
            @Valid @RequestBody(required = false) CreateTransactionRequest request) {
        Long userId = currentUserProvider.requireUserId();
        return ResponseEntity.ok(transactionService.updateTransaction(userId, id, request));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteTransaction(@PathVariable Long id) {
        Long userId = currentUserProvider.requireUserId();
        transactionService.deleteTransaction(userId, id);
        return ResponseEntity.noContent().build();
    }

    private BigDecimal parseOptionalAmount(String raw, String fieldName) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        if (!STRICT_FILTER_AMOUNT_PATTERN.matcher(trimmed).matches()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "Revisa los filtros de monto.",
                    List.of(fieldName
                            + ": Ingresa un monto válido de máximo 2 decimales, sin signos negativos ni notación científica."));
        }
        return new BigDecimal(trimmed);
    }
}
