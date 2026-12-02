package com.monei.categories;

import com.monei.auth.UserVerifiedEvent;
import java.util.List;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Siembra las categorías predeterminadas dentro de la misma transacción de verificación de correo.
 */
@Component
public class CategorySeeder {

    private final CategoryRepository categoryRepository;

    public CategorySeeder(CategoryRepository categoryRepository) {
        this.categoryRepository = categoryRepository;
    }

    @EventListener
    public void onUserVerified(UserVerifiedEvent event) {
        Long userId = event.userId();
        if (categoryRepository.existsByUserId(userId)) {
            return;
        }

        List<Category> categories = DefaultCategories.INITIAL.stream()
                .map(spec -> new Category(
                        userId,
                        spec.name(),
                        spec.type(),
                        spec.color(),
                        spec.icon(),
                        null,
                        spec.isDefault()))
                .toList();
        categoryRepository.saveAll(categories);
    }
}
