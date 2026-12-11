package com.monei.nlp;

import com.monei.accounts.AccountType;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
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
 * Detector puro en Java de la cuenta financiera desde texto normalizado, reutilizando sinónimos
 * editables por tipo y respetando cuentas activas, predeterminada y ambigüedad.
 */
public class AccountDetector {

    public static final String DEFAULT_DICTIONARY_RESOURCE = "nlp/dictionary.yml";

    private static final Pattern PREPOSITION_START_PATTERN = Pattern.compile(
            "(?<![a-z0-9])(con|en|desde|de)\\s+(?=[a-z0-9])");
    private static final Pattern FOLLOWING_WORDS_PATTERN = Pattern.compile(
            "^([a-z0-9]+(?:\\s+[a-z0-9]+){0,3})(?![a-z0-9])");
    private static final Pattern STOP_WORD_PATTERN =
            Pattern.compile("^(?:con|en|desde|de|por|para|y|o)$");
    private static final Pattern PURE_NUMBER_PATTERN = Pattern.compile("^\\d+$");
    private static final Pattern OPTIONAL_PREFIX_PATTERN =
            Pattern.compile("^(?:la|el|mi|cuenta)\\s+");

    private static final Set<String> EXPLICIT_ACCOUNT_PREPOSITIONS = Set.of("con", "desde");
    private static final Set<String> NON_ACCOUNT_WORDS = Set.of(
            "amigos", "amigo", "amigas", "familia", "pareja", "novio", "novia",
            "esposo", "esposa", "mama", "papa", "propina", "iva", "descuento",
            "envio", "domicilio", "impuesto", "intereses", "hielo", "queso",
            "leche", "pan", "arroz", "todos", "nadie", "el", "ella", "ellos",
            "ayer", "hoy", "manana", "tarjetas");

    private final Map<String, AccountType> typeSynonyms;

    public AccountDetector() {
        this(loadDefaultSynonyms());
    }

    public static AccountDetector fromYaml(InputStream yamlStream) {
        Objects.requireNonNull(yamlStream, "yamlStream no puede ser nulo");
        return new AccountDetector(parseYaml(yamlStream));
    }

    public AccountDetector(Map<String, AccountType> typeSynonyms) {
        Objects.requireNonNull(typeSynonyms, "typeSynonyms no puede ser nulo");
        if (typeSynonyms.isEmpty()) {
            throw new IllegalArgumentException("El diccionario de sinónimos de cuentas no puede estar vacío");
        }
        Map<String, AccountType> normalized = new LinkedHashMap<>();
        typeSynonyms.forEach((rawKey, type) -> {
            String key = TextNormalizer.normalize(rawKey);
            if (key.isEmpty()) {
                throw new IllegalArgumentException("El sinónimo de cuenta no puede estar vacío");
            }
            Objects.requireNonNull(type, "AccountType no puede ser nulo para " + key);
            normalized.put(key, type);
        });
        this.typeSynonyms = Map.copyOf(normalized);
    }

