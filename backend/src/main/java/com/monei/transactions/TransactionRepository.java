package com.monei.transactions;

import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Repositorio de movimientos. Todo acceso de usuario debe filtrar por {@code userId}.
 */
public interface TransactionRepository extends JpaRepository<Transaction, Long> {

    Optional<Transaction> findByIdAndUserId(Long id, Long userId);

    Page<Transaction> findAllByUserIdOrderByOccurredOnDescIdDesc(Long userId, Pageable pageable);
}
