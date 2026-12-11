package com.monei.nlp;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Única puerta de entrada del parser de lenguaje natural. Es Java puro (sin dependencia de WhatsApp
 * ni base de datos) y nunca lanza excepciones por entradas malformadas.
 */
public class MessageParser {

    public static final int MAX_MESSAGE_LENGTH = 500;
    public static final int MAX_NOTE_LENGTH = 255;
    public static final List<String> DEFAULT_EXAMPLES = List.of(
            "gasté 20000 en almuerzo",
            "pagué 15k de taxi con nequi",
            "recibí 1,5 millones de salario ayer");

    private static final Pattern CONTROL_CHARS_PATTERN =
            Pattern.compile("[\\p{Cc}&&[^\\t\\n\\r]]");
    private static final Pattern ALPHANUMERIC_PATTERN = Pattern.compile("[a-z0-9]");
    private static final Pattern MULTI_WHITESPACE_PATTERN = Pattern.compile("\\s+");

    private final AmountExtractor amountExtractor;
    private final TypeDetector typeDetector;
    private final CategoryDetector categoryDetector;
    private final AccountDetector accountDetector;

    public MessageParser() {
        this(new AmountExtractor(), new TypeDetector(), new CategoryDetector(), new AccountDetector());
    }

    public MessageParser(
            AmountExtractor amountExtractor,
            TypeDetector typeDetector,
            CategoryDetector categoryDetector,
            AccountDetector accountDetector) {
        this.amountExtractor = Objects.requireNonNull(amountExtractor, "amountExtractor no puede ser nulo");
        this.typeDetector = Objects.requireNonNull(typeDetector, "typeDetector no puede ser nulo");
        this.categoryDetector = Objects.requireNonNull(categoryDetector, "categoryDetector no puede ser nulo");
        this.accountDetector = Objects.requireNonNull(accountDetector, "accountDetector no puede ser nulo");
    }

    public ParseResult parse(String text, ParserUserContext userContext) {
        return parse(text, userContext, Clock.system(DateDetector.APP_ZONE));
    }

    public ParseResult parse(String text, ParserUserContext userContext, Clock clock) {
        try {
            return parseSafely(text, userContext, clock);
        } catch (RuntimeException ex) {
            return new ParseResult.NotUnderstood(
                    NotUnderstoodReason.UNEXPECTED_ERROR,
                    "No pude interpretar ese mensaje. Prueba así: gasté 20000 en almuerzo.",
                    DEFAULT_EXAMPLES);
        }
    }

    private ParseResult parseSafely(String text, ParserUserContext userContext, Clock clock) {
        if (text == null) {
            return new ParseResult.NotUnderstood(
                    NotUnderstoodReason.EMPTY_MESSAGE,
                    "No entendí el mensaje porque está vacío. Prueba así: gasté 20000 en almuerzo.",
                    DEFAULT_EXAMPLES);
        }
        if (text.length() > MAX_MESSAGE_LENGTH) {
            return new ParseResult.NotUnderstood(
                    NotUnderstoodReason.MESSAGE_TOO_LONG,
                    "El mensaje supera el máximo de 500 caracteres. Escríbelo más corto, por ejemplo: gasté 20000 en almuerzo.",
                    DEFAULT_EXAMPLES);
        }

        String sanitized = CONTROL_CHARS_PATTERN.matcher(text).replaceAll(" ");
        String normalized = TextNormalizer.normalize(sanitized);
        if (normalized.isEmpty() || !ALPHANUMERIC_PATTERN.matcher(normalized).find()) {
            return new ParseResult.NotUnderstood(
                    NotUnderstoodReason.EMPTY_MESSAGE,
                    "No entendí el mensaje. Prueba así: gasté 20000 en almuerzo.",
                    DEFAULT_EXAMPLES);
        }

        Clock effectiveClock = clock != null ? clock : Clock.system(DateDetector.APP_ZONE);
        ParserUserContext effectiveContext = userContext != null ? userContext : ParserUserContext.empty();

        DetectedDate detectedDate = new DateDetector(effectiveClock).detect(normalized);
        if (detectedDate.status() == DateDetectionStatus.INVALID_DATE) {
            return new ParseResult.NotUnderstood(
                    NotUnderstoodReason.INVALID_DATE,
                    detectedDate.errorMessage(),
                    DEFAULT_EXAMPLES);
        }
        if (detectedDate.status() == DateDetectionStatus.FUTURE_DATE) {
            return new ParseResult.NotUnderstood(
                    NotUnderstoodReason.FUTURE_DATE,
                    detectedDate.errorMessage(),
                    DEFAULT_EXAMPLES);
        }

        Optional<ParsedAmount> amountOpt = amountExtractor.extract(normalized);
        if (amountOpt.isEmpty()) {
            return new ParseResult.NotUnderstood(
                    NotUnderstoodReason.MISSING_AMOUNT,
                    "No encontré un monto. Prueba así: gasté 20000 en almuerzo.",
                    DEFAULT_EXAMPLES);
        }
        ParsedAmount parsedAmount = amountOpt.get();

        DetectedType detectedType = typeDetector.detect(normalized);
        DetectedCategory detectedCategory = categoryDetector.detect(
                normalized, detectedType.type(), effectiveContext.categories());
        if (detectedCategory.category() == null) {
            return new ParseResult.NotUnderstood(
                    NotUnderstoodReason.MISSING_CATEGORY_FALLBACK,
                    "No encontré una categoría disponible en tu cuenta. Revisa tus categorías en la app.",
                    List.of());
        }

        DetectedAccount detectedAccount = accountDetector.detect(
                normalized, effectiveContext.accounts());
        if (!detectedAccount.isResolved()) {
            return mapAccountNotUnderstood(detectedAccount);
        }

        List<ParseWarning> warnings = buildWarnings(
                detectedType, detectedCategory, detectedAccount, detectedDate);
        String note = buildSanitizedNote(sanitized);

        ParsedTransaction transaction = new ParsedTransaction(
                detectedType.type(),
                parsedAmount.value(),
                detectedAccount.account(),
                detectedCategory.category(),
                detectedDate.date(),
                note);
        return new ParseResult.Parsed(transaction, warnings);
    }

