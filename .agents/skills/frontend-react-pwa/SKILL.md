---
name: frontend-react-pwa
description: Usar al diseñar, crear o modificar vistas, componentes, formularios, estado o configuración PWA en /frontend.
---

# Frontend React + TypeScript (PWA) — Monei

Antes de tocar `/frontend`, lee por MCP `Monei/Contexto/00 - Contexto del proyecto.md` (librerías, mobile-first y convenciones), los RF/RNF de `Monei/Documento de requisitos/02 - Documento de Requisitos.md` y las rutas de `Monei/Api Map y BD/03 - Mapa de la API y la BD.md`.

## Pasos
1. **Organizar en `features/`:** coloca vistas, hooks, esquemas y llamadas API dentro de `src/features/<modulo>/` y deja los componentes genéricos en compartidos.
2. **Usar el stack fijo:** React Router para rutas, TanStack Query para datos del servidor, `react-hook-form` + `zod` para formularios, Tailwind CSS para estilos, Recharts para gráficos y `vite-plugin-pwa` para PWA.
3. **Diseñar mobile-first (360 px):** construye primero para 360 px de ancho con zonas táctiles mínimas de `44 px` y luego amplía a tablet y escritorio.
4. **Formularios y formato:** configura `inputMode="decimal"` en montos y `type="email"` / `inputMode="email"` en correos; formatea montos con `Intl.NumberFormat` y delega todo cálculo monetario al backend.
5. **Sesión y red:** consume la API bajo el mismo origen mediante el proxy de Vite (sin CORS). Mantén el access token solo en memoria y deja el refresh token en cookie `httpOnly`. Al cerrar sesión, limpia por completo la caché de TanStack Query.
6. **Estados y textos:** implementa siempre estados de carga, vacío y error con textos en español, tono cercano y mensajes accionables.

## Lista de verificación
- [ ] La vista funciona sin desbordes horizontales en `360 px` y todo control interactivo mide al menos `44 px`.
- [ ] Campos de monto usan `inputMode="decimal"` y correos usan `type="email"` / `inputMode="email"`.
- [ ] Existen estados explícitos de carga, vacío y error, con todos los textos en español.
- [ ] Montos formateados con `Intl.NumberFormat`; ningún cálculo de dinero usa `number` en el frontend.
- [ ] Access token solo en memoria; refresh en cookie `httpOnly`; caché limpiada en logout.
- [ ] Peticiones por mismo origen vía proxy de Vite, sin configuración CORS ni secretos en variables `VITE_`.

## Qué NO hacer
- **No** guardar tokens, credenciales ni JWT en `localStorage` o `sessionStorage`.
- **No** exponer claves o datos sensibles en variables `VITE_`.
- **No** calcular saldos, totales ni conversiones monetarias con `number` en JavaScript/TypeScript.
- **No** agregar librerías de enrutado, estado, formularios o gráficos fuera del stack fijo sin aprobación.
- **No** configurar CORS ni dejar pantallas sin estados de carga, vacío o error.
