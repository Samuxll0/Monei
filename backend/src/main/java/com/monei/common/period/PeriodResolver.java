package com.monei.common.period;

import com.monei.common.error.ApiException;
import java.time.Clock;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Servicio único para resolver el rango de fechas de un mes financiero en {@code America/Bogota}.
 * Recibe {@code userId} explícito para aplicar el día de inicio configurable a partir de HU-8.2.
 */
@Service
public class PeriodResolver {

    public static final ZoneId APP_ZONE = ZoneId.of("America/Bogota");
    private static final Pattern STRICT_YEAR_MONTH = Pattern.compile("^\\d{4}-(0[1-9]|1[0-2])$");

    private final Clock clock;

    public PeriodResolver(Clock clock) {
        this.clock = Objects.requireNonNull(clock, "clock es obligatorio");
    }

    public YearMonth currentMonth() {
        return YearMonth.now(clock.withZone(APP_ZONE));
    }

    public YearMonth parseOptionalMonth(String rawMonth) {
        if (rawMonth == null) {
            return null;
        }
        String trimmed = rawMonth.trim();
        if (trimmed.isEmpty() || !STRICT_YEAR_MONTH.matcher(trimmed).matches()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "Revisa el parámetro de mes.",
                    List.of("month: Usa el formato AAAA-MM, por ejemplo 2026-12."));
        }
        return YearMonth.parse(trimmed);
    }

    public DatePeriod resolveMonth(Long userId, YearMonth requestedMonth) {
        Objects.requireNonNull(userId, "userId es obligatorio");
        YearMonth effectiveMonth = requestedMonth != null ? requestedMonth : currentMonth();
        return new DatePeriod(effectiveMonth, effectiveMonth.atDay(1), effectiveMonth.atEndOfMonth());
    }

    public List<DatePeriod> resolveLastMonths(Long userId, YearMonth endMonth, int count) {
        Objects.requireNonNull(userId, "userId es obligatorio");
        if (count < 1) {
            throw new IllegalArgumentException("count debe ser al menos 1.");
        }
        YearMonth effectiveEnd = endMonth != null ? endMonth : currentMonth();
        List<DatePeriod> periods = new ArrayList<>(count);
        for (int offset = count - 1; offset >= 0; offset--) {
            periods.add(resolveMonth(userId, effectiveEnd.minusMonths(offset)));
        }
        return List.copyOf(periods);
    }
}
