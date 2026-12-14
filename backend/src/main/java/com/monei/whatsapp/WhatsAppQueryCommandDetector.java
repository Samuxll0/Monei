package com.monei.whatsapp;

import com.monei.nlp.TextNormalizer;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Reconoce comandos breves de consulta de solo lectura enviados por WhatsApp a partir de listas
 * editables y texto normalizado (sin tildes, mayúsculas ni puntuación periférica).
 */
@Component
public class WhatsAppQueryCommandDetector {

    public static final List<String> DEFAULT_MONTHLY_COMMANDS = List.of(
            "cuanto llevo este mes",
            "resumen",
            "mes");

    public static final List<String> DEFAULT_ALL_BALANCE_COMMANDS = List.of(
            "saldo",
            "saldos");

    private static final List<String> ACCOUNT_BALANCE_PREFIXES = List.of(
            "saldo de ",
            "saldos de ",
            "saldo ");

    private static final Pattern EDGE_PUNCTUATION_PATTERN =
            Pattern.compile("^[\\p{Punct}¡¿]+|[\\p{Punct}¡¿]+$");

    private final Set<String> monthlyCommands;
    private final Set<String> allBalanceCommands;

    public sealed interface QueryCommand
            permits QueryCommand.MonthlySummary, QueryCommand.AllBalances, QueryCommand.AccountBalance {
        record MonthlySummary() implements QueryCommand {}

        record AllBalances() implements QueryCommand {}

        record AccountBalance(String accountQuery) implements QueryCommand {}
    }

    @Autowired
    public WhatsAppQueryCommandDetector() {
        this(DEFAULT_MONTHLY_COMMANDS, DEFAULT_ALL_BALANCE_COMMANDS);
    }

    public WhatsAppQueryCommandDetector(
            List<String> monthlyCommands,
            List<String> allBalanceCommands) {
        Objects.requireNonNull(monthlyCommands, "monthlyCommands no puede ser nulo");
        Objects.requireNonNull(allBalanceCommands, "allBalanceCommands no puede ser nulo");
        this.monthlyCommands = normalizeSet(monthlyCommands);
        this.allBalanceCommands = normalizeSet(allBalanceCommands);
    }

    public Optional<QueryCommand> detect(String rawText) {
        String normalized = normalizeCandidate(rawText);
        if (normalized.isEmpty()) {
            return Optional.empty();
        }
        if (monthlyCommands.contains(normalized)) {
            return Optional.of(new QueryCommand.MonthlySummary());
        }
        if (allBalanceCommands.contains(normalized)) {
            return Optional.of(new QueryCommand.AllBalances());
        }
        for (String prefix : ACCOUNT_BALANCE_PREFIXES) {
            if (normalized.startsWith(prefix)) {
                String accountQuery = normalized.substring(prefix.length()).trim();
                if (!accountQuery.isEmpty()) {
                    return Optional.of(new QueryCommand.AccountBalance(accountQuery));
                }
            }
        }
        return Optional.empty();
    }

    private static Set<String> normalizeSet(List<String> commands) {
        return commands.stream()
                .map(WhatsAppQueryCommandDetector::normalizeCandidate)
                .filter(value -> !value.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }

    private static String normalizeCandidate(String rawText) {
        String normalized = TextNormalizer.normalize(rawText);
        if (normalized.isEmpty()) {
            return "";
        }
        String withoutPunctuation = EDGE_PUNCTUATION_PATTERN.matcher(normalized).replaceAll("").trim();
        return TextNormalizer.normalize(withoutPunctuation);
    }
}
