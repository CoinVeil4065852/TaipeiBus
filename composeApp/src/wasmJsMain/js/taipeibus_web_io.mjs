const DB_NAME = "taipeibus_cache_v1";
const DB_VERSION = 1;
const STORE_KV_BLOBS = "kv_blobs";
const STORE_ROUTE_SHAPES = "route_shapes";

const LOCAL_FONT_URL = "assets/fonts/NotoSansTC-v2.ttf";
const CDN_FONT_URL =
    "https://cdn.jsdelivr.net/gh/google/fonts@main/ofl/notosanstc/NotoSansTC%5Bwght%5D.ttf";
const FALLBACK_CDN_FONT_URL =
    "https://raw.githubusercontent.com/google/fonts/main/ofl/notosanstc/NotoSansTC%5Bwght%5D.ttf";

let dbPromise = null;

function openCacheDb() {
    if (typeof indexedDB === "undefined") {
        return Promise.resolve(null);
    }
    if (dbPromise) {
        return dbPromise;
    }
    dbPromise = new Promise((resolve) => {
        try {
            const req = indexedDB.open(DB_NAME, DB_VERSION);
            req.onupgradeneeded = () => {
                const db = req.result;
                if (!db.objectStoreNames.contains(STORE_KV_BLOBS)) {
                    db.createObjectStore(STORE_KV_BLOBS, { keyPath: "key" });
                }
                if (!db.objectStoreNames.contains(STORE_ROUTE_SHAPES)) {
                    db.createObjectStore(STORE_ROUTE_SHAPES, { keyPath: "routeId" });
                }
            };
            req.onsuccess = () => resolve(req.result);
            req.onerror = () => {
                dbPromise = null;
                resolve(null);
            };
            req.onblocked = () => resolve(null);
        } catch (_err) {
            dbPromise = null;
            resolve(null);
        }
    });
    return dbPromise;
}

function toUint8Array(value) {
    if (!value) return new Uint8Array(0);
    if (value instanceof Uint8Array) return value;
    if (value instanceof ArrayBuffer) return new Uint8Array(value);
    if (ArrayBuffer.isView(value)) {
        return new Uint8Array(value.buffer, value.byteOffset, value.byteLength);
    }
    return new Uint8Array(0);
}

export async function idbGetBlob(key) {
    const db = await openCacheDb();
    if (!db) return null;
    return new Promise((resolve) => {
        try {
            const tx = db.transaction(STORE_KV_BLOBS, "readonly");
            const req = tx.objectStore(STORE_KV_BLOBS).get(String(key));
            req.onsuccess = () => {
                const row = req.result;
                if (!row || !row.bytes) {
                    resolve(null);
                    return;
                }
                resolve({
                    key: String(row.key),
                    bytes: toUint8Array(row.bytes),
                    etag: String(row.etag || ""),
                    updatedAtMs: Number(row.updatedAtMs || 0),
                });
            };
            req.onerror = () => resolve(null);
        } catch (_err) {
            resolve(null);
        }
    });
}

export async function idbPutBlob(key, bytes, etag, updatedAtMs) {
    const db = await openCacheDb();
    if (!db) return;
    return new Promise((resolve) => {
        try {
            const tx = db.transaction(STORE_KV_BLOBS, "readwrite");
            tx.objectStore(STORE_KV_BLOBS).put({
                key: String(key),
                bytes: toUint8Array(bytes),
                etag: String(etag || ""),
                updatedAtMs: Number(updatedAtMs || 0),
            });
            tx.oncomplete = () => resolve();
            tx.onerror = () => resolve();
            tx.onabort = () => resolve();
        } catch (_err) {
            resolve();
        }
    });
}

export async function idbTouchBlob(key, updatedAtMs) {
    const db = await openCacheDb();
    if (!db) return;
    return new Promise((resolve) => {
        try {
            const tx = db.transaction(STORE_KV_BLOBS, "readwrite");
            const store = tx.objectStore(STORE_KV_BLOBS);
            const req = store.get(String(key));
            req.onsuccess = () => {
                const row = req.result;
                if (row) {
                    row.updatedAtMs = Number(updatedAtMs || 0);
                    store.put(row);
                }
            };
            tx.oncomplete = () => resolve();
            tx.onerror = () => resolve();
            tx.onabort = () => resolve();
        } catch (_err) {
            resolve();
        }
    });
}

