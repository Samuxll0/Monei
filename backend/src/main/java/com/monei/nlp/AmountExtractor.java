package com.monei.nlp;

import com.monei.common.validation.MoneyValidator;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Extractor puro en Java de montos en COP desde texto libre previamente normalizado.
 */
public class AmountExtractor {

    public static final Map<String, BigDecimal> DEFAULT_MULTIPLIERS = Map.of(
            "k", BigDecimal.valueOf(1_000),
            "mil", BigDecimal.valueOf(1_000),
            "millon", BigDecimal.valueOf(1_000_000),
            "millones", BigDecimal.valueOf(1_000_000),
            "palo", BigDecimal.valueOf(1_000_000),
            "palos", BigDecimal.valueOf(1_000_000));

    private static final Pattern TEXTUAL_DATE_PATTERN = Pattern.compile(
            "\\b\\d{1,2}\\s+de\\s+(?:enero|febrero|marzo|abril|mayo|junio|julio|agosto|septiembre|setiembre|octubre|noviembre|diciembre)(?:\\s+(?:de\\s+|del\\s+)?\\d{2,4})?\\b");
    private static final Pattern NUMERIC_DATE_DMY_PATTERN =
            Pattern.compile("\\b\\d{1,2}[/-]\\d{1,2}(?:[/-]\\d{2,4})?\\b");
    private static final Pattern NUMERIC_DATE_YMD_PATTERN =
            Pattern.compile("\\b\\d{4}[/-]\\d{1,2}[/-]\\d{1,2}\\b");
    private static final Pattern TIME_PATTERN =
            Pattern.compile("\\b\\d{1,2}:\\d{2}(?:\\s*(?:am|pm))?\\b");
    private static final Pattern DAY_OF_MONTH_DATE_PATTERN = Pattern.compile(
            "(?<![a-z0-9])el\\s+(?:[1-9]|[12]\\d|3[01])(?![a-z0-9.,/:-])"
                    + "(?!\\s*(?:k|mil|millon|millones|palo|palos|peso|pesos|cop)(?![a-z0-9]))");

    private static final Pattern WORD_BEFORE_PATTERN = Pattern.compile("([a-z]+)\\s*$");
    private static final Pattern WORD_AFTER_PATTERN = Pattern.compile("^\\s*([a-z]+)\\b");

    private static final Set<String> CURRENCY_WORDS = Set.of("peso", "pesos", "cop");
    private static final Set<String> PREPOSITION_CUES = Set.of("por", "de", "en");
    private static final Set<String> PAYMENT_VERB_CUES = Set.of(
            "gaste", "pague", "costo", "cuesta", "valio", "vale",
            "compre", "recibi", "cobre", "ingrese", "transferi",
            "mande", "envie", "salio", "fueron", "total");
    private static final Set<String> NON_ITEM_WORDS = Set.of(
            "en", "de", "por", "para", "con", "del", "al", "a", "y", "o",
            "el", "la", "los", "las", "hoy", "ayer", "antier", "manana",
            "peso", "pesos", "cop", "via", "desde", "hacia");

    private final Map<String, BigDecimal> multipliers;
    private final Pattern candidatePattern;

    public AmountExtractor() {
        this(DEFAULT_MULTIPLIERS);
    }

    public AmountExtractor(Map<String, BigDecimal> multipliers) {
        Objects.requireNonNull(multipliers, "multipliers no puede ser nulo");
        if (multipliers.isEmpty()) {
            throw new IllegalArgumentException("Debe existir al menos un multiplicador");
        }

        Map<String, BigDecimal> normalizedMap = new LinkedHashMap<>();
        multipliers.entrySet().stream()
                .sorted((left, right) -> Integer.compare(
                        TextNormalizer.normalize(right.getKey()).length(),
                        TextNormalizer.normalize(left.getKey()).length()))
                .forEach(entry -> {
                    String key = TextNormalizer.normalize(entry.getKey());
                    BigDecimal factor = entry.getValue();
                    if (key.isEmpty()) {
                        throw new IllegalArgumentException("La clave del multiplicador no puede ser vacía");
                    }
                    if (factor == null || factor.compareTo(BigDecimal.ZERO) <= 0) {
                        throw new IllegalArgumentException("El factor del multiplicador debe ser positivo");
                    }
                    normalizedMap.put(key, factor);
                });

        this.multipliers = Map.copyOf(normalizedMap);
        String multiplierRegex = this.multipliers.keySet().stream()
                .map(Pattern::quote)
                .collect(Collectors.joining("|"));
        this.candidatePattern = Pattern.compile(
                "(?:(\\$)\\s*)?(\\d+(?:[.,]\\d+)*)(?:\\s*(" + multiplierRegex + ")(?![a-z0-9]))?");
    }

