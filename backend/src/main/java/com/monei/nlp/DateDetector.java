package com.monei.nlp;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Detector puro en Java de fechas en español desde texto normalizado, con reloj inyectable en
 * zona {@code America/Bogota}.
 */
public class DateDetector {

    public static final ZoneId APP_ZONE = ZoneId.of("America/Bogota");

    private static final String INVALID_DATE_MESSAGE =
            "La fecha indicada no existe en el calendario. Revísala e inténtalo de nuevo.";
    private static final String FUTURE_DATE_MESSAGE =
            "No puedes registrar movimientos con fecha futura por mensaje. Usa hoy o una fecha pasada.";

    private static final Map<String, Integer> MONTHS_BY_NAME = Map.ofEntries(
            Map.entry("enero", 1),
            Map.entry("febrero", 2),
            Map.entry("marzo", 3),
            Map.entry("abril", 4),
            Map.entry("mayo", 5),
            Map.entry("junio", 6),
            Map.entry("julio", 7),
            Map.entry("agosto", 8),
            Map.entry("septiembre", 9),
            Map.entry("setiembre", 9),
            Map.entry("octubre", 10),
            Map.entry("noviembre", 11),
            Map.entry("diciembre", 12));

    private static final Map<String, DayOfWeek> DAYS_BY_NAME = Map.of(
            "lunes", DayOfWeek.MONDAY,
            "martes", DayOfWeek.TUESDAY,
            "miercoles", DayOfWeek.WEDNESDAY,
            "jueves", DayOfWeek.THURSDAY,
            "viernes", DayOfWeek.FRIDAY,
            "sabado", DayOfWeek.SATURDAY,
            "domingo", DayOfWeek.SUNDAY);

    private static final Pattern TEXTUAL_DATE_PATTERN = Pattern.compile(
            "(?<![a-z0-9])(?:el\\s+)?(\\d{1,2})\\s+de\\s+"
                    + "(enero|febrero|marzo|abril|mayo|junio|julio|agosto|septiembre|setiembre|octubre|noviembre|diciembre)"
                    + "(?:\\s+(?:de\\s+|del\\s+)?(\\d{2,4}))?(?![a-z0-9])");

    private static final Pattern YMD_DATE_PATTERN =
            Pattern.compile("(?<![a-z0-9])(\\d{4})[/-](\\d{1,2})[/-](\\d{1,2})(?![a-z0-9])");

    private static final Pattern DMY_DATE_PATTERN =
            Pattern.compile("(?<![a-z0-9])(\\d{1,2})[/-](\\d{1,2})(?:[/-](\\d{2,4}))?(?![a-z0-9])");

    private static final Pattern PASADO_MANANA_PATTERN =
            Pattern.compile("(?<![a-z0-9])pasado\\s+manana(?![a-z0-9])");

    private static final Pattern RELATIVE_VALID_PATTERN =
            Pattern.compile("(?<![a-z0-9])(anteayer|antier|ayer|hoy)(?![a-z0-9])");

    private static final Pattern MANANA_PATTERN =
            Pattern.compile("(?<![a-z0-9])manana(?![a-z0-9])");

    private static final Pattern TIME_OF_DAY_PREFIX_PATTERN =
            Pattern.compile("(?<![a-z0-9])(?:esta|la)\\s*$");

    private static final Pattern WEEKDAY_PATTERN = Pattern.compile(
            "(?<![a-z0-9])el\\s+(lunes|martes|miercoles|jueves|viernes|sabado|domingo)(?![a-z0-9])");

    private static final Pattern DAY_OF_MONTH_PATTERN = Pattern.compile(
            "(?<![a-z0-9])el\\s+(\\d{1,2})(?![a-z0-9.,/:-])"
                    + "(?!\\s*(?:k|mil|millon|millones|palo|palos|peso|pesos|cop)(?![a-z0-9]))");

    private final Clock clock;

    public DateDetector() {
        this(Clock.system(APP_ZONE));
    }

    public DateDetector(Clock clock) {
        this.clock = Objects.requireNonNull(clock, "clock no puede ser nulo");
    }

