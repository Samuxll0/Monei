package com.monei.common.period;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.monei.common.error.ApiException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class PeriodResolverTest {

    @Test
    void usesAmericaBogotaTimezoneForCurrentMonthNearUtcMidnight() {
        // 2026-12-01T02:30:00Z corresponde a 2026-11-30T21:30:00-05:00 en America/Bogota
        PeriodResolver lateNovemberBogota = new PeriodResolver(
                Clock.fixed(Instant.parse("2026-12-01T02:30:00Z"), ZoneOffset.UTC));
        assertThat(lateNovemberBogota.currentMonth()).isEqualTo(YearMonth.of(2026, 11));

        // 2026-12-01T05:00:00Z corresponde a 2026-12-01T00:00:00-05:00 en America/Bogota
        PeriodResolver startDecemberBogota = new PeriodResolver(
                Clock.fixed(Instant.parse("2026-12-01T05:00:00Z"), ZoneOffset.UTC));
        assertThat(startDecemberBogota.currentMonth()).isEqualTo(YearMonth.of(2026, 12));
    }

    @Test
    void resolvesRequestedAndDefaultMonthsIncludingLeapYearBoundaries() {
        PeriodResolver resolver = new PeriodResolver(
                Clock.fixed(Instant.parse("2026-12-05T20:00:00Z"), ZoneOffset.UTC));

        DatePeriod defaultPeriod = resolver.resolveMonth(1L, null);
        assertThat(defaultPeriod.month()).isEqualTo(YearMonth.of(2026, 12));
        assertThat(defaultPeriod.start()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(defaultPeriod.end()).isEqualTo(LocalDate.of(2026, 12, 31));

        DatePeriod april = resolver.resolveMonth(1L, YearMonth.of(2026, 4));
        assertThat(april.start()).isEqualTo(LocalDate.of(2026, 4, 1));
        assertThat(april.end()).isEqualTo(LocalDate.of(2026, 4, 30));

        DatePeriod nonLeapFeb = resolver.resolveMonth(1L, YearMonth.of(2026, 2));
        assertThat(nonLeapFeb.start()).isEqualTo(LocalDate.of(2026, 2, 1));
        assertThat(nonLeapFeb.end()).isEqualTo(LocalDate.of(2026, 2, 28));

        DatePeriod leapFeb = resolver.resolveMonth(1L, YearMonth.of(2024, 2));
        assertThat(leapFeb.start()).isEqualTo(LocalDate.of(2024, 2, 1));
        assertThat(leapFeb.end()).isEqualTo(LocalDate.of(2024, 2, 29));
    }

    @Test
    void parsesValidOptionalMonthAndRejectsInvalidFormats() {
        PeriodResolver resolver = new PeriodResolver(Clock.systemUTC());

        assertThat(resolver.parseOptionalMonth(null)).isNull();
        assertThat(resolver.parseOptionalMonth("2026-12")).isEqualTo(YearMonth.of(2026, 12));
        assertThat(resolver.parseOptionalMonth(" 2026-01 ")).isEqualTo(YearMonth.of(2026, 1));

        for (String invalid : new String[] {"", "   ", "2026-13", "2026-00", "2026-4", "abc", "2026-12-01"}) {
            assertThatThrownBy(() -> resolver.parseOptionalMonth(invalid))
                    .isInstanceOf(ApiException.class)
                    .satisfies(ex -> {
                        ApiException apiEx = (ApiException) ex;
                        assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                        assertThat(apiEx.getCode()).isEqualTo("VALIDATION_ERROR");
                    });
        }
    }

    @Test
    void resolvesLastMonthsChronologicallyIncludingYearBoundaryAndDefaultEndMonth() {
        PeriodResolver resolver = new PeriodResolver(
                Clock.fixed(Instant.parse("2026-12-05T20:00:00Z"), ZoneOffset.UTC));

        List<DatePeriod> defaultWindow = resolver.resolveLastMonths(1L, null, 6);
        assertThat(defaultWindow)
                .extracting(DatePeriod::month)
                .containsExactly(
                        YearMonth.of(2026, 7),
                        YearMonth.of(2026, 8),
                        YearMonth.of(2026, 9),
                        YearMonth.of(2026, 10),
                        YearMonth.of(2026, 11),
                        YearMonth.of(2026, 12));

        List<DatePeriod> crossYearWindow = resolver.resolveLastMonths(1L, YearMonth.of(2026, 2), 6);
        assertThat(crossYearWindow)
                .extracting(DatePeriod::month)
                .containsExactly(
                        YearMonth.of(2025, 9),
                        YearMonth.of(2025, 10),
                        YearMonth.of(2025, 11),
                        YearMonth.of(2025, 12),
                        YearMonth.of(2026, 1),
                        YearMonth.of(2026, 2));
        assertThat(crossYearWindow.get(0).start()).isEqualTo(LocalDate.of(2025, 9, 1));
        assertThat(crossYearWindow.get(5).end()).isEqualTo(LocalDate.of(2026, 2, 28));

        assertThatThrownBy(() -> resolver.resolveLastMonths(1L, YearMonth.of(2026, 12), 0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void resolvesPeriodsWithStartDays1_15And28IncludingYearBoundaryAndLeapYears() {
        PeriodResolver startDay15 = new PeriodResolver(
                Clock.fixed(Instant.parse("2026-12-10T15:00:00Z"), ZoneOffset.UTC),
                userId -> userId == 1L ? 15 : 28);

        // Con día 15 y fecha 2026-12-10 en Bogotá, el mes financiero vigente es noviembre (15 nov - 14 dic)
        assertThat(startDay15.currentMonth(1L)).isEqualTo(YearMonth.of(2026, 11));
        DatePeriod currentFinancial = startDay15.resolveMonth(1L, null);
        assertThat(currentFinancial.month()).isEqualTo(YearMonth.of(2026, 11));
        assertThat(currentFinancial.start()).isEqualTo(LocalDate.of(2026, 11, 15));
        assertThat(currentFinancial.end()).isEqualTo(LocalDate.of(2026, 12, 14));

        // Cruce de año para diciembre (15 dic 2026 - 14 ene 2027)
        DatePeriod decemberDay15 = startDay15.resolveMonth(1L, YearMonth.of(2026, 12));
        assertThat(decemberDay15.start()).isEqualTo(LocalDate.of(2026, 12, 15));
        assertThat(decemberDay15.end()).isEqualTo(LocalDate.of(2027, 1, 14));

        // Bisiesto vs no bisiesto con día 15
        DatePeriod nonLeapFeb15 = startDay15.resolveMonth(1L, YearMonth.of(2026, 2));
        assertThat(nonLeapFeb15.start()).isEqualTo(LocalDate.of(2026, 2, 15));
        assertThat(nonLeapFeb15.end()).isEqualTo(LocalDate.of(2026, 3, 14));

        DatePeriod leapFeb15 = startDay15.resolveMonth(1L, YearMonth.of(2024, 2));
        assertThat(leapFeb15.start()).isEqualTo(LocalDate.of(2024, 2, 15));
        assertThat(leapFeb15.end()).isEqualTo(LocalDate.of(2024, 3, 14));

        // Día 28 en diciembre y febrero (bisiesto y no bisiesto)
        DatePeriod decemberDay28 = startDay15.resolveMonth(2L, YearMonth.of(2026, 12));
        assertThat(decemberDay28.start()).isEqualTo(LocalDate.of(2026, 12, 28));
        assertThat(decemberDay28.end()).isEqualTo(LocalDate.of(2027, 1, 27));

        DatePeriod nonLeapFeb28 = startDay15.resolveMonth(2L, YearMonth.of(2026, 2));
        assertThat(nonLeapFeb28.start()).isEqualTo(LocalDate.of(2026, 2, 28));
        assertThat(nonLeapFeb28.end()).isEqualTo(LocalDate.of(2026, 3, 27));

        DatePeriod leapFeb28 = startDay15.resolveMonth(2L, YearMonth.of(2024, 2));
        assertThat(leapFeb28.start()).isEqualTo(LocalDate.of(2024, 2, 28));
        assertThat(leapFeb28.end()).isEqualTo(LocalDate.of(2024, 3, 27));

        // Ventana de 6 meses terminando en febrero 2026 con día 15
        List<DatePeriod> windowDay15 = startDay15.resolveLastMonths(1L, YearMonth.of(2026, 2), 6);
        assertThat(windowDay15).hasSize(6);
        assertThat(windowDay15.getFirst().start()).isEqualTo(LocalDate.of(2025, 9, 15));
        assertThat(windowDay15.getFirst().end()).isEqualTo(LocalDate.of(2025, 10, 14));
        assertThat(windowDay15.getLast().start()).isEqualTo(LocalDate.of(2026, 2, 15));
        assertThat(windowDay15.getLast().end()).isEqualTo(LocalDate.of(2026, 3, 14));
    }

    @Test
    void respectsAmericaBogotaBoundaryWhenCurrentDayMatchesMonthStartDay() {
        // 2026-12-15T04:59:59Z es 2026-12-14T23:59:59-05:00 en Bogotá -> período noviembre
        PeriodResolver justBeforeBoundary = new PeriodResolver(
                Clock.fixed(Instant.parse("2026-12-15T04:59:59Z"), ZoneOffset.UTC),
                userId -> 15);
        assertThat(justBeforeBoundary.currentMonth(1L)).isEqualTo(YearMonth.of(2026, 11));

        // 2026-12-15T05:00:00Z es 2026-12-15T00:00:00-05:00 en Bogotá -> período diciembre
        PeriodResolver rightAtBoundary = new PeriodResolver(
                Clock.fixed(Instant.parse("2026-12-15T05:00:00Z"), ZoneOffset.UTC),
                userId -> 15);
        assertThat(rightAtBoundary.currentMonth(1L)).isEqualTo(YearMonth.of(2026, 12));
    }
}
