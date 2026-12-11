package com.monei.nlp;

import java.util.List;
import java.util.Objects;

/**
 * Resultado de detección de cuenta financiera del movimiento.
 */
public record DetectedAccount(
        AccountCandidate account,
        boolean assumedDefault,
        boolean ambiguous,
        AccountDetectionStatus status,
        List<AccountCandidate> candidates,
        String errorMessage
) {
    public DetectedAccount {
        Objects.requireNonNull(status, "status no puede ser nulo");
        candidates = candidates == null ? List.of() : List.copyOf(candidates);
    }

    public boolean isResolved() {
        return status == AccountDetectionStatus.MATCHED && account != null;
    }

    public static DetectedAccount matched(AccountCandidate account) {
        Objects.requireNonNull(account, "account no puede ser nulo");
        return new DetectedAccount(
                account, false, false, AccountDetectionStatus.MATCHED, List.of(account), null);
    }

    public static DetectedAccount assumedDefault(AccountCandidate account) {
        Objects.requireNonNull(account, "account no puede ser nulo");
        return new DetectedAccount(
                account, true, false, AccountDetectionStatus.MATCHED, List.of(account), null);
    }

    public static DetectedAccount matchedAmbiguousWithDefault(
            AccountCandidate defaultAccount, List<AccountCandidate> candidates) {
        Objects.requireNonNull(defaultAccount, "defaultAccount no puede ser nulo");
        return new DetectedAccount(
                defaultAccount, true, true, AccountDetectionStatus.MATCHED, candidates, null);
    }

    public static DetectedAccount ambiguous(List<AccountCandidate> candidates, String errorMessage) {
        return new DetectedAccount(
                null, false, true, AccountDetectionStatus.AMBIGUOUS, candidates, errorMessage);
    }

    public static DetectedAccount notFound(String errorMessage) {
        return new DetectedAccount(
                null, false, false, AccountDetectionStatus.NOT_FOUND, List.of(), errorMessage);
    }

    public static DetectedAccount noActiveAccounts(String errorMessage) {
        return new DetectedAccount(
                null, false, false, AccountDetectionStatus.NO_ACTIVE_ACCOUNTS, List.of(), errorMessage);
    }
}
