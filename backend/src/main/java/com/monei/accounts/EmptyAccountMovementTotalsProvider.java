package com.monei.accounts;

import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Implementación por defecto previa a HU-5.1 mientras la tabla {@code transactions}
 * aún no incorpora tipo de movimiento ni cuenta destino de transferencias.
 *
 * <p>En HU-5.1 se reemplazará por la consulta agregada SQL filtrada por {@code user_id}
 * sin modificar la fórmula ni la lógica de {@link AccountBalanceService}.
 */
@Component
public class EmptyAccountMovementTotalsProvider implements AccountMovementTotalsProvider {

    @Override
    public Map<Long, AccountMovementTotals> findTotalsByUserId(Long userId) {
        return Map.of();
    }
}
