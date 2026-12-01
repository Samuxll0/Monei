MONEI_API_PORT ?= 8080
MONEI_FRONTEND_PORT ?= 5173

.PHONY: dev

# En HU-1.2 se incorporará el servicio db con docker compose up -d
dev:
	@echo "Iniciando backend (puerto $(MONEI_API_PORT)) y frontend (puerto $(MONEI_FRONTEND_PORT))..."
	@MONEI_API_PORT=$(MONEI_API_PORT) MONEI_FRONTEND_PORT=$(MONEI_FRONTEND_PORT) sh -c ' \
		trap "kill 0" INT TERM EXIT; \
		(cd backend && ./mvnw spring-boot:run -Dspring-boot.run.profiles=dev) & \
		(cd frontend && npm run dev) & \
		wait'
