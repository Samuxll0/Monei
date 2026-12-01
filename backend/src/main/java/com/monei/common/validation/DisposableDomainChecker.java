package com.monei.common.validation;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * Verifica si un dominio pertenece a la lista editable de correos desechables.
 */
@Component
public class DisposableDomainChecker {

    private final String externalPath;
    private final Set<String> classpathDomains;
    private volatile long lastModified = -1L;
    private volatile Set<String> cachedExternalDomains = Set.of();

    public DisposableDomainChecker(@Value("${monei.email.disposable-domains-path:}") String externalPath) {
        this.externalPath = externalPath == null ? "" : externalPath.trim();
        this.classpathDomains = loadFromClasspath();
    }

    public boolean isDisposable(String domain) {
        if (domain == null || domain.isBlank()) {
            return false;
        }
        String normalized = domain.trim().toLowerCase(Locale.ROOT);
        Set<String> domains = resolveDomains();
        if (domains.contains(normalized)) {
            return true;
        }
        for (String candidate : domains) {
            if (normalized.endsWith("." + candidate)) {
                return true;
            }
        }
        return false;
    }

    private Set<String> resolveDomains() {
        if (externalPath.isEmpty()) {
            return classpathDomains;
        }
        Path path = Path.of(externalPath);
        if (!Files.isRegularFile(path)) {
            return classpathDomains;
        }
        try {
            long currentModified = Files.getLastModifiedTime(path).toMillis();
            if (currentModified != lastModified) {
                cachedExternalDomains = parseLines(Files.readString(path, StandardCharsets.UTF_8));
                lastModified = currentModified;
            }
            return cachedExternalDomains;
        } catch (IOException ex) {
            return classpathDomains;
        }
    }

    private Set<String> loadFromClasspath() {
        ClassPathResource resource = new ClassPathResource("disposable-domains.txt");
        if (!resource.exists()) {
            return Set.of();
        }
        try {
            String content = resource.getContentAsString(StandardCharsets.UTF_8);
            return parseLines(content);
        } catch (IOException ex) {
            return Set.of();
        }
    }

    private Set<String> parseLines(String content) {
        return content.lines()
                .map(String::trim)
                .filter(line -> !line.isEmpty() && !line.startsWith("#"))
                .map(line -> line.toLowerCase(Locale.ROOT))
                .collect(Collectors.toUnmodifiableSet());
    }
}
