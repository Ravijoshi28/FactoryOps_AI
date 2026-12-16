# Simulated machine telemetry

## MQTT

Mosquitto listens on `localhost:1883` and requires `MQTT_USERNAME` and `MQTT_PASSWORD` from the root `.env`. Spring Boot subscribes at QoS 1 to `factory/+/machine/+/telemetry`. Publishers use:

```text
factory/{organizationId}/machine/{machineId}/telemetry
```

Payloads contain `deviceKey`, numeric `temperature`, `vibration`, `operatingHours`, optional `noiseLevel`, and optional ISO-8601 `recordedAt`. They do not contain an organization ID. Spring verifies the topic organization and machine relationship against the database and compares the device key with the machine's server stored key. Broker credentials stay in backend/simulator environment variables.

The first Mosquitto startup creates `mosquitto/password/passwd` from the environment. This file is git ignored. Change credentials by recreating that file with `docker compose exec mosquitto mosquitto_passwd -b /mosquitto/password/passwd USER PASSWORD` and restarting Mosquitto.

## Provision a registered machine

Sign in as an OWNER, ADMIN, or MANAGER. Rotate a machine's telemetry key with:

```powershell
curl.exe -X POST http://localhost:8080/api/v1/machines/{machineId}/telemetry-device-key -H "Authorization: Bearer $TOKEN"
```

Save the returned `deviceKey` securely for the simulator. Rotation revokes the previous key. This API does not return keys in machine listing or frontend responses.

## Run locally

1. Copy `.env.example` to `.env`; configure the MQTT and RabbitMQ credentials, database credentials, JWT key, and diagnosis service token. Ensure `demo/.env` supplies the existing database settings if you use that setup.
2. Start both brokers: `docker compose up -d mosquitto rabbitmq`.
3. Start Spring Boot from the repository root: `demo\mvnw.cmd -f demo\pom.xml spring-boot:run`.
4. Start the existing Diagnosis Agent consumer using `python_agents/README.md` and its `.env` configuration.
5. In `FactoryOps AI`, start the existing frontend with `npm run dev`.
6. Install simulator dependencies with `python -m pip install -r python_agents\requirements.txt`. Set `FACTORYOPS_API_URL`, `FACTORYOPS_ACCESS_TOKEN`, `FACTORYOPS_ORGANIZATION_ID`, `FACTORYOPS_DEVICE_KEY`, `MQTT_USERNAME`, and `MQTT_PASSWORD`, then run:

   ```powershell
   python python_agents\telemetry_simulator.py --condition normal --interval 5
   python python_agents\telemetry_simulator.py --condition warning --once
   python python_agents\telemetry_simulator.py --condition critical --once
   ```

   The simulator lists registered machines and accepts an existing machine ID with `--machine ID`. It uses that machine's configured operating limits to create normal, warning, or critical readings. If a metric has no configured limit, its simulated value is a baseline and is not used as an alert threshold.

7. Open `/monitoring`, select the machine, and refresh as readings arrive. Automatic incidents are deduplicated while active, record triggering values/symptoms, begin with diagnosis status `PENDING`, and publish the existing RabbitMQ incident-created event after database commit. The existing Diagnosis Agent consumes and updates the diagnosis shown on the dashboard.

## Persistence

No new table is introduced. Existing `machines`, `sensor_readings`, and `incidents` tables are reused. `machines.telemetry_device_key` is an additive nullable column (created by the existing Hibernate schema update configuration). `sensor_readings` gains a unique `(machine_id, recorded_at)` constraint to make QoS 1 redelivery idempotent. Existing databases with duplicate timestamp pairs must resolve those duplicates before applying the unique constraint.