    public Optional<ParsedAmount> extract(String normalizedText) {
        if (normalizedText == null || normalizedText.isBlank()) {
            return Optional.empty();
        }

        List<Span> excludedSpans = findExcludedSpans(normalizedText);
        List<Candidate> candidates = new ArrayList<>();
        Matcher matcher = candidatePattern.matcher(normalizedText);

        while (matcher.find()) {
            boolean hasDollarPrefix = matcher.group(1) != null;
            int startIndex = hasDollarPrefix ? matcher.start(1) : matcher.start(2);
            int numberStart = matcher.start(2);
            int numberEnd = matcher.end(2);
            String rawMultiplier = matcher.group(3);
            int endIndex = rawMultiplier != null ? matcher.end(3) : numberEnd;

            if (overlapsExcluded(numberStart, numberEnd, excludedSpans)) {
                continue;
            }
            if (!hasValidBoundaries(normalizedText, startIndex, numberEnd, rawMultiplier != null)) {
                continue;
            }

            String numberToken = matcher.group(2);
            BigDecimal baseValue = parseNumericPart(numberToken);
            if (baseValue == null) {
                continue;
            }

            BigDecimal value = applyMultiplier(baseValue, rawMultiplier);
            if (value == null
                    || value.compareTo(BigDecimal.ZERO) <= 0
                    || value.scale() > 2
                    || value.compareTo(MoneyValidator.MAX_EXCLUSIVE) >= 0) {
                continue;
            }

            String matchedText = normalizedText.substring(startIndex, endIndex);
            String previousWord = extractWordBefore(normalizedText, startIndex);
            String nextWord = extractWordAfter(normalizedText, endIndex);

            boolean hasCurrencyHint = hasDollarPrefix
                    || "cop".equals(previousWord)
                    || (nextWord != null && CURRENCY_WORDS.contains(nextWord));
            boolean hasPrepositionCue = previousWord != null && PREPOSITION_CUES.contains(previousWord);
            boolean hasPaymentVerbCue = previousWord != null && PAYMENT_VERB_CUES.contains(previousWord);
            boolean hasSeparators = numberToken.indexOf('.') >= 0 || numberToken.indexOf(',') >= 0;
            boolean isItemQuantity = !hasCurrencyHint
                    && rawMultiplier == null
                    && !hasSeparators
                    && value.compareTo(BigDecimal.valueOf(100)) < 0
                    && nextWord != null
                    && !NON_ITEM_WORDS.contains(nextWord);

            int priority = computePriority(
                    hasCurrencyHint, hasPrepositionCue, hasPaymentVerbCue, isItemQuantity);

            candidates.add(new Candidate(
                    new ParsedAmount(value, startIndex, endIndex, matchedText),
                    priority));
        }

        return candidates.stream()
                .max(Comparator
                        .comparingInt(Candidate::priority)
                        .thenComparing(candidate -> candidate.parsed().value())
                        .thenComparing(Comparator.comparingInt(
                                (Candidate candidate) -> candidate.parsed().startIndex()).reversed()))
                .map(Candidate::parsed);
    }

    private BigDecimal applyMultiplier(BigDecimal baseValue, String rawMultiplier) {
        if (rawMultiplier == null) {
            return baseValue;
        }
        BigDecimal factor = multipliers.get(rawMultiplier);
        if (factor == null) {
            return null;
        }
        BigDecimal multiplied = baseValue.multiply(factor).stripTrailingZeros();
        if (multiplied.scale() < 0) {
            return multiplied.setScale(0);
        }
        return multiplied;
    }

