package com.monei.categories;

import com.monei.categories.dto.CategoryResponse;
import com.monei.common.error.ApiException;
import com.monei.users.UserRepository;
import com.monei.users.UserStatus;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Casos de uso de consulta de categorías del usuario autenticado.
 */
@Service
public class CategoryService {

    private final CategoryRepository categoryRepository;
    private final UserRepository userRepository;

    public CategoryService(CategoryRepository categoryRepository, UserRepository userRepository) {
        this.categoryRepository = categoryRepository;
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public List<CategoryResponse> listCategories(Long userId, CategoryType type) {
        userRepository.findById(userId)
                .filter(user -> user.getStatus() == UserStatus.ACTIVE)
                .orElseThrow(ApiException::unauthorized);

        List<Category> categories = type != null
                ? categoryRepository.findAllByUserIdAndTypeOrdered(userId, type)
                : categoryRepository.findAllByUserIdOrdered(userId);

        return categories.stream()
                .map(CategoryResponse::from)
                .toList();
    }
}
