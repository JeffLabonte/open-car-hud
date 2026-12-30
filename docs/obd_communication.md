# OBD-II and Bluetooth communication

Open Car HUD communicates with an ELM327-compatible OBD-II adapter over Bluetooth
Classic RFCOMM using the Serial Port Profile (SPP).

## Transport

`BluetoothObdRepository` owns the socket through the `ObdSocket` abstraction.
The SPP UUID is:

```text
00001101-0000-1000-8000-00805F9B34FB
```

The repository:

1. Creates and connects the socket on the IO dispatcher.
2. Serialises command exchanges with a mutex.
3. Initialises the adapter with `ATZ`, `ATE0`, `ATL0`, `ATS0`, `ATH0`, and
   `ATSP0`.
4. Checks each setup reply and probes the five core telemetry commands once before
   regular monitoring begins.
5. Sends each command with a carriage return.
6. Reads until the ELM327 `>` prompt or the read timeout.
7. Polls supported PIDs every two seconds while monitoring is active; the
   extended diagnostic PIDs are sampled after the readiness pass.

`stopMonitoring()` cancels polling but keeps the socket open. `close()` cancels
polling before closing the socket and clears the current metrics.

## Supported metrics

| Metric | Command | Positive response | Conversion |
| --- | --- | --- | --- |
| Speed | `010D` | `410D` | One byte, km/h |
| RPM | `010C` | `410C` | `((A * 256) + B) / 4` |
| Fuel level | `012F` | `412F` | `A * 100 / 255` |
| Coolant temperature | `0105` | `4105` | `A - 40` °C |
| Fuel rate | `015E` | `415E` | `((A * 256) + B) / 20` L/h |
| Engine temperature | `015C` | `415C` | `A - 40` °C |
| Engine load | `0104` | `4104` | `A * 100 / 255` % |
| Intake-air temperature | `010F` | `410F` | `A - 40` °C |
| Throttle position | `0111` | `4111` | `A * 100 / 255` % |
| Control-module voltage | `0142` | `4142` | `((A * 256) + B) / 1000` V |
| Warning/DTC count | `0101` | `4101` | MIL is bit 7; lower 7 bits are count |
| Diagnostic trouble codes | `03` | `43` | Mode 03 two-byte DTC values |

Each PID is independent. A failed or unsupported PID becomes `null` while
other fields in the same `ObdMetrics` snapshot remain usable.
The one-time readiness result is shown in Settings. When fuel-rate data is
unavailable and no fuel-tank capacity is configured, the app opens Settings
and asks the user to enter the capacity used for fuel-level fallback estimates.

## Response parsing

`ObdParser` removes whitespace, line endings, and the `>` prompt, then looks
for the expected positive-response marker and validates the complete required
hex payload before conversion. It returns `null` for missing, malformed, or
truncated payloads.

Adapter responses are untrusted input. Preserve the response-size bound,
read-timeout, framing, and parser validation when changing this code. Do not
pass raw adapter data into Compose or use it to construct commands.

## Error and lifecycle handling

Blocking socket operations stay on the injected IO dispatcher. Permission
checks are handled by `AndroidBluetoothDeviceSource` and the Activity/ViewModel
permission flow before a device is enumerated or connected.

Connection failures return a failed `Result` and clean up the socket. An
unexpected link loss during an active trip is handled by the ViewModel, which
finalises the partial trip and may retry the saved device while the app process
remains active.
