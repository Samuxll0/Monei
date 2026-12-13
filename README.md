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
├── postman/             # Colección y entorno local de Postman (`Monei`)
├── .githooks/           # Hooks de Git (pre-commit bloquea archivos .env)
├── .env.example         # Plantilla de variables de entorno sin secretos reales
├── docker-compose.yml   # Servicio db (MySQL 8.4) para desarrollo local
├── Makefile             # Arranque (`make dev`) y pruebas (`make test`) en Unix/WSL
├── dev.ps1              # Arranque unificado en Windows PowerShell (`.\dev.ps1`)
└── test.ps1             # Ejecución unificada de pruebas en Windows (`.\test.ps1`)
```

## Requisitos previos

- Java `21` LTS instalado y en el `PATH`.
- Node.js `24` LTS y `npm` instalados.
- Docker (`29+`) con Docker Compose para ejecutar MySQL 8 local y las pruebas de integración con Testcontainers.

## Instalación desde un clon limpio

1. Activar el hook local que bloquea commits con archivos `.env`:

```bash
git config core.hooksPath .githooks
```

2. Copiar `.env.example` a `.env` y reemplazar los valores de ejemplo por tus claves locales:

- **Windows PowerShell:**
  ```powershell
  Copy-Item .env.example .env
  ```
- **Linux / macOS / Git Bash:**
  ```bash
  cp .env.example .env
  ```

3. Instalar dependencias del frontend:

```bash
cd frontend
npm install
cd ..
```

4. Verificar compilación del backend (usa el Maven Wrapper incluido, no requiere Maven global):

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
| `APP_BASE_URL` | No | `http://localhost:5173` | URL pública del frontend para enlaces de verificación |
| `MAIL_HOST` / `MAIL_PORT` | No | `localhost` / `1025` | Servidor SMTP (MailHog en Docker Compose local) |
| `MAILHOG_UI_PORT` | No | `8025` | Interfaz web de MailHog en desarrollo (`http://localhost:8025`) |
| `MAIL_FROM` | No | `no-reply@monei.local` | Remitente de los correos salientes |
| `DISPOSABLE_DOMAINS_PATH` | No | — | Ruta opcional a archivo externo de dominios desechables |
| `JWT_SECRET` | Sí (perfil `dev`, desde `HU-2.2`) | — | Clave de firma JWT HS256 (mínimo 32 bytes aleatorios en `.env`) |
| `AUTH_COOKIE_SECURE` | No | `false` (`dev`) / `true` (`default`) | Flag `Secure` de la cookie `httpOnly` de refresh (`false` solo en `localhost` HTTP) |
| `WHATSAPP_PROVIDER` | No | `fake` | Proveedor activo (`fake` en memoria para local/pruebas; `meta` para WhatsApp Cloud API) |
| `WHATSAPP_API_VERSION` | No | `v23.0` | Versión de Graph API de Meta para mensajes |
| `WHATSAPP_ACCESS_TOKEN` | Con `provider=meta` | — | Token de acceso de la app Meta (nunca subir al repositorio) |
| `WHATSAPP_PHONE_NUMBER_ID` | Con `provider=meta` | — | Identificador del número de pruebas o producción en Meta |
| `WHATSAPP_APP_SECRET` | Webhook (`HU-11.2`) | — | App Secret de Meta para verificar la firma `X-Hub-Signature-256` |
| `WHATSAPP_VERIFY_TOKEN` | Webhook (`HU-11.2`) | — | Token aleatorio elegido para la verificación inicial del webhook en Meta |

Si falta cualquiera de las variables requeridas (`MONEI_API_PORT`, `DB_URL`, `DB_USER`, `DB_PASSWORD`, `JWT_SECRET`) al iniciar la API en perfil `dev`, la aplicación falla inmediatamente indicando qué variable falta.

> **Seguridad y secretos:** `.env` y `.env.*` (salvo `.env.example`) están ignorados en `.gitignore` y bloqueados por `.githooks/pre-commit`. Nunca guardes secretos en variables `VITE_*` (Vite las expone al navegador). Si un secreto llega a subirse por accidente, **rótalos de inmediato**; borrarlo del historial no basta.

## Cómo arrancar en local

### Con un solo comando

Con tu archivo `.env` configurado (o definiendo las variables en la terminal), ejecuta:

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

Una vez iniciado, abre `http://localhost:5173`. El frontend consulta `/health` a través del proxy de Vite hacia la API en el mismo origen y muestra **«API conectada»**. El endpoint directo de la API es `http://localhost:8080/health` (`{"status":"UP"}`) y los correos de verificación en desarrollo se inspeccionan en MailHog (`http://localhost:8025`).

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

## Configuración manual de WhatsApp Cloud API (Meta)

Para probar envíos reales en desarrollo (con número de pruebas de Meta):

