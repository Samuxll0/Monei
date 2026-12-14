package com.monei.whatsapp;

import com.monei.accounts.dto.AccountWithBalanceResponse;
import com.monei.accounts.dto.AccountsListResponse;
import com.monei.common.Currency;
import com.monei.nlp.ParseAssumptionCode;
import com.monei.nlp.ParseWarning;
import com.monei.stats.dto.MonthlySummaryResponse;
import com.monei.transactions.TransactionType;
import com.monei.transactions.dto.TransactionResponse;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.Month;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Formatea la respuesta breve de confirmación en WhatsApp tras guardar un movimiento,
 * respetando moneda y fecha configuradas por el usuario e informando las suposiciones aplicadas.
 */
@Component
public class ReplyFormatter {

    private static final DateTimeFormatter DD_MM_YYYY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter MM_DD_YYYY = DateTimeFormatter.ofPattern("MM/dd/yyyy");
    private static final DateTimeFormatter YYYY_MM_DD = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final String UNDO_HINT = "Escribe \"borrar último\" si fue un error.";

    public String formatConfirmation(
            TransactionResponse transaction,
            List<ParseWarning> warnings,
            Currency displayCurrency,
            String dateFormat) {
        Currency effectiveCurrency = resolveCurrency(displayCurrency, transaction.currency());
        String typeLabel = transaction.type() == TransactionType.INCOME ? "Ingreso" : "Gasto";
        String amountText = formatMoney(transaction.amount(), effectiveCurrency);
        String categoryLabel = transaction.categoryName() != null ? transaction.categoryName() : "Otros";
        String accountLabel = transaction.accountName() != null ? transaction.accountName() : "Cuenta principal";
        String dateText = formatDate(transaction.occurredOn(), dateFormat);
        String balanceText = formatMoney(
                transaction.accountBalance() != null ? transaction.accountBalance() : BigDecimal.ZERO,
                effectiveCurrency);

        StringBuilder reply = new StringBuilder();
        reply.append("✅ ")
                .append(typeLabel)
                .append(" guardado: ")
                .append(amountText)
                .append(" · ")
                .append(categoryLabel)
                .append(" · ")
                .append(accountLabel)
                .append(" · ")
                .append(dateText)
                .append(". Saldo de ")
                .append(accountLabel)
                .append(": ")
                .append(balanceText)
                .append('.');

        String warningsLine = formatWarningsLine(warnings, categoryLabel);
        if (!warningsLine.isEmpty()) {
            reply.append('\n').append(warningsLine);
        }

        reply.append('\n').append(UNDO_HINT);
        return reply.toString();
    }

    public String formatUndoConfirmation(
            TransactionResponse deletedTransaction,
            Currency displayCurrency,
            String dateFormat) {
        Currency effectiveCurrency = resolveCurrency(displayCurrency, deletedTransaction.currency());
        String typeLabel = deletedTransaction.type() == TransactionType.INCOME ? "Ingreso" : "Gasto";
        String amountText = formatMoney(deletedTransaction.amount(), effectiveCurrency);
        String categoryLabel = deletedTransaction.categoryName() != null
                ? deletedTransaction.categoryName()
                : "Otros";
        String dateText = formatDate(deletedTransaction.occurredOn(), dateFormat);

        return "🗑️ Borré: "
                + typeLabel
                + " "
                + amountText
                + " · "
                + categoryLabel
                + " · "
                + dateText
                + ".";
    }

    public String formatMonthlySummary(MonthlySummaryResponse summary, Currency displayCurrency) {
        Currency effectiveCurrency = resolveCurrency(displayCurrency, summary.currency());
        String monthLabel = formatSpanishMonth(summary.periodStart().getMonth());
        String incomeText = formatMoney(summary.income(), effectiveCurrency);
        String expenseText = formatMoney(summary.expense(), effectiveCurrency);
        String balanceText = formatMoney(summary.balance(), effectiveCurrency);
        return "📅 "
                + monthLabel
                + ": ingresos "
                + incomeText
                + " · gastos "
                + expenseText
                + " · balance "
                + balanceText
                + ".";
    }

    public String formatAllBalances(AccountsListResponse accountsList, Currency displayCurrency) {
        List<AccountWithBalanceResponse> accounts = accountsList.accounts();
        if (accounts == null || accounts.isEmpty()) {
            return formatNoActiveAccountsMessage();
        }
        Currency effectiveSummaryCurrency = resolveCurrency(
                displayCurrency,
                accountsList.summary() != null ? accountsList.summary().currency() : Currency.COP);
        StringBuilder sb = new StringBuilder("💰 Saldos:");
        for (AccountWithBalanceResponse account : accounts) {
            Currency accountCurrency = resolveCurrency(displayCurrency, account.currency());
            sb.append('\n')
                    .append("• ")
                    .append(account.name())
                    .append(": ")
                    .append(formatMoney(account.balance(), accountCurrency));
        }
        BigDecimal totalBalance = accountsList.summary() != null
                ? accountsList.summary().totalBalance()
                : BigDecimal.ZERO;
        sb.append('\n')
                .append("Total: ")
                .append(formatMoney(totalBalance, effectiveSummaryCurrency))
                .append('.');
        return sb.toString();
    }

    public String formatSingleAccountBalance(AccountWithBalanceResponse account, Currency displayCurrency) {
        Currency accountCurrency = resolveCurrency(displayCurrency, account.currency());
        return "💰 Saldo de " + account.name() + ": " + formatMoney(account.balance(), accountCurrency) + ".";
    }