    private static ParseResult.NotUnderstood mapAccountNotUnderstood(DetectedAccount detectedAccount) {
        return switch (detectedAccount.status()) {
            case AMBIGUOUS -> {
                List<String> candidateExamples = detectedAccount.candidates().stream()
                        .map(candidate -> "gasté 20000 en almuerzo con " + candidate.name())
                        .toList();
                yield new ParseResult.NotUnderstood(
                        NotUnderstoodReason.ACCOUNT_AMBIGUOUS,
                        detectedAccount.errorMessage(),
                        candidateExamples.isEmpty() ? DEFAULT_EXAMPLES : candidateExamples);
            }
            case NOT_FOUND -> new ParseResult.NotUnderstood(
                    NotUnderstoodReason.ACCOUNT_NOT_FOUND,
                    detectedAccount.errorMessage(),
                    DEFAULT_EXAMPLES);
            case NO_ACTIVE_ACCOUNTS, MATCHED -> new ParseResult.NotUnderstood(
                    NotUnderstoodReason.NO_ACTIVE_ACCOUNTS,
                    detectedAccount.errorMessage(),
                    List.of());
        };
    }

    private static List<ParseWarning> buildWarnings(
            DetectedType detectedType,
            DetectedCategory detectedCategory,
            DetectedAccount detectedAccount,
            DetectedDate detectedDate) {
        List<ParseWarning> warnings = new ArrayList<>();
        if (detectedType.assumed()) {
            warnings.add(new ParseWarning(
                    ParseAssumptionCode.TYPE_ASSUMED_EXPENSE,
                    "Asumí que es un gasto."));
        }
        if (detectedType.ambiguous()) {
            warnings.add(new ParseWarning(
                    ParseAssumptionCode.TYPE_AMBIGUOUS,
                    "Mencionaste verbos de gasto e ingreso; usé el primero del mensaje."));
        }
        if (detectedCategory.fallback()) {
            warnings.add(new ParseWarning(
                    ParseAssumptionCode.CATEGORY_FALLBACK_OTHER,
                    "Usé la categoría «" + detectedCategory.category().name() + "» porque no reconocí una específica."));
        }
        if (detectedAccount.assumedDefault() && detectedAccount.ambiguous()) {
            warnings.add(new ParseWarning(
                    ParseAssumptionCode.ACCOUNT_AMBIGUOUS_DEFAULT_USED,
                    "Había varias cuentas posibles; usé tu cuenta predeterminada («"
                            + detectedAccount.account().name() + "»)."));
        } else if (detectedAccount.assumedDefault()) {
            warnings.add(new ParseWarning(
                    ParseAssumptionCode.ACCOUNT_ASSUMED_DEFAULT,
                    "Usé tu cuenta predeterminada («" + detectedAccount.account().name() + "»)."));
        }
        if (detectedDate.assumedToday()) {
            warnings.add(new ParseWarning(
                    ParseAssumptionCode.DATE_ASSUMED_TODAY,
                    "Usé la fecha de hoy."));
        }
        return warnings;
    }

    private static String buildSanitizedNote(String sanitized) {
        String collapsed = MULTI_WHITESPACE_PATTERN.matcher(sanitized).replaceAll(" ").trim();
        if (collapsed.length() <= MAX_NOTE_LENGTH) {
            return collapsed;
        }
        return collapsed.substring(0, MAX_NOTE_LENGTH).trim();
    }
}
