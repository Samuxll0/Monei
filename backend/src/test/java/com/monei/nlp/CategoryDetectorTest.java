package com.monei.nlp;

import static org.assertj.core.api.Assertions.assertThat;

import com.monei.categories.CategoryType;
import com.monei.categories.DefaultCategories;
import com.monei.transactions.TransactionType;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

class CategoryDetectorTest {

    private final CategoryDetector detector = new CategoryDetector();

    private static List<CategoryCandidate> defaultUserCategories() {
        List<CategoryCandidate> list = new ArrayList<>();
        long id = 1L;
        for (DefaultCategories.Spec spec : DefaultCategories.INITIAL) {
            list.add(new CategoryCandidate(id++, spec.name(), spec.type(), spec.isDefault()));
        }
        return list;
    }

    static Stream<Arguments> baseDictionaryCases() {
        return Stream.of(
                Arguments.of("gasté 20000 en almuerzo", TransactionType.EXPENSE, "Comida", "almuerzo"),
                Arguments.of("cena con amigos 45000", TransactionType.EXPENSE, "Comida", "cena"),
                Arguments.of("desayuno 12000", TransactionType.EXPENSE, "Comida", "desayuno"),
                Arguments.of("compré mercado 150k", TransactionType.EXPENSE, "Comida", "mercado"),
                Arguments.of("restaurante 80000", TransactionType.EXPENSE, "Comida", "restaurante"),
                Arguments.of("CAFÉ 8000", TransactionType.EXPENSE, "Comida", "cafe"),
                Arguments.of("taxi 15000", TransactionType.EXPENSE, "Transporte", "taxi"),
                Arguments.of("uber al centro 18000", TransactionType.EXPENSE, "Transporte", "uber"),
                Arguments.of("bus 3200", TransactionType.EXPENSE, "Transporte", "bus"),
                Arguments.of("gasolina 60000", TransactionType.EXPENSE, "Transporte", "gasolina"),
                Arguments.of("peaje 14500", TransactionType.EXPENSE, "Transporte", "peaje"),
                Arguments.of("pagué arriendo 1.200.000", TransactionType.EXPENSE, "Vivienda", "arriendo"),
                Arguments.of("agua 55000", TransactionType.EXPENSE, "Vivienda", "agua"),
                Arguments.of("luz 70000", TransactionType.EXPENSE, "Vivienda", "luz"),
                Arguments.of("internet 95000", TransactionType.EXPENSE, "Vivienda", "internet"),
                Arguments.of("droga 25000", TransactionType.EXPENSE, "Salud", "droga"),
                Arguments.of("MÉDICO 120000", TransactionType.EXPENSE, "Salud", "medico"),
                Arguments.of("cita odontologica 80000", TransactionType.EXPENSE, "Salud", "cita"),
                Arguments.of("cine 32000", TransactionType.EXPENSE, "Entretenimiento", "cine"),
                Arguments.of("netflix 29900", TransactionType.EXPENSE, "Entretenimiento", "netflix"),
                Arguments.of("salida sabado 50000", TransactionType.EXPENSE, "Entretenimiento", "salida"),
                Arguments.of("recibí sueldo 2.500.000", TransactionType.INCOME, "Salario", "sueldo"),
                Arguments.of("me pagaron salario 3 millones", TransactionType.INCOME, "Salario", "salario"),
                Arguments.of("NÓMINA quincenal 1.500.000", TransactionType.INCOME, "Salario", "nomina"));
    }

    @ParameterizedTest(name = "{0} -> {2} ({3})")
    @MethodSource("baseDictionaryCases")
    void detectaTodasLasCategoriasBaseDelDiccionario(
            String rawInput,
            TransactionType type,
            String expectedCategoryName,
            String expectedKeyword) {
        String normalized = TextNormalizer.normalize(rawInput);

        DetectedCategory result = detector.detect(normalized, type, defaultUserCategories());

        assertThat(result.fallback()).isFalse();
        assertThat(result.category().name()).isEqualTo(expectedCategoryName);
        assertThat(result.matchedKeyword()).isEqualTo(expectedKeyword);
    }

