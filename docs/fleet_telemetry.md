# Fleet telemetry (open-car-fleet integration)

Open Car HUD can record a car's movement with the phone's GPS and upload it to
open-car-fleet. Cars are matched by VIN. The feature is opt-in and off by default.

## Behaviour in the app

- Configure it under **Settings → Fleet tracking**: HTTPS server URL, device token and an
  optional VIN.
- The VIN is read from OBD (Mode 09 PID 02). The manual VIN is used only when the car does
  not report one. Without either, nothing is recorded.
- A trip is recorded from engine on until engine off or link loss. A foreground service keeps
  recording with the screen off.
- At most one point is stored every 2 seconds. OBD values are attached only when they are
  less than 5 seconds old.
- Data is queued in Room and uploaded by WorkManager about every 30 seconds while driving,
  then retried until the server acknowledges it. The queue is capped at 50,000 points
  (oldest dropped first).
- The token is encrypted with an Android Keystore key.

## QR setup

The Django profile page can show a one-time setup QR code after creating a
device token. In Fleet tracking settings, choose **Scan setup QR code**, review
the server URL and token, then save. The QR payload is versioned JSON containing
only the HTTPS server URL and device token; the VIN remains optional and can be
read from OBD-II or entered manually.

Scanning uses the device camera with CameraX and the bundled on-device ML Kit
barcode model, so it does not require Google Play Services. The first scan
requests the Android camera permission.

## API contract v1

Base URL: `https://<host>/api/v1/telemetry`. Every request sends
`Authorization: Bearer ocfd_<token>`. Bodies are JSON, timestamps are UTC ISO-8601, and
optional fields are omitted when unknown. Errors use:

```json
{ "error": { "code": "vin_not_found", "message": "Human-readable text" } }
```

### `GET /vehicles/{vin}`

`200`:

```json
{ "car_id": "uuid", "vin": "1N4AL3AP7DN324567", "usual_name": "Versa" }
```

### `PUT /trips/{client_trip_id}`

Idempotent upsert keyed on the app-generated UUID. Always sent before the trip's points, and
repeated as the trip progresses.

```json
{
  "vin": "1N4AL3AP7DN324567",
  "started_at": "2026-05-01T12:00:00Z",
  "ended_at": "2026-05-01T12:30:00Z",
  "obd_distance_km": 24.1,
  "gps_distance_km": 23.8,
  "fuel_consumed_l": 1.7
}
```

`200`: `{ "trip_id": "uuid", "car_id": "uuid" }`

### `POST /trips/{client_trip_id}/points`

At most 500 points. The server ignores duplicates of `(trip, seq)`.

```json
{
  "points": [
    {
      "seq": 0,
      "recorded_at": "2026-05-01T12:00:02Z",
      "latitude": 45.5017,
      "longitude": -73.5673,
      "accuracy_m": 4.0,
      "altitude_m": 36.0,
      "bearing_deg": 270.0,
      "gps_speed_kmh": 48.2,
      "obd_speed_kmh": 50,
      "rpm": 1800,
      "fuel_level_pct": 62.5,
      "coolant_temp_c": 88,
      "fuel_rate_lph": 3.2,
      "engine_temp_c": 92,
      "engine_load_pct": 31.4,
      "intake_air_temp_c": 27,
      "throttle_position_pct": 18.0,
      "battery_voltage_v": 14.1,
      "diagnostic_trouble_codes": ["P0301"],
      "warning_status": {"check_engine": true},
      "stored_dtc_count": 1
    }
  ]
}
```

`200`: `{ "accepted": 1, "duplicates": 0 }`

All vehicle and adapter readings are optional. If a PID is unsupported, malformed, or
unavailable at a sample, its field is omitted; the app never estimates a missing reading.
`diagnostic_trouble_codes` is an array of Mode 03 codes when available. GPS coordinates and trip distances are
recorded independently: `gps_distance_km` is calculated from phone location fixes and
`obd_distance_km` is calculated from OBD speed, so either may be absent.

### Error handling

| Status | Code | App behaviour |
|---|---|---|
| 401, 403 | any | Pauses uploads until the settings are saved again |
| 404 | `vin_not_found` | Keeps the data queued and reports an unknown vehicle |
| 409 | `vin_mismatch` | Discards the trip and reports it |
| 422 | any | Discards the rejected trip or batch and reports it |
| 429, 5xx, network, other | any | Retries with exponential backoff |
