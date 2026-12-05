package com.monei.stats;

import com.monei.common.Currency;
import com.monei.common.period.DatePeriod;
import com.monei.common.period.PeriodResolver;
import com.monei.stats.dto.ExpenseByCategoryItemResponse;
import com.monei.stats.dto.MonthlySummaryResponse;
import com.monei.stats.dto.MonthlyTrendItemResponse;
import com.monei.transactions.TransactionType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lógica de negocio para estadísticas y reportes financieros del usuario autenticado.
 */
@Service
public class StatsService {

    private static final int MAX_CATEGORIES_WITHOUT_GROUPING = 6;
    private static final int TOP_CATEGORIES_WHEN_GROUPED = 5;
    private static final int MONTHLY_TREND_MONTHS = 6;
    private static final String OTHER_CATEGORY_NAME = "Resto";
    private static final String OTHER_CATEGORY_COLOR = "#64748B";
    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final BigDecimal EXACT_HUNDRED_PERCENT = new BigDecimal("100.0");

    private final PeriodResolver periodResolver;
    private final StatsRepository statsRepository;

    public StatsService(PeriodResolver periodResolver, StatsRepository statsRepository) {
        this.periodResolver = periodResolver;
        this.statsRepository = statsRepository;
    }

    @Transactional(readOnly = true)
    public MonthlySummaryResponse getMonthlySummary(Long userId, YearMonth requestedMonth) {
        DatePeriod period = periodResolver.resolveMonth(userId, requestedMonth);
        Currency mainCurrency = Currency.COP;
        Map<TransactionType, BigDecimal> totals = statsRepository.sumByTypeForPeriod(
                userId, period.start(), period.end(), mainCurrency);
        BigDecimal income = totals.getOrDefault(TransactionType.INCOME, BigDecimal.ZERO);
        BigDecimal expense = totals.getOrDefault(TransactionType.EXPENSE, BigDecimal.ZERO);
        return MonthlySummaryResponse.of(period.start(), period.end(), income, expense, mainCurrency);
    }

    @Transactional(readOnly = true)
    public List<ExpenseByCategoryItemResponse> getExpensesByCategory(Long userId, YearMonth requestedMonth) {
        DatePeriod period = periodResolver.resolveMonth(userId, requestedMonth);
        Currency mainCurrency = Currency.COP;
        List<CategoryExpenseRow> rows = statsRepository.sumExpensesByParentCategoryForPeriod(
                userId, period.start(), period.end(), mainCurrency);
        return buildExpensesByCategory(rows);
    }

    @Transactional(readOnly = true)
    public List<MonthlyTrendItemResponse> getMonthlyTrend(Long userId, YearMonth requestedMonth) {
        List<DatePeriod> periods = periodResolver.resolveLastMonths(userId, requestedMonth, MONTHLY_TREND_MONTHS);
        Currency mainCurrency = Currency.COP;
        Map<YearMonth, Map<TransactionType, BigDecimal>> totalsByPeriod =
                statsRepository.sumByPeriodAndType(userId, periods, mainCurrency);
        return buildMonthlyTrend(periods, totalsByPeriod);
    }

    List<MonthlyTrendItemResponse> buildMonthlyTrend(
            List<DatePeriod> periods, Map<YearMonth, Map<TransactionType, BigDecimal>> totalsByPeriod) {
        if (periods == null || periods.isEmpty()) {
            return List.of();
        }
        Map<YearMonth, Map<TransactionType, BigDecimal>> safeTotals =
                totalsByPeriod == null ? Map.of() : totalsByPeriod;
        List<MonthlyTrendItemResponse> items = new ArrayList<>(periods.size());
        for (DatePeriod period : periods) {
            Map<TransactionType, BigDecimal> monthTotals = safeTotals.getOrDefault(period.month(), Map.of());
            BigDecimal income = monthTotals.getOrDefault(TransactionType.INCOME, BigDecimal.ZERO);
            BigDecimal expense = monthTotals.getOrDefault(TransactionType.EXPENSE, BigDecimal.ZERO);
            items.add(MonthlyTrendItemResponse.of(period.month(), income, expense));
        }
        return List.copyOf(items);
    }

    List<ExpenseByCategoryItemResponse> buildExpensesByCategory(List<CategoryExpenseRow> rows) {
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }

        List<CategoryBucket> buckets = groupBucketsIfNeeded(rows);
        BigDecimal total = buckets.stream()
                .map(CategoryBucket::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        if (total.compareTo(BigDecimal.ZERO) <= 0) {
            return List.of();
        }

        List<BigDecimal> percentages = new ArrayList<>(buckets.size());
        BigDecimal sumPercentages = BigDecimal.ZERO;
        for (CategoryBucket bucket : buckets) {
            BigDecimal pct = bucket.amount()
                    .multiply(HUNDRED)
                    .divide(total, 1, RoundingMode.HALF_UP);
            percentages.add(pct);
            sumPercentages = sumPercentages.add(pct);
        }

        BigDecimal roundingDiff = EXACT_HUNDRED_PERCENT.subtract(sumPercentages);
        if (roundingDiff.compareTo(BigDecimal.ZERO) != 0) {
            percentages.set(0, percentages.get(0).add(roundingDiff));
        }

        List<ExpenseByCategoryItemResponse> result = new ArrayList<>(buckets.size());
        for (int i = 0; i < buckets.size(); i++) {
            CategoryBucket bucket = buckets.get(i);
            result.add(ExpenseByCategoryItemResponse.of(
                    bucket.categoryId(),
                    bucket.categoryIds(),
                    bucket.name(),
                    bucket.color(),
                    bucket.amount(),
                    percentages.get(i)));
        }
        return List.copyOf(result);
    }

    private List<CategoryBucket> groupBucketsIfNeeded(List<CategoryExpenseRow> rows) {
        if (rows.size() <= MAX_CATEGORIES_WITHOUT_GROUPING) {
            return rows.stream()
                    .map(row -> new CategoryBucket(
                            row.categoryId(),
                            List.of(row.categoryId()),
                            row.name(),
                            row.color(),
                            row.amount()))
                    .toList();
        }

        List<CategoryBucket> buckets = new ArrayList<>(MAX_CATEGORIES_WITHOUT_GROUPING);
        for (int i = 0; i < TOP_CATEGORIES_WHEN_GROUPED; i++) {
            CategoryExpenseRow row = rows.get(i);
            buckets.add(new CategoryBucket(
                    row.categoryId(),
                    List.of(row.categoryId()),
                    row.name(),
                    row.color(),
                    row.amount()));
        }

        List<CategoryExpenseRow> tail = rows.subList(TOP_CATEGORIES_WHEN_GROUPED, rows.size());
        List<Long> restCategoryIds = tail.stream()
                .map(CategoryExpenseRow::categoryId)
                .toList();
        BigDecimal restAmount = tail.stream()
                .map(CategoryExpenseRow::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        buckets.add(new CategoryBucket(
                null,
                restCategoryIds,
                OTHER_CATEGORY_NAME,
                OTHER_CATEGORY_COLOR,
                restAmount));
        return buckets;
    }

    private record CategoryBucket(
            Long categoryId,
            List<Long> categoryIds,
            String name,
            String color,
            BigDecimal amount) {
    }
}