export async function idbGetRouteShape(routeId) {
    const db = await openCacheDb();
    if (!db) return null;
    return new Promise((resolve) => {
        try {
            const tx = db.transaction(STORE_ROUTE_SHAPES, "readonly");
            const req = tx.objectStore(STORE_ROUTE_SHAPES).get(Number(routeId));
            req.onsuccess = () => {
                const row = req.result;
                if (!row || !row.bytes) {
                    resolve(null);
                    return;
                }
                resolve({
                    routeId: Number(row.routeId),
                    bytes: toUint8Array(row.bytes),
                    etag: String(row.etag || ""),
                    updatedAtMs: Number(row.updatedAtMs || 0),
                });
            };
            req.onerror = () => resolve(null);
        } catch (_err) {
            resolve(null);
        }
    });
}

export async function idbGetRouteShapesBatch(routeIdsCsv) {
    const db = await openCacheDb();
    if (!db || !routeIdsCsv) return [];
    const ids = String(routeIdsCsv)
        .split(",")
        .map((s) => Number(s.trim()))
        .filter((n) => Number.isFinite(n) && n > 0);
    if (ids.length === 0) return [];
    return new Promise((resolve) => {
        try {
            const tx = db.transaction(STORE_ROUTE_SHAPES, "readonly");
            const store = tx.objectStore(STORE_ROUTE_SHAPES);
            const out = [];
            let pending = ids.length;
            for (const id of ids) {
                const req = store.get(id);
                req.onsuccess = () => {
                    const row = req.result;
                    if (row && row.bytes) {
                        out.push({
                            routeId: Number(row.routeId),
                            bytes: toUint8Array(row.bytes),
                            etag: String(row.etag || ""),
                            updatedAtMs: Number(row.updatedAtMs || 0),
                        });
                    }
                    pending -= 1;
                    if (pending === 0) resolve(out);
                };
                req.onerror = () => {
                    pending -= 1;
                    if (pending === 0) resolve(out);
                };
            }
        } catch (_err) {
            resolve([]);
        }
    });
}

export async function idbPutRouteShape(routeId, bytes, etag, updatedAtMs) {
    const db = await openCacheDb();
    if (!db) return;
    return new Promise((resolve) => {
        try {
            const tx = db.transaction(STORE_ROUTE_SHAPES, "readwrite");
            tx.objectStore(STORE_ROUTE_SHAPES).put({
                routeId: Number(routeId),
                bytes: toUint8Array(bytes),
                etag: String(etag || ""),
                updatedAtMs: Number(updatedAtMs || 0),
            });
            tx.oncomplete = () => resolve();
            tx.onerror = () => resolve();
            tx.onabort = () => resolve();
        } catch (_err) {
            resolve();
        }
    });
}

export async function idbTouchRouteShape(routeId, updatedAtMs) {
    const db = await openCacheDb();
    if (!db) return;
    return new Promise((resolve) => {
        try {
            const tx = db.transaction(STORE_ROUTE_SHAPES, "readwrite");
            const store = tx.objectStore(STORE_ROUTE_SHAPES);
            const req = store.get(Number(routeId));
            req.onsuccess = () => {
                const row = req.result;
                if (row) {
                    row.updatedAtMs = Number(updatedAtMs || 0);
                    store.put(row);
                }
            };
            tx.oncomplete = () => resolve();
            tx.onerror = () => resolve();
            tx.onabort = () => resolve();
        } catch (_err) {
            resolve();
        }
    });
}

export function createRouteShapeBatchBuilder() {
    const items = [];
    return {
        add(routeId, bytes, etag) {
            items.push({
                routeId: Number(routeId),
                bytes: toUint8Array(bytes),
                etag: String(etag || ""),
            });
        },
        async commit(updatedAtMs) {
            if (items.length === 0) return;
            const db = await openCacheDb();
            if (!db) return;
            const ts = Number(updatedAtMs || 0);
            return new Promise((resolve) => {
                try {
                    const tx = db.transaction(STORE_ROUTE_SHAPES, "readwrite");
                    const store = tx.objectStore(STORE_ROUTE_SHAPES);
                    for (const item of items) {
                        store.put({
                            routeId: item.routeId,
                            bytes: item.bytes,
                            etag: item.etag,
                            updatedAtMs: ts,
                        });
                    }
                    tx.oncomplete = () => resolve();
                    tx.onerror = () => resolve();
                    tx.onabort = () => resolve();
                } catch (_err) {
                    resolve();
                }
            });
        },
    };
}

export async function httpGetBytes(url, ifNoneMatch) {
    const headers = {};
    if (ifNoneMatch) {
        headers["If-None-Match"] = String(ifNoneMatch);
    }
    const resp = await fetch(String(url), {
        method: "GET",
        headers,
        cache: "no-store",
    });
    const etag = resp.headers.get("ETag") || "";
    if (resp.status === 304) {
        return { code: 304, etag, bytes: null };
    }
    if (!resp.ok) {
        return { code: resp.status, etag, bytes: null };
    }
    const buf = await resp.arrayBuffer();
    return {
        code: resp.status,
        etag,
        bytes: new Uint8Array(buf),
    };
}

