package com.monei.stats;

import com.monei.auth.CurrentUserProvider;
import com.monei.common.period.PeriodResolver;
import com.monei.stats.dto.ExpenseByCategoryItemResponse;
import com.monei.stats.dto.MonthlySummaryResponse;
import com.monei.stats.dto.MonthlyTrendItemResponse;
import com.monei.stats.dto.PeriodComparisonResponse;
import com.monei.stats.dto.TopExpensesResponse;
import java.time.YearMonth;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoints privados para estadísticas y reportes del usuario autenticado.
 */
@RestController
@RequestMapping("/api/v1/stats")
public class StatsController {

    private final StatsService statsService;
    private final PeriodResolver periodResolver;
    private final CurrentUserProvider currentUserProvider;

    public StatsController(
            StatsService statsService,
            PeriodResolver periodResolver,
            CurrentUserProvider currentUserProvider) {
        this.statsService = statsService;
        this.periodResolver = periodResolver;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping("/summary")
    public ResponseEntity<MonthlySummaryResponse> getMonthlySummary(
            @RequestParam(name = "month", required = false) String month) {
        Long userId = currentUserProvider.requireUserId();
        YearMonth parsedMonth = periodResolver.parseOptionalMonth(month);
        return ResponseEntity.ok(statsService.getMonthlySummary(userId, parsedMonth));
    }

    @GetMapping("/expenses-by-category")
    public ResponseEntity<List<ExpenseByCategoryItemResponse>> getExpensesByCategory(
            @RequestParam(name = "month", required = false) String month) {
        Long userId = currentUserProvider.requireUserId();
        YearMonth parsedMonth = periodResolver.parseOptionalMonth(month);
        return ResponseEntity.ok(statsService.getExpensesByCategory(userId, parsedMonth));
    }

    @GetMapping("/monthly-trend")
    public ResponseEntity<List<MonthlyTrendItemResponse>> getMonthlyTrend(
            @RequestParam(name = "month", required = false) String month) {
        Long userId = currentUserProvider.requireUserId();
        YearMonth parsedMonth = periodResolver.parseOptionalMonth(month);
        return ResponseEntity.ok(statsService.getMonthlyTrend(userId, parsedMonth));
    }

    @GetMapping("/comparison")
    public ResponseEntity<PeriodComparisonResponse> getPeriodComparison(
            @RequestParam(name = "month", required = false) String month) {
        Long userId = currentUserProvider.requireUserId();
        YearMonth parsedMonth = periodResolver.parseOptionalMonth(month);
        return ResponseEntity.ok(statsService.getPeriodComparison(userId, parsedMonth));
    }

    @GetMapping("/top-expenses")
    public ResponseEntity<TopExpensesResponse> getTopExpenses(
            @RequestParam(name = "month", required = false) String month) {
        Long userId = currentUserProvider.requireUserId();
        YearMonth parsedMonth = periodResolver.parseOptionalMonth(month);
        return ResponseEntity.ok(statsService.getTopExpenses(userId, parsedMonth));
    }
}
