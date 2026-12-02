package com.monei.tags;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Repositorio de etiquetas. Todo acceso de usuario debe filtrar por {@code userId}.
 */
public interface TagRepository extends JpaRepository<Tag, Long> {

    List<Tag> findAllByUserIdOrderByNameAsc(Long userId);
}
