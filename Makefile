ifneq (,$(wildcard .env))
include .env
export
endif

MONEI_API_PORT ?= 8080
MONEI_FRONTEND_PORT ?= 5173
DB_PORT ?= 3306
DB_NAME ?= monei
DB_URL ?= jdbc:mysql://localhost:$(DB_PORT)/$(DB_NAME)?serverTimezone=UTC&characterEncoding=utf8

.PHONY: dev test

dev:
	@test -n "$(DB_USER)" || (echo "Falta DB_USER en el entorno o en .env"; exit 1)
	@test -n "$(DB_PASSWORD)" || (echo "Falta DB_PASSWORD en el entorno o en .env"; exit 1)
	@test -n "$(DB_ROOT_PASSWORD)" || (echo "Falta DB_ROOT_PASSWORD en el entorno o en .env"; exit 1)
	@echo "Levantando base de datos MySQL 8 y MailHog..."
	@docker compose up -d --wait db
	@docker compose up -d mailhog
	@echo "Iniciando backend (puerto $(MONEI_API_PORT)) y frontend (puerto $(MONEI_FRONTEND_PORT))..."
	@MONEI_API_PORT=$(MONEI_API_PORT) MONEI_FRONTEND_PORT=$(MONEI_FRONTEND_PORT) DB_URL="$(DB_URL)" DB_USER="$(DB_USER)" DB_PASSWORD="$(DB_PASSWORD)" sh -c ' \
		trap "kill 0" INT TERM EXIT; \
		(cd backend && ./mvnw spring-boot:run -Dspring-boot.run.profiles=dev) & \
		(cd frontend && npm run dev) & \
		wait'

test:
	@echo "Ejecutando pruebas del backend (unitarias e integración)..."
	cd backend && ./mvnw verify
	@echo "Ejecutando pruebas del frontend..."
	cd frontend && npm test
