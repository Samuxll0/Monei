package com.monei.nlp;

import static org.assertj.core.api.Assertions.assertThat;

import com.monei.accounts.AccountType;
import com.monei.categories.DefaultCategories;
import com.monei.transactions.TransactionType;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;

/**
 * Banco de pruebas parametrizado del parser NLP con reloj fijo y frases realistas estilo WhatsApp.
 */
class MessageParserCorpusTest {

    private static final String CORPUS_RESOURCE = "/nlp-corpus.csv";
    private static final int MINIMUM_CORPUS_PHRASES = 30;

    // Miércoles 15 de abril de 2026 10:00 America/Bogota
    private static final Clock FIXED_CLOCK =
            Clock.fixed(Instant.parse("2026-04-15T15:00:00Z"), DateDetector.APP_ZONE);
    private static final LocalDate FIXED_TODAY = LocalDate.now(FIXED_CLOCK);

    private static final ParserUserContext CORPUS_USER_CONTEXT = buildCorpusUserContext();

    private final MessageParser parser = new MessageParser();

    @Test
    void elBancoContieneAlMenosTreintaFrases() throws IOException {
        try (InputStream stream = MessageParserCorpusTest.class.getResourceAsStream(CORPUS_RESOURCE)) {
            assertThat(stream).as("Recurso %s debe existir", CORPUS_RESOURCE).isNotNull();
            try (BufferedReader reader =
                    new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                long dataRows = reader.lines()
                        .skip(1)
                        .filter(line -> !line.isBlank())
                        .count();
                assertThat(dataRows)
                        .as("El banco %s debe tener al menos %d frases", CORPUS_RESOURCE, MINIMUM_CORPUS_PHRASES)
                        .isGreaterThanOrEqualTo(MINIMUM_CORPUS_PHRASES);
            }
        }
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @CsvFileSource(resources = CORPUS_RESOURCE, numLinesToSkip = 1, nullValues = "")
    void interpretaCadaFraseDelBancoDePruebas(
            String phrase,
            String expectedOutcome,
            String expectedType,
            String expectedAmount,
            String expectedCategory,
            String expectedAccount,
            String expectedDateSpec,
            String expectedWarningsSpec) {
        ParseResult result = parser.parse(phrase, CORPUS_USER_CONTEXT, FIXED_CLOCK);

        if (expectedOutcome.startsWith("NOT_UNDERSTOOD:")) {
            NotUnderstoodReason expectedReason =
                    NotUnderstoodReason.valueOf(expectedOutcome.substring("NOT_UNDERSTOOD:".length()));
            assertThat(result)
                    .as("Frase [%s] — campo resultado", phrase)
                    .isInstanceOf(ParseResult.NotUnderstood.class);
            ParseResult.NotUnderstood notUnderstood = (ParseResult.NotUnderstood) result;
            assertThat(notUnderstood.reason())
                    .as("Frase [%s] — campo razón", phrase)
                    .isEqualTo(expectedReason);
            assertThat(notUnderstood.message())
                    .as("Frase [%s] — campo mensaje", phrase)
                    .isNotBlank();
            return;
        }

        assertThat(expectedOutcome)
                .as("Frase [%s] — campo resultado esperado en CSV", phrase)
                .isEqualTo("PARSED");
        assertThat(result)
                .as("Frase [%s] — campo resultado", phrase)
                .isInstanceOf(ParseResult.Parsed.class);

        ParseResult.Parsed parsed = (ParseResult.Parsed) result;
        ParsedTransaction tx = parsed.transaction();

        assertThat(tx.type())
                .as("Frase [%s] — campo tipo", phrase)
                .isEqualTo(TransactionType.valueOf(expectedType));
        assertThat(tx.amount())
                .as("Frase [%s] — campo monto", phrase)
                .isEqualByComparingTo(new BigDecimal(expectedAmount));
        assertThat(tx.category().name())
                .as("Frase [%s] — campo categoría", phrase)
                .isEqualTo(expectedCategory);
        assertThat(tx.account().name())
                .as("Frase [%s] — campo cuenta", phrase)
                .isEqualTo(expectedAccount);
        assertThat(tx.occurredOn())
                .as("Frase [%s] — campo fecha", phrase)
                .isEqualTo(resolveRelativeDate(expectedDateSpec));

        List<ParseAssumptionCode> expectedWarnings = parseExpectedWarnings(expectedWarningsSpec);
        List<ParseAssumptionCode> actualWarnings = parsed.warnings().stream()
                .map(ParseWarning::code)
                .toList();
        assertThat(actualWarnings)
                .as("Frase [%s] — campo avisos", phrase)
                .containsExactlyInAnyOrderElementsOf(expectedWarnings);
    }

    private static LocalDate resolveRelativeDate(String dateSpec) {
        if ("TODAY".equals(dateSpec)) {
            return FIXED_TODAY;
        }
        if (dateSpec.startsWith("TODAY-")) {
            long days = Long.parseLong(dateSpec.substring("TODAY-".length()));
            return FIXED_TODAY.minusDays(days);
        }
        return LocalDate.parse(dateSpec);
    }

    private static List<ParseAssumptionCode> parseExpectedWarnings(String warningsSpec) {
        if (warningsSpec == null || warningsSpec.isBlank()) {
            return List.of();
        }
        return Arrays.stream(warningsSpec.split("\\|"))
                .map(String::trim)
                .filter(token -> !token.isEmpty())
                .map(ParseAssumptionCode::valueOf)
                .toList();
    }

    private static ParserUserContext buildCorpusUserContext() {
        List<AccountCandidate> accounts = List.of(
                new AccountCandidate(1L, "Efectivo", AccountType.CASH, true, false),
                new AccountCandidate(2L, "Nequi", AccountType.DIGITAL_WALLET, false, false),
                new AccountCandidate(3L, "Bancolombia", AccountType.BANK, false, false),
                new AccountCandidate(4L, "Tarjeta", AccountType.CARD, false, false));

        List<CategoryCandidate> categories = new ArrayList<>();
        long id = 10L;
        for (DefaultCategories.Spec spec : DefaultCategories.INITIAL) {
            categories.add(new CategoryCandidate(id++, spec.name(), spec.type(), spec.isDefault()));
        }
        return new ParserUserContext(accounts, categories);
    }
}