    public String formatMatchingAccountBalances(
            List<AccountWithBalanceResponse> matches,
            Currency displayCurrency) {
        StringBuilder sb = new StringBuilder("💰 Saldos encontrados:");
        for (AccountWithBalanceResponse account : matches) {
            Currency accountCurrency = resolveCurrency(displayCurrency, account.currency());
            sb.append('\n')
                    .append("• ")
                    .append(account.name())
                    .append(": ")
                    .append(formatMoney(account.balance(), accountCurrency));
        }
        sb.append('.');
        return sb.toString();
    }

    public String formatAccountNotFound(String accountQuery, List<AccountWithBalanceResponse> activeAccounts) {
        if (activeAccounts == null || activeAccounts.isEmpty()) {
            return formatNoActiveAccountsMessage();
        }
        String accountNames = String.join(
                ", ",
                activeAccounts.stream().map(AccountWithBalanceResponse::name).toList());
        return "No encontré una cuenta activa llamada «"
                + accountQuery
                + "». Tus cuentas activas son: "
                + accountNames
                + ".";
    }

    public String formatNoActiveAccountsMessage() {
        return "Aún no tienes cuentas activas. Crea tu primera cuenta en la app de Monei para consultar tu saldo.";
    }

    private static String formatSpanishMonth(Month month) {
        return switch (month) {
            case JANUARY -> "Enero";
            case FEBRUARY -> "Febrero";
            case MARCH -> "Marzo";
            case APRIL -> "Abril";
            case MAY -> "Mayo";
            case JUNE -> "Junio";
            case JULY -> "Julio";
            case AUGUST -> "Agosto";
            case SEPTEMBER -> "Septiembre";
            case OCTOBER -> "Octubre";
            case NOVEMBER -> "Noviembre";
            case DECEMBER -> "Diciembre";
        };
    }

    String formatMoney(BigDecimal rawAmount, Currency currency) {
        BigDecimal value = rawAmount == null ? BigDecimal.ZERO : rawAmount;
        boolean negative = value.signum() < 0;
        BigDecimal absolute = value.abs();

        String symbol;
        DecimalFormatSymbols symbols;
        int fractionDigits;

        switch (currency) {
            case USD -> {
                symbol = "US$";
                symbols = usSymbols();
                fractionDigits = 2;
            }
            case EUR -> {
                symbol = "€";
                symbols = spanishSymbols();
                fractionDigits = 2;
            }
            case COP -> {
                symbol = "$";
                symbols = spanishSymbols();
                fractionDigits = hasNonZeroCents(absolute) ? 2 : 0;
            }
            default -> {
                symbol = "$";
                symbols = spanishSymbols();
                fractionDigits = hasNonZeroCents(absolute) ? 2 : 0;
            }
        }

        BigDecimal scaled = absolute.setScale(fractionDigits, RoundingMode.HALF_UP);
        DecimalFormat formatter = new DecimalFormat(
                fractionDigits > 0 ? "#,##0.00" : "#,##0",
                symbols);
        formatter.setGroupingUsed(true);
        String formattedNumber = formatter.format(scaled);
        return (negative ? "-" : "") + symbol + formattedNumber;
    }

    String formatDate(LocalDate date, String dateFormat) {
        if (date == null) {
            return "";
        }
        if ("MM/DD/YYYY".equals(dateFormat)) {
            return MM_DD_YYYY.format(date);
        }
        if ("YYYY-MM-DD".equals(dateFormat)) {
            return YYYY_MM_DD.format(date);
        }
        return DD_MM_YYYY.format(date);
    }

    private static Currency resolveCurrency(Currency displayCurrency, Currency transactionCurrency) {
        if (displayCurrency != null) {
            return displayCurrency;
        }
        return transactionCurrency != null ? transactionCurrency : Currency.COP;
    }

    private static boolean hasNonZeroCents(BigDecimal positiveOrZero) {
        BigDecimal remainder = positiveOrZero.remainder(BigDecimal.ONE);
        return remainder.compareTo(BigDecimal.ZERO) != 0;
    }

    private static DecimalFormatSymbols spanishSymbols() {
        DecimalFormatSymbols symbols = new DecimalFormatSymbols(Locale.forLanguageTag("es-CO"));
        symbols.setGroupingSeparator('.');
        symbols.setDecimalSeparator(',');
        return symbols;
    }

    private static DecimalFormatSymbols usSymbols() {
        DecimalFormatSymbols symbols = new DecimalFormatSymbols(Locale.US);
        symbols.setGroupingSeparator(',');
        symbols.setDecimalSeparator('.');
        return symbols;
    }

    private static String formatWarningsLine(List<ParseWarning> warnings, String categoryLabel) {
        if (warnings == null || warnings.isEmpty()) {
            return "";
        }
        Set<String> phrases = new LinkedHashSet<>();
        for (ParseWarning warning : warnings) {
            if (warning == null || warning.code() == null) {
                continue;
            }
            phrases.add(describeAssumption(warning.code(), categoryLabel));
        }
        if (phrases.isEmpty()) {
            return "";
        }
        List<String> ordered = new ArrayList<>(phrases);
        return String.join(" · ", ordered) + ".";
    }

    private static String describeAssumption(ParseAssumptionCode code, String categoryLabel) {
        return switch (code) {
            case TYPE_ASSUMED_EXPENSE -> "Asumí que es un gasto";
            case TYPE_AMBIGUOUS -> "Mencionaste gasto e ingreso, usé el primero";
            case CATEGORY_FALLBACK_OTHER -> "No reconocí la categoría, usé " + categoryLabel;
            case ACCOUNT_ASSUMED_DEFAULT -> "Usé tu cuenta predeterminada";
            case ACCOUNT_AMBIGUOUS_DEFAULT_USED -> "Había varias cuentas posibles, usé tu cuenta predeterminada";
            case DATE_ASSUMED_TODAY -> "Usé la fecha de hoy";
        };
    }
}
