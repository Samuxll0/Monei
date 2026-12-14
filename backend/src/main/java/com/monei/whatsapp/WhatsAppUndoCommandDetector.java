package com.monei.whatsapp;

import com.monei.nlp.TextNormalizer;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Reconoce comandos breves de deshacer enviados por WhatsApp a partir de una lista editable de
 * frases normalizadas.
 */
@Component
public class WhatsAppUndoCommandDetector {

    public static final List<String> DEFAULT_COMMANDS = List.of(
            "borrar ultimo",
            "deshacer",
            "eliminar ultimo");

    private static final Pattern EDGE_PUNCTUATION_PATTERN =
            Pattern.compile("^[\\p{Punct}¡¿]+|[\\p{Punct}¡¿]+$");

    private final Set<String> normalizedCommands;

    @Autowired
    public WhatsAppUndoCommandDetector() {
        this(DEFAULT_COMMANDS);
    }

    public WhatsAppUndoCommandDetector(List<String> commands) {
        Objects.requireNonNull(commands, "commands no puede ser nulo");
        this.normalizedCommands = commands.stream()
                .map(WhatsAppUndoCommandDetector::normalizeCandidate)
                .filter(value -> !value.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }

    public boolean isUndoCommand(String rawText) {
        String normalized = normalizeCandidate(rawText);
        return !normalized.isEmpty() && normalizedCommands.contains(normalized);
    }

    private static String normalizeCandidate(String rawText) {
        String normalized = TextNormalizer.normalize(rawText);
        if (normalized.isEmpty()) {
            return "";
        }
        String withoutPunctuation = EDGE_PUNCTUATION_PATTERN.matcher(normalized).replaceAll("").trim();
        return TextNormalizer.normalize(withoutPunctuation);
    }
}
