package com.monei.stats;

import static org.assertj.core.api.Assertions.assertThat;

import com.monei.common.Currency;
import com.monei.common.period.DatePeriod;
import com.monei.common.period.PeriodResolver;
import com.monei.stats.dto.MonthlyTrendItemResponse;
import com.monei.transactions.TransactionType;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class StatsMonthlyTrendTest {

    private final PeriodResolver periodResolver =
            new PeriodResolver(Clock.fixed(Instant.parse("2026-12-05T20:00:00Z"), ZoneOffset.UTC));

    @Test
    void fillsMissingMonthsWithZerosAndPreservesChronologicalOrder() {
        StatsService statsService = new StatsService(periodResolver, null);
        List<DatePeriod> periods = periodResolver.resolveLastMonths(1L, YearMonth.of(2026, 2), 6);

        Map<YearMonth, Map<TransactionType, BigDecimal>> totals = Map.of(
                YearMonth.of(2025, 9), Map.of(
                        TransactionType.INCOME, new BigDecimal("500000.00"),
                        TransactionType.EXPENSE, new BigDecimal("120000.50")),
                YearMonth.of(2025, 12), Map.of(
                        TransactionType.EXPENSE, new BigDecimal("85000.25")),
                YearMonth.of(2026, 2), Map.of(
                        TransactionType.INCOME, new BigDecimal("300000.00")));

        List<MonthlyTrendItemResponse> result = statsService.buildMonthlyTrend(periods, totals);

        assertThat(result).hasSize(6);
        assertThat(result)
                .extracting(MonthlyTrendItemResponse::month)
                .containsExactly("2025-09", "2025-10", "2025-11", "2025-12", "2026-01", "2026-02");

        assertThat(result.get(0).income()).isEqualByComparingTo("500000.00");
        assertThat(result.get(0).expense()).isEqualByComparingTo("120000.50");
        assertThat(result.get(1).income()).isEqualByComparingTo("0.00");
        assertThat(result.get(1).expense()).isEqualByComparingTo("0.00");
        assertThat(result.get(2).income()).isEqualByComparingTo("0.00");
        assertThat(result.get(2).expense()).isEqualByComparingTo("0.00");
        assertThat(result.get(3).income()).isEqualByComparingTo("0.00");
        assertThat(result.get(3).expense()).isEqualByComparingTo("85000.25");
        assertThat(result.get(4).income()).isEqualByComparingTo("0.00");
        assertThat(result.get(4).expense()).isEqualByComparingTo("0.00");
        assertThat(result.get(5).income()).isEqualByComparingTo("300000.00");
        assertThat(result.get(5).expense()).isEqualByComparingTo("0.00");
    }

    @Test
    void returnsSixZeroMonthsWhenTotalsAreEmpty() {
        StatsService statsService = new StatsService(periodResolver, null);
        List<DatePeriod> periods = periodResolver.resolveLastMonths(1L, null, 6);

        List<MonthlyTrendItemResponse> result = statsService.buildMonthlyTrend(periods, Map.of());

        assertThat(result).hasSize(6);
        assertThat(result)
                .extracting(MonthlyTrendItemResponse::month)
                .containsExactly("2026-07", "2026-08", "2026-09", "2026-10", "2026-11", "2026-12");
        assertThat(result).allSatisfy(item -> {
            assertThat(item.income()).isEqualByComparingTo("0.00");
            assertThat(item.expense()).isEqualByComparingTo("0.00");
            assertThat(item.income().scale()).isEqualTo(2);
            assertThat(item.expense().scale()).isEqualTo(2);
        });
    }

    @Test
    void queriesRepositoryOnceWithSixResolvedPeriods() {
        List<List<DatePeriod>> capturedPeriods = new ArrayList<>();
        StatsRepository fakeRepository = new StatsRepository(null) {
            @Override
            public Map<YearMonth, Map<TransactionType, BigDecimal>> sumByPeriodAndType(
                    Long userId, List<DatePeriod> periods, Currency currency) {
                assertThat(userId).isEqualTo(42L);
                assertThat(currency).isEqualTo(Currency.COP);
                capturedPeriods.add(periods);
                return Map.of();
            }
        };

        StatsService statsService = new StatsService(periodResolver, fakeRepository);
        List<MonthlyTrendItemResponse> result = statsService.getMonthlyTrend(42L, YearMonth.of(2026, 2));

        assertThat(result).hasSize(6);
        assertThat(capturedPeriods).hasSize(1);
        assertThat(capturedPeriods.get(0))
                .extracting(DatePeriod::month)
                .containsExactly(
                        YearMonth.of(2025, 9),
                        YearMonth.of(2025, 10),
                        YearMonth.of(2025, 11),
                        YearMonth.of(2025, 12),
                        YearMonth.of(2026, 1),
                        YearMonth.of(2026, 2));
    }
}
