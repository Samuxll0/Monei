package com.monei.nlp;

import com.monei.categories.CategoryType;
import com.monei.categories.DefaultCategories;
import com.monei.transactions.TransactionType;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/**
 * Detector puro en Java de la categoría del movimiento usando un diccionario YAML editable
 * y resolviendo contra las categorías reales del usuario.
 */
public class CategoryDetector {

    public static final String DEFAULT_DICTIONARY_RESOURCE = "nlp/dictionary.yml";

    private final List<KeywordRule> dictionaryRules;
    private final Set<String> baseCategoryNames;

    public CategoryDetector() {
        this(loadDefaultKeywords());
    }

    public static CategoryDetector fromYaml(InputStream yamlStream) {
        Objects.requireNonNull(yamlStream, "yamlStream no puede ser nulo");
        return new CategoryDetector(parseYaml(yamlStream));
    }

    public static CategoryDetector fromPath(Path yamlPath) {
        Objects.requireNonNull(yamlPath, "yamlPath no puede ser nulo");
        try (InputStream stream = Files.newInputStream(yamlPath)) {
            return fromYaml(stream);
        } catch (IOException ex) {
            throw new IllegalStateException("Error leyendo el diccionario NLP en: " + yamlPath, ex);
        }
    }

    public CategoryDetector(Map<String, String> keywordToCategory) {
        Objects.requireNonNull(keywordToCategory, "keywordToCategory no puede ser nulo");
        if (keywordToCategory.isEmpty()) {
            throw new IllegalArgumentException("El diccionario de categorías no puede estar vacío");
        }

        Map<String, String> normalizedEntries = new LinkedHashMap<>();
        Set<String> baseNames = DefaultCategories.INITIAL.stream()
                .map(spec -> TextNormalizer.normalize(spec.name()))
                .collect(Collectors.toCollection(HashSet::new));

        keywordToCategory.forEach((rawKeyword, rawTargetCategory) -> {
            String keyword = TextNormalizer.normalize(rawKeyword);
            String targetCategory = TextNormalizer.normalize(rawTargetCategory);
            if (keyword.isEmpty() || targetCategory.isEmpty()) {
                throw new IllegalArgumentException(
                        "Ni la palabra clave ni la categoría destino pueden estar vacías");
            }
            normalizedEntries.put(keyword, targetCategory);
            baseNames.add(targetCategory);
        });

        this.baseCategoryNames = Set.copyOf(baseNames);
        this.dictionaryRules = normalizedEntries.entrySet().stream()
                .map(entry -> new KeywordRule(
                        entry.getKey(),
                        entry.getValue(),
                        compileWholeWordPattern(entry.getKey())))
                .toList();
    }

    public DetectedCategory detect(
            String normalizedText,
            TransactionType transactionType,
            List<CategoryCandidate> userCategories) {
        Objects.requireNonNull(transactionType, "transactionType no puede ser nulo");
        if (transactionType != TransactionType.EXPENSE && transactionType != TransactionType.INCOME) {
            throw new IllegalArgumentException("Solo se detectan categorías para EXPENSE o INCOME");
        }

        CategoryType expectedType = transactionType == TransactionType.EXPENSE
                ? CategoryType.EXPENSE
                : CategoryType.INCOME;

        List<CategoryCandidate> eligible = userCategories == null
                ? List.of()
                : userCategories.stream()
                        .filter(Objects::nonNull)
                        .filter(category -> category.type() == expectedType)
                        .toList();

        CategoryCandidate fallbackCategory = resolveFallbackCategory(eligible, expectedType);
        if (normalizedText == null || normalizedText.isBlank() || eligible.isEmpty()) {
            return new DetectedCategory(fallbackCategory, null, true);
        }

        MatchCandidate customMatch = findCustomCategoryMatch(normalizedText, eligible);
        if (customMatch != null) {
            return new DetectedCategory(customMatch.category(), customMatch.matchedKeyword(), false);
        }

        MatchCandidate generalMatch = findGeneralOrBaseMatch(normalizedText, eligible);
        if (generalMatch != null) {
            return new DetectedCategory(generalMatch.category(), generalMatch.matchedKeyword(), false);
        }

        return new DetectedCategory(fallbackCategory, null, true);
    }

    private MatchCandidate findCustomCategoryMatch(
            String normalizedText, List<CategoryCandidate> eligible) {
        List<MatchCandidate> matches = new ArrayList<>();
        for (CategoryCandidate category : eligible) {
            if (category.isDefault()) {
                continue;
            }
            String normalizedName = TextNormalizer.normalize(category.name());
            if (normalizedName.isEmpty() || baseCategoryNames.contains(normalizedName)) {
                continue;
            }
            addFirstWholeWordMatch(normalizedText, normalizedName, category, matches);
        }
        return pickEarliestLongestMatch(matches);
    }