export function createBinaryWebSocket(url, onOpen, onMessageBytes, onClosed, onError) {
    const ws = new WebSocket(String(url));
    ws.binaryType = "arraybuffer";
    let closedByClient = false;

    ws.onopen = () => {
        if (!closedByClient) onOpen();
    };
    ws.onmessage = (event) => {
        if (closedByClient) return;
        const data = event.data;
        if (data instanceof ArrayBuffer) {
            onMessageBytes(new Uint8Array(data));
        } else if (data instanceof Blob) {
            data.arrayBuffer().then((buf) => {
                if (!closedByClient) onMessageBytes(new Uint8Array(buf));
            });
        }
    };
    ws.onclose = () => {
        if (!closedByClient) onClosed();
    };
    ws.onerror = () => {
        if (!closedByClient) onError("WebSocket error");
    };

    return {
        sendBytes(uint8Array) {
            if (ws.readyState === WebSocket.OPEN) {
                ws.send(toUint8Array(uint8Array));
                return true;
            }
            return false;
        },
        close(code, reason) {
            closedByClient = true;
            try {
                ws.close(Number(code || 1000), String(reason || ""));
            } catch (_err) {
                // ignore close errors on closing sockets
            }
        },
    };
}

export async function fetchAndParseMetroJson(url) {
    const resp = await fetch(String(url), { cache: "force-cache" });
    if (!resp.ok) {
        throw new Error(`Failed to fetch metro json: HTTP ${resp.status}`);
    }
    const json = await resp.json();
    const rawRoutes = Array.isArray(json.routes) ? json.routes : [];
    const routes = [];
    for (const r of rawRoutes) {
        const name = typeof r?.n === "string" ? r.n : "";
        const segs = [];
        if (Array.isArray(r?.l)) {
            for (const line of r.l) {
                if (!Array.isArray(line) || line.length < 2) continue;
                const flat = new Float64Array(line.length * 2);
                let count = 0;
                for (const pt of line) {
                    if (Array.isArray(pt) && pt.length >= 2) {
                        const lon = Number(pt[0]);
                        const lat = Number(pt[1]);
                        if (Number.isFinite(lon) && Number.isFinite(lat)) {
                            flat[count * 2] = lon;
                            flat[count * 2 + 1] = lat;
                            count++;
                        }
                    }
                }
                if (count >= 2) {
                    segs.push(count === line.length ? flat : flat.slice(0, count * 2));
                }
            }
        }
        if (segs.length > 0) {
            routes.push({ name, segs });
        }
    }

    const rawStations = Array.isArray(json.stations) ? json.stations : [];
    const stations = [];
    for (const st of rawStations) {
        const name = typeof st?.n === "string" ? st.n : "";
        const c = st?.c;
        if (name && Array.isArray(c) && c.length >= 2) {
            const lon = Number(c[0]);
            const lat = Number(c[1]);
            if (Number.isFinite(lon) && Number.isFinite(lat)) {
                stations.push({ name, lon, lat });
            }
        }
    }

    const rawExits = Array.isArray(json.exits) ? json.exits : [];
    const exits = [];
    for (const ex of rawExits) {
        const name = typeof ex?.n === "string" ? ex.n : "";
        const badge = typeof ex?.b === "string" ? ex.b : "";
        const c = ex?.c;
        if (Array.isArray(c) && c.length >= 2) {
            const lon = Number(c[0]);
            const lat = Number(c[1]);
            if (Number.isFinite(lon) && Number.isFinite(lat)) {
                exits.push({ name, badge, lon, lat });
            }
        }
    }

    return {
        routeCount: () => routes.length,
        routeName: (i) => routes[i]?.name || "",
        routeSegmentCount: (i) => routes[i]?.segs.length || 0,
        routeSegmentCoords: (i, j) => routes[i]?.segs[j] || new Float64Array(0),
        stationCount: () => stations.length,
        stationName: (i) => stations[i]?.name || "",
        stationLon: (i) => stations[i]?.lon || 0,
        stationLat: (i) => stations[i]?.lat || 0,
        exitCount: () => exits.length,
        exitName: (i) => exits[i]?.name || "",
        exitBadge: (i) => exits[i]?.badge || "",
        exitLon: (i) => exits[i]?.lon || 0,
        exitLat: (i) => exits[i]?.lat || 0,
    };
}

