# Monei

Aplicación web progresiva (PWA, móvil primero) de finanzas personales con backend REST en Spring Boot y frontend en React + TypeScript.

## Versiones fijadas del proyecto

| Componente | Versión fijada |
|---|---|
| Java | `21.0.12.1` LTS (Temurin) |
| Spring Boot | `3.5.16` |
| Node.js | `24.20.0` LTS |
| npm | `11.19.0` |
| React | `19.3.1` |
| Vite | `6.4.6` |
| Tailwind CSS | `4.3.5` |
| React Router | `7.18.7` |
| TanStack Query | `5.108.4` |
| React Hook Form | `7.92.0` |
| Zod | `3.25.76` |
| Recharts | `3.11.3` |
| vite-plugin-pwa | `1.3.0` |
| Vitest | `3.2.7` |
| MySQL | `8` *(configuración local y migraciones Flyway a partir de HU-1.2)* |

> **Nota sobre Windows:** `frontend/package.json` usa `@rollup/wasm-node` vía `overrides` para evitar bloqueos de Control de aplicaciones sobre binarios nativos sin firmar en Windows.

## Estructura del monorepo

```text
Monei/
├── backend/       # API REST Java 21 + Spring Boot (Maven Wrapper incluido)
├── frontend/      # PWA React + TypeScript + Vite + Tailwind CSS
├── Makefile       # Arranque unificado en Unix/Git Bash/WSL (`make dev`)
└── dev.ps1        # Arranque unificado en Windows PowerShell (`.\dev.ps1`)
```

## Requisitos previos

- Java `21` LTS instalado y en el `PATH`.
- Node.js `24` LTS y `npm` instalados.
- Docker (`29+`) para las pruebas con Testcontainers y para levantar MySQL 8 a partir de `HU-1.2`.

## Instalación desde un clon limpio

1. Instalar dependencias del frontend:

```bash
cd frontend
npm install
cd ..
```

2. Verificar compilación del backend (usa el Maven Wrapper incluido, no requiere Maven global):

- **Windows PowerShell:**
  ```powershell
  .\backend\mvnw.cmd -f .\backend\pom.xml test-compile
  ```
- **Linux / macOS / Git Bash:**
  ```bash
  ./backend/mvnw -f ./backend/pom.xml test-compile
  ```

## Variables de entorno

| Variable | Obligatoria | Valor por defecto en arranque unificado | Uso |
|---|---|---|---|
| `MONEI_API_PORT` | Sí en perfil `dev` | `8080` | Puerto donde escucha la API Spring Boot |
| `MONEI_FRONTEND_PORT` | No | `5173` | Puerto donde escucha el servidor de Vite |

Si ejecutas el backend con perfil `dev` sin definir `MONEI_API_PORT`, la API falla explícitamente al arrancar indicando la variable faltante.

## Cómo arrancar en local

### Con un solo comando

- **Windows PowerShell:**
  ```powershell
  .\dev.ps1
  ```
  También puedes personalizar puertos:
  ```powershell
  .\dev.ps1 -ApiPort 8081 -FrontendPort 5174
  ```

- **Linux / macOS / Git Bash / WSL (con `make`):**
  ```bash
  make dev
  ```
  Con puertos personalizados:
  ```bash
  MONEI_API_PORT=8081 MONEI_FRONTEND_PORT=5174 make dev
  ```

### Por separado (opcional)

1. Backend:
   ```powershell
   $env:MONEI_API_PORT = "8080"
   .\backend\mvnw.cmd -f .\backend\pom.xml spring-boot:run "-Dspring-boot.run.profiles=dev"
   ```
2. Frontend:
   ```powershell
   $env:MONEI_API_PORT = "8080"
   $env:MONEI_FRONTEND_PORT = "5173"
   npm --prefix frontend run dev
   ```

Una vez iniciado, abre `http://localhost:5173`. El frontend consulta `/health` a través del proxy de Vite hacia la API en el mismo origen y muestra **«API conectada»**. El endpoint directo de la API es `http://localhost:8080/health` (`{"status":"UP"}`).

## Verificación PWA

- Al generar el build (`npm --prefix frontend run build`), `vite-plugin-pwa` genera `frontend/dist/manifest.webmanifest`, `frontend/dist/sw.js` e incluye los íconos `192x192` y `512x512` desde `frontend/public/icons/`.
- En desarrollo (`devOptions.enabled: true`) el navegador también registra el service worker y reconoce la app como instalable en `http://localhost:5173`.
- Las rutas `/api/*` y `/health` nunca se cachean en el service worker.

## Cómo ejecutar pruebas

- **Backend (JUnit 5 + integración):**
  ```powershell
  .\backend\mvnw.cmd -f .\backend\pom.xml verify
  ```
- **Frontend (lint, tipos, Vitest y build):**
  ```bash
  npm --prefix frontend run lint
  npm --prefix frontend run typecheck
  npm --prefix frontend test
  npm --prefix frontend run build
  ```
