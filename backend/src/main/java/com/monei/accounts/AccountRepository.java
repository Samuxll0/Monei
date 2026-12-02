package com.monei.accounts;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Repositorio de cuentas. Todo acceso de usuario debe filtrar por {@code userId} mediante
 * {@link #findByIdAndUserId(Long, Long)} y nunca exponer {@code findById} sin propietario.
 */
public interface AccountRepository extends JpaRepository<Account, Long> {

    Optional<Account> findByIdAndUserId(Long id, Long userId);

    List<Account> findAllByUserId(Long userId);

    boolean existsByUserIdAndArchivedFalseAndNameIgnoreCase(Long userId, String name);

    boolean existsByUserIdAndArchivedFalse(Long userId);
}
