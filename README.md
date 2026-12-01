# Monei

Aplicación web progresiva (PWA, móvil primero) de finanzas personales con backend REST en Spring Boot y frontend en React + TypeScript.

## Versiones fijadas del proyecto

| Componente | Versión fijada |
|---|---|
| Java | `21.0.12.1` LTS (Temurin) |
| Spring Boot | `3.5.16` |
| MySQL | `8.4` LTS (Docker Compose, `InnoDB`, `utf8mb4_0900_ai_ci`, `UTC`) |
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

> **Nota sobre Windows:** `frontend/package.json` usa `@rollup/wasm-node` vía `overrides` para evitar bloqueos de Control de aplicaciones sobre binarios nativos sin firmar en Windows.

## Estructura del monorepo

```text
Monei/
├── backend/             # API REST Java 21 + Spring Boot + Flyway (Maven Wrapper incluido)
├── frontend/            # PWA React + TypeScript + Vite + Tailwind CSS
├── docker-compose.yml   # Servicio db (MySQL 8.4) para desarrollo local
├── Makefile             # Arranque unificado en Unix/Git Bash/WSL (`make dev`)
└── dev.ps1              # Arranque unificado en Windows PowerShell (`.\dev.ps1`)
```

## Requisitos previos

- Java `21` LTS instalado y en el `PATH`.
- Node.js `24` LTS y `npm` instalados.
- Docker (`29+`) con Docker Compose para ejecutar MySQL 8 local y las pruebas de integración con Testcontainers.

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

| Variable | Obligatoria | Valor por defecto en scripts | Uso |
|---|---|---|---|
| `MONEI_API_PORT` | Sí (perfil `dev`) | `8080` | Puerto donde escucha la API Spring Boot |
| `MONEI_FRONTEND_PORT` | No | `5173` | Puerto donde escucha el servidor de Vite |
| `DB_URL` | Sí (perfil `dev`) | `jdbc:mysql://localhost:3306/monei?serverTimezone=UTC&characterEncoding=utf8` | URL JDBC hacia MySQL 8 |
| `DB_USER` | Sí | — | Usuario de la aplicación en MySQL |
| `DB_PASSWORD` | Sí | — | Contraseña del usuario de MySQL |
| `DB_ROOT_PASSWORD` | Sí (Docker Compose) | — | Contraseña de `root` en el contenedor MySQL local |
| `DB_NAME` | No | `monei` | Nombre de la base de datos local |
| `DB_PORT` | No | `3306` | Puerto expuesto en el host para MySQL |

Si falta cualquiera de las variables requeridas (`MONEI_API_PORT`, `DB_URL`, `DB_USER`, `DB_PASSWORD`) al iniciar la API en perfil `dev`, la aplicación falla inmediatamente indicando qué variable falta.

## Cómo arrancar en local

### Con un solo comando

Define primero en tu terminal las credenciales locales de base de datos (sin guardar secretos en el repositorio) y ejecuta:

- **Windows PowerShell:**
  ```powershell
  $env:DB_USER = "monei"
  $env:DB_PASSWORD = "<tu-clave-local>"
  $env:DB_ROOT_PASSWORD = "<tu-clave-root-local>"
  .\dev.ps1
  ```
  También puedes personalizar puertos:
  ```powershell
  .\dev.ps1 -ApiPort 8081 -FrontendPort 5174
  ```

- **Linux / macOS / Git Bash / WSL (con `make`):**
  ```bash
  export DB_USER=monei
  export DB_PASSWORD='<tu-clave-local>'
  export DB_ROOT_PASSWORD='<tu-clave-root-local>'
  make dev
  ```

Una vez iniciado, abre `http://localhost:5173`. El frontend consulta `/health` a través del proxy de Vite hacia la API en el mismo origen y muestra **«API conectada»**. El endpoint directo de la API es `http://localhost:8080/health` (`{"status":"UP"}`).

## Base de datos local y migraciones (Flyway)

- **Levantar solo la base de datos:**
  ```bash
  docker compose up -d --wait db
  ```
- **Aplicar migraciones:** Flyway aplica automáticamente las migraciones de `backend/src/main/resources/db/migration/` al arrancar la API. Hibernate opera con `ddl-auto=validate` y nunca crea ni modifica tablas.
  También puedes ejecutar las migraciones manualmente con Maven:
  ```powershell
  .\backend\mvnw.cmd -f .\backend\pom.xml flyway:migrate "-Dflyway.url=$env:DB_URL" "-Dflyway.user=$env:DB_USER" "-Dflyway.password=$env:DB_PASSWORD"
  ```
- **Detener la base de datos (conservando datos):**
  ```bash
  docker compose down
  ```
- **Reiniciar la base de datos local desde cero** *(borra el volumen persistente y vuelve a aplicar todas las migraciones al arrancar la API)*:
  ```bash
  docker compose down -v
  docker compose up -d --wait db
  ```
  Luego inicia de nuevo la API (o ejecuta `.\dev.ps1` / `make dev`) para volver a aplicar `V1__esquema_inicial.sql` y las migraciones vigentes.

## Verificación PWA

- Al generar el build (`npm --prefix frontend run build`), `vite-plugin-pwa` genera `frontend/dist/manifest.webmanifest`, `frontend/dist/sw.js` e incluye los íconos `192x192` y `512x512` desde `frontend/public/icons/`.
- En desarrollo (`devOptions.enabled: true`) el navegador también registra el service worker y reconoce la app como instalable en `http://localhost:5173`.
- Las rutas `/api/*` y `/health` nunca se cachean en el service worker.

## Cómo ejecutar pruebas

- **Backend (unitarias + integración con Testcontainers MySQL 8):**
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