1. Entra a [Meta for Developers](https://developers.facebook.com/) e inicia sesión con tu cuenta de desarrollador.
2. Crea una app de tipo **Business** y agrega el producto **WhatsApp**.
3. En **WhatsApp → API Setup**, copia el **Phone number ID** (`WHATSAPP_PHONE_NUMBER_ID`) y el token de acceso (`WHATSAPP_ACCESS_TOKEN`).
   - *Nota:* el token temporal generado en *API Setup* caduca a las **24 horas**; para sesiones largas o producción usa un *System User Token* desde Meta Business Suite con permisos `whatsapp_business_messaging` y `whatsapp_business_management`.
4. En modo desarrollo, Meta solo permite escribir a números autorizados: abre **To → Manage phone number list**, agrega tu teléfono con código de país (por ejemplo `+573001234567`) y confirma el código OTP que llega por WhatsApp.
   - *Ventana de 24 horas:* Meta solo permite mensajes de texto libre dentro de las 24 horas posteriores al último mensaje recibido del usuario (fuera de esa ventana exige plantillas aprobadas, que se configuran en `HU-23.3`).
5. En **App Settings → Basic**, copia el **App Secret** en `WHATSAPP_APP_SECRET` y define un valor aleatorio propio para `WHATSAPP_VERIFY_TOKEN` dentro de tu archivo `.env` local (nunca en código ni en variables `VITE_*`).
6. Prueba el envío manual desde tu terminal con el número de pruebas hacia tu teléfono autorizado:

```bash
curl -X POST "https://graph.facebook.com/v23.0/<WHATSAPP_PHONE_NUMBER_ID>/messages" \
  -H "Authorization: Bearer <WHATSAPP_ACCESS_TOKEN>" \
  -H "Content-Type: application/json" \
  -d '{
    "messaging_product": "whatsapp",
    "recipient_type": "individual",
    "to": "+573001234567",
    "type": "text",
    "text": { "preview_url": false, "body": "Mensaje de prueba desde Monei" }
  }'
```

Para que el backend use el cliente real de Meta en local, establece `WHATSAPP_PROVIDER=meta` junto con las credenciales en `.env` (por defecto usa `fake` en memoria para no requerir conexión ni secretos al desarrollar).

### Exponer el webhook local con ngrok (HU-11.2)

1. Define `WHATSAPP_APP_SECRET` (el *App Secret* de Meta) y `WHATSAPP_VERIFY_TOKEN` (un token aleatorio propio) en tu `.env` local.
2. Con el backend corriendo en el puerto `8080`, expón el servidor local mediante `ngrok`:

```bash
ngrok http 8080
```

3. Copia la URL HTTPS pública generada por ngrok y registra en **Meta for Developers → WhatsApp → Configuration → Webhook**:
   - **Callback URL:** `https://<tu-subdominio>.ngrok-free.app/api/v1/webhooks/whatsapp`
   - **Verify token:** el mismo valor de `WHATSAPP_VERIFY_TOKEN` definido en tu `.env`.
4. Pulsa **Verify and save** (el backend responderá HTTP `200` con `hub.challenge` en `GET /api/v1/webhooks/whatsapp`) y suscríbete al campo **`messages`**.

## Cómo ejecutar pruebas

Las pruebas no dependen del orden ni de la base de datos de desarrollo, y no requieren secretos reales ni conexión a internet. Convención en backend: `*Test` para pruebas unitarias y `*IT` para pruebas de integración.

- **Todas las pruebas juntas (backend + frontend, termina con error si alguna falla):**
  - **Windows PowerShell:**
    ```powershell
    .\test.ps1
    ```
  - **Linux / macOS / Git Bash / WSL (con `make`):**
    ```bash
    make test
    ```
- **Solo backend:**
  - Unitarias (`*Test`, sin Docker):
    ```powershell
    .\backend\mvnw.cmd -f .\backend\pom.xml test
    ```
  - Unitarias + integración (`*IT` con Testcontainers MySQL 8):
    ```powershell
    .\backend\mvnw.cmd -f .\backend\pom.xml verify
    ```
- **Solo frontend (Vitest + React Testing Library, lint, tipos y build):**
  ```bash
  npm --prefix frontend test
  npm --prefix frontend run lint
  npm --prefix frontend run typecheck
  npm --prefix frontend run build
  ```
- **Colección de Postman:**
  Importa `postman/Monei.postman_collection.json` y `postman/Monei.local.postman_environment.json` en Postman (o usa el workspace conectado por MCP). La variable `baseUrl` apunta por defecto a `http://localhost:8080` y no guarda credenciales ni tokens reales.

## Convención de ramas y commits

- `main` se mantiene siempre estable.
- El trabajo de cada historia se desarrolla en ramas `feature/HU-x.y-descripcion` (por ejemplo, `feature/HU-2.1-registro`).
- Los mensajes de commit siguen el formato `HU-x.y: descripción corta`.
