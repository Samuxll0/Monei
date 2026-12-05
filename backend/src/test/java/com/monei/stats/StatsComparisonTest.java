package com.monei.stats;

import static org.assertj.core.api.Assertions.assertThat;

import com.monei.common.Currency;
import com.monei.common.period.PeriodResolver;
import com.monei.stats.dto.CategoryComparisonItemResponse;
import com.monei.stats.dto.PeriodComparisonResponse;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class StatsComparisonTest {

    private final PeriodResolver periodResolver =
            new PeriodResolver(Clock.fixed(Instant.parse("2026-12-05T20:00:00Z"), ZoneOffset.UTC));

    @Test
    void computesUpDownNewDisappearedUnchangedAndTotalRow() {
        StatsService statsService = new StatsService(periodResolver, null);

        List<CategoryComparisonRow> rows = List.of(
                new CategoryComparisonRow(1L, "Comida", "#F97316", new BigDecimal("250000.00"), new BigDecimal("200000.00")),
                new CategoryComparisonRow(2L, "Transporte", "#3B82F6", new BigDecimal("150000.00"), new BigDecimal("200000.00")),
                new CategoryComparisonRow(3L, "Salud", "#10B981", new BigDecimal("80000.00"), BigDecimal.ZERO),
                new CategoryComparisonRow(4L, "Suscripciones", "#8B5CF6", new BigDecimal("100000.00"), new BigDecimal("100000.00")),
                new CategoryComparisonRow(5L, "Viajes", "#06B6D4", BigDecimal.ZERO, new BigDecimal("60000.00")));

        PeriodComparisonResponse response = statsService.buildPeriodComparison(
                YearMonth.of(2026, 12), YearMonth.of(2026, 11), rows);

        assertThat(response.currentMonth()).isEqualTo("2026-12");
        assertThat(response.previousMonth()).isEqualTo("2026-11");
        assertThat(response.categories()).hasSize(5);

        CategoryComparisonItemResponse up = response.categories().get(0);
        assertThat(up.name()).isEqualTo("Comida");
        assertThat(up.differenceAmount()).isEqualByComparingTo("50000.00");
        assertThat(up.differencePercentage()).isEqualByComparingTo("25.0");

        CategoryComparisonItemResponse down = response.categories().get(1);
        assertThat(down.name()).isEqualTo("Transporte");
        assertThat(down.differenceAmount()).isEqualByComparingTo("-50000.00");
        assertThat(down.differencePercentage()).isEqualByComparingTo("-25.0");

        CategoryComparisonItemResponse unchanged = response.categories().get(2);
        assertThat(unchanged.name()).isEqualTo("Suscripciones");
        assertThat(unchanged.differenceAmount()).isEqualByComparingTo("0.00");
        assertThat(unchanged.differencePercentage()).isEqualByComparingTo("0.0");

        CategoryComparisonItemResponse added = response.categories().get(3);
        assertThat(added.name()).isEqualTo("Salud");
        assertThat(added.previous()).isEqualByComparingTo("0.00");
        assertThat(added.differenceAmount()).isEqualByComparingTo("80000.00");
        assertThat(added.differencePercentage()).isNull();

        CategoryComparisonItemResponse disappeared = response.categories().get(4);
        assertThat(disappeared.name()).isEqualTo("Viajes");
        assertThat(disappeared.current()).isEqualByComparingTo("0.00");
        assertThat(disappeared.differenceAmount()).isEqualByComparingTo("-60000.00");
        assertThat(disappeared.differencePercentage()).isEqualByComparingTo("-100.0");

        // Total: current = 580000, previous = 560000 -> +20000 / 560000 = +3.5714... -> +3.6
        assertThat(response.total().current()).isEqualByComparingTo("580000.00");
        assertThat(response.total().previous()).isEqualByComparingTo("560000.00");
        assertThat(response.total().differenceAmount()).isEqualByComparingTo("20000.00");
        assertThat(response.total().differencePercentage()).isEqualByComparingTo("3.6");
    }

    @Test
    void roundsPercentagesHalfUpToOneDecimalAndHandlesEmptyPeriods() {
        StatsService statsService = new StatsService(periodResolver, null);

        PeriodComparisonResponse rounding = statsService.buildPeriodComparison(
                YearMonth.of(2026, 6),
                YearMonth.of(2026, 5),
                List.of(
                        new CategoryComparisonRow(1L, "A", "#111111", new BigDecimal("400.00"), new BigDecimal("300.00")),
                        new CategoryComparisonRow(2L, "B", "#222222", new BigDecimal("500.00"), new BigDecimal("300.00")),
                        new CategoryComparisonRow(3L, "C", "#333333", new BigDecimal("201.00"), new BigDecimal("200.00")),
                        new CategoryComparisonRow(4L, "D", "#444444", new BigDecimal("1000.50"), new BigDecimal("1000.00"))));

        assertThat(rounding.categories())
                .extracting(CategoryComparisonItemResponse::name)
                .containsExactly("D", "B", "A", "C");
        assertThat(rounding.categories().get(0).differencePercentage()).isEqualByComparingTo("0.1");
        assertThat(rounding.categories().get(1).differencePercentage()).isEqualByComparingTo("66.7");
        assertThat(rounding.categories().get(2).differencePercentage()).isEqualByComparingTo("33.3");
        assertThat(rounding.categories().get(3).differencePercentage()).isEqualByComparingTo("0.5");

        PeriodComparisonResponse empty = statsService.buildPeriodComparison(
                YearMonth.of(2026, 6), YearMonth.of(2026, 5), List.of());
        assertThat(empty.categories()).isEmpty();
        assertThat(empty.total().current()).isEqualByComparingTo("0.00");
        assertThat(empty.total().previous()).isEqualByComparingTo("0.00");
        assertThat(empty.total().differenceAmount()).isEqualByComparingTo("0.00");
        assertThat(empty.total().differencePercentage()).isNull();
    }

    @Test
    void queriesRepositoryOnceWithResolvedCurrentAndPreviousYearBoundaryPeriods() {
        List<LocalDate[]> capturedRanges = new ArrayList<>();
        StatsRepository fakeRepository = new StatsRepository(null) {
            @Override
            public List<CategoryComparisonRow> sumExpensesByParentCategoryForComparison(
                    Long userId,
                    LocalDate currentStart,
                    LocalDate currentEnd,
                    LocalDate previousStart,
                    LocalDate previousEnd,
                    Currency currency) {
                assertThat(userId).isEqualTo(7L);
                assertThat(currency).isEqualTo(Currency.COP);
                capturedRanges.add(new LocalDate[] {currentStart, currentEnd, previousStart, previousEnd});
                return List.of();
            }
        };

        StatsService statsService = new StatsService(periodResolver, fakeRepository);
        PeriodComparisonResponse response = statsService.getPeriodComparison(7L, YearMonth.of(2026, 1));

        assertThat(response.currentMonth()).isEqualTo("2026-01");
        assertThat(response.previousMonth()).isEqualTo("2025-12");
        assertThat(capturedRanges).hasSize(1);
        assertThat(capturedRanges.get(0)).containsExactly(
                LocalDate.of(2026, 1, 1),
                LocalDate.of(2026, 1, 31),
                LocalDate.of(2025, 12, 1),
                LocalDate.of(2025, 12, 31));
    }
}
