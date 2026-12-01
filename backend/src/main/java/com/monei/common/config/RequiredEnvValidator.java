package com.monei.common.config;

import java.util.List;
import org.springframework.boot.context.event.ApplicationEnvironmentPreparedEvent;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.context.ApplicationListener;
import org.springframework.core.Ordered;
import org.springframework.core.env.Environment;

/**
 * Valida al arranque que todas las variables de entorno requeridas por el perfil activo estén definidas.
 */
public class RequiredEnvValidator implements ApplicationListener<ApplicationEnvironmentPreparedEvent>, Ordered {

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }

    @Override
    public void onApplicationEvent(ApplicationEnvironmentPreparedEvent event) {
        validate(event.getEnvironment());
    }

    /**
     * Comprueba las variables declaradas en {@code monei.env.required} y falla indicando la faltante.
     */
    public void validate(Environment environment) {
        List<String> requiredVars = Binder.get(environment)
                .bind("monei.env.required", Bindable.listOf(String.class))
                .orElse(List.of());

        for (String varName : requiredVars) {
            String value = environment.getProperty(varName);
            if (value == null || value.isBlank() || (value.startsWith("${") && value.endsWith("}"))) {
                throw new IllegalStateException(
                        "Falta la variable de entorno requerida: " + varName
                                + ". Configúrala antes de iniciar la API (consulta README.md).");
            }
        }
    }
}
