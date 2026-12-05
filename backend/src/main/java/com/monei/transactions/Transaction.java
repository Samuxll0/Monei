package com.monei.transactions;

import com.monei.accounts.Account;
import com.monei.categories.Category;
import com.monei.common.Currency;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Entidad mínima de movimiento creada en V1.
 */
@Entity
@Table(name = "transactions")
public class Transaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", columnDefinition = "BIGINT UNSIGNED")
    private Long id;

    @Column(name = "user_id", nullable = false, columnDefinition = "BIGINT UNSIGNED")
    private Long userId;

    @Column(name = "account_id", nullable = false, columnDefinition = "BIGINT UNSIGNED")
    private Long accountId;

    @Column(name = "category_id", columnDefinition = "BIGINT UNSIGNED")
    private Long categoryId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "account_id", insertable = false, updatable = false)
    private Account account;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "to_account_id", insertable = false, updatable = false)
    private Account toAccount;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id", insertable = false, updatable = false)
    private Category category;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "type", nullable = false, length = 20)
    private TransactionType type = TransactionType.EXPENSE;

    @Column(name = "to_account_id", columnDefinition = "BIGINT UNSIGNED")
    private Long toAccountId;

    @Column(name = "amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "currency", nullable = false, length = 3, columnDefinition = "CHAR(3)")
    private Currency currency = Currency.COP;

    @Column(name = "occurred_on", nullable = false)
    private LocalDate occurredOn;

    @Column(name = "note", length = 255)
    private String note;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "source", nullable = false, length = 20)
    private TransactionSource source = TransactionSource.APP;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Transaction() {
    }

    public Transaction(Long userId, Long accountId, BigDecimal amount, Currency currency, LocalDate occurredOn) {
        this(userId, accountId, null, TransactionType.EXPENSE, null, amount, currency, occurredOn, null,
                TransactionSource.APP);
    }

    public Transaction(
            Long userId,
            Long accountId,
            Long categoryId,
            TransactionType type,
            Long toAccountId,
            BigDecimal amount,
            Currency currency,
            LocalDate occurredOn,
            String note,
            TransactionSource source) {
        this.userId = userId;
        this.accountId = accountId;
        this.categoryId = categoryId;
        this.type = type;
        this.toAccountId = toAccountId;
        this.amount = amount;
        this.currency = currency;
        this.occurredOn = occurredOn;
        this.note = note;
        this.source = source;
    }

    public Long getCategoryId() {
        return categoryId;
    }

    public TransactionType getType() {
        return type;
    }

    public Long getToAccountId() {
        return toAccountId;
    }

    public String getNote() {
        return note;
    }

    public TransactionSource getSource() {
        return source;
    }

    public void update(
            Long accountId,
            Long categoryId,
            TransactionType type,
            Long toAccountId,
            BigDecimal amount,
            Currency currency,
            LocalDate occurredOn,
            String note) {
        this.accountId = accountId;
        this.categoryId = categoryId;
        this.type = type;
        this.toAccountId = toAccountId;
        this.amount = amount;
        this.currency = currency;
        this.occurredOn = occurredOn;
        this.note = note;
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public Long getAccountId() {
        return accountId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public Currency getCurrency() {
        return currency;
    }

    public LocalDate getOccurredOn() {
        return occurredOn;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Account getAccount() {
        return account;
    }

    public Account getToAccount() {
        return toAccount;
    }

    public Category getCategory() {
        return category;
    }
}
