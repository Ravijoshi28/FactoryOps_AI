"""Publish simulated telemetry for registered FactoryOps machines over MQTT."""
import argparse
import json
import os
import random
import sys
import time
from datetime import datetime, timezone

import paho.mqtt.client as mqtt
import requests


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--machine", type=int, help="Registered machine ID (default: prompt)")
    parser.add_argument("--condition", choices=("normal", "warning", "critical"), default="normal")
    parser.add_argument("--interval", type=float, default=5.0)
    parser.add_argument("--once", action="store_true")
    args = parser.parse_args()
    if args.interval < 0.5:
        parser.error("--interval must be at least 0.5 seconds")

    base = os.getenv("FACTORYOPS_API_URL", "http://localhost:8080/api/v1").rstrip("/")
    token = os.getenv("FACTORYOPS_ACCESS_TOKEN")
    if not token:
        sys.exit("Set FACTORYOPS_ACCESS_TOKEN to an existing FactoryOps access token.")
    session = requests.Session()
    session.headers.update({"Authorization": f"Bearer {token}"})
    machines = session.get(f"{base}/machines", params={"page": 0, "size": 100}, timeout=10)
    machines.raise_for_status()
    registered = machines.json().get("content", [])
    if not registered:
        sys.exit("No registered machines are available to this account.")
    for machine in registered:
        print(f"{machine['id']}: {machine['name']} ({machine['machineCode']})")
    selected = args.machine
    if selected is None:
        selected = int(input("Machine ID: "))
    machine = next((item for item in registered if item["id"] == selected), None)
    if machine is None:
        sys.exit("Selected machine was not in the authenticated machine list.")
    device_key = os.getenv("FACTORYOPS_DEVICE_KEY")
    if not device_key:
        sys.exit("Set FACTORYOPS_DEVICE_KEY to the device key provisioned by an organization manager.")
    organization = int(os.getenv("FACTORYOPS_ORGANIZATION_ID", "0"))
    # Decode the authenticated access token's organization claim rather than accepting a user supplied tenant ID.
    import base64
    import json as json_module
    token_parts = token.split(".")
    if len(token_parts) == 3:
        claims = json_module.loads(base64.urlsafe_b64decode(token_parts[1] + "=" * (-len(token_parts[1]) % 4)))
        organization = int(claims.get("organizationId", organization))
    if not organization:
        sys.exit("Set FACTORYOPS_ORGANIZATION_ID to your account's organization ID (shown in the authenticated app profile).")

    client = mqtt.Client(mqtt.CallbackAPIVersion.VERSION2, client_id=f"sim-{selected}-{random.randrange(1_000_000)}")
    client.username_pw_set(os.environ["MQTT_USERNAME"], os.environ["MQTT_PASSWORD"])
    client.connect(os.getenv("MQTT_HOST", "localhost"), int(os.getenv("MQTT_PORT", "1883")), 60)
    client.loop_start()
    topic = f"factory/{organization}/machine/{selected}/telemetry"
    print(f"Publishing {args.condition} telemetry to {topic}; Ctrl+C to stop.")
    try:
        while True:
            values = {"TEMPERATURE": 25.0, "VIBRATION": 0.4, "OPERATING_HOURS": 1200.0, "NOISE_LEVEL": 45.0}
            fields = {"TEMPERATURE": "temperature", "VIBRATION": "vibration", "OPERATING_HOURS": "operatingHours", "NOISE_LEVEL": "noiseLevel"}
            for limit in machine.get("operatingLimits", []):
                key = limit["parameterKey"].upper()
                if key not in values:
                    continue
                minimum, maximum = limit.get("minimumValue"), limit.get("maximumValue")
                if minimum is not None and maximum is not None:
                    center = (float(minimum) + float(maximum)) / 2
                elif maximum is not None:
                    center = float(maximum) * .8
                elif minimum is not None:
                    center = float(minimum) * 1.2
                else:
                    continue
                values[key] = center
                if args.condition == "warning":
                    values[key] = float(maximum) * 1.1 if maximum is not None else float(minimum) * .9
                elif args.condition == "critical":
                    values[key] = float(maximum) * 1.4 if maximum is not None else float(minimum) * .6
            message = {"deviceKey": device_key}
            for key, value in values.items():
                if key in fields:
                    message[fields[key]] = round(value + random.uniform(-.05, .05), 3)
            message["recordedAt"] = datetime.now(timezone.utc).isoformat()
            info = client.publish(topic, json.dumps(message), qos=1)
            info.wait_for_publish(timeout=10)
            print(json.dumps(message))
            if args.once:
                break
            time.sleep(args.interval)
    except KeyboardInterrupt:
        pass
    finally:
        client.loop_stop()
        client.disconnect()


if __name__ == "__main__":
    main()
