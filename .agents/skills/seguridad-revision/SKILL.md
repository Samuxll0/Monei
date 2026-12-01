---
name: seguridad-revision
description: Usar al revisar cambios de autenticación, sesiones, verificación de correo, permisos, webhooks, logs o manejo de secretos antes de cerrar una historia.
---

# Revisión de Seguridad — Monei

Antes de revisar, lee por MCP las secciones `RF-VER`, `RF-AUT` y `4.1 Seguridad` (`RNF-SEG-*`) de `Monei/Documento de requisitos/02 - Documento de Requisitos.md` y las reglas del dominio de `Monei/Contexto/00 - Contexto del proyecto.md`.

## Pasos
1. **Autenticación y sesiones:** verifica JWT de acceso corto en memoria, refresh token rotativo en cookie `httpOnly`/`Secure`/`SameSite`, revocación de familia ante reúso y protección por defecto de rutas privadas.
2. **Verificación y recuperación:** confirma que cuentas sin correo verificado no pueden iniciar sesión ni operar (`403 EMAIL_NOT_VERIFIED`) y que la recuperación usa enlaces de un solo uso con expiración y cierre de sesiones.
3. **Hashing de secretos y tokens:** comprueba que contraseñas/PIN usan BCrypt y que tokens de verificación, recuperación, vinculación y refresh se guardan solo como hash (nunca en texto plano).
4. **Anti-enumeración y rate limiting:** valida que login, reenvío de verificación y recuperación devuelvan respuestas idénticas exista o no el correo, y que `RateLimiter` aplique límites respondiendo `429 TOO_MANY_REQUESTS`.
5. **Secretos y logs:** inspecciona código, configs, variables `VITE_`, logs y reportes de error para garantizar que no haya secretos en el repo ni montos, notas, correos o tokens filtrados.
6. **Webhooks de WhatsApp:** si toca integración con Meta, verifica validación de firma `X-Hub-Signature-256` e idempotencia por `messageId`.

## Lista de verificación
- [ ] Cumple `RF-AUT`, `RF-VER` y `RNF-SEG` aplicables del documento `02`.
- [ ] Refresh rotativo revoca la familia ante reúso; todos los tokens sensibles se almacenan solo como hash.
- [ ] Cuentas pendientes bloqueadas en app, API y WhatsApp; recuperación invalida sesiones activas.
- [ ] Respuestas de login, reenvío y recuperación no revelan existencia de correos; límites activos en `RateLimiter`.
- [ ] Cero secretos en el repositorio o `VITE_`; logs y reportes libres de montos, notas, correos y tokens.
- [ ] Si aplica WhatsApp, firma `X-Hub-Signature-256` validada antes de procesar.

## Qué NO hacer
- **No** almacenar tokens ni contraseñas en texto plano ni guardar JWT en `localStorage`/`sessionStorage`.
- **No** diferenciar mensajes de error entre correo inexistente y contraseña incorrecta (ni en reenvío/recuperación).
- **No** registrar en logs ni enviar a reportes de errores montos, notas, correos, teléfonos o tokens.
- **No** aceptar webhooks de WhatsApp sin validar su firma ni aprobar cambios con secretos hardcodeados.