function isValidSfntHeader(bytes) {
    if (!bytes || bytes.byteLength < 100 * 1024) return false;
    const b0 = bytes[0];
    const b1 = bytes[1];
    const b2 = bytes[2];
    const b3 = bytes[3];
    // TTF 0x00010000
    if (b0 === 0x00 && b1 === 0x01 && b2 === 0x00 && b3 === 0x00) return true;
    // OpenType 'OTTO'
    if (b0 === 0x4F && b1 === 0x54 && b2 === 0x54 && b3 === 0x4F) return true;
    // TrueType collection 'ttcf'
    if (b0 === 0x74 && b1 === 0x74 && b2 === 0x63 && b3 === 0x66) return true;
    // Apple TrueType 'true'
    if (b0 === 0x74 && b1 === 0x72 && b2 === 0x75 && b3 === 0x65) return true;
    return false;
}

async function tryFetchFont(url) {
    try {
        const resp = await fetch(url, { cache: "force-cache" });
        if (!resp.ok) return null;
        const buf = await resp.arrayBuffer();
        const bytes = new Uint8Array(buf);
        return isValidSfntHeader(bytes) ? bytes : null;
    } catch (_err) {
        return null;
    }
}

export async function loadWebCjkFontBytes() {
    const local = await tryFetchFont(LOCAL_FONT_URL);
    if (local) return local;
    const cdn = await tryFetchFont(CDN_FONT_URL);
    if (cdn) return cdn;
    return await tryFetchFont(FALLBACK_CDN_FONT_URL);
}

export function removeLoadingOverlay() {
    const el = document.getElementById("app-loading");
    if (!el) return;
    el.style.opacity = "0";
    el.style.pointerEvents = "none";
    window.setTimeout(() => {
        if (el.parentNode) el.parentNode.removeChild(el);
    }, 200);
}

export function setHtmlTheme(isDarkTheme) {
    document.documentElement.dataset.theme = isDarkTheme ? "dark" : "light";
}

export function resolveBackendOrigin() {
    return window.location.origin;
}

export function resolveWebSocketUrl(baseUrl) {
    const normalized = String(baseUrl || window.location.origin).replace(/\/+$/, "");
    if (/^https:\/\//i.test(normalized)) {
        return `wss://${normalized.slice(8)}/v1/live`;
    }
    if (/^http:\/\//i.test(normalized)) {
        return `ws://${normalized.slice(7)}/v1/live`;
    }
    if (/^wss?:\/\//i.test(normalized)) {
        return `${normalized}/v1/live`;
    }
    return `wss://${normalized}/v1/live`;
}

export function isPageVisible() {
    return document.visibilityState !== "hidden";
}

export function addVisibilityChangeListener(callback) {
    const handler = () => callback(isPageVisible());
    document.addEventListener("visibilitychange", handler);
    return {
        dispose() {
            document.removeEventListener("visibilitychange", handler);
        },
    };
}

const escapeHandlers = [];
let escapeListenerInstalled = false;

export function addEscapeListener(callback) {
    if (!escapeListenerInstalled) {
        escapeListenerInstalled = true;
        window.addEventListener(
            "keydown",
            (e) => {
                if (e.key === "Escape" && !e.isComposing && escapeHandlers.length > 0) {
                    const top = escapeHandlers[escapeHandlers.length - 1];
                    top();
                }
            },
            { capture: true },
        );
    }
    escapeHandlers.push(callback);
    return {
        dispose() {
            const idx = escapeHandlers.lastIndexOf(callback);
            if (idx >= 0) {
                escapeHandlers.splice(idx, 1);
            }
        },
    };
}

export async function checkGeolocationPermissionState() {
    if (typeof navigator === "undefined" || !("geolocation" in navigator)) {
        return "unsupported";
    }
    try {
        if (navigator.permissions && typeof navigator.permissions.query === "function") {
            const status = await navigator.permissions.query({ name: "geolocation" });
            return String(status.state || "prompt");
        }
    } catch (_err) {
        // fallback below
    }
    return "prompt";
}

export function requestWebGeolocation(onResult) {
    if (typeof navigator === "undefined" || !("geolocation" in navigator)) {
        onResult(false);
        return;
    }
    navigator.geolocation.getCurrentPosition(
        () => onResult(true),
        () => onResult(false),
        { enableHighAccuracy: true, maximumAge: 10000, timeout: 15000 },
    );
}

export function nowEpochMs() {
    return Date.now();
}

export function perfNowMs() {
    return typeof performance !== "undefined" ? performance.now() : Date.now();
}

export function encodeUrlComponent(str) {
    return encodeURIComponent(String(str));
}

