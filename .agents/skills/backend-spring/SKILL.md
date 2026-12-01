---
name: backend-spring
description: Usar al diseñar, crear o modificar código Java/Spring Boot, endpoints REST o migraciones Flyway en /backend.
---

# Backend Spring Boot — Monei

Antes de tocar `/backend`, lee por MCP `Monei/Contexto/00 - Contexto del proyecto.md`, `Monei/Documento de requisitos/02 - Documento de Requisitos.md` (RF/RNF/RN de la historia) y `Monei/Api Map y BD/03 - Mapa de la API y la BD.md`.

## Pasos
1. **Consultar mapa 03:** busca tablas, columnas, restricciones y endpoints en `03 - Mapa de la API y la BD`. Si falta alguno, proponlo en el plan antes de crearlo.
2. **Migración Flyway:** revisa `/backend/src/main/resources/db/migration` y crea una migración nueva con el siguiente número libre. Mantén `ddl-auto=validate` en JPA/Hibernate.
3. **Estructura por funcionalidad:** ubica el código en el paquete del módulo (`auth`, `accounts`, `categories`, `transactions`, etc.) respetando capas `controller` → `service` → `repository` y separando DTOs de entidades JPA.
4. **Reglas de datos y dominio:**
   - Usa `BigDecimal` en Java y `DECIMAL(19,2)` en MySQL para dinero.
   - Anota con `@Transactional` toda operación que modifique saldos.
   - Interpreta fechas de movimientos (`DATE`) en `America/Bogota` y guarda marcas de tiempo del sistema en UTC.
   - Obtén `user_id` exclusivamente desde la sesión autenticada (o vínculo de WhatsApp), nunca desde el request; responde `404` ante recursos ajenos.
5. **Servicios únicos e integraciones:** reutiliza `TransactionService`, `PeriodResolver`, `NotificationService`, `MessageParser`, `EmailSender` y `RateLimiter` según corresponda. Encapsula servicios externos tras interfaces con implementación falsa para pruebas y usa MailHog en local.
6. **Eliminación de cuenta:** a partir de HU-17.4, agrega cualquier tabla nueva con `user_id` a `AccountDeletionService`.

## Lista de verificación
- [ ] Nombres de tablas, columnas y rutas coinciden exactamente con el mapa `03`.
- [ ] Toda tabla nueva tiene `id`, `created_at`, `updated_at` (salvo `transaction_tags`) y FK a `users(id)` cuando incluye `user_id`.
- [ ] Errores siguen el formato único (`code`, `message`, `details`) y HTTP correcto (ver nota `00`).
- [ ] Listados usan paginación `page` (desde 0) y `size` (máximo 100) con el contrato estándar de la nota `00`.
- [ ] Ninguna entidad JPA se expone en controladores ni se usa `double`/`float` para dinero.
- [ ] Saldos y operaciones críticas corren en `@Transactional` y usan los servicios únicos.
- [ ] Si aplica (desde HU-17.4), la nueva tabla con `user_id` está registrada en `AccountDeletionService`.

## Qué NO hacer
- **No** editar migraciones Flyway ya aplicadas ni activar `ddl-auto=update`/`create`.
- **No** inventar tablas, columnas ni endpoints paralelos que no estén en el mapa `03`.
- **No** duplicar lógica que pertenece a los 6 servicios únicos ni aceptar `userId` del cliente.
- **No** responder `403` ni filtrar existencia al acceder a un recurso ajeno (siempre `404`).
- **No** usar `double`/`float` para dinero ni acoplar código directo a proveedores externos sin interfaz y fake.