    @ParameterizedTest(name = "desconocida gasto: [{0}]")
    @ValueSource(strings = {"regalo sorpresa 40000", "papeleria 12000", "", "   "})
    void palabraDesconocidaEnGastoUsaOtrosYMarcaFallback(String rawInput) {
        DetectedCategory result = detector.detect(
                TextNormalizer.normalize(rawInput),
                TransactionType.EXPENSE,
                defaultUserCategories());

        assertThat(result.fallback()).isTrue();
        assertThat(result.category().name()).isEqualTo("Otros");
        assertThat(result.matchedKeyword()).isNull();
    }

    @ParameterizedTest(name = "desconocida ingreso: [{0}]")
    @ValueSource(strings = {"regalo en efectivo 100000", "reembolso amigo 50000", ""})
    void palabraDesconocidaEnIngresoUsaOtrosIngresosYMarcaFallback(String rawInput) {
        DetectedCategory result = detector.detect(
                TextNormalizer.normalize(rawInput),
                TransactionType.INCOME,
                defaultUserCategories());

        assertThat(result.fallback()).isTrue();
        assertThat(result.category().name()).isEqualTo("Otros ingresos");
        assertThat(result.matchedKeyword()).isNull();
    }

    @Test
    void priorizaCategoriaPersonalizadaDelUsuarioSobreDiccionarioGeneral() {
        List<CategoryCandidate> categories = new ArrayList<>(defaultUserCategories());
        categories.add(new CategoryCandidate(100L, "Mascotas", CategoryType.EXPENSE, false));
        categories.add(new CategoryCandidate(101L, "Café", CategoryType.EXPENSE, false));
        categories.add(new CategoryCandidate(102L, "Gimnasio", CategoryType.EXPENSE, false));

        DetectedCategory mascotas = detector.detect(
                TextNormalizer.normalize("compré comida y snacks para mascotas 40000"),
                TransactionType.EXPENSE,
                categories);
        assertThat(mascotas.fallback()).isFalse();
        assertThat(mascotas.category().name()).isEqualTo("Mascotas");

        DetectedCategory cafe = detector.detect(
                TextNormalizer.normalize("gasté 8000 en café"),
                TransactionType.EXPENSE,
                categories);
        assertThat(cafe.fallback()).isFalse();
        assertThat(cafe.category().name()).isEqualTo("Café");

        DetectedCategory firstCustom = detector.detect(
                TextNormalizer.normalize("gasté en gimnasio y mascotas"),
                TransactionType.EXPENSE,
                categories);
        assertThat(firstCustom.fallback()).isFalse();
        assertThat(firstCustom.category().name()).isEqualTo("Gimnasio");
    }

    @Test
    void siCategoriaBaseFueEliminadaORenombradaCaeEnOtros() {
        List<CategoryCandidate> withoutComida = defaultUserCategories().stream()
                .filter(category -> !"Comida".equals(category.name()))
                .toList();

        DetectedCategory deleted = detector.detect(
                TextNormalizer.normalize("gasté 20000 en almuerzo"),
                TransactionType.EXPENSE,
                withoutComida);
        assertThat(deleted.fallback()).isTrue();
        assertThat(deleted.category().name()).isEqualTo("Otros");

        List<CategoryCandidate> renamedComida = defaultUserCategories().stream()
                .map(category -> "Comida".equals(category.name())
                        ? new CategoryCandidate(category.id(), "Alimentación", category.type(), false)
                        : category)
                .toList();

        DetectedCategory fallbackRenamed = detector.detect(
                TextNormalizer.normalize("gasté 20000 en almuerzo"),
                TransactionType.EXPENSE,
                renamedComida);
        assertThat(fallbackRenamed.fallback()).isTrue();
        assertThat(fallbackRenamed.category().name()).isEqualTo("Otros");

        DetectedCategory explicitRenamed = detector.detect(
                TextNormalizer.normalize("gasté 20000 en alimentación"),
                TransactionType.EXPENSE,
                renamedComida);
        assertThat(explicitRenamed.fallback()).isFalse();
        assertThat(explicitRenamed.category().name()).isEqualTo("Alimentación");
    }

