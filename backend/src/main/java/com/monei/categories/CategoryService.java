package com.monei.categories;

import com.monei.categories.dto.CategoryResponse;
import com.monei.categories.dto.CreateCategoryRequest;
import com.monei.common.error.ApiException;
import com.monei.users.UserRepository;
import com.monei.users.UserStatus;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Casos de uso de consulta y creación de categorías del usuario autenticado.
 */
@Service
public class CategoryService {

    private static final int MAX_NAME_LENGTH = 40;
    private static final Pattern COMBINING_MARKS = Pattern.compile("\\p{M}+");

    private final CategoryRepository categoryRepository;
    private final UserRepository userRepository;

    public CategoryService(CategoryRepository categoryRepository, UserRepository userRepository) {
        this.categoryRepository = categoryRepository;
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public List<CategoryResponse> listCategories(Long userId, CategoryType type) {
        verifyActiveUser(userId);

        List<Category> categories = type != null
                ? categoryRepository.findAllByUserIdAndTypeOrdered(userId, type)
                : categoryRepository.findAllByUserIdOrdered(userId);

        return categories.stream()
                .map(CategoryResponse::from)
                .toList();
    }

    @Transactional
    public CategoryResponse createCategory(Long userId, CreateCategoryRequest request) {
        verifyActiveUser(userId);

        if (request == null) {
            throw validationError("Revisa los datos enviados.");
        }

        String trimmedName = normalizeAndValidateName(request.name());
        CategoryType type = request.type();
        if (type == null) {
            throw validationError("type: El tipo de categoría es obligatorio.");
        }

        String normalizedColor = CategoryCatalog.normalizeColor(request.color());
        if (!CategoryCatalog.isAllowedColor(normalizedColor)) {
            throw validationError("color: Selecciona un color válido de la paleta permitida.");
        }

        String normalizedIcon = CategoryCatalog.normalizeIcon(request.icon());
        if (!CategoryCatalog.isAllowedIcon(normalizedIcon)) {
            throw validationError("icon: Selecciona un ícono válido de la lista permitida.");
        }

        String uniquenessKey = normalizeForUniqueness(trimmedName);
        boolean duplicateExists = categoryRepository.findAllByUserIdAndTypeOrdered(userId, type).stream()
                .map(Category::getName)
                .map(CategoryService::normalizeForUniqueness)
                .anyMatch(uniquenessKey::equals);

        if (duplicateExists) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "CATEGORY_NAME_ALREADY_EXISTS",
                    "Ya tienes una categoría con ese nombre en este tipo. Elige otro nombre.");
        }

        Category category = new Category(
                userId,
                trimmedName,
                type,
                normalizedColor,
                normalizedIcon,
                null,
                false);
        Category saved = categoryRepository.save(category);
        return CategoryResponse.from(saved);
    }

    private void verifyActiveUser(Long userId) {
        userRepository.findById(userId)
                .filter(user -> user.getStatus() == UserStatus.ACTIVE)
                .orElseThrow(ApiException::unauthorized);
    }

    private static String normalizeAndValidateName(String rawName) {
        String trimmed = rawName == null ? "" : rawName.trim();
        if (trimmed.isEmpty() || trimmed.length() > MAX_NAME_LENGTH) {
            throw validationError("name: El nombre debe tener entre 1 y 40 caracteres.");
        }
        return trimmed;
    }

    private static String normalizeForUniqueness(String name) {
        String trimmed = name == null ? "" : name.trim();
        String decomposed = Normalizer.normalize(trimmed, Normalizer.Form.NFD);
        return COMBINING_MARKS.matcher(decomposed).replaceAll("").toLowerCase(Locale.ROOT);
    }

    private static ApiException validationError(String detail) {
        return new ApiException(
                HttpStatus.BAD_REQUEST,
                "VALIDATION_ERROR",
                "Revisa los datos enviados.",
                List.of(detail));
    }
}
