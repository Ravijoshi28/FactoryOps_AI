# Incident RabbitMQ integration

## Local setup

Copy the root `.env.example` to `.env` and set a strong `DIAGNOSIS_SERVICE_TOKEN`, JWT key, and local RabbitMQ username/password; do not commit `.env`. The backend also imports the existing `demo/.env` for database credentials when started from the repository root. The Compose file reads RabbitMQ credentials from root `.env`:

```powershell
docker compose up -d rabbitmq
```

The RabbitMQ management UI is at <http://localhost:15672>. Start the backend from the repository root so Spring reads the root `.env`:

```powershell
demo\mvnw.cmd -f demo\pom.xml spring-boot:run
```

Install and start the Python consumer in a separate terminal:

```powershell
python -m pip install -r python_agents\requirements.txt
python python_agents\incident_consumer.py
```

Copy `python_agents/.env.example` to `python_agents/.env`; the worker loads it automatically when `python-dotenv` is installed from `requirements.txt`. Use the same RabbitMQ credentials as the root `.env`. `IDEMPOTENCY_DB` selects the durable SQLite inbox file.

## Event flow

`POST /api/v1/machines/{machineId}/sensor-readings` creates incidents when the submitted reading exceeds configured machine operating limits. Only a newly created incident emits an `IncidentCreatedEvent`. Spring publishes it after the database transaction commits to durable exchange `factoryops.events` with routing key `incident.created`. The persistent JSON event contains its schema version, incident/organization/machine IDs, severity, detection time, and triggering sensor readings.

The Python consumer validates the event, fetches server-verified incident and machine context from Spring Boot, runs the LangGraph diagnosis with tenant/machine-filtered Zilliz retrieval, persists the result through Spring Boot, then commits its event ID to SQLite and acknowledges. Spring's unique idempotency constraint covers redelivery after a saved result but before acknowledgement. Temporary errors are republished to a durable delayed retry queue; after three attempts by default, they are sent to `factoryops.incidents.dlq` and the backend diagnosis status becomes `FAILED`. Invalid event or context association goes directly to the DLQ. Retry delay, maximum attempts, queue names, and exchange names are configurable.

Set one strong random `DIAGNOSIS_SERVICE_TOKEN` in the root `.env` and `python_agents/.env`; the worker also needs `DIAGNOSIS_BACKEND_URL`, `DIAGNOSIS_LLM_MODEL`, `OPENAI_API_KEY`, and Zilliz credentials/settings. The service token is accepted only by Spring's internal diagnosis routes and must never be exposed to the frontend. Use a private network or HTTPS outside local development.

Spring exposes service-only context/result/failure contracts under `/api/v1/internal/diagnosis/incidents/{incidentId}`. Human users can fetch a tenant-scoped saved result from `/api/v1/incidents/{incidentId}/diagnosis`. See `python_agents/README.md` for the field contract and deployment sequence.

Run the consumer unit tests with `python -m unittest discover -s python_agents -p 'test_*.py'`. The test suite covers event validation and persistent idempotency storage; it does not require a live RabbitMQ broker. A full broker-backed publish/consume and DLQ test still requires a local RabbitMQ instance and configured PostgreSQL-backed backend.
