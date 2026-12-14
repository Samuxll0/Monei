package com.monei.whatsapp;

import static org.assertj.core.api.Assertions.assertThat;

import com.monei.accounts.AccountType;
import com.monei.accounts.dto.AccountSummaryResponse;
import com.monei.accounts.dto.AccountWithBalanceResponse;
import com.monei.accounts.dto.AccountsListResponse;
import com.monei.common.Currency;
import com.monei.nlp.ParseAssumptionCode;
import com.monei.nlp.ParseWarning;
import com.monei.stats.dto.MonthlySummaryResponse;
import com.monei.transactions.TransactionSource;
import com.monei.transactions.TransactionType;
import com.monei.transactions.dto.TransactionResponse;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class ReplyFormatterTest {

    private final ReplyFormatter formatter = new ReplyFormatter();

    @Test
    void formateaGastoConSuposicionesSaldoYPistaParaDeshacerEnCop() {
        TransactionResponse tx = new TransactionResponse(
                1L,
                TransactionType.EXPENSE,
                10L,
                "Efectivo",
                new BigDecimal("80000.00"),
                null,
                null,
                null,
                20L,
                "Otros",
                "#64748B",
                "ellipsis",
                new BigDecimal("20000.00"),
                Currency.COP,
                LocalDate.of(2026, 12, 3),
                "compra rara",
                TransactionSource.WHATSAPP,
                List.of(),
                Instant.parse("2026-12-03T15:00:00Z"));

        List<ParseWarning> warnings = List.of(
                new ParseWarning(ParseAssumptionCode.TYPE_ASSUMED_EXPENSE, "Asumí gasto"),
                new ParseWarning(ParseAssumptionCode.CATEGORY_FALLBACK_OTHER, "Usé Otros"),
                new ParseWarning(ParseAssumptionCode.ACCOUNT_ASSUMED_DEFAULT, "Cuenta predeterminada"),
                new ParseWarning(ParseAssumptionCode.DATE_ASSUMED_TODAY, "Fecha de hoy"));

        String reply = formatter.formatConfirmation(tx, warnings, Currency.COP, "DD/MM/YYYY");

        assertThat(reply.split("\n")).containsExactly(
                "✅ Gasto guardado: $20.000 · Otros · Efectivo · 03/12/2026. Saldo de Efectivo: $80.000.",
                "Asumí que es un gasto · No reconocí la categoría, usé Otros · Usé tu cuenta predeterminada · Usé la fecha de hoy.",
                "Escribe \"borrar último\" si fue un error.");
    }

    @Test
    void formateaIngresoSinSuposicionesOmitiendoSegundaLinea() {
        TransactionResponse tx = new TransactionResponse(
                2L,
                TransactionType.INCOME,
                11L,
                "Nequi",
                new BigDecimal("1500000.00"),
                null,
                null,
                null,
                21L,
                "Salario",
                "#10B981",
                "briefcase",
                new BigDecimal("1500000.00"),
                Currency.COP,
                LocalDate.of(2026, 12, 13),
                "salario",
                TransactionSource.WHATSAPP,
                List.of(),
                Instant.parse("2026-12-13T15:00:00Z"));

        String reply = formatter.formatConfirmation(tx, List.of(), Currency.COP, "DD/MM/YYYY");

        assertThat(reply.split("\n")).containsExactly(
                "✅ Ingreso guardado: $1.500.000 · Salario · Nequi · 13/12/2026. Saldo de Nequi: $1.500.000.",
                "Escribe \"borrar último\" si fue un error.");
    }

    @Test
    void incluyeAvisosDeAmbiguedadDeTipoYCuenta() {
        TransactionResponse tx = new TransactionResponse(
                3L,
                TransactionType.EXPENSE,
                10L,
                "Efectivo",
                new BigDecimal("-5000.00"),
                null,
                null,
                null,
                22L,
                "Comida",
                "#F97316",
                "utensils",
                new BigDecimal("15000.50"),
                Currency.COP,
                LocalDate.of(2026, 12, 13),
                "almuerzo",
                TransactionSource.WHATSAPP,
                List.of(),
                Instant.parse("2026-12-13T15:00:00Z"));

        List<ParseWarning> warnings = List.of(
                new ParseWarning(ParseAssumptionCode.TYPE_AMBIGUOUS, "Tipo ambiguo"),
                new ParseWarning(ParseAssumptionCode.ACCOUNT_AMBIGUOUS_DEFAULT_USED, "Cuenta ambigua"));

        String reply = formatter.formatConfirmation(tx, warnings, Currency.COP, "DD/MM/YYYY");

        assertThat(reply.split("\n")).containsExactly(
                "✅ Gasto guardado: $15.000,50 · Comida · Efectivo · 13/12/2026. Saldo de Efectivo: -$5.000.",
                "Mencionaste gasto e ingreso, usé el primero · Había varias cuentas posibles, usé tu cuenta predeterminada.",
                "Escribe \"borrar último\" si fue un error.");
    }

    @Test
    void respetaFormatoDeMonedaUsdYEurYFechasDelUsuario() {
        TransactionResponse usdTx = new TransactionResponse(
                4L,
                TransactionType.EXPENSE,
                12L,
                "Tarjeta",
                new BigDecimal("1250.50"),
                null,
                null,
                null,
                22L,
                "Comida",
                "#F97316",
                "utensils",
                new BigDecimal("20.00"),
                Currency.COP,
                LocalDate.of(2026, 12, 5),
                "almuerzo",
                TransactionSource.WHATSAPP,
                List.of(),
                Instant.parse("2026-12-05T15:00:00Z"));

        String usdReply = formatter.formatConfirmation(usdTx, List.of(), Currency.USD, "MM/DD/YYYY");
        assertThat(usdReply.split("\n")[0])
                .isEqualTo("✅ Gasto guardado: US$20.00 · Comida · Tarjeta · 12/05/2026. Saldo de Tarjeta: US$1,250.50.");

        String eurReply = formatter.formatConfirmation(usdTx, List.of(), Currency.EUR, "YYYY-MM-DD");
        assertThat(eurReply.split("\n")[0])
                .isEqualTo("✅ Gasto guardado: €20,00 · Comida · Tarjeta · 2026-12-05. Saldo de Tarjeta: €1.250,50.");
    }

    @Test
    void formateaConfirmacionDeBorradoEnCopUsdYEurConFormatoDeFechaDelUsuario() {
        TransactionResponse expenseCop = new TransactionResponse(
                5L,
                TransactionType.EXPENSE,
                10L,
                "Efectivo",
                new BigDecimal("100000.00"),
                null,
                null,
                null,
                22L,
                "Comida",
                "#F97316",
                "utensils",
                new BigDecimal("20000.00"),
                Currency.COP,
                LocalDate.of(2026, 12, 3),
                "almuerzo",
                TransactionSource.WHATSAPP,
                List.of(),
                Instant.parse("2026-12-03T15:00:00Z"));

        assertThat(formatter.formatUndoConfirmation(expenseCop, Currency.COP, "DD/MM/YYYY"))
                .isEqualTo("🗑️ Borré: Gasto $20.000 · Comida · 03/12/2026.");
        assertThat(formatter.formatUndoConfirmation(expenseCop, Currency.USD, "MM/DD/YYYY"))
                .isEqualTo("🗑️ Borré: Gasto US$20,000.00 · Comida · 12/03/2026.");
        assertThat(formatter.formatUndoConfirmation(expenseCop, Currency.EUR, "YYYY-MM-DD"))
                .isEqualTo("🗑️ Borré: Gasto €20.000,00 · Comida · 2026-12-03.");
    }

    @Test
    void formateaConsultasDeResumenMensualYSaldosConFormatoDelUsuario() {
        MonthlySummaryResponse summary = MonthlySummaryResponse.of(
                LocalDate.of(2026, 12, 1),
                LocalDate.of(2026, 12, 31),
                new BigDecimal("2000000.00"),
                new BigDecimal("850000.00"),
                Currency.COP);

        assertThat(formatter.formatMonthlySummary(summary, Currency.COP))
                .isEqualTo("📅 Diciembre: ingresos $2.000.000 · gastos $850.000 · balance $1.150.000.");

        AccountWithBalanceResponse cash = new AccountWithBalanceResponse(
                1L,
                "Efectivo",
                AccountType.CASH,
                Currency.COP,
                BigDecimal.ZERO,
                new BigDecimal("100000.00"),
                false,
                true,
                true,
                Instant.parse("2026-12-01T10:00:00Z"),
                Instant.parse("2026-12-01T10:00:00Z"));
        AccountWithBalanceResponse nequi = new AccountWithBalanceResponse(
                2L,
                "Nequi",
                AccountType.DIGITAL_WALLET,
                Currency.COP,
                BigDecimal.ZERO,
                new BigDecimal("50000.00"),
                false,
                false,
                false,
                Instant.parse("2026-12-01T10:00:00Z"),
                Instant.parse("2026-12-01T10:00:00Z"));

        AccountsListResponse populated = new AccountsListResponse(
                List.of(cash, nequi),
                new AccountSummaryResponse(new BigDecimal("150000.00"), Currency.COP, false, null));

        assertThat(formatter.formatAllBalances(populated, Currency.COP))
                .isEqualTo("💰 Saldos:\n• Efectivo: $100.000\n• Nequi: $50.000\nTotal: $150.000.");
        assertThat(formatter.formatSingleAccountBalance(nequi, Currency.COP))
                .isEqualTo("💰 Saldo de Nequi: $50.000.");
        assertThat(formatter.formatAccountNotFound("Daviplata", List.of(cash, nequi)))
                .isEqualTo("No encontré una cuenta activa llamada «Daviplata». Tus cuentas activas son: Efectivo, Nequi.");

        AccountsListResponse empty = new AccountsListResponse(
                List.of(),
                new AccountSummaryResponse(BigDecimal.ZERO, Currency.COP, false, null));
        assertThat(formatter.formatAllBalances(empty, Currency.COP))
                .contains("Aún no tienes cuentas activas");
    }
}
