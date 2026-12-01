---
name: qa-pruebas
description: Usar al diseñar, escribir o ejecutar pruebas automáticas de backend/frontend y registrar peticiones en Postman para una historia.
---

# QA y Pruebas — Monei

Antes de probar, lee por MCP la historia en `Monei/Epicas/` (criterios de aceptación y «Pruebas requeridas»), `Monei/Contexto/00 - Contexto del proyecto.md` y `Monei/Api Map y BD/03 - Mapa de la API y la BD.md`.

## Pasos
1. **Mapear cobertura:** crea al menos una prueba automatizada por cada criterio de aceptación y por cada caso listado en «Pruebas requeridas» de la historia.
2. **Backend (JUnit 5 + Testcontainers):** prueba endpoints, servicios y persistencia contra MySQL en Testcontainers. Usa fakes para correo (`EmailSender`), WhatsApp y tasas de cambio.
3. **Privacidad obligatoria (dos usuarios):** en toda historia que toque datos de usuario, agrega una prueba donde el usuario B intenta leer y modificar recursos del usuario A y recibe `404` sin alterar datos.
4. **Saldos y transacciones:** si la historia modifica saldos, verifica actualización exacta con `BigDecimal` y rollback completo ante fallos dentro de `@Transactional`.
5. **Frontend (Vitest + React Testing Library):** prueba renderizado, validaciones, estados de carga/vacío/error e interacciones clave sin modo watch.
6. **Postman vía MCP:** cuando la historia cree o cambie endpoints, agrega/actualiza la petición en la colección `Monei`, dentro de la carpeta de la épica, nombrada `"HU-x.y - verbo ruta"` (ej. `HU-3.1 - POST /api/v1/accounts`), usando `{{baseUrl}}` y `{{accessToken}}`.
7. **Limpieza:** ejecuta pruebas en modo de un solo uso y confirma al terminar que Testcontainers y contenedores temporales se detuvieron (`docker ps`).

## Lista de verificación
- [ ] Cada criterio de aceptación y cada caso de «Pruebas requeridas» tiene prueba automática que pasa.
- [ ] Existe prueba de aislamiento con dos usuarios (B no ve ni modifica lo de A).
- [ ] Si toca saldos, hay pruebas de cálculo exacto y rollback transaccional.
- [ ] Servicios externos (correo, WhatsApp, tasas) usan fakes, nunca llamadas reales.
- [ ] Petición creada en Postman (`Monei` / carpeta épica / `"HU-x.y - verbo ruta"`) con `{{baseUrl}}` y `{{accessToken}}`.
- [ ] Comandos ejecutados sin watch y sin contenedores colgados al finalizar.

## Qué NO hacer
- **No** guardar credenciales, contraseñas ni tokens reales en la colección de Postman ni en tests.
- **No** llamar a servicios externos reales (SMTP externo, Meta WhatsApp, ExchangeRate-API) desde pruebas automáticas.
- **No** omitir la prueba con dos usuarios en endpoints privados ni marcar como hecha la prueba manual.
- **No** dejar Vitest en modo watch ni contenedores de Testcontainers/MailHog corriendo al cerrar.
