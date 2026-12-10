# Privacy Policy — TaipeiBus

*Last updated: December 2026*

TaipeiBus is an open-source, non-commercial transit map application for Greater Taipei. We design the app to minimize data collection and protect user privacy.

## 1. Location Data
- **On-device only:** When you grant location permission (`ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION`), your GPS coordinates are used solely on your device to render your position marker and center/follow the map camera.
- **Never uploaded as user location:** TaipeiBus does not transmit your raw GPS coordinates to our backend or to any third-party analytics service.

## 2. Network Requests & Live Streaming
- **Transit backend (`https://taipeibus.duckdns.org` or your self-hosted backend):** To reduce mobile data usage, the app connects over encrypted HTTPS/WSS and sends your current map viewport bounding box (`bbox`), zoom level, and any pinned/watched bus route or stop IDs so the server only streams relevant real-time deltas.
- **No accounts or tracking:** TaipeiBus has no user accounts, no advertising SDKs, no crash-telemetry SDKs, and no third-party analytics. The backend holds active WebSocket subscription filters in memory only and discards them on disconnect.
- **Map fonts & manual tile updates:** Map label glyphs are fetched from OpenFreeMap (`tiles.openfreemap.org`). Optional manual offline map updates download vector tiles directly from OpenFreeMap. Standard HTTP request metadata (such as IP address) is subject to OpenFreeMap's infrastructure policies.

## 3. On-Device Storage
- App preferences (theme, layer toggles, 3D building settings, pinned routes/buses), cached static transit catalog, and offline map tiles are stored locally on your device. Uninstalling the app removes all local data.

## 4. Contact
For privacy or licensing inquiries, please open an issue on the project repository:
https://github.com/CoinVeil4065852/TaipeiBus/issues
