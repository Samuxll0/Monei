package com.monei.common.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Habilita tareas programadas fuera del perfil de pruebas automáticas.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "monei.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class SchedulingConfig {
}
