---
name: historia
description: "Implementa una historia de usuario de Monei (por ejemplo /historia HU-3.1) en tres fases estrictas: análisis y plan, implementación guiada por skills, y verificación de cierre."
---

# Flujo de historia de usuario (`/historia`)

Toma el ID de historia del argumento con el que se invocó `/historia` (por ejemplo, `HU-3.1`). Si no se indicó ningún ID, pregúntamelo y detente.

Trabaja esta historia en tres fases. **Sin mi "ok" no pasas de la Fase 1 ni modificas archivos.**

---

## FASE 1 - Entender y planear (solo lectura)

1. Con el MCP de Obsidian lee:
   - `"00 - Contexto del proyecto"`: reglas del dominio y convenciones.
   - La nota de la épica: solo `"Notas técnicas"` y el bloque completo de esta historia (alcance, reglas, criterios, pruebas, fuera de alcance).
   - `"02 - Documento de Requisitos"`: los RF cuya columna `"Origen"` incluya esta HU, los RNF que la mencionen (o a su épica) y las RN que la toquen.
   - `"03 - Mapa de la API y la BD"`: las tablas y rutas que nacen o se amplían en esta HU y las que ya usa.
2. **Dependencias:** el estado vive en Jira, no lo tienes. Comprueba sus historias prerrequisito en el repo (`git log --grep "<ID-prerrequisito>"`, `db/migration`, rutas y componentes existentes). Si falta alguna, dímelo y para.
3. **Diferencias entre documentos:** aplica la regla de dueño por tema de las reglas globales y avísame citando ambos textos.
4. **Respóndeme en formato compacto con viñetas (máximo 45 líneas):**
   - `a.` RF/RNF/RN que cubres.
   - `b.` Del mapa 03: qué tablas y rutas ya existen (las reutilizas) y cuáles creas, con nombres exactos; nombre de la migración nueva (siguiente número libre); si la tabla nueva tiene `user_id` y `HU-17.4` ya existe, confirmar que se agregará a `AccountDeletionService`.
   - `c.` Archivos a crear o modificar, en backend y frontend.
   - `d.` Pantallas: ruta, y estados de carga, vacío y error a 360 px.
   - `e.` Skills: siempre `qa-pruebas`, más las de `backend-spring`, `frontend-react-pwa` y `seguridad-revision` que apliquen.
   - `f.` Pruebas: una por criterio de aceptación, más la de dos usuarios si toca datos del usuario.
   - `g.` Riesgos, si toca autenticación, saldos o permisos.
   - `h.` Dudas, `"decisiones a confirmar"` y cualquier punto donde la historia y el documento de requisitos se contradigan (incluido `"Fuera de alcance"`). Si hay citas de discrepancias entre documentos, inclúyelas en un bloque corto aparte debajo.
5. Si la historia necesita algo que el mapa 03 no tiene, propónlo aquí; no lo inventes después.

Termina esta fase exactamente con: **"Espero tu ok"**.

---

## FASE 2 - Implementar (solo tras mi "ok")

1. Lee primero el `SKILL.md` de cada skill seleccionada en la Fase 1 y sigue su lista de verificación. Implementa **SOLO** esta historia. Móvil primero (360 px).
2. Respeta `"Fuera de alcance"` tal como quedó acordado en el plan.
3. No edites migraciones aplicadas. No cambies dependencias ni versiones sin preguntar.
4. Si surge algo no previsto que cambie alcance, tablas o rutas: para y pregúntame antes de seguir.
5. Escribe las pruebas de `"Pruebas requeridas"`, incluida la de dos usuarios si aplica.
6. Si hay API, crea o actualiza la petición en Postman con el MCP.

---

## FASE 3 - Cierre

Ejecuta, en modo de un solo uso (sin watch):
- **Backend:** `mvn verify` (con Testcontainers).
- **Frontend:** `lint`, `tsc --noEmit`, `vitest run` y `build`.
- **Secretos:** revisa `git diff` verificando que no haya contraseñas, tokens, claves privadas ni datos sensibles en `VITE_` o en la colección de Postman.

Entrégame:
- **Criterios de aceptación:** cumplido o no, y cómo lo probaste.
- **Prueba manual y Postman:** pasos numerados para probar a mano en 360 px y en escritorio, más el nombre y ruta de la petición en Postman.
- **Riesgos (si aplica):** si toca autenticación, saldos o permisos, resume el riesgo y qué probaste.
- **"Definición de terminado" del 00:** marca `[x]` solo lo que tú verificaste; deja como `"pendiente de Samuel"` la prueba manual, el commit y Jira.
- **Nota 03 y discrepancias:** actualiza la nota 03 en Obsidian si añadiste o cambiaste tablas o rutas (si el MCP es de solo lectura o falla, entrégame el bloque exacto en Markdown para pegarlo manualmente), y lista las diferencias entre documentos encontradas para que yo las corrija.
- **Mensaje de commit sugerido:** `"HU-x.y: descripción corta"`.

No hagas commit ni muevas la tarjeta de Jira. Al terminar, apaga todo lo que dejaste corriendo (`docker compose down`, servidores y watchers) y confírmalo con `docker ps` y revisando los puertos `8080` y `5173`.