    @Test
    void soloProponeCategoriasDelTipoDetectado() {
        List<CategoryCandidate> categories = defaultUserCategories();

        DetectedCategory salaryAsExpense = detector.detect(
                TextNormalizer.normalize("gasté 20000 en salario"),
                TransactionType.EXPENSE,
                categories);
        assertThat(salaryAsExpense.fallback()).isTrue();
        assertThat(salaryAsExpense.category().name()).isEqualTo("Otros");

        DetectedCategory lunchAsIncome = detector.detect(
                TextNormalizer.normalize("recibí 20000 de almuerzo"),
                TransactionType.INCOME,
                categories);
        assertThat(lunchAsIncome.fallback()).isTrue();
        assertThat(lunchAsIncome.category().name()).isEqualTo("Otros ingresos");

        DetectedCategory salaryWithTaxiAsIncome = detector.detect(
                TextNormalizer.normalize("recibí 100k de salario por taxi"),
                TransactionType.INCOME,
                categories);
        assertThat(salaryWithTaxiAsIncome.fallback()).isFalse();
        assertThat(salaryWithTaxiAsIncome.category().name()).isEqualTo("Salario");
    }

    static Stream<Arguments> conflictingKeywordsCases() {
        return Stream.of(
                Arguments.of("almuerzo y taxi", "Comida", "almuerzo"),
                Arguments.of("taxi y almuerzo", "Transporte", "taxi"),
                Arguments.of("almuerzo y transporte", "Comida", "almuerzo"),
                Arguments.of("cine después de cena", "Entretenimiento", "cine"));
    }

    @ParameterizedTest(name = "en conflicto gana la primera: [{0}] -> {1}")
    @MethodSource("conflictingKeywordsCases")
    void conVariasPalabrasEnConflictoGanaLaPrimeraPorPosicion(
            String rawInput, String expectedCategory, String expectedKeyword) {
        DetectedCategory result = detector.detect(
                TextNormalizer.normalize(rawInput),
                TransactionType.EXPENSE,
                defaultUserCategories());

        assertThat(result.fallback()).isFalse();
        assertThat(result.category().name()).isEqualTo(expectedCategory);
        assertThat(result.matchedKeyword()).isEqualTo(expectedKeyword);
    }

    @ParameterizedTest(name = "sin falso positivo por fragmento: [{0}]")
    @ValueSource(strings = {
        "buscando un buso 50000",
        "luzco bien 20000",
        "citación judicial 30000",
        "supermercado gigante 90000",
        "salidas nocturnas 40000"
    })
    void noConfundeFragmentosDentroDeOtrasPalabras(String rawInput) {
        DetectedCategory result = detector.detect(
                TextNormalizer.normalize(rawInput),
                TransactionType.EXPENSE,
                defaultUserCategories());

        assertThat(result.fallback()).isTrue();
        assertThat(result.category().name()).isEqualTo("Otros");
    }

    @Test
    void permiteEditarDiccionarioExternoSinRecompilarCodigo(@TempDir Path tempDir) throws IOException {
        Path externalYaml = tempDir.resolve("custom-dictionary.yml");
        Files.writeString(externalYaml, """
                categories:
                  parqueadero: Transporte
                """);

        CategoryDetector externalDetector = CategoryDetector.fromPath(externalYaml);
        DetectedCategory result = externalDetector.detect(
                TextNormalizer.normalize("parqueadero 6000"),
                TransactionType.EXPENSE,
                defaultUserCategories());

        assertThat(result.fallback()).isFalse();
        assertThat(result.category().name()).isEqualTo("Transporte");
        assertThat(result.matchedKeyword()).isEqualTo("parqueadero");
    }

    @Test
    void aislaCategoriasPersonalizadasEntreDosUsuarios() {
        List<CategoryCandidate> userACategories = new ArrayList<>(defaultUserCategories());
        userACategories.add(new CategoryCandidate(200L, "Mascotas", CategoryType.EXPENSE, false));
        List<CategoryCandidate> userBCategories = defaultUserCategories();

        String message = TextNormalizer.normalize("gasté 35000 en mascotas");

        DetectedCategory forUserA = detector.detect(message, TransactionType.EXPENSE, userACategories);
        DetectedCategory forUserB = detector.detect(message, TransactionType.EXPENSE, userBCategories);

        assertThat(forUserA.fallback()).isFalse();
        assertThat(forUserA.category().name()).isEqualTo("Mascotas");
        assertThat(forUserB.fallback()).isTrue();
        assertThat(forUserB.category().name()).isEqualTo("Otros");
    }
}