    public DetectedAccount detect(String normalizedText, List<AccountCandidate> userAccounts) {
        List<AccountCandidate> allAccounts = userAccounts == null
                ? List.of()
                : userAccounts.stream().filter(Objects::nonNull).toList();
        List<AccountCandidate> activeAccounts = allAccounts.stream()
                .filter(account -> !account.archived())
                .toList();
        List<AccountCandidate> archivedAccounts = allAccounts.stream()
                .filter(AccountCandidate::archived)
                .toList();

        AccountCandidate defaultAccount = activeAccounts.stream()
                .filter(AccountCandidate::isDefault)
                .findFirst()
                .orElse(null);

        if (normalizedText == null || normalizedText.isBlank()) {
            return resolveDefaultOrEmpty(defaultAccount);
        }

        List<MentionFragment> mentions = extractMentionFragments(normalizedText);
        for (MentionFragment mention : mentions) {
            for (String candidateTerm : mention.candidateTerms()) {
                List<AccountCandidate> matchedActive = findMatchingAccounts(candidateTerm, activeAccounts);
                if (matchedActive.size() == 1) {
                    return DetectedAccount.matched(matchedActive.getFirst());
                }
                if (matchedActive.size() >= 2) {
                    AccountCandidate defaultAmongMatches = matchedActive.stream()
                            .filter(AccountCandidate::isDefault)
                            .findFirst()
                            .orElse(null);
                    if (defaultAmongMatches != null) {
                        return DetectedAccount.matchedAmbiguousWithDefault(
                                defaultAmongMatches, matchedActive);
                    }
                    String candidateNames = matchedActive.stream()
                            .map(AccountCandidate::name)
                            .collect(Collectors.joining(", "));
                    return DetectedAccount.ambiguous(
                            matchedActive,
                            "Tienes varias cuentas que coinciden: " + candidateNames
                                    + ". Escribe con cuál pagaste.");
                }
            }
        }

        for (MentionFragment mention : mentions) {
            for (String candidateTerm : mention.candidateTerms()) {
                List<AccountCandidate> matchedArchived = findMatchingByName(candidateTerm, archivedAccounts);
                if (!matchedArchived.isEmpty()) {
                    AccountCandidate archived = matchedArchived.getFirst();
                    return DetectedAccount.notFound(
                            "La cuenta «" + archived.name()
                                    + "» está archivada y no se puede usar. Restáurala o elige otra cuenta activa.");
                }
            }
            for (String candidateTerm : mention.candidateTerms()) {
                if (typeSynonyms.containsKey(candidateTerm)) {
                    return DetectedAccount.notFound(
                            "No encontré una cuenta activa para «" + candidateTerm
                                    + "». Revisa tus cuentas en la app.");
                }
            }
            if (mention.isExplicitMention()) {
                String primaryTerm = mention.primaryTerm();
                if (!primaryTerm.isEmpty() && !NON_ACCOUNT_WORDS.contains(primaryTerm)) {
                    return DetectedAccount.notFound(
                            "No encontré una cuenta activa llamada «" + primaryTerm
                                    + "». Revisa el nombre o créala en la app.");
                }
            }
        }

        return resolveDefaultOrEmpty(defaultAccount);
    }

    private static DetectedAccount resolveDefaultOrEmpty(AccountCandidate defaultAccount) {
        if (defaultAccount != null) {
            return DetectedAccount.assumedDefault(defaultAccount);
        }
        return DetectedAccount.noActiveAccounts(
                "No tienes una cuenta activa predeterminada. Crea una cuenta en la app antes de registrar movimientos.");
    }

    private List<AccountCandidate> findMatchingAccounts(
            String term, List<AccountCandidate> accounts) {
        List<AccountCandidate> byName = findMatchingByName(term, accounts);
        if (!byName.isEmpty()) {
            return byName;
        }
        AccountType synonymType = typeSynonyms.get(term);
        if (synonymType != null) {
            return accounts.stream()
                    .filter(account -> account.type() == synonymType)
                    .toList();
        }
        return List.of();
    }

    private List<AccountCandidate> findMatchingByName(
            String term, List<AccountCandidate> accounts) {
        if (term.isEmpty() || accounts.isEmpty()) {
            return List.of();
        }
        List<AccountCandidate> exactMatches = new ArrayList<>();
        for (AccountCandidate account : accounts) {
            if (TextNormalizer.normalize(account.name()).equals(term)) {
                exactMatches.add(account);
            }
        }
        if (!exactMatches.isEmpty()) {
            return exactMatches;
        }

        if (term.length() < 3) {
            return List.of();
        }

        List<AccountCandidate> wordOrPrefixMatches = new ArrayList<>();
        for (AccountCandidate account : accounts) {
            String normalizedName = TextNormalizer.normalize(account.name());
            if (normalizedName.isEmpty()) {
                continue;
            }
            if (normalizedName.startsWith(term) || containsWholeWordOrWordPrefix(normalizedName, term)) {
                wordOrPrefixMatches.add(account);
            }
        }
        return wordOrPrefixMatches;
    }

