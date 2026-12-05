package com.monei.stats;

import com.monei.common.Currency;
import com.monei.common.period.DatePeriod;
import com.monei.common.period.PeriodResolver;
import com.monei.stats.dto.MonthlySummaryResponse;
import com.monei.transactions.TransactionType;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lógica de negocio para estadísticas y reportes financieros del usuario autenticado.
 */
@Service
public class StatsService {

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
}
