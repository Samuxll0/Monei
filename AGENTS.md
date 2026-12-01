# Reglas globales de trabajo — Monei

Monorepo del proyecto **Monei** (`/backend` y `/frontend`). Estas reglas aplican siempre en todo el repositorio.

## 1. Lectura obligatoria por MCP de Obsidian
Al iniciar **cada tarea**, lee por el MCP de Obsidian las notas vigentes (no asumas su contenido de memoria):
- `Monei/Contexto/00 - Contexto del proyecto.md` — lee siempre las secciones de **Reglas del dominio**, **Convenciones transversales**, **Decisiones de arquitectura** y **Stack** (no se resumen aquí).
- `Monei/Documento de requisitos/02 - Documento de Requisitos.md` — solo los `RF`, `RNF` y `RN` que tocan la historia actual.
- `Monei/Api Map y BD/03 - Mapa de la API y la BD.md` — tablas, columnas, restricciones y rutas afectadas.
- `Monei/Epicas/Epica XX - ...md` — la épica e historia concretas a trabajar (y `Monei/Indice/01 - Índice del backlog.md` si necesitas consultar versión u orden).

## 2. Dueño por tema y manejo de diferencias
- **00 - Contexto del proyecto:** stack, reglas del dominio y convenciones transversales (nada puede contradecirlo).
- **02 - Documento de Requisitos:** comportamiento, `RF`/`RNF`/`RN` y prioridades.
- **03 - Mapa de la API y la BD:** nombres exactos de tablas, columnas, restricciones y rutas.
- **Épica (historia de usuario):** implementación, criterios de aceptación, pruebas requeridas y «Fuera de alcance».

**Ante una diferencia entre documentos:** sigue al dueño del tema, **no improvises una tercera opción** y avisa al usuario citando ambos textos para corregir el otro documento.

## 3. Alcance, diseño y seguridad
- **Una historia a la vez**, solo con los `RF`/`RNF`/`RN` que la tocan.
- **«Fuera de alcance» de la historia se respeta.** Si un `RF` del documento `02` exige algo marcado como fuera de alcance, plantéalo en el plan y espera la decisión del usuario.
- **Antes de crear una tabla, columna o endpoint**, búscalo en `03 - Mapa de la API y la BD`; si no está, **no lo inventes**: proponlo en el plan.
- **No cambies** stack, dependencias principales, versiones ni estructura sin preguntar primero.
- **Si algo es ambiguo o aparece como «decisión a confirmar»**, pregunta antes de asumir.
- **Si la tarea toca autenticación, saldos o permisos**, explica explícitamente el riesgo y qué pruebas se ejecutaron.

## 4. Flujo de trabajo
1. **Plan:** verifica dependencias, lista archivos y migraciones (nombres exactos del mapa `03`) y expón dudas o conflictos.
2. **Espera `"ok"` del usuario** antes de escribir código o editar archivos.
3. **Implementar:** aplica únicamente lo aprobado apoyándote en las skills del repo (`backend-spring`, `frontend-react-pwa`, `qa-pruebas`, `seguridad-revision`).
4. **Cierre:** informa criterios cumplidos, pruebas ejecutadas, riesgos (si aplica), pruebas manuales sugeridas, petición de Postman y actualizaciones necesarias al mapa `03`.

**Nunca** hagas `git commit`, **nunca** muevas tarjetas en Jira y **nunca** marques como hecha la prueba manual.

## 5. Recursos y limpieza al terminar
- Usa siempre comandos de **un solo uso** (sin modo watch ni procesos interactivos persistentes).
- Al terminar, detén servidores, watchers y contenedores (`docker compose down`, Testcontainers, MailHog) y compruébalo verificando `docker ps` y que los puertos `8080` y `5173` estén libres.

## 6. Delegación a subagentes o workers
- Si en futuras tareas se delegan subtareas a subagentes o workers, mantén a **Neon** en la coordinación y asigna **Gemini 4 Hydrogen** a los workers de ejecución rutinaria.