    private MatchCandidate findGeneralOrBaseMatch(
            String normalizedText, List<CategoryCandidate> eligible) {
        Map<String, CategoryCandidate> eligibleByName = new HashMap<>();
        for (CategoryCandidate category : eligible) {
            if (category.isDefault()) {
                continue;
            }
            String normalizedName = TextNormalizer.normalize(category.name());
            if (!normalizedName.isEmpty()) {
                eligibleByName.putIfAbsent(normalizedName, category);
            }
        }

        List<MatchCandidate> matches = new ArrayList<>();
        for (KeywordRule rule : dictionaryRules) {
            CategoryCandidate target = eligibleByName.get(rule.targetCategoryName());
            if (target == null) {
                continue;
            }
            Matcher matcher = rule.pattern().matcher(normalizedText);
            if (matcher.find()) {
                matches.add(new MatchCandidate(
                        target,
                        rule.keyword(),
                        matcher.start(),
                        matcher.end() - matcher.start()));
            }
        }

        for (CategoryCandidate category : eligible) {
            if (category.isDefault()) {
                continue;
            }
            String normalizedName = TextNormalizer.normalize(category.name());
            if (baseCategoryNames.contains(normalizedName)) {
                addFirstWholeWordMatch(normalizedText, normalizedName, category, matches);
            }
        }

        return pickEarliestLongestMatch(matches);
    }

    private static void addFirstWholeWordMatch(
            String normalizedText,
            String normalizedPhrase,
            CategoryCandidate category,
            List<MatchCandidate> target) {
        Pattern pattern = compileWholeWordPattern(normalizedPhrase);
        Matcher matcher = pattern.matcher(normalizedText);
        if (matcher.find()) {
            target.add(new MatchCandidate(
                    category,
                    normalizedPhrase,
                    matcher.start(),
                    matcher.end() - matcher.start()));
        }
    }

    private static MatchCandidate pickEarliestLongestMatch(List<MatchCandidate> matches) {
        return matches.stream()
                .min(Comparator
                        .comparingInt(MatchCandidate::startIndex)
                        .thenComparing(Comparator.comparingInt(MatchCandidate::length).reversed()))
                .orElse(null);
    }

    private static CategoryCandidate resolveFallbackCategory(
            List<CategoryCandidate> eligible, CategoryType expectedType) {
        for (CategoryCandidate category : eligible) {
            if (category.isDefault()) {
                return category;
            }
        }
        String fallbackName = expectedType == CategoryType.EXPENSE ? "otros" : "otros ingresos";
        for (CategoryCandidate category : eligible) {
            if (fallbackName.equals(TextNormalizer.normalize(category.name()))) {
                return category;
            }
        }
        return null;
    }

    private static Pattern compileWholeWordPattern(String normalizedPhrase) {
        String regex = Arrays.stream(normalizedPhrase.split("\\s+"))
                .map(Pattern::quote)
                .collect(Collectors.joining("\\s+"));
        return Pattern.compile("(?<![a-z0-9])" + regex + "(?![a-z0-9])");
    }

    private static Map<String, String> loadDefaultKeywords() {
        ClassLoader classLoader = CategoryDetector.class.getClassLoader();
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

    private static Map<String, String> parseYaml(InputStream yamlStream) {
        Yaml yaml = new Yaml(new SafeConstructor(new LoaderOptions()));
        Object loaded = yaml.load(yamlStream);
        if (!(loaded instanceof Map<?, ?> rootMap)) {
            throw new IllegalArgumentException("Formato inválido de dictionary.yml: raíz debe ser un mapa");
        }
        Object categoriesNode = rootMap.get("categories");
        if (!(categoriesNode instanceof Map<?, ?> categoriesMap) || categoriesMap.isEmpty()) {
            throw new IllegalArgumentException(
                    "Formato inválido de dictionary.yml: falta sección 'categories' no vacía");
        }

        Map<String, String> result = new LinkedHashMap<>();
        categoriesMap.forEach((rawKey, rawValue) -> {
            if (!(rawKey instanceof String keyword) || !(rawValue instanceof String target)) {
                throw new IllegalArgumentException(
                        "Cada entrada de 'categories' debe ser texto -> texto");
            }
            result.put(keyword, target);
        });
        return result;
    }

    private record KeywordRule(String keyword, String targetCategoryName, Pattern pattern) {}

    private record MatchCandidate(
            CategoryCandidate category, String matchedKeyword, int startIndex, int length) {}
}