    private static boolean containsWholeWordOrWordPrefix(String normalizedAccountName, String term) {
        Pattern wholeWord = Pattern.compile("(?<![a-z0-9])" + Pattern.quote(term) + "(?![a-z0-9])");
        if (wholeWord.matcher(normalizedAccountName).find()) {
            return true;
        }
        if (!term.contains(" ")) {
            for (String word : normalizedAccountName.split("\\s+")) {
                if (word.startsWith(term)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static List<MentionFragment> extractMentionFragments(String normalizedText) {
        List<MentionFragment> fragments = new ArrayList<>();
        Matcher matcher = PREPOSITION_START_PATTERN.matcher(normalizedText);
        while (matcher.find()) {
            String preposition = matcher.group(1);
            Matcher phraseMatcher =
                    FOLLOWING_WORDS_PATTERN.matcher(normalizedText.substring(matcher.end()));
            if (!phraseMatcher.find()) {
                continue;
            }
            String rawPhrase = phraseMatcher.group(1);
            List<String> cleanTokens = trimTrailingBoundaryTokens(rawPhrase);
            if (cleanTokens.isEmpty()) {
                continue;
            }
            boolean hasCuentaKeyword = "cuenta".equals(cleanTokens.getFirst());
            List<String> candidateTerms = buildCandidateTerms(cleanTokens);
            if (candidateTerms.isEmpty()) {
                continue;
            }
            boolean isExplicit = EXPLICIT_ACCOUNT_PREPOSITIONS.contains(preposition) || hasCuentaKeyword;
            fragments.add(new MentionFragment(isExplicit, candidateTerms));
        }
        return fragments;
    }

    private static List<String> trimTrailingBoundaryTokens(String rawPhrase) {
        List<String> result = new ArrayList<>();
        for (String token : rawPhrase.split("\\s+")) {
            if (STOP_WORD_PATTERN.matcher(token).matches()
                    || PURE_NUMBER_PATTERN.matcher(token).matches()) {
                break;
            }
            result.add(token);
        }
        return result;
    }

    private static List<String> buildCandidateTerms(List<String> tokens) {
        LinkedHashSet<String> terms = new LinkedHashSet<>();
        for (int end = tokens.size(); end >= 1; end--) {
            String subphrase = String.join(" ", tokens.subList(0, end));
            terms.add(subphrase);
            String stripped = stripOptionalPrefixes(subphrase);
            if (!stripped.isEmpty()) {
                terms.add(stripped);
            }
        }
        return List.copyOf(terms);
    }

    private static String stripOptionalPrefixes(String phrase) {
        String current = phrase;
        while (true) {
            String next = OPTIONAL_PREFIX_PATTERN.matcher(current).replaceFirst("").trim();
            if (next.equals(current)) {
                return current;
            }
            current = next;
        }
    }

    private static Map<String, AccountType> loadDefaultSynonyms() {
        ClassLoader classLoader = AccountDetector.class.getClassLoader();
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

    private static Map<String, AccountType> parseYaml(InputStream yamlStream) {
        Yaml yaml = new Yaml(new SafeConstructor(new LoaderOptions()));
        Object loaded = yaml.load(yamlStream);
        if (!(loaded instanceof Map<?, ?> rootMap)) {
            throw new IllegalArgumentException("Formato inválido de dictionary.yml: raíz debe ser un mapa");
        }
        Object synonymsNode = rootMap.get("accountTypeSynonyms");
        if (!(synonymsNode instanceof Map<?, ?> synonymsMap) || synonymsMap.isEmpty()) {
            throw new IllegalArgumentException(
                    "Formato inválido de dictionary.yml: falta sección 'accountTypeSynonyms' no vacía");
        }

        Map<String, AccountType> result = new LinkedHashMap<>();
        synonymsMap.forEach((rawKey, rawValue) -> {
            if (!(rawKey instanceof String synonym) || !(rawValue instanceof String typeName)) {
                throw new IllegalArgumentException(
                        "Cada entrada de 'accountTypeSynonyms' debe ser texto -> AccountType");
            }
            AccountType accountType = AccountType.valueOf(typeName.trim().toUpperCase(Locale.ROOT));
            result.put(synonym, accountType);
        });
        return result;
    }

    private record MentionFragment(boolean isExplicitMention, List<String> candidateTerms) {
        private String primaryTerm() {
            String candidate = candidateTerms.getFirst();
            String stripped = stripOptionalPrefixes(candidate);
            return stripped.isEmpty() ? candidate : stripped;
        }
    }
}
