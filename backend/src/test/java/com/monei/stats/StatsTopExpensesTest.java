package com.monei.stats;

import static org.assertj.core.api.Assertions.assertThat;

import com.monei.common.Currency;
import com.monei.common.period.PeriodResolver;
import com.monei.stats.dto.TopExpensesResponse;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class StatsTopExpensesTest {

    private final PeriodResolver periodResolver =
            new PeriodResolver(Clock.fixed(Instant.parse("2026-12-06T15:00:00Z"), ZoneOffset.UTC));

    @Test
    void buildsEmptyAndFewerThanFiveAndCapsAtFivePreservingOrderAndScale() {
        StatsService statsService = new StatsService(periodResolver, null);

        TopExpensesResponse empty = statsService.buildTopExpenses(null, List.of());
        assertThat(empty.topTransactions()).isEmpty();
        assertThat(empty.topCategories()).isEmpty();

        List<TopExpenseTransactionRow> txRows = new ArrayList<>();
        List<TopCategoryExpenseRow> catRows = new ArrayList<>();
        for (int i = 1; i <= 7; i++) {
            txRows.add(new TopExpenseTransactionRow(
                    100L - i,
                    new BigDecimal(70000 - i * 5000),
                    Currency.COP,
                    LocalDate.of(2026, 12, i),
                    "Nota " + i,
                    (long) i,
                    "Cat " + i,
                    "#F97316",
                    "utensils",
                    null,
                    10L,
                    "Efectivo"));
            catRows.add(new TopCategoryExpenseRow(
                    (long) i,
                    "Cat " + i,
                    "#3B82F6",
                    "car",
                    new BigDecimal(200000 - i * 10000),
                    i));
        }

        TopExpensesResponse capped = statsService.buildTopExpenses(txRows, catRows);
        assertThat(capped.topTransactions()).hasSize(5);
        assertThat(capped.topTransactions().get(0).id()).isEqualTo(99L);
        assertThat(capped.topTransactions().get(0).amount()).isEqualByComparingTo("65000.00");
        assertThat(capped.topTransactions().get(0).amount().scale()).isEqualTo(2);
        assertThat(capped.topTransactions().get(4).id()).isEqualTo(95L);

        assertThat(capped.topCategories()).hasSize(5);
        assertThat(capped.topCategories().get(0).categoryId()).isEqualTo(1L);
        assertThat(capped.topCategories().get(0).amount()).isEqualByComparingTo("190000.00");
        assertThat(capped.topCategories().get(0).amount().scale()).isEqualTo(2);
        assertThat(capped.topCategories().get(4).categoryId()).isEqualTo(5L);

        TopExpensesResponse partial = statsService.buildTopExpenses(txRows.subList(0, 2), catRows.subList(0, 3));
        assertThat(partial.topTransactions()).hasSize(2);
        assertThat(partial.topCategories()).hasSize(3);
    }

    @Test
    void queriesRepositoryWithResolvedMonthBoundsUserIdCurrencyAndLimitFive() {
        List<Object[]> capturedCalls = new ArrayList<>();
        StatsRepository fakeRepository = new StatsRepository(null) {
            @Override
            public List<TopExpenseTransactionRow> findTopExpenseTransactionsForPeriod(
                    Long userId, LocalDate periodStart, LocalDate periodEnd, Currency currency, int limit) {
                capturedCalls.add(new Object[] {"tx", userId, periodStart, periodEnd, currency, limit});
                return List.of();
            }

            @Override
            public List<TopCategoryExpenseRow> findTopExpenseCategoriesForPeriod(
                    Long userId, LocalDate periodStart, LocalDate periodEnd, Currency currency, int limit) {
                capturedCalls.add(new Object[] {"cat", userId, periodStart, periodEnd, currency, limit});
                return List.of();
            }
        };

        StatsService statsService = new StatsService(periodResolver, fakeRepository);

        TopExpensesResponse defaultMonth = statsService.getTopExpenses(9L, null);
        assertThat(defaultMonth.topTransactions()).isEmpty();
        assertThat(defaultMonth.topCategories()).isEmpty();

        TopExpensesResponse explicitMonth = statsService.getTopExpenses(9L, YearMonth.of(2026, 2));
        assertThat(explicitMonth.topTransactions()).isEmpty();
        assertThat(explicitMonth.topCategories()).isEmpty();

        assertThat(capturedCalls).hasSize(4);
        assertThat(capturedCalls.get(0)).containsExactly(
                "tx", 9L, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31), Currency.COP, 5);
        assertThat(capturedCalls.get(1)).containsExactly(
                "cat", 9L, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31), Currency.COP, 5);
        assertThat(capturedCalls.get(2)).containsExactly(
                "tx", 9L, LocalDate.of(2026, 2, 1), LocalDate.of(2026, 2, 28), Currency.COP, 5);
        assertThat(capturedCalls.get(3)).containsExactly(
                "cat", 9L, LocalDate.of(2026, 2, 1), LocalDate.of(2026, 2, 28), Currency.COP, 5);
    }
}
