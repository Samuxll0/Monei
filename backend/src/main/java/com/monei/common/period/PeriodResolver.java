package com.monei.common.period;

import com.monei.common.error.ApiException;
import com.monei.settings.UserSettings;
import com.monei.settings.UserSettingsRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Servicio único para resolver el rango de fechas de un mes financiero en {@code America/Bogota}.
 * Recibe {@code userId} explícito para aplicar el día de inicio configurable (1 a 28).
 */
@Service
public class PeriodResolver {

    public static final ZoneId APP_ZONE = ZoneId.of("America/Bogota");
    private static final int MIN_START_DAY = 1;
    private static final int MAX_START_DAY = 28;
    private static final Pattern STRICT_YEAR_MONTH = Pattern.compile("^\\d{4}-(0[1-9]|1[0-2])$");

    private final Clock clock;
    private final Function<Long, Integer> monthStartDayLookup;

    @Autowired
    public PeriodResolver(Clock clock, UserSettingsRepository userSettingsRepository) {
        this(
                clock,
                userId -> Objects.requireNonNull(userSettingsRepository, "userSettingsRepository es obligatorio")
                        .findByUserId(userId)
                        .map(UserSettings::getMonthStartDay)
                        .orElse((int) UserSettings.DEFAULT_MONTH_START_DAY));
    }

    public PeriodResolver(Clock clock) {
        this(clock, userId -> (int) UserSettings.DEFAULT_MONTH_START_DAY);
    }

    public PeriodResolver(Clock clock, Function<Long, Integer> monthStartDayLookup) {
        this.clock = Objects.requireNonNull(clock, "clock es obligatorio");
        this.monthStartDayLookup = Objects.requireNonNull(
                monthStartDayLookup, "monthStartDayLookup es obligatorio");
    }

    public YearMonth currentMonth() {
        return YearMonth.now(clock.withZone(APP_ZONE));
    }

    public YearMonth currentMonth(Long userId) {
        Objects.requireNonNull(userId, "userId es obligatorio");
        return currentMonthForStartDay(resolveMonthStartDay(userId));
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
        int startDay = resolveMonthStartDay(userId);
        return buildPeriodForMonth(requestedMonth != null ? requestedMonth : currentMonthForStartDay(startDay), startDay);
    }

    public List<DatePeriod> resolveLastMonths(Long userId, YearMonth endMonth, int count) {
        Objects.requireNonNull(userId, "userId es obligatorio");
        if (count < 1) {
            throw new IllegalArgumentException("count debe ser al menos 1.");
        }
        int startDay = resolveMonthStartDay(userId);
        YearMonth effectiveEnd = endMonth != null ? endMonth : currentMonthForStartDay(startDay);
        List<DatePeriod> periods = new ArrayList<>(count);
        for (int offset = count - 1; offset >= 0; offset--) {
            periods.add(buildPeriodForMonth(effectiveEnd.minusMonths(offset), startDay));
        }
        return List.copyOf(periods);
    }

    private YearMonth currentMonthForStartDay(int startDay) {
        LocalDate todayBogota = LocalDate.now(clock.withZone(APP_ZONE));
        YearMonth calendarMonth = YearMonth.from(todayBogota);
        return todayBogota.getDayOfMonth() < startDay ? calendarMonth.minusMonths(1) : calendarMonth;
    }

    private int resolveMonthStartDay(Long userId) {
        Integer rawDay = monthStartDayLookup.apply(userId);
        if (rawDay == null || rawDay < MIN_START_DAY || rawDay > MAX_START_DAY) {
            return MIN_START_DAY;
        }
        return rawDay;
    }

    private DatePeriod buildPeriodForMonth(YearMonth periodMonth, int startDay) {
        LocalDate start = periodMonth.atDay(startDay);
        LocalDate end = startDay == MIN_START_DAY
                ? periodMonth.atEndOfMonth()
                : periodMonth.plusMonths(1).atDay(startDay - 1);
        return new DatePeriod(periodMonth, start, end);
    }
}
