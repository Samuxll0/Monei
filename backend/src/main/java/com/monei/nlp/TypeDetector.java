package com.monei.nlp;

import com.monei.transactions.TransactionType;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/**
 * Detector puro en Java del tipo de movimiento (gasto o ingreso) apoyado en diccionario YAML
 * externo y coincidencia por palabra completa sobre texto normalizado.
 */
public class TypeDetector {

    public static final String DEFAULT_DICTIONARY_RESOURCE = "nlp/dictionary.yml";

    private final Pattern expensePattern;
    private final Pattern incomePattern;

    public TypeDetector() {
        this(loadDefaultKeywords());
    }

    private TypeDetector(KeywordSets keywordSets) {
        this(keywordSets.expense(), keywordSets.income());
    }

    public TypeDetector(List<String> expenseKeywords, List<String> incomeKeywords) {
        List<String> normalizedExpense = normalizeKeywords(expenseKeywords, "expense");
        List<String> normalizedIncome = normalizeKeywords(incomeKeywords, "income");
        this.expensePattern = compileWordBoundaryPattern(normalizedExpense);
        this.incomePattern = compileWordBoundaryPattern(normalizedIncome);
    }

    public static TypeDetector fromYaml(InputStream yamlStream) {
        Objects.requireNonNull(yamlStream, "yamlStream no puede ser nulo");
        KeywordSets keywordSets = parseYaml(yamlStream);
        return new TypeDetector(keywordSets.expense(), keywordSets.income());
    }

    public DetectedType detect(String normalizedText) {
        if (normalizedText == null || normalizedText.isBlank()) {
            return new DetectedType(TransactionType.EXPENSE, true, false);
        }

        MatchSpan expenseMatch = findFirstMatch(expensePattern, normalizedText);
        MatchSpan incomeMatch = findFirstMatch(incomePattern, normalizedText);

        if (expenseMatch == null && incomeMatch == null) {
            return new DetectedType(TransactionType.EXPENSE, true, false);
        }
        if (expenseMatch != null && incomeMatch == null) {
            return new DetectedType(TransactionType.EXPENSE, false, false);
        }
        if (expenseMatch == null) {
            return new DetectedType(TransactionType.INCOME, false, false);
        }

        boolean expenseWins = expenseMatch.start() < incomeMatch.start()
                || (expenseMatch.start() == incomeMatch.start()
                        && expenseMatch.length() >= incomeMatch.length());
        TransactionType winner = expenseWins ? TransactionType.EXPENSE : TransactionType.INCOME;
        return new DetectedType(winner, false, true);
    }

    private static KeywordSets loadDefaultKeywords() {
        ClassLoader classLoader = TypeDetector.class.getClassLoader();
        try (InputStream stream = classLoader.getResourceAsStream(DEFAULT_DICTIONARY_RESOURCE)) {
            if (stream == null) {
                throw new IllegalStateException(
                        "No se encontró el diccionario NLP en recursos: " + DEFAULT_DICTIONARY_RESOURCE);
            }
            return parseYaml(stream);
        } catch (IOException ex) {
            throw new IllegalStateException(
                    "Error leyendo el diccionario NLP: " + DEFAULT_DICTIONARY_RESOURCE, ex);
        }
    }

    private static KeywordSets parseYaml(InputStream yamlStream) {
        Yaml yaml = new Yaml(new SafeConstructor(new LoaderOptions()));
        Object loaded = yaml.load(yamlStream);
        if (!(loaded instanceof Map<?, ?> rootMap)) {
            throw new IllegalArgumentException("Formato inválido de dictionary.yml: raíz debe ser un mapa");
        }
        Object typesNode = rootMap.get("types");
        if (!(typesNode instanceof Map<?, ?> typesMap)) {
            throw new IllegalArgumentException("Formato inválido de dictionary.yml: falta sección 'types'");
        }
        List<String> expense = extractStringList(typesMap.get("expense"), "types.expense");
        List<String> income = extractStringList(typesMap.get("income"), "types.income");
        return new KeywordSets(expense, income);
    }

    private static List<String> extractStringList(Object rawList, String fieldName) {
        if (!(rawList instanceof List<?> items) || items.isEmpty()) {
            throw new IllegalArgumentException("El diccionario debe definir una lista no vacía para " + fieldName);
        }
        return items.stream()
                .map(item -> {
                    if (!(item instanceof String text)) {
                        throw new IllegalArgumentException("Entrada no textual en " + fieldName);
                    }
                    return text;
                })
                .toList();
    }

    private static List<String> normalizeKeywords(List<String> keywords, String groupName) {
        Objects.requireNonNull(keywords, "Lista de palabras clave nula para " + groupName);
        List<String> normalized = keywords.stream()
                .map(TextNormalizer::normalize)
                .filter(value -> !value.isEmpty())
                .distinct()
                .sorted(Comparator.comparingInt(String::length).reversed())
                .toList();
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException("Debe existir al menos una palabra clave válida en " + groupName);
        }
        return normalized;
    }

    private static Pattern compileWordBoundaryPattern(List<String> keywords) {
        String alternatives = keywords.stream()
                .map(TypeDetector::phraseToRegex)
                .collect(Collectors.joining("|"));
        return Pattern.compile("(?<![a-z0-9])(?:" + alternatives + ")(?![a-z0-9])");
    }

    private static String phraseToRegex(String phrase) {
        return Arrays.stream(phrase.split("\\s+"))
                .map(Pattern::quote)
                .collect(Collectors.joining("\\s+"));
    }

    private static MatchSpan findFirstMatch(Pattern pattern, String text) {
        Matcher matcher = pattern.matcher(text);
        if (!matcher.find()) {
            return null;
        }
        return new MatchSpan(matcher.start(), matcher.end() - matcher.start());
    }

    private record KeywordSets(List<String> expense, List<String> income) {}

    private record MatchSpan(int start, int length) {}
}
