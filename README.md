# TaipeiBus

An open-source cross-platform transit map (Android & Web via Kotlin Multiplatform + Compose
Multiplatform) and companion Kotlin/Ktor streaming backend for Taiwan — displaying real-time
Taipei & New Taipei City buses, stop ETAs, Greater Taipei Metro lines/exits, and whole-Taiwan
YouBike 2.0 / 2.0E stations on a 3D OpenStreetMap vector map bounded to Taiwan.

> **Disclaimer:** TaipeiBus is an independent, unofficial open-source project. It is **not** affiliated with, endorsed by, or officially connected to the Taipei City Government, New Taipei City Government, Taipei Rapid Transit Corporation (臺北捷運), or YouBike Co., Ltd. Real-time transit information is provided "as is" for informational reference only.

---

## Architecture

This monorepo contains four Gradle modules:

| Module        | Description                                                                                                                                                                                                                              |
|:--------------|:-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `:composeApp` | Kotlin Multiplatform (`android` + `wasmJs`) + Compose Multiplatform shared UI, search/ETA logic, GeoJSON builders, MapLibre Native Android view, and MapLibre GL JS + IndexedDB Web bridge                                               |
| `:app`        | Thin native Android launcher hosting `:composeApp`, Material 3 dynamic colors, aggressively cached online OpenFreeMap streaming (with optional Taiwan offline map download), GitHub Releases in-app updates, and R8 release optimization |
| `:shared`     | Kotlin Multiplatform (`jvm` + `wasmJs`) library containing Square Wire `.proto` schemas (`live.proto`, `static.proto`) and microdegree coordinate/time packing helpers                                                                   |
| `:backend`    | Ktor CIO server with demand-driven upstream polling (zero idle traffic), ETag-cached static catalog (`StaticBundle`), server-side WKT polyline simplification, and per-client viewport-filtered incremental WebSocket deltas             |

---

## Building & Running

### Prerequisites
- JDK 25 (configured via `gradle/gradle-daemon-jvm.properties`)
- Android SDK (compileSdk 37, minSdk 24) for `:app` and `:composeApp` Android targets

### Run Tests & Build
```bash
# Run unit tests across all modules
./gradlew :shared:jvmTest :backend:test :composeApp:testAndroidHostTest :app:testDebugUnitTest

# Build Android debug / release APK (without requiring Web toolchain)
./gradlew :app:assembleDebug -PskipWasm=true

# Build Kotlin/Wasm Web production bundle (composeApp/build/dist/wasmJs/productionExecutable/)
./gradlew :composeApp:wasmJsBrowserDistribution

# Run local Web dev server (proxies /v1/* and /healthz to http://127.0.0.1:8080)
./gradlew :composeApp:wasmJsBrowserDevelopmentRun

# Build shaded backend JAR (JVM 21 target)
./gradlew :backend:shadowJar -PskipWasm=true
```

The HTTPS-hosted Web app is installable as a Progressive Web App. Its app shell and previously loaded same-origin assets are cached for offline relaunch; live transit data and external basemap layers still require a network connection.

### Pointing `:app` to a Custom / Self-Hosted Backend
By default `:app` connects to `https://taipeibus.duckdns.org`. You can override this without modifying tracked files by adding the following to `local.properties` (git-ignored) or passing Gradle properties:

```properties
backendBaseUrl=https://your-backend.example.com
backendApiKey=optional-shared-key
```

### Self-Hosting the Backend & Web App (Docker / Podman + Caddy)
```bash
docker build -f backend/Dockerfile -t taipeibus-backend:latest .
docker run -d --name taipeibus-backend -p 127.0.0.1:8080:8080 --memory=512m taipeibus-backend:latest
```
See [`backend/docker-compose.yml`](backend/docker-compose.yml) and [`backend/Caddyfile.example`](backend/Caddyfile.example) for a production HTTPS/WSS setup where Caddy reverse-proxies `/v1/*` and `/healthz` to `:8080` and serves the Kotlin/Wasm web app from `/opt/taipeibus/web`. The web deploy workflow installs this Caddy config at `/etc/caddy/Caddyfile`, validates it, and reloads (or starts) Caddy; it keeps the previous config at `/etc/caddy/Caddyfile.taipeibus.bak`. Install Caddy on the VPS first, ensure the deployment user has passwordless `sudo`, and update the hostname in `backend/Caddyfile.example` if needed.

---

## Data Sources & Attributions

- **Base Map & Metro Geometry:** © [OpenStreetMap](https://www.openstreetmap.org/copyright) contributors ([ODbL 1.0](https://opendatacommons.org/licenses/odbl/1-0/)), vector tiles & fonts via [OpenFreeMap](https://openfreemap.org/) and [OpenMapTiles](https://openmaptiles.org/), styled after [OSM Liberty](https://github.com/maputnik/osm-liberty) & [Maki](https://github.com/mapbox/maki).
- **Taipei City Real-Time Bus Data:** Provided by the Department of Transportation, Taipei City Government (臺北市政府交通局) under the [Taiwan Open Government Data License, version 1.0](https://data.gov.tw/license) (政府資料開放授權條款-第1版).
- **New Taipei City Real-Time Bus Data:** Provided by the Transportation Department, New Taipei City Government (新北市政府交通局) via Taipei City Open Data under the [Taiwan Open Government Data License, version 1.0](https://data.gov.tw/license) (政府資料開放授權條款-第1版).
- **YouBike 2.0 / 2.0E Station Availability:** Displayed for YouBike 2.0 stations across Taiwan.
  "YouBike" is a registered trademark of YouBike Co., Ltd.

Full third-party software and data license details are documented in [`THIRD_PARTY_LICENSES.md`](THIRD_PARTY_LICENSES.md) and [`NOTICE`](NOTICE), and are also accessible inside the Android and Web apps via the map attribution badge and **Settings → About, Data Sources & Licenses**.

---

## Privacy

See [`PRIVACY.md`](PRIVACY.md). Location stays on-device; no accounts, analytics, or ad SDKs are used.

---

## License

TaipeiBus source code is licensed under the **Apache License 2.0** — see [`LICENSE`](LICENSE) and [`NOTICE`](NOTICE).
Bundled geographic datasets and third-party libraries remain subject to their respective licenses in [`THIRD_PARTY_LICENSES.md`](THIRD_PARTY_LICENSES.md).
