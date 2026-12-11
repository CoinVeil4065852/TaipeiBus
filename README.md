# TaipeiBus

An open-source Android transit map and companion Kotlin/Ktor streaming backend for Greater Taipei — displaying real-time Taipei & New Taipei City buses, stop ETAs, Greater Taipei Metro lines/exits, and Taipei/New Taipei YouBike 2.0 / 2.0E stations on an offline-capable 3D OpenStreetMap vector map.

> **Disclaimer:** TaipeiBus is an independent, unofficial open-source project. It is **not** affiliated with, endorsed by, or officially connected to the Taipei City Government, New Taipei City Government, Taipei Rapid Transit Corporation (臺北捷運), or YouBike Co., Ltd. Real-time transit information is provided "as is" for informational reference only.

---

## Architecture

This monorepo contains three Gradle modules:

| Module | Description |
| :--- | :--- |
| `:app` | Jetpack Compose + MapLibre Native Android app with bundled 3D OpenStreetMap offline vector tiles, instant local route/stop search, and binary Protobuf WebSocket live streaming |
| `:shared` | Pure JVM Kotlin library containing Square Wire `.proto` schemas (`live.proto`, `static.proto`) and microdegree coordinate/time packing helpers |
| `:backend` | Ktor CIO server with demand-driven upstream polling (zero idle traffic), ETag-cached static catalog (`StaticBundle`), server-side WKT polyline simplification, and per-client viewport-filtered incremental WebSocket deltas |

---

## Building & Running

### Prerequisites
- JDK 25 (configured via `gradle/gradle-daemon-jvm.properties`)
- Android SDK (compileSdk 37, minSdk 24) for `:app`

### Run Tests & Build
```bash
# Run unit tests across all modules
./gradlew :shared:test :backend:test :app:testDebugUnitTest

# Build debug APK
./gradlew :app:assembleDebug

# Build shaded backend JAR (JVM 21 target)
./gradlew :backend:shadowJar
```

### Pointing `:app` to a Custom / Self-Hosted Backend
By default `:app` connects to `https://taipeibus.duckdns.org`. You can override this without modifying tracked files by adding the following to `local.properties` (git-ignored) or passing Gradle properties:

```properties
backendBaseUrl=https://your-backend.example.com
backendApiKey=optional-shared-key
```

### Self-Hosting the Backend (Docker / Podman)
```bash
docker build -f backend/Dockerfile -t taipeibus-backend:latest .
docker run -d --name taipeibus-backend -p 127.0.0.1:8080:8080 --memory=512m taipeibus-backend:latest
```
See [`backend/docker-compose.yml`](backend/docker-compose.yml) and [`backend/Caddyfile.example`](backend/Caddyfile.example) for a production HTTPS/WSS setup with Caddy.

---

## Data Sources & Attributions

- **Base Map & Metro Geometry:** © [OpenStreetMap](https://www.openstreetmap.org/copyright) contributors ([ODbL 1.0](https://opendatacommons.org/licenses/odbl/1-0/)), vector tiles & fonts via [OpenFreeMap](https://openfreemap.org/) and [OpenMapTiles](https://openmaptiles.org/), styled after [OSM Liberty](https://github.com/maputnik/osm-liberty) & [Maki](https://github.com/mapbox/maki).
- **Taipei City Real-Time Bus Data:** Provided by the Department of Transportation, Taipei City Government (臺北市政府交通局) under the [Taiwan Open Government Data License, version 1.0](https://data.gov.tw/license) (政府資料開放授權條款-第1版).
- **New Taipei City Real-Time Bus Data:** Provided by the Transportation Department, New Taipei City Government (新北市政府交通局) via Taipei City Open Data under the [Taiwan Open Government Data License, version 1.0](https://data.gov.tw/license) (政府資料開放授權條款-第1版).
- **YouBike 2.0 / 2.0E Station Availability:** Displayed for Taipei City and New Taipei City stations. "YouBike" is a registered trademark of YouBike Co., Ltd.

Full third-party software and data license details are documented in [`THIRD_PARTY_LICENSES.md`](THIRD_PARTY_LICENSES.md) and [`NOTICE`](NOTICE), and are also accessible inside the Android app via the map attribution badge and **Settings → About, Data Sources & Licenses**.

---

## Privacy

See [`PRIVACY.md`](PRIVACY.md). Location stays on-device; no accounts, analytics, or ad SDKs are used.

---

## License

TaipeiBus source code is licensed under the **Apache License 2.0** — see [`LICENSE`](LICENSE) and [`NOTICE`](NOTICE).
Bundled geographic datasets and third-party libraries remain subject to their respective licenses in [`THIRD_PARTY_LICENSES.md`](THIRD_PARTY_LICENSES.md).
