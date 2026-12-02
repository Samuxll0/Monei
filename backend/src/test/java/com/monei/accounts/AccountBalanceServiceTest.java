package com.monei.accounts;

import static org.assertj.core.api.Assertions.assertThat;

import com.monei.accounts.dto.AccountSummaryResponse;
import com.monei.common.Currency;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class AccountBalanceServiceTest {

    private final AccountBalanceService emptyProviderService =
            new AccountBalanceService(userId -> Map.of());

    @Test
    void calculatesOfficialFormulaWithBigDecimalPrecisionAndZeroPointTenPlusZeroPointTwenty() {
        AccountMovementTotals totals = new AccountMovementTotals(
                new BigDecimal("0.20"),
                new BigDecimal("0.05"),
                new BigDecimal("0.15"),
                new BigDecimal("0.10"));

        // 0.10 + 0.20 - 0.05 + 0.15 - 0.10 = 0.30 exacto sin error binario.
        BigDecimal balance = emptyProviderService.calculateBalance(new BigDecimal("0.10"), totals);
        assertThat(balance).isEqualByComparingTo("0.30");
        assertThat(balance.scale()).isEqualTo(2);

        // 0.10 + 0.20 directo con movimientos.
        BigDecimal simpleSum = emptyProviderService.calculateBalance(
                new BigDecimal("0.10"),
                new AccountMovementTotals(new BigDecimal("0.20"), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO));
        assertThat(simpleSum).isEqualByComparingTo("0.30");
    }

    @Test
    void calculatesNegativeBalanceCorrectlyWhenExpensesAndOutgoingTransfersExceedInitialAndIncome() {
        AccountMovementTotals totals = new AccountMovementTotals(
                new BigDecimal("100.00"),
                new BigDecimal("350.50"),
                new BigDecimal("20.00"),
                new BigDecimal("50.00"));

        BigDecimal balance = emptyProviderService.calculateBalance(new BigDecimal("80.25"), totals);
        // 80.25 + 100.00 - 350.50 + 20.00 - 50.00 = -200.25
        assertThat(balance).isEqualByComparingTo("-200.25");
    }

    @Test
    void calculatesBalancesForMultipleAccountsUsingProviderTotals() {
        Account cash = accountWithId(1L, 10L, "Efectivo", Currency.COP, "1000.00", false);
        Account bank = accountWithId(2L, 10L, "Banco", Currency.COP, "5000.00", false);

        AccountBalanceService service = new AccountBalanceService(userId -> Map.of(
                1L, new AccountMovementTotals(
                        new BigDecimal("250.00"),
                        new BigDecimal("100.00"),
                        BigDecimal.ZERO,
                        new BigDecimal("50.00")),
                2L, new AccountMovementTotals(
                        BigDecimal.ZERO,
                        new BigDecimal("300.00"),
                        new BigDecimal("50.00"),
                        BigDecimal.ZERO)));

        Map<Long, BigDecimal> balances = service.calculateBalancesByAccountId(10L, List.of(cash, bank));
        assertThat(balances.get(1L)).isEqualByComparingTo("1100.00");
        assertThat(balances.get(2L)).isEqualByComparingTo("4750.00");
    }

    @Test
    void summarySumsOnlyActiveMainCurrencyAccountsAndWarnsOnMultipleCurrencies() {
        Account activeCop = accountWithId(1L, 10L, "Efectivo", Currency.COP, "0.10", false);
        Account activeCop2 = accountWithId(2L, 10L, "Banco", Currency.COP, "0.20", false);
        Account archivedCop = accountWithId(3L, 10L, "Vieja", Currency.COP, "99999.00", true);
        Account activeUsd = accountWithId(4L, 10L, "Cuenta USD", Currency.USD, "50.00", false);

        Map<Long, BigDecimal> balances = Map.of(
                1L, new BigDecimal("0.10"),
                2L, new BigDecimal("0.20"),
                3L, new BigDecimal("99999.00"),
                4L, new BigDecimal("50.00"));

        AccountSummaryResponse summary = emptyProviderService.calculateSummary(
                List.of(activeCop, activeCop2, archivedCop, activeUsd),
                balances,
                Currency.COP);

        assertThat(summary.totalBalance()).isEqualByComparingTo("0.30");
        assertThat(summary.currency()).isEqualTo(Currency.COP);
        assertThat(summary.hasMultipleCurrencies()).isTrue();
        assertThat(summary.warning()).contains("COP").contains("sin conversión");

        AccountSummaryResponse emptySummary = emptyProviderService.calculateSummary(List.of(), Map.of(), Currency.COP);
        assertThat(emptySummary.totalBalance()).isEqualByComparingTo("0.00");
        assertThat(emptySummary.hasMultipleCurrencies()).isFalse();
        assertThat(emptySummary.warning()).isNull();
    }

    private static Account accountWithId(
            Long id,
            Long userId,
            String name,
            Currency currency,
            String initialBalance,
            boolean archived) {
        Account account = new Account(
                userId,
                name,
                AccountType.CASH,
                currency,
                new BigDecimal(initialBalance),
                false);
        ReflectionTestUtils.setField(account, "id", id);
        ReflectionTestUtils.setField(account, "archived", archived);
        return account;
    }
}
