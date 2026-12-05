package com.monei.stats;

import static org.assertj.core.api.Assertions.assertThat;

import com.monei.common.period.PeriodResolver;
import com.monei.stats.dto.ExpenseByCategoryItemResponse;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import org.junit.jupiter.api.Test;

class StatsExpensesByCategoryTest {

    private final StatsService statsService = new StatsService(new PeriodResolver(Clock.systemUTC()), null);

    @Test
    void returnsEmptyListWhenNoRows() {
        assertThat(statsService.buildExpensesByCategory(List.of())).isEmpty();
    }

    @Test
    void returnsHundredPercentForSingleCategory() {
        List<ExpenseByCategoryItemResponse> result = statsService.buildExpensesByCategory(List.of(
                new CategoryExpenseRow(1L, "Alimentación", "#F97316", new BigDecimal("75000.00"))));

        assertThat(result).hasSize(1);
        assertThat(result.get(0).percentage()).isEqualByComparingTo("100.0");
        assertThat(result.get(0).categoryIds()).containsExactly(1L);
    }

    @Test
    void adjustsHalfUpRoundingDifferenceOnLargestCategoryForThreeEqualCategories() {
        List<ExpenseByCategoryItemResponse> result = statsService.buildExpensesByCategory(List.of(
                new CategoryExpenseRow(1L, "Cat 1", "#F97316", new BigDecimal("100.00")),
                new CategoryExpenseRow(2L, "Cat 2", "#3B82F6", new BigDecimal("100.00")),
                new CategoryExpenseRow(3L, "Cat 3", "#10B981", new BigDecimal("100.00"))));

        assertThat(result).hasSize(3);
        assertThat(result.get(0).percentage()).isEqualByComparingTo("33.4");
        assertThat(result.get(1).percentage()).isEqualByComparingTo("33.3");
        assertThat(result.get(2).percentage()).isEqualByComparingTo("33.3");

        BigDecimal totalPercentage = result.stream()
                .map(ExpenseByCategoryItemResponse::percentage)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(totalPercentage).isEqualByComparingTo("100.0");
    }

    @Test
    void keepsSixCategoriesWithoutRestoAndAdjustsDownwardDifferenceOnLargestCategory() {
        List<ExpenseByCategoryItemResponse> result = statsService.buildExpensesByCategory(List.of(
                new CategoryExpenseRow(1L, "Cat 1", "#F97316", new BigDecimal("100.00")),
                new CategoryExpenseRow(2L, "Cat 2", "#3B82F6", new BigDecimal("100.00")),
                new CategoryExpenseRow(3L, "Cat 3", "#10B981", new BigDecimal("100.00")),
                new CategoryExpenseRow(4L, "Cat 4", "#8B5CF6", new BigDecimal("100.00")),
                new CategoryExpenseRow(5L, "Cat 5", "#EC4899", new BigDecimal("100.00")),
                new CategoryExpenseRow(6L, "Cat 6", "#EAB308", new BigDecimal("100.00"))));

        assertThat(result).hasSize(6);
        assertThat(result).allSatisfy(item -> assertThat(item.categoryId()).isNotNull());
        assertThat(result.get(0).percentage()).isEqualByComparingTo("16.5");
        for (int i = 1; i < 6; i++) {
            assertThat(result.get(i).percentage()).isEqualByComparingTo("16.7");
        }

        BigDecimal totalPercentage = result.stream()
                .map(ExpenseByCategoryItemResponse::percentage)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(totalPercentage).isEqualByComparingTo("100.0");
    }

    @Test
    void groupsCategoriesBeyondSixIntoTopFivePlusRestoWithExactTotalPercentage() {
        List<ExpenseByCategoryItemResponse> result = statsService.buildExpensesByCategory(List.of(
                new CategoryExpenseRow(10L, "Arriendo", "#EF4444", new BigDecimal("500.00")),
                new CategoryExpenseRow(11L, "Comida", "#F97316", new BigDecimal("200.00")),
                new CategoryExpenseRow(12L, "Transporte", "#3B82F6", new BigDecimal("100.00")),
                new CategoryExpenseRow(13L, "Salud", "#10B981", new BigDecimal("80.00")),
                new CategoryExpenseRow(14L, "Ocio", "#8B5CF6", new BigDecimal("70.00")),
                new CategoryExpenseRow(15L, "Educación", "#06B6D4", new BigDecimal("30.00")),
                new CategoryExpenseRow(16L, "Mascotas", "#84CC16", new BigDecimal("20.00"))));

        assertThat(result).hasSize(6);
        assertThat(result.get(0).name()).isEqualTo("Arriendo");
        assertThat(result.get(4).name()).isEqualTo("Ocio");

        ExpenseByCategoryItemResponse resto = result.get(5);
        assertThat(resto.categoryId()).isNull();
        assertThat(resto.categoryIds()).containsExactly(15L, 16L);
        assertThat(resto.name()).isEqualTo("Resto");
        assertThat(resto.amount()).isEqualByComparingTo("50.00");
        assertThat(resto.percentage()).isEqualByComparingTo("5.0");

        BigDecimal totalPercentage = result.stream()
                .map(ExpenseByCategoryItemResponse::percentage)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(totalPercentage).isEqualByComparingTo("100.0");
    }
}
