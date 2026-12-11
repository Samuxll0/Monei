package com.monei.nlp;

import com.monei.accounts.Account;
import com.monei.accounts.AccountType;
import java.util.Objects;

/**
 * Vista liviana de una cuenta financiera del usuario para mantener el parser desacoplado de JPA.
 */
public record AccountCandidate(
        Long id,
        String name,
        AccountType type,
        boolean isDefault,
        boolean archived
) {
    public AccountCandidate {
        Objects.requireNonNull(name, "name no puede ser nulo");
        Objects.requireNonNull(type, "type no puede ser nulo");
    }

    public static AccountCandidate from(Account account) {
        Objects.requireNonNull(account, "account no puede ser nulo");
        return new AccountCandidate(
                account.getId(),
                account.getName(),
                account.getType(),
                account.isDefault(),
                account.isArchived());
    }
}