    public DetectedDate detect(String normalizedText) {
        LocalDate today = LocalDate.now(clock.withZone(APP_ZONE));
        if (normalizedText == null || normalizedText.isBlank()) {
            return DetectedDate.valid(today, true, null, null);
        }

        Matcher textualMatcher = TEXTUAL_DATE_PATTERN.matcher(normalizedText);
        if (textualMatcher.find()) {
            int day = Integer.parseInt(textualMatcher.group(1));
            int month = MONTHS_BY_NAME.get(textualMatcher.group(2));
            String yearToken = textualMatcher.group(3);
            return resolveExplicitOrRollingYearDate(
                    day, month, yearToken, today, textualMatcher.start(), textualMatcher.end());
        }

        Matcher ymdMatcher = YMD_DATE_PATTERN.matcher(normalizedText);
        if (ymdMatcher.find()) {
            int year = Integer.parseInt(ymdMatcher.group(1));
            int month = Integer.parseInt(ymdMatcher.group(2));
            int day = Integer.parseInt(ymdMatcher.group(3));
            return validateExplicitDate(year, month, day, today, ymdMatcher.start(), ymdMatcher.end());
        }

        Matcher dmyMatcher = DMY_DATE_PATTERN.matcher(normalizedText);
        if (dmyMatcher.find()) {
            int day = Integer.parseInt(dmyMatcher.group(1));
            int month = Integer.parseInt(dmyMatcher.group(2));
            String yearToken = dmyMatcher.group(3);
            return resolveExplicitOrRollingYearDate(
                    day, month, yearToken, today, dmyMatcher.start(), dmyMatcher.end());
        }

        Matcher pasadoMananaMatcher = PASADO_MANANA_PATTERN.matcher(normalizedText);
        if (pasadoMananaMatcher.find()) {
            return DetectedDate.future(
                    FUTURE_DATE_MESSAGE, pasadoMananaMatcher.start(), pasadoMananaMatcher.end());
        }

        Matcher relativeMatcher = RELATIVE_VALID_PATTERN.matcher(normalizedText);
        if (relativeMatcher.find()) {
            LocalDate resolved = switch (relativeMatcher.group(1)) {
                case "anteayer", "antier" -> today.minusDays(2);
                case "ayer" -> today.minusDays(1);
                default -> today;
            };
            return DetectedDate.valid(resolved, false, relativeMatcher.start(), relativeMatcher.end());
        }

        Matcher mananaMatcher = MANANA_PATTERN.matcher(normalizedText);
        while (mananaMatcher.find()) {
            String prefix = normalizedText.substring(0, mananaMatcher.start());
            if (!TIME_OF_DAY_PREFIX_PATTERN.matcher(prefix).find()) {
                return DetectedDate.future(
                        FUTURE_DATE_MESSAGE, mananaMatcher.start(), mananaMatcher.end());
            }
        }

        Matcher weekdayMatcher = WEEKDAY_PATTERN.matcher(normalizedText);
        if (weekdayMatcher.find()) {
            DayOfWeek targetDay = DAYS_BY_NAME.get(weekdayMatcher.group(1));
            LocalDate resolved = today.with(TemporalAdjusters.previous(targetDay));
            return DetectedDate.valid(resolved, false, weekdayMatcher.start(), weekdayMatcher.end());
        }

        Matcher dayOfMonthMatcher = DAY_OF_MONTH_PATTERN.matcher(normalizedText);
        if (dayOfMonthMatcher.find()) {
            int day = Integer.parseInt(dayOfMonthMatcher.group(1));
            return resolveDayOfMonth(day, today, dayOfMonthMatcher.start(), dayOfMonthMatcher.end());
        }

        return DetectedDate.valid(today, true, null, null);
    }

    private static DetectedDate resolveExplicitOrRollingYearDate(
            int day, int month, String yearToken, LocalDate today, int start, int end) {
        if (yearToken != null) {
            if (yearToken.length() != 2 && yearToken.length() != 4) {
                return DetectedDate.invalid(INVALID_DATE_MESSAGE, start, end);
            }
            int year = yearToken.length() == 2
                    ? 2000 + Integer.parseInt(yearToken)
                    : Integer.parseInt(yearToken);
            return validateExplicitDate(year, month, day, today, start, end);
        }

        int currentYear = today.getYear();
        LocalDate candidate;
        try {
            candidate = LocalDate.of(currentYear, month, day);
        } catch (DateTimeException ex) {
            if (day == 29 && month == 2 && Year.isLeap(currentYear - 1L)) {
                candidate = LocalDate.of(currentYear - 1, 2, 29);
                return DetectedDate.valid(candidate, false, start, end);
            }
            return DetectedDate.invalid(INVALID_DATE_MESSAGE, start, end);
        }

        if (candidate.isAfter(today)) {
            try {
                candidate = LocalDate.of(currentYear - 1, month, day);
            } catch (DateTimeException ex) {
                return DetectedDate.invalid(INVALID_DATE_MESSAGE, start, end);
            }
        }
        return DetectedDate.valid(candidate, false, start, end);
    }

    private static DetectedDate validateExplicitDate(
            int year, int month, int day, LocalDate today, int start, int end) {
        LocalDate resolved;
        try {
            resolved = LocalDate.of(year, month, day);
        } catch (DateTimeException ex) {
            return DetectedDate.invalid(INVALID_DATE_MESSAGE, start, end);
        }
        if (resolved.isAfter(today)) {
            return DetectedDate.future(FUTURE_DATE_MESSAGE, start, end);
        }
        return DetectedDate.valid(resolved, false, start, end);
    }

    private static DetectedDate resolveDayOfMonth(int day, LocalDate today, int start, int end) {
        if (day < 1 || day > 31) {
            return DetectedDate.invalid(INVALID_DATE_MESSAGE, start, end);
        }
        if (day <= today.getDayOfMonth()) {
            try {
                return DetectedDate.valid(
                        LocalDate.of(today.getYear(), today.getMonth(), day), false, start, end);
            } catch (DateTimeException ex) {
                return DetectedDate.invalid(INVALID_DATE_MESSAGE, start, end);
            }
        }

        YearMonth previousMonth = YearMonth.from(today).minusMonths(1);
        if (day > previousMonth.lengthOfMonth()) {
            return DetectedDate.invalid(INVALID_DATE_MESSAGE, start, end);
        }
        return DetectedDate.valid(previousMonth.atDay(day), false, start, end);
    }
}
