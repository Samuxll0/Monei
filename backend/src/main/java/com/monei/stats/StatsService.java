package com.monei.stats;

import com.monei.common.Currency;
import com.monei.common.period.DatePeriod;
import com.monei.common.period.PeriodResolver;
import com.monei.stats.dto.CategoryComparisonItemResponse;
import com.monei.stats.dto.ExpenseByCategoryItemResponse;
import com.monei.stats.dto.MonthlySummaryResponse;
import com.monei.stats.dto.MonthlyTrendItemResponse;
import com.monei.stats.dto.PeriodComparisonResponse;
import com.monei.stats.dto.PeriodComparisonTotalResponse;
import com.monei.stats.dto.TopExpenseCategoryItemResponse;
import com.monei.stats.dto.TopExpenseTransactionItemResponse;
import com.monei.stats.dto.TopExpensesResponse;
import com.monei.transactions.TransactionType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lógica de negocio para estadísticas y reportes financieros del usuario autenticado.
 */
@Service
public class StatsService {

    private static final int MAX_CATEGORIES_WITHOUT_GROUPING = 6;
    private static final int TOP_CATEGORIES_WHEN_GROUPED = 5;
    private static final int TOP_EXPENSES_LIMIT = 5;
    private static final int MONTHLY_TREND_MONTHS = 6;
    private static final String OTHER_CATEGORY_NAME = "Resto";
    private static final String OTHER_CATEGORY_COLOR = "#64748B";
    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final BigDecimal EXACT_HUNDRED_PERCENT = new BigDecimal("100.0");
    private static final BigDecimal ZERO_MONEY = BigDecimal.ZERO.setScale(2, RoundingMode.UNNECESSARY);
    private static final BigDecimal ZERO_PERCENT = BigDecimal.ZERO.setScale(1, RoundingMode.UNNECESSARY);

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

    @Transactional(readOnly = true)
    public PeriodComparisonResponse getPeriodComparison(Long userId, YearMonth requestedMonth) {
        List<DatePeriod> periods = periodResolver.resolveLastMonths(userId, requestedMonth, 2);
        DatePeriod previousPeriod = periods.get(0);
        DatePeriod currentPeriod = periods.get(1);
        Currency mainCurrency = Currency.COP;
        List<CategoryComparisonRow> rows = statsRepository.sumExpensesByParentCategoryForComparison(
                userId,
                currentPeriod.start(),
                currentPeriod.end(),
                previousPeriod.start(),
                previousPeriod.end(),
                mainCurrency);
        return buildPeriodComparison(currentPeriod.month(), previousPeriod.month(), rows);
    }

    @Transactional(readOnly = true)
    public TopExpensesResponse getTopExpenses(Long userId, YearMonth requestedMonth) {
        DatePeriod period = periodResolver.resolveMonth(userId, requestedMonth);
        Currency mainCurrency = Currency.COP;
        List<TopExpenseTransactionRow> transactionRows = statsRepository.findTopExpenseTransactionsForPeriod(
                userId, period.start(), period.end(), mainCurrency, TOP_EXPENSES_LIMIT);
        List<TopCategoryExpenseRow> categoryRows = statsRepository.findTopExpenseCategoriesForPeriod(
                userId, period.start(), period.end(), mainCurrency, TOP_EXPENSES_LIMIT);
        return buildTopExpenses(transactionRows, categoryRows);
    }

    TopExpensesResponse buildTopExpenses(
            List<TopExpenseTransactionRow> transactionRows, List<TopCategoryExpenseRow> categoryRows) {
        List<TopExpenseTransactionItemResponse> topTransactions = (transactionRows == null
                ? List.<TopExpenseTransactionRow>of()
                : transactionRows).stream()
                .filter(Objects::nonNull)
                .limit(TOP_EXPENSES_LIMIT)
                .map(TopExpenseTransactionItemResponse::from)
                .toList();
        List<TopExpenseCategoryItemResponse> topCategories = (categoryRows == null
                ? List.<TopCategoryExpenseRow>of()
                : categoryRows).stream()
                .filter(Objects::nonNull)
                .limit(TOP_EXPENSES_LIMIT)
                .map(TopExpenseCategoryItemResponse::from)
                .toList();
        return new TopExpensesResponse(topTransactions, topCategories);
    }

    PeriodComparisonResponse buildPeriodComparison(
            YearMonth currentMonth, YearMonth previousMonth, List<CategoryComparisonRow> rows) {
        Objects.requireNonNull(currentMonth, "currentMonth es obligatorio");
        Objects.requireNonNull(previousMonth, "previousMonth es obligatorio");

        List<CategoryComparisonRow> sortedRows = (rows == null ? List.<CategoryComparisonRow>of() : rows).stream()
                .filter(Objects::nonNull)
                .filter(row -> safeMoney(row.currentAmount()).compareTo(BigDecimal.ZERO) > 0
                        || safeMoney(row.previousAmount()).compareTo(BigDecimal.ZERO) > 0)
                .sorted(Comparator
                        .comparing((CategoryComparisonRow row) -> safeMoney(row.currentAmount()), Comparator.reverseOrder())
                        .thenComparing(row -> safeMoney(row.previousAmount()), Comparator.reverseOrder())
                        .thenComparing(CategoryComparisonRow::categoryId))
                .toList();

        List<CategoryComparisonItemResponse> categories = new ArrayList<>(sortedRows.size());
        BigDecimal totalCurrent = ZERO_MONEY;
        BigDecimal totalPrevious = ZERO_MONEY;

        for (CategoryComparisonRow row : sortedRows) {
            BigDecimal current = safeMoney(row.currentAmount());
            BigDecimal previous = safeMoney(row.previousAmount());
            BigDecimal diffAmount = current.subtract(previous);
            BigDecimal diffPercentage = calculateDifferencePercentage(diffAmount, previous);

            categories.add(CategoryComparisonItemResponse.of(
                    row.categoryId(),
                    row.name(),
                    row.color(),
                    current,
                    previous,
                    diffAmount,
                    diffPercentage));

            totalCurrent = totalCurrent.add(current);
            totalPrevious = totalPrevious.add(previous);
        }

        BigDecimal totalDiffAmount = totalCurrent.subtract(totalPrevious);
        BigDecimal totalDiffPercentage = calculateDifferencePercentage(totalDiffAmount, totalPrevious);

        return new PeriodComparisonResponse(
                currentMonth.toString(),
                previousMonth.toString(),
                categories,
                PeriodComparisonTotalResponse.of(totalCurrent, totalPrevious, totalDiffAmount, totalDiffPercentage));
    }

    private BigDecimal safeMoney(BigDecimal value) {
        return (value == null ? ZERO_MONEY : value).setScale(2, RoundingMode.UNNECESSARY);
    }

    private BigDecimal calculateDifferencePercentage(BigDecimal diffAmount, BigDecimal previous) {
        if (previous.compareTo(BigDecimal.ZERO) == 0) {
            return null;
        }
        BigDecimal percentage = diffAmount
                .multiply(HUNDRED)
                .divide(previous, 1, RoundingMode.HALF_UP);
        return percentage.compareTo(BigDecimal.ZERO) == 0 ? ZERO_PERCENT : percentage;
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