    private static BigDecimal parseNumericPart(String token) {
        int firstDot = token.indexOf('.');
        int firstComma = token.indexOf(',');
        if (firstDot < 0 && firstComma < 0) {
            return new BigDecimal(token);
        }

        if (firstDot >= 0 && firstComma >= 0) {
            int lastSeparator = Math.max(token.lastIndexOf('.'), token.lastIndexOf(','));
            char decimalSep = token.charAt(lastSeparator);
            char thousandsSep = decimalSep == '.' ? ',' : '.';
            String integerPart = token.substring(0, lastSeparator);
            String fractionPart = token.substring(lastSeparator + 1);
            if (fractionPart.isEmpty() || fractionPart.length() > 2) {
                return null;
            }
            if (integerPart.indexOf(decimalSep) >= 0) {
                return null;
            }
            String cleanInteger = parseThousandsGroups(integerPart, thousandsSep);
            return cleanInteger == null ? null : new BigDecimal(cleanInteger + "." + fractionPart);
        }

        char separator = firstDot >= 0 ? '.' : ',';
        int secondOccurrence = token.indexOf(separator, token.indexOf(separator) + 1);
        if (secondOccurrence >= 0) {
            String cleanInteger = parseThousandsGroups(token, separator);
            return cleanInteger == null ? null : new BigDecimal(cleanInteger);
        }

        int sepIndex = token.indexOf(separator);
        String left = token.substring(0, sepIndex);
        String right = token.substring(sepIndex + 1);
        if (right.isEmpty() || right.length() > 3) {
            return null;
        }
        if (right.length() == 3) {
            if ("0".equals(left) || left.length() > 3) {
                return null;
            }
            return new BigDecimal(left + right);
        }
        return new BigDecimal(left + "." + right);
    }

    private static String parseThousandsGroups(String rawInteger, char thousandsSep) {
        String[] groups = rawInteger.split(Pattern.quote(String.valueOf(thousandsSep)), -1);
        if (groups.length == 0 || groups[0].isEmpty() || groups[0].length() > 3) {
            return null;
        }
        if (groups.length > 1 && "0".equals(groups[0])) {
            return null;
        }
        StringBuilder builder = new StringBuilder(groups[0]);
        for (int i = 1; i < groups.length; i++) {
            if (groups[i].length() != 3) {
                return null;
            }
            builder.append(groups[i]);
        }
        return builder.toString();
    }

    private static boolean hasValidBoundaries(
            String text, int startIndex, int numberEnd, boolean hasMultiplier) {
        if (startIndex > 0) {
            char before = text.charAt(startIndex - 1);
            if (Character.isLetterOrDigit(before) || before == '-' || before == '€') {
                return false;
            }
        }
        if (!hasMultiplier && numberEnd < text.length()) {
            char after = text.charAt(numberEnd);
            if (Character.isLetterOrDigit(after) || after == '€') {
                return false;
            }
        }
        return true;
    }

    private static List<Span> findExcludedSpans(String text) {
        List<Span> spans = new ArrayList<>();
        collectSpans(TEXTUAL_DATE_PATTERN.matcher(text), spans);
        collectSpans(NUMERIC_DATE_YMD_PATTERN.matcher(text), spans);
        collectSpans(NUMERIC_DATE_DMY_PATTERN.matcher(text), spans);
        collectSpans(TIME_PATTERN.matcher(text), spans);
        collectSpans(DAY_OF_MONTH_DATE_PATTERN.matcher(text), spans);
        return spans;
    }

    private static void collectSpans(Matcher matcher, List<Span> target) {
        while (matcher.find()) {
            target.add(new Span(matcher.start(), matcher.end()));
        }
    }

    private static boolean overlapsExcluded(int start, int end, List<Span> excludedSpans) {
        for (Span span : excludedSpans) {
            if (start < span.end() && end > span.start()) {
                return true;
            }
        }
        return false;
    }

    private static String extractWordBefore(String text, int startIndex) {
        if (startIndex <= 0) {
            return null;
        }
        Matcher matcher = WORD_BEFORE_PATTERN.matcher(text.substring(0, startIndex));
        return matcher.find() ? matcher.group(1) : null;
    }

    private static String extractWordAfter(String text, int endIndex) {
        if (endIndex >= text.length()) {
            return null;
        }
        Matcher matcher = WORD_AFTER_PATTERN.matcher(text.substring(endIndex));
        return matcher.find() ? matcher.group(1) : null;
    }

    private static int computePriority(
            boolean hasCurrencyHint,
            boolean hasPrepositionCue,
            boolean hasPaymentVerbCue,
            boolean isItemQuantity) {
        if (hasCurrencyHint) {
            return 5;
        }
        if (!isItemQuantity && hasPrepositionCue) {
            return 4;
        }
        if (!isItemQuantity && hasPaymentVerbCue) {
            return 3;
        }
        if (!isItemQuantity) {
            return 2;
        }
        return 1;
    }

    private record Span(int start, int end) {}

    private record Candidate(ParsedAmount parsed, int priority) {}
}
