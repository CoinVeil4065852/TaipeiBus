# Third-Party Licenses & Data Attributions

TaipeiBus source code is licensed under the [Apache License 2.0](LICENSE).
Bundled geographic datasets, map styles, icons, live transit feeds, and third-party libraries remain governed by their respective licenses listed below.

---

## 1. Map Data, Styles & Bundled Assets

| Asset / Resource                                | Source                                                       | License                                                                                        | Attribution / Link                                                                                                                                                              |
|:------------------------------------------------|:-------------------------------------------------------------|:-----------------------------------------------------------------------------------------------|:--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Streamed / Optional Offline Taiwan Vector Tiles | OpenStreetMap via OpenFreeMap & OpenMapTiles                 | **ODbL 1.0** (data), **CC-BY 4.0 / BSD-3-Clause** (OpenMapTiles schema), **MIT** (OpenFreeMap) | © OpenStreetMap contributors, © OpenMapTiles, OpenFreeMap — [openstreetmap.org/copyright](https://www.openstreetmap.org/copyright), [openfreemap.org](https://openfreemap.org/) |
| `app/src/main/assets/taipei_metro.json`         | OpenStreetMap (Greater Taipei Metro lines, stations & exits) | **ODbL 1.0**                                                                                   | © OpenStreetMap contributors — [openstreetmap.org/copyright](https://www.openstreetmap.org/copyright)                                                                           |
| `app/src/main/assets/taipei_3d_style.json`      | Derived from OSM Liberty / OpenFreeMap Liberty               | **BSD-3-Clause** (code) & **CC-BY 4.0** (style design)                                         | [github.com/maputnik/osm-liberty](https://github.com/maputnik/osm-liberty)                                                                                                      |
| `app/src/main/assets/sprites/liberty.*`         | OSM Liberty & Maki Icons (Mapbox)                            | **BSD-3-Clause / CC-BY 4.0** & **CC0 1.0**                                                     | [github.com/mapbox/maki](https://github.com/mapbox/maki)                                                                                                                        |
| Runtime Map Font Glyphs (`Noto Sans`)           | OpenFreeMap glyph CDN (`tiles.openfreemap.org/fonts/`)       | **SIL Open Font License 1.1**                                                                  | Google Noto Fonts via OpenFreeMap                                                                                                                                               |
| `app/src/main/java/.../ui/AppIcons.kt`          | Google Material Icons / Symbols                              | **Apache License 2.0**                                                                         | [fonts.google.com/icons](https://fonts.google.com/icons)                                                                                                                        |

> **ODbL 1.0 Notice:** Geographic data in streamed/offline Taiwan vector tiles and
> `taipei_metro.json` is made available under
> the [Open Database License (ODbL) 1.0](https://opendatacommons.org/licenses/odbl/1-0/). Any rights
> in individual contents of the database are licensed under
> the [Database Contents License (DbCL) 1.0](https://opendatacommons.org/licenses/dbcl/1-0/).

---

## 2. Live Transit Data Sources & Trademarks

### Taipei City Real-Time Bus Open Data
- **Provider:** Department of Transportation, Taipei City Government (臺北市政府交通局 / 臺北市政府資料大平臺)
- **Endpoints:** `tcgbusfs.blob.core.windows.net/blobbus/` (`GetRoute.gz`, `GetStop.gz`, `GetBusShape.gz`, `GetBusData.gz`, `GetEstimateTime.gz`)
- **License:** Taiwan Open Government Data License, version 1.0 (政府資料開放授權條款-第1版) — [data.gov.tw/license](https://data.gov.tw/license)

### New Taipei City Real-Time Bus Open Data
- **Provider:** Transportation Department, New Taipei City Government (新北市政府交通局 / 透過臺北市政府資料大平臺提供)
- **Endpoints:** `tcgbusfs.blob.core.windows.net/ntpcbus/` (`GetRoute.gz`, `GetStop.gz`, `GetBusShape.gz`, `GetBusData.gz`, `GetEstimateTime.gz`)
- **License:** Taiwan Open Government Data License, version 1.0 (政府資料開放授權條款-第1版) — [data.gov.tw/license](https://data.gov.tw/license)

### YouBike 2.0 / 2.0E Station Availability

- **Scope:** Whole-Taiwan public bicycle stations (14 active `area_code` regions including Taipei,
  New Taipei, Taoyuan, Hsinchu, Miaoli, Taichung, Chiayi, Tainan, Kaohsiung, Pingtung, and Taitung).
- **Notice:** "YouBike" is a registered trademark of YouBike Co., Ltd. (微笑單車股份有限公司). TaipeiBus displays station availability for informational convenience only and is not affiliated with or endorsed by YouBike Co., Ltd., Taipei City Government, or New Taipei City Government.

### Greater Taipei Metro (臺北捷運 / 新北捷運 / 桃園機場捷運)
- **Notice:** Line names, codes, and brand colors are used strictly for descriptive transit identification. TaipeiBus is not affiliated with Taipei Rapid Transit Corporation (臺北大眾捷運股份有限公司), New Taipei Metro Corporation, or Taoyuan Metro Corporation.

---

## 3. Open-Source Software Dependencies

### Android App (`:app`) & Shared Module (`:shared`)

| Library | Artifact | License | Link |
| :--- | :--- | :--- | :--- |
| **MapLibre Native Android SDK** | `org.maplibre.gl:android-sdk` | **BSD-2-Clause** | [github.com/maplibre/maplibre-native](https://github.com/maplibre/maplibre-native) |
| **AndroidX & Jetpack Compose** | `androidx.*` (Core KTX, Lifecycle, Activity Compose, Compose UI, Material 3) | **Apache License 2.0** | [developer.android.com/jetpack](https://developer.android.com/jetpack) |
| **Kotlin & Coroutines** | `org.jetbrains.kotlin`, `org.jetbrains.kotlinx:kotlinx-coroutines-*` | **Apache License 2.0** | [kotlinlang.org](https://kotlinlang.org/) |
| **OkHttp** | `com.squareup.okhttp3:okhttp` | **Apache License 2.0** | [square.github.io/okhttp](https://square.github.io/okhttp/) |
| **Square Wire** | `com.squareup.wire:wire-runtime` | **Apache License 2.0** | [square.github.io/wire](https://square.github.io/wire/) |
| **Gson** | `com.google.code.gson:gson` | **Apache License 2.0** | [github.com/google/gson](https://github.com/google/gson) |

### Backend Server (`:backend`, not bundled in Android APK)

| Library | Artifact | License | Link |
| :--- | :--- | :--- | :--- |
| **Ktor Server** | `io.ktor:ktor-server-*` | **Apache License 2.0** | [ktor.io](https://ktor.io/) |
| **Logback Classic** | `ch.qos.logback:logback-classic` | **EPL 1.0 / LGPL 2.1** (dual-licensed) | [logback.qos.ch](https://logback.qos.ch/) |
| **SLF4J API** (transitive) | `org.slf4j:slf4j-api` | **MIT** | [slf4j.org](https://www.slf4j.org/) |

### Test Dependencies (not bundled in releases)

| Library | Artifact | License |
| :--- | :--- | :--- |
| **JUnit 4** | `junit:junit` | **Eclipse Public License 1.0** |
| **AndroidX Test & Espresso** | `androidx.test.*` | **Apache License 2.0** |

---

## 4. Required BSD License Notices

### MapLibre Native (BSD 2-Clause License)
Copyright (c) 2020–2026 MapLibre contributors.
Copyright (c) 2014–2020 Mapbox.

Redistribution and use in source and binary forms, with or without modification, are permitted provided that the following conditions are met:
1. Redistributions of source code must retain the above copyright notice, this list of conditions and the following disclaimer.
2. Redistributions in binary form must reproduce the above copyright notice, this list of conditions and the following disclaimer in the documentation and/or other materials provided with the distribution.

THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.

### OSM Liberty (BSD 3-Clause License)
Copyright (c) 2016–2026 OSM Liberty / Maputnik contributors.
Redistribution and use in source and binary forms, with or without modification, are permitted provided that the above copyright notice, the conditions of the BSD 3-Clause license, and the disclaimer of warranty are retained. Style design elements are licensed under CC-BY 4.0.
