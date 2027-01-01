import { Map as MapLibreMap, setWorkerUrl } from "maplibre-gl";
import "maplibre-gl/dist/maplibre-gl.css";

setWorkerUrl(
    new URL("maplibre-gl/dist/maplibre-gl-worker.mjs", import.meta.url).toString(),
);

const hitTargets = new Map();
const activePointerOwner = new Map();
let fullscreenOverlayCount = 0;
let forwardDepth = 0;
let pointerRouterInstalled = false;

let lightStyleTemplateText = null;
let cachedOpenFreeMapTileJson = null;
const TAIWAN_BOUNDS = [118.15, 21.80, 122.15, 26.45];
const TAIWAN_MAX_BOUNDS = [
    [118.15, 21.80],
    [122.15, 26.45],
];
const TAIWAN_MIN_ZOOM = 6.5;
const TAIWAN_MAX_ZOOM = 20;
const generatedSpriteCache = new Map();

const SOURCE_METRO_STRUCTURES = "taipei-metro-structures-source";
const SOURCE_METRO_LINES = "taipei-metro-lines-source";
const SOURCE_METRO_STATIONS = "taipei-metro-stations-source";
const SOURCE_METRO_EXITS = "taipei-metro-exits-source";
const SOURCE_BUSES = "taipei-buses-source";
const SOURCE_BUSES_HIGHLIGHTED = "taipei-buses-highlighted-source";
const SOURCE_PINNED_ROUTES_LINE = "taipei-pinned-routes-line-source";
const SOURCE_OPPOSITE_ROUTE_LINE = "taipei-opposite-route-line-source";
const SOURCE_OPPOSITE_ROUTE_STOPS = "taipei-opposite-route-stops-source";
const SOURCE_ROUTE_LINE = "taipei-selected-route-line-source";
const SOURCE_ROUTE_STOPS = "taipei-selected-route-stops-source";
const SOURCE_ALL_BUS_STOPS = "taipei-all-bus-stops-source";
const SOURCE_YOUBIKE = "taipei-youbike-source";
const SOURCE_USER_LOCATION = "taipei-user-location-source";

const LAYER_BUILDING_3D = "building-3d";
const LAYER_METRO_STRUCTURE_FILL = "taipei-metro-structure-fill-layer";
const LAYER_METRO_STRUCTURE_OUTLINE = "taipei-metro-structure-outline-layer";
const LAYER_METRO_VT_INDOOR_WALKWAYS = "taipei-metro-vt-indoor-walkways-layer";
const LAYER_METRO_LINES_CASING = "taipei-metro-lines-casing-layer";
const LAYER_METRO_LINES = "taipei-metro-lines-layer";
const LAYER_METRO_STATIONS_ICON = "taipei-metro-stations-icon-layer";
const LAYER_METRO_STATIONS_LABEL = "taipei-metro-stations-label-layer";
const LAYER_METRO_EXITS = "taipei-metro-exits-layer";

const LAYER_OTHER_BUSES_ICON = "taipei-other-buses-icon-layer";
const LAYER_OTHER_BUSES_LABEL = "taipei-other-buses-label-layer";

const LAYER_ALL_BUS_STOPS_ICON = "taipei-all-bus-stops-icon-layer";
const LAYER_ALL_BUS_STOPS_LABEL = "taipei-all-bus-stops-label-layer";

const LAYER_YOUBIKE_STATIONS = "taipei-youbike-stations-layer";
const LAYER_YOUBIKE_SPC_TEXT = "taipei-youbike-spc-text-layer";
const LAYER_YOUBIKE_ELC_TEXT = "taipei-youbike-elc-text-layer";
const LAYER_YOUBIKE_SELECTED = "taipei-youbike-selected-layer";
const LAYER_YOUBIKE_SELECTED_SPC_TEXT = "taipei-youbike-selected-spc-text-layer";
const LAYER_YOUBIKE_SELECTED_ELC_TEXT = "taipei-youbike-selected-elc-text-layer";

const LAYER_PINNED_ROUTE_CASING = "taipei-pinned-route-casing-layer";
const LAYER_PINNED_ROUTE_LINE = "taipei-pinned-route-line-layer";
const LAYER_PINNED_ROUTE_ARROWS = "taipei-pinned-route-arrows-layer";

const LAYER_OPPOSITE_ROUTE_CASING = "taipei-opposite-route-casing-layer";
const LAYER_OPPOSITE_ROUTE_LINE = "taipei-opposite-route-line-layer";
const LAYER_OPPOSITE_ROUTE_ARROWS = "taipei-opposite-route-arrows-layer";
const LAYER_OPPOSITE_ROUTE_STOPS = "taipei-opposite-route-stops-layer";

const LAYER_ROUTE_CASING = "taipei-route-line-casing-layer";
const LAYER_ROUTE_LINE = "taipei-route-line-layer";
const LAYER_ROUTE_ARROWS = "taipei-route-line-arrows-layer";
const LAYER_ROUTE_STOPS = "taipei-route-stops-layer";
const LAYER_ROUTE_STOPS_LABEL = "taipei-route-stops-label-layer";
const LAYER_ROUTE_STOP_SELECTED = "taipei-route-stop-selected-layer";

const BUS_LABEL_MIN_ZOOM = 14.4;
const ROUTE_STOP_LABEL_MIN_ZOOM = 14.4;

const LAYER_SAMELINE_OPPOSITE_BUSES_ICON = "taipei-sameline-opposite-buses-icon-layer";
const LAYER_SAMELINE_OPPOSITE_BUSES_LABEL = "taipei-sameline-opposite-buses-label-layer";
const LAYER_SAMELINE_BUSES_ICON = "taipei-sameline-buses-icon-layer";
const LAYER_SAMELINE_BUSES_LABEL = "taipei-sameline-buses-label-layer";
const LAYER_PINNED_BUSES_ICON = "taipei-pinned-buses-icon-layer";
const LAYER_PINNED_BUSES_LABEL = "taipei-pinned-buses-label-layer";
const LAYER_SELECTED_BUS_ICON = "taipei-selected-bus-icon-layer";
const LAYER_SELECTED_BUS_LABEL = "taipei-selected-bus-label-layer";

const LAYER_USER_LOCATION_HALO = "taipei-user-location-halo-layer";
const LAYER_USER_LOCATION_DOT = "taipei-user-location-dot-layer";

const HIGHLIGHTED_BUS_CLICK_LAYERS = [
    // Icon layers only: labels are offset from the bus position and caused mis-selections.
    LAYER_SELECTED_BUS_ICON,
    LAYER_PINNED_BUSES_ICON,
    LAYER_SAMELINE_BUSES_ICON,
    LAYER_SAMELINE_OPPOSITE_BUSES_ICON,
];

const OTHER_BUS_CLICK_LAYERS = [
    LAYER_OTHER_BUSES_ICON,
];

const ALL_TRANSIT_SOURCE_IDS = [
    SOURCE_METRO_STRUCTURES,
    SOURCE_METRO_LINES,
    SOURCE_METRO_STATIONS,
    SOURCE_METRO_EXITS,
    SOURCE_BUSES,
    SOURCE_BUSES_HIGHLIGHTED,
    SOURCE_PINNED_ROUTES_LINE,
    SOURCE_OPPOSITE_ROUTE_LINE,
    SOURCE_OPPOSITE_ROUTE_STOPS,
    SOURCE_ROUTE_LINE,
    SOURCE_ROUTE_STOPS,
    SOURCE_ALL_BUS_STOPS,
    SOURCE_YOUBIKE,
];

const EMPTY_FC = { type: "FeatureCollection", features: [] };

function isPointInHitTargets(clientX, clientY) {
    if (hitTargets.size === 0) return false;
    const composeRoot = document.getElementById("compose-root");
    const rect = composeRoot ? composeRoot.getBoundingClientRect() : { left: 0, top: 0 };
    const x = clientX - rect.left;
    const y = clientY - rect.top;
    for (const box of hitTargets.values()) {
        if (x >= box.l && x <= box.r && y >= box.t && y <= box.b) {
            return true;
        }
    }
    return false;
}

function findCanvasInRoot(rootNode) {
    if (!rootNode) return null;
    const direct = rootNode.querySelector("canvas");
    if (direct) return direct;
    const all = rootNode.querySelectorAll("*");
    for (const el of all) {
        if (el.shadowRoot) {
            const nested = findCanvasInRoot(el.shadowRoot);
            if (nested) return nested;
        }
    }
    return null;
}

function getComposeCanvas() {
    const root = document.getElementById("compose-root");
    return findCanvasInRoot(root);
}

function isTargetingCompose(e, composeCanvas) {
    if (!composeCanvas) return false;
    const target = e.target;
    if (target === composeCanvas) return true;
    const root = document.getElementById("compose-root");
    if (
        root
        && target
        && (target.tagName === "INPUT" || target.tagName === "TEXTAREA")
        && root.contains(target)
    ) {
        return true;
    }
    if (typeof e.composedPath === "function") {
        const path = e.composedPath();
        return Array.isArray(path) && path.includes(composeCanvas);
    }
    return false;
}

function syncComposePassthrough(interactive) {
    const root = document.getElementById("compose-root");
    if (!root) return;
    const isOverlay = fullscreenOverlayCount > 0;
    const active = isOverlay || Boolean(interactive);
    root.dataset.fullscreenOverlay = isOverlay ? "true" : "false";
    if (active) {
        root.classList.remove("passthrough");
        root.style.pointerEvents = "auto";
    } else {
        root.classList.add("passthrough");
        root.style.pointerEvents = "";
    }
    const composeCanvas = getComposeCanvas();
    if (composeCanvas) {
        composeCanvas.style.pointerEvents = active ? "auto" : "none";
    }
}

function forwardPointerEvent(target, src) {
    if (!target) return;
    forwardDepth++;
    try {
        const cloned = new PointerEvent(src.type, {
            bubbles: true,
            cancelable: true,
            composed: true,
            pointerId: src.pointerId,
            width: src.width,
            height: src.height,
            pressure: src.pressure,
            tangentialPressure: src.tangentialPressure,
            tiltX: src.tiltX,
            tiltY: src.tiltY,
            twist: src.twist,
            pointerType: src.pointerType,
            isPrimary: src.isPrimary,
            clientX: src.clientX,
            clientY: src.clientY,
            screenX: src.screenX,
            screenY: src.screenY,
            button: src.button,
            buttons: src.buttons,
            ctrlKey: src.ctrlKey,
            shiftKey: src.shiftKey,
            altKey: src.altKey,
            metaKey: src.metaKey,
        });
        target.dispatchEvent(cloned);
    } catch (_err) {
        // Ignore synthetic dispatch edge errors
    } finally {
        forwardDepth--;
    }
}

function forwardWheelEvent(target, src) {
    if (!target) return;
    forwardDepth++;
    try {
        const cloned = new WheelEvent("wheel", {
            bubbles: true,
            cancelable: true,
            composed: true,
            deltaX: src.deltaX,
            deltaY: src.deltaY,
            deltaZ: src.deltaZ,
            deltaMode: src.deltaMode,
            clientX: src.clientX,
            clientY: src.clientY,
            screenX: src.screenX,
            screenY: src.screenY,
            button: src.button,
            buttons: src.buttons,
            ctrlKey: src.ctrlKey,
            shiftKey: src.shiftKey,
            altKey: src.altKey,
            metaKey: src.metaKey,
        });
        target.dispatchEvent(cloned);
    } catch (_err) {
        // Ignore synthetic dispatch edge errors
    } finally {
        forwardDepth--;
    }
}

export function installPointerRouter() {
    if (pointerRouterInstalled) return;
    pointerRouterInstalled = true;

    window.addEventListener(
        "pointerdown",
        (e) => {
            if (forwardDepth > 0) return;
            const composeCanvas = getComposeCanvas();
            const overCompose =
                fullscreenOverlayCount > 0 || isPointInHitTargets(e.clientX, e.clientY);
            if (overCompose) {
                activePointerOwner.set(e.pointerId, "compose");
                syncComposePassthrough(true);
                if (composeCanvas && !isTargetingCompose(e, composeCanvas)) {
                    e.stopImmediatePropagation();
                    e.stopPropagation();
                    forwardPointerEvent(composeCanvas, e);
                }
            } else {
                activePointerOwner.set(e.pointerId, "map");
                syncComposePassthrough(false);
            }
        },
        { capture: true },
    );

    window.addEventListener(
        "pointermove",
        (e) => {
            if (forwardDepth > 0) return;
            const composeCanvas = getComposeCanvas();
            const owner = activePointerOwner.get(e.pointerId);
            if (owner === "map") {
                syncComposePassthrough(false);
                return;
            }
            if (owner === "compose") {
                syncComposePassthrough(true);
                if (composeCanvas && !isTargetingCompose(e, composeCanvas)) {
                    e.stopImmediatePropagation();
                    e.stopPropagation();
                    forwardPointerEvent(composeCanvas, e);
                }
                return;
            }
            const overCompose =
                fullscreenOverlayCount > 0 || isPointInHitTargets(e.clientX, e.clientY);
            syncComposePassthrough(overCompose);
            if (overCompose && composeCanvas && !isTargetingCompose(e, composeCanvas)) {
                e.stopImmediatePropagation();
                forwardPointerEvent(composeCanvas, e);
            }
        },
        { capture: true },
    );

    const handlePointerEnd = (e) => {
        if (forwardDepth > 0) return;
        const composeCanvas = getComposeCanvas();
        const owner = activePointerOwner.get(e.pointerId);
        activePointerOwner.delete(e.pointerId);
        if (owner === "compose" && composeCanvas && !isTargetingCompose(e, composeCanvas)) {
            e.stopImmediatePropagation();
            e.stopPropagation();
            forwardPointerEvent(composeCanvas, e);
        }
        if (activePointerOwner.size === 0) {
            const overCompose =
                fullscreenOverlayCount > 0 || isPointInHitTargets(e.clientX, e.clientY);
            syncComposePassthrough(overCompose);
        }
    };

    window.addEventListener("pointerup", handlePointerEnd, { capture: true });
    window.addEventListener("pointercancel", handlePointerEnd, { capture: true });

    window.addEventListener(
        "wheel",
        (e) => {
            if (forwardDepth > 0) return;
            const composeCanvas = getComposeCanvas();
            const overCompose =
                fullscreenOverlayCount > 0 || isPointInHitTargets(e.clientX, e.clientY);
            if (overCompose) {
                syncComposePassthrough(true);
                if (composeCanvas && !isTargetingCompose(e, composeCanvas)) {
                    e.stopImmediatePropagation();
                    e.stopPropagation();
                    forwardWheelEvent(composeCanvas, e);
                }
            } else {
                syncComposePassthrough(false);
            }
        },
        { capture: true, passive: false },
    );

    window.addEventListener(
        "touchstart",
        (e) => {
            if (forwardDepth > 0) return;
            const composeCanvas = getComposeCanvas();
            const touch = e.touches && e.touches[0];
            if (!touch) return;
            const overCompose =
                fullscreenOverlayCount > 0 || isPointInHitTargets(touch.clientX, touch.clientY);
            if (overCompose) {
                syncComposePassthrough(true);
                if (composeCanvas && !isTargetingCompose(e, composeCanvas)) {
                    e.stopImmediatePropagation();
                    e.stopPropagation();
                }
            } else {
                syncComposePassthrough(false);
            }
        },
        { capture: true, passive: false },
    );
}

export function registerHitTarget(key, l, t, r, b) {
    hitTargets.set(String(key), { l: Number(l), t: Number(t), r: Number(r), b: Number(b) });
}

export function unregisterHitTarget(key) {
    hitTargets.delete(String(key));
}

export function pushFullscreenOverlay() {
    fullscreenOverlayCount++;
    syncComposePassthrough(true);
}

export function popFullscreenOverlay() {
    if (fullscreenOverlayCount > 0) {
        fullscreenOverlayCount--;
    }
    syncComposePassthrough(false);
}

function applyDarkThemeToStyleObject(root) {
    root.light = {
        anchor: "viewport",
        color: "#a8c5e5",
        intensity: 0.35,
    };
    const layers = Array.isArray(root.layers) ? root.layers : [];
    for (const layer of layers) {
        if (!layer || typeof layer !== "object") continue;
        const id = String(layer.id || "");
        const type = String(layer.type || "");
        if (!layer.paint || typeof layer.paint !== "object") {
            layer.paint = {};
        }
        const paint = layer.paint;

        if (id === "background") {
            paint["background-color"] = "#10161E";
        } else if (id === "water") {
            paint["fill-color"] = "#15263B";
        } else if (type === "line" && id.startsWith("waterway_")) {
            paint["line-color"] = "#1A304A";
        } else if (id === "park") {
            paint["fill-color"] = "#14241D";
            paint["fill-outline-color"] = "rgba(56, 142, 92, 0.35)";
        } else if (id === "park_outline") {
            paint["line-color"] = "rgba(56, 142, 92, 0.28)";
        } else if (
            id === "landcover_wood" ||
            id === "landcover_grass" ||
            id === "landuse_pitch" ||
            id === "landuse_track" ||
            id === "landuse_cemetery"
        ) {
            paint["fill-color"] = "#14221C";
        } else if (id === "landcover_wetland") {
            delete paint["fill-pattern"];
            paint["fill-color"] = "#142529";
            paint["fill-opacity"] = 0.5;
        } else if (id === "landuse_residential") {
            paint["fill-color"] = "#141B24";
        } else if (id === "landuse_hospital") {
            paint["fill-color"] = "#1E1924";
        } else if (id === "landuse_school") {
            paint["fill-color"] = "#191E28";
        } else if (id === "landcover_sand" || id === "landcover_ice") {
            paint["fill-color"] = "#1A2028";
        } else if (id === "aeroway_fill") {
            paint["fill-color"] = "#18202A";
        } else if (id === "aeroway_runway" || id === "aeroway_taxiway") {
            paint["line-color"] = "#263242";
        } else if (id === "road_area_pattern") {
            delete paint["fill-pattern"];
            paint["fill-color"] = "#1D2633";
            paint["fill-opacity"] = 0.65;
        } else if (
            type === "line" &&
            (id.startsWith("road_") || id.startsWith("tunnel_") || id.startsWith("bridge_"))
        ) {
            if (id.includes("transit_rail")) {
                paint["line-color"] = "#3898EC";
            } else if (id.includes("rail")) {
                paint["line-color"] = "#334154";
            } else if (id.endsWith("_casing")) {
                const isMajor =
                    id.includes("motorway") ||
                    id.includes("trunk_primary") ||
                    id.includes("secondary_tertiary") ||
                    id.includes("link");
                paint["line-color"] = isMajor ? "#161F2B" : "#131A24";
            } else if (id.includes("motorway")) {
                paint["line-color"] = "#455975";
            } else if (id.includes("trunk_primary")) {
                paint["line-color"] = "#3A4C65";
            } else if (id.includes("secondary_tertiary") || id.includes("_link")) {
                paint["line-color"] = "#2E3E53";
            } else if (id.includes("path_pedestrian")) {
                paint["line-color"] = "#2A384A";
            } else {
                paint["line-color"] = "#243041";
            }
        } else if (id === "building") {
            paint["fill-color"] = "#1B2430";
            paint["fill-outline-color"] = "#263344";
        } else if (id === "building-3d") {
            paint["fill-extrusion-color"] = "#212C3B";
            paint["fill-extrusion-opacity"] = 0.88;
        } else if (id.startsWith("boundary_")) {
            paint["line-color"] = "#364354";
        } else if (type === "symbol") {
            if (id.startsWith("water")) {
                paint["text-color"] = "#6FA3D8";
                paint["text-halo-color"] = "rgba(13, 19, 27, 0.92)";
                paint["text-halo-width"] = 1.5;
            } else if (id.startsWith("label_")) {
                paint["text-color"] = "#D6E1EE";
                paint["text-halo-color"] = "#0D131B";
                paint["text-halo-width"] = 1.6;
            } else if (id.startsWith("highway-name")) {
                paint["text-color"] = "#9FB0C4";
                paint["text-halo-color"] = "#0E141D";
                paint["text-halo-width"] = 1.4;
            } else if (id.startsWith("poi_") || id === "airport") {
                const color =
                    id === "poi_transit"
                        ? "#64B5F6"
                        : id === "poi_metro_entrance"
                          ? "#4DB6AC"
                          : "#95A6BA";
                paint["text-color"] = color;
                paint["text-halo-color"] = "#0E141D";
                paint["text-halo-width"] = 1.4;
            }
        }
    }
    return root;
}

export async function prepareWebStyleJson(isDarkTheme) {
    if (!lightStyleTemplateText) {
        const resp = await fetch("assets/taipei_3d_style.json", { cache: "force-cache" });
        if (!resp.ok) {
            throw new Error(`Failed to fetch style JSON: HTTP ${resp.status}`);
        }
        lightStyleTemplateText = await resp.text();
    }
    const root = JSON.parse(lightStyleTemplateText);
    root.sources = root.sources || {};
    if (!cachedOpenFreeMapTileJson) {
        try {
            const tileJsonResp = await fetch("https://tiles.openfreemap.org/planet");
            if (tileJsonResp.ok) {
                cachedOpenFreeMapTileJson = await tileJsonResp.json();
            }
        } catch (_err) {
            // Fall back to URL source with bounds constraint below.
        }
    }
    if (cachedOpenFreeMapTileJson && Array.isArray(cachedOpenFreeMapTileJson.tiles)) {
        root.sources.openmaptiles = {
            type: "vector",
            tiles: cachedOpenFreeMapTileJson.tiles,
            minzoom: cachedOpenFreeMapTileJson.minzoom ?? 0,
            maxzoom: cachedOpenFreeMapTileJson.maxzoom ?? 14,
            bounds: TAIWAN_BOUNDS,
            attribution:
                cachedOpenFreeMapTileJson.attribution ||
                "© OpenStreetMap contributors",
        };
    } else {
        root.sources.openmaptiles = {
            type: "vector",
            url: "https://tiles.openfreemap.org/planet",
            bounds: TAIWAN_BOUNDS,
        };
    }
    root.sprite = new URL("assets/sprites/liberty", window.location.href).href;
    root.glyphs = "https://tiles.openfreemap.org/fonts/{fontstack}/{range}.pbf";

    if (isDarkTheme) {
        applyDarkThemeToStyleObject(root);
    }
    return JSON.stringify(root);
}

// --- Canvas sprite helpers (dp dimensions with pixelRatio scaling) ---

function getSpritePixelRatio() {
    return Math.min(window.devicePixelRatio || 2, 2);
}

function makeCanvas(widthDp, heightDp, pr) {
    const w = Math.max(1, Math.round(widthDp * pr));
    const h = Math.max(1, Math.round(heightDp * pr));
    const canvas = document.createElement("canvas");
    canvas.width = w;
    canvas.height = h;
    const ctx = canvas.getContext("2d");
    ctx.scale(w / widthDp, h / heightDp);
    return { canvas, ctx, w, h };
}

function roundRectPath(ctx, x, y, w, h, r) {
    const radius = Math.min(r, w / 2, h / 2);
    ctx.beginPath();
    ctx.moveTo(x + radius, y);
    ctx.arcTo(x + w, y, x + w, y + h, radius);
    ctx.arcTo(x + w, y + h, x, y + h, radius);
    ctx.arcTo(x, y + h, x, y, radius);
    ctx.arcTo(x, y, x + w, y, radius);
    ctx.closePath();
}

function fillRoundRect(ctx, x, y, w, h, r, fillStyle) {
    roundRectPath(ctx, x, y, w, h, r);
    ctx.fillStyle = fillStyle;
    ctx.fill();
}

function drawTopViewBusSprite(variant, pr) {
    const cacheKey = `bus_${pr}_${variant}`;
    if (generatedSpriteCache.has(cacheKey)) return generatedSpriteCache.get(cacheKey);

    const isEmphasized = variant !== "normal";
    const canvasDp =
        variant === "selected"
            ? 54
            : variant === "pinned"
              ? 50
              : variant === "sameline"
                ? 48
                : variant === "sameline-opposite"
                  ? 46
                  : 42;

    const colors = {
        normal: {
            body: "rgb(18, 108, 214)",
            roof: "rgb(66, 152, 245)",
            trim: "#FFFFFF",
            arrow: "rgb(13, 71, 161)",
            halo: null,
        },
        "sameline-opposite": {
            body: "rgb(166, 77, 50)",
            roof: "rgb(198, 113, 86)",
            trim: "rgb(245, 236, 232)",
            arrow: "rgb(127, 55, 34)",
            halo: "rgba(178, 90, 64, 0.24)",
        },
        sameline: {
            body: "rgb(255, 61, 0)",
            roof: "rgb(255, 117, 57)",
            trim: "#FFFFFF",
            arrow: "rgb(213, 0, 0)",
            halo: "rgba(255, 87, 34, 0.38)",
        },
        pinned: {
            body: "rgb(98, 0, 234)",
            roof: "rgb(157, 70, 255)",
            trim: "rgb(255, 213, 79)",
            arrow: "rgb(74, 20, 140)",
            halo: "rgba(124, 77, 255, 0.41)",
        },
        selected: {
            body: "rgb(229, 28, 0)",
            roof: "rgb(255, 87, 34)",
            trim: "rgb(255, 248, 225)",
            arrow: "rgb(183, 28, 28)",
            halo: "rgba(255, 61, 0, 0.49)",
        },
    }[variant];

    const { ctx, w, h } = makeCanvas(canvasDp, canvasDp, pr);
    const cx = canvasDp / 2;
    const cy = canvasDp / 2;
    const scale = isEmphasized ? 1.1 : 1.0;
    const busHalfW = 7.4 * scale;
    const busHalfL = 14.8 * scale;
    const centerY = cy + 1.6;
    const busTop = centerY - busHalfL;
    const busBottom = centerY + busHalfL;
    const busLeft = cx - busHalfW;
    const busRight = cx + busHalfW;
    const busW = busRight - busLeft;
    const busH = busBottom - busTop;

    if (colors.halo) {
        fillRoundRect(
            ctx,
            busLeft - 4.2,
            busTop - 6.5,
            busW + 8.4,
            busH + 10.7,
            11,
            colors.halo,
        );
    }

    const tipY = busTop - 5.4 * scale;
    const baseY = busTop - 0.8;
    const arrowHalfW = 4.6 * scale;

    ctx.beginPath();
    ctx.moveTo(cx, tipY - 1.1);
    ctx.lineTo(cx + arrowHalfW + 1.1, baseY + 0.8);
    ctx.lineTo(cx, baseY - 0.8);
    ctx.lineTo(cx - arrowHalfW - 1.1, baseY + 0.8);
    ctx.closePath();
    ctx.fillStyle = "#FFFFFF";
    ctx.fill();

    ctx.beginPath();
    ctx.moveTo(cx, tipY);
    ctx.lineTo(cx + arrowHalfW, baseY);
    ctx.lineTo(cx, baseY - 1.5);
    ctx.lineTo(cx - arrowHalfW, baseY);
    ctx.closePath();
    ctx.fillStyle = variant === "pinned" ? colors.body : colors.arrow;
    ctx.fill();

    // Shadow
    fillRoundRect(ctx, busLeft - 0.8, busTop + 1.4, busW + 2.2, busH + 0.6, 4.6, "rgba(0,0,0,0.27)");

    // Side mirrors
    const mirrorTop = busTop + 2.6 * scale;
    const mirrorH = 3.2 * scale;
    const mirrorOut = 2.1 * scale;
    fillRoundRect(ctx, busLeft - mirrorOut, mirrorTop, mirrorOut + 0.5, mirrorH, 1, "rgb(38,50,56)");
    fillRoundRect(ctx, busRight - 0.5, mirrorTop, mirrorOut + 0.5, mirrorH, 1, "rgb(38,50,56)");

    // Trim & body
    const outerStroke = 1.4;
    fillRoundRect(
        ctx,
        busLeft - outerStroke,
        busTop - outerStroke,
        busW + outerStroke * 2,
        busH + outerStroke * 2,
        4.8,
        colors.trim,
    );
    fillRoundRect(ctx, busLeft, busTop, busW, busH, 3.8, colors.body);

    // Side glass strips
    const sideGlassTop = busTop + 5.6 * scale;
    const sideGlassBottom = busBottom - 3.0 * scale;
    const sideGlassW = 1.15 * scale;
    fillRoundRect(
        ctx,
        busLeft + 0.45,
        sideGlassTop,
        sideGlassW,
        sideGlassBottom - sideGlassTop,
        0.6,
        "rgb(22,35,46)",
    );
    fillRoundRect(
        ctx,
        busRight - 0.45 - sideGlassW,
        sideGlassTop,
        sideGlassW,
        sideGlassBottom - sideGlassTop,
        0.6,
        "rgb(22,35,46)",
    );

    // Windshield & glare
    const wsLeft = busLeft + 1.3 * scale;
    const wsRight = busRight - 1.3 * scale;
    const wsTop = busTop + 1.5 * scale;
    const wsBottom = busTop + 6.2 * scale;
    fillRoundRect(ctx, wsLeft, wsTop, wsRight - wsLeft, wsBottom - wsTop, 2.4, "rgb(18,32,43)");

    ctx.beginPath();
    ctx.moveTo(wsLeft + 1.0, wsTop + 0.8);
    ctx.lineTo(cx + 1.2, wsTop + 0.8);
    ctx.lineTo(cx - 1.6, wsBottom - 0.9);
    ctx.lineTo(wsLeft + 1.0, wsBottom - 0.9);
    ctx.closePath();
    ctx.fillStyle = "rgba(179, 229, 252, 0.47)";
    ctx.fill();

    // Headlights
    const hlW = 2.3 * scale;
    const hlH = 1.2 * scale;
    const hlY = busTop + 0.35;
    fillRoundRect(ctx, busLeft + 1.2, hlY, hlW, hlH, 0.6, "rgb(255,249,196)");
    fillRoundRect(ctx, busRight - 1.2 - hlW, hlY, hlW, hlH, 0.6, "rgb(255,249,196)");

    // Roof panel, hatch, AC unit
    const roofLeft = busLeft + 2.1 * scale;
    const roofRight = busRight - 2.1 * scale;
    const roofTop = wsBottom + 1.0 * scale;
    const roofBottom = busBottom - 2.6 * scale;
    fillRoundRect(
        ctx,
        roofLeft,
        roofTop,
        roofRight - roofLeft,
        roofBottom - roofTop,
        1.8,
        colors.roof,
    );

    const hatchHalf = 2.0 * scale;
    const hatchCenterY = roofTop + 3.4 * scale;
    fillRoundRect(
        ctx,
        cx - hatchHalf,
        hatchCenterY - hatchHalf * 0.75,
        hatchHalf * 2,
        hatchHalf * 1.5,
        0.8,
        "rgba(245,248,250,0.84)",
    );

    const acHalfW = 3.2 * scale;
    const acTop = hatchCenterY + 3.0 * scale;
    const acBottom = Math.max(roofBottom - 1.4 * scale, acTop + 4.5);
    fillRoundRect(
        ctx,
        cx - acHalfW,
        acTop,
        acHalfW * 2,
        acBottom - acTop,
        1.3,
        "rgb(236,239,241)",
    );

    const imgData = ctx.getImageData(0, 0, w, h);
    generatedSpriteCache.set(cacheKey, imgData);
    return imgData;
}

function drawStationSprite(selected, pr) {
    const cacheKey = `station_${pr}_${selected ? 1 : 0}`;
    if (generatedSpriteCache.has(cacheKey)) return generatedSpriteCache.get(cacheKey);
    const baseDp = selected ? 26 : 20;
    const { ctx, w, h } = makeCanvas(baseDp, baseDp, pr);
    const cx = baseDp / 2;
    const cy = baseDp / 2;

    if (selected) {
        ctx.beginPath();
        ctx.arc(cx, cy, baseDp * 0.48, 0, Math.PI * 2);
        ctx.fillStyle = "rgba(13, 110, 213, 0.33)";
        ctx.fill();
    }

    const r = selected ? baseDp * 0.36 : baseDp * 0.42;
    ctx.beginPath();
    ctx.arc(cx, cy + 0.8, r, 0, Math.PI * 2);
    ctx.fillStyle = "rgba(0,0,0,0.25)";
    ctx.fill();

    ctx.beginPath();
    ctx.arc(cx, cy, r, 0, Math.PI * 2);
    ctx.fillStyle = "#FFFFFF";
    ctx.fill();

    const color = selected ? "rgb(13, 110, 213)" : "rgb(216, 67, 21)";
    ctx.beginPath();
    ctx.arc(cx, cy, r - 1.25, 0, Math.PI * 2);
    ctx.strokeStyle = color;
    ctx.lineWidth = selected ? 3.0 : 2.5;
    ctx.stroke();

    ctx.beginPath();
    ctx.arc(cx, cy, r * (selected ? 0.36 : 0.3), 0, Math.PI * 2);
    ctx.fillStyle = color;
    ctx.fill();

    const imgData = ctx.getImageData(0, 0, w, h);
    generatedSpriteCache.set(cacheKey, imgData);
    return imgData;
}

function drawOppositeStationDotSprite(pr) {
    const cacheKey = `opp_dot_${pr}`;
    if (generatedSpriteCache.has(cacheKey)) return generatedSpriteCache.get(cacheKey);
    const sizeDp = 11;
    const { ctx, w, h } = makeCanvas(sizeDp, sizeDp, pr);
    const cx = sizeDp / 2;
    const cy = sizeDp / 2;
    const r = sizeDp * 0.38;

    ctx.beginPath();
    ctx.arc(cx, cy + 0.5, r, 0, Math.PI * 2);
    ctx.fillStyle = "rgba(0,0,0,0.19)";
    ctx.fill();

    ctx.beginPath();
    ctx.arc(cx, cy, r, 0, Math.PI * 2);
    ctx.fillStyle = "rgba(255,255,255,0.91)";
    ctx.fill();

    ctx.beginPath();
    ctx.arc(cx, cy, r * 0.68, 0, Math.PI * 2);
    ctx.fillStyle = "rgb(181,110,87)";
    ctx.fill();

    const imgData = ctx.getImageData(0, 0, w, h);
    generatedSpriteCache.set(cacheKey, imgData);
    return imgData;
}

function drawDirectionArrowSprite(pr) {
    const cacheKey = `dir_arrow_${pr}`;
    if (generatedSpriteCache.has(cacheKey)) return generatedSpriteCache.get(cacheKey);
    const sizeDp = 14;
    const { ctx, w, h } = makeCanvas(sizeDp, sizeDp, pr);
    const cx = sizeDp / 2;
    const cy = sizeDp / 2;
    const halfSpanY = sizeDp * 0.28;
    const halfSpanX = sizeDp * 0.2;

    const trace = () => {
        ctx.beginPath();
        ctx.moveTo(cx - halfSpanX, cy - halfSpanY);
        ctx.lineTo(cx + halfSpanX, cy);
        ctx.lineTo(cx - halfSpanX, cy + halfSpanY);
    };

    ctx.lineCap = "round";
    ctx.lineJoin = "round";

    trace();
    ctx.strokeStyle = "rgba(0,0,0,0.47)";
    ctx.lineWidth = 3.2;
    ctx.stroke();

    trace();
    ctx.strokeStyle = "#FFFFFF";
    ctx.lineWidth = 2.0;
    ctx.stroke();

    const imgData = ctx.getImageData(0, 0, w, h);
    generatedSpriteCache.set(cacheKey, imgData);
    return imgData;
}

function drawMetroStationSprite(pr) {
    const cacheKey = `metro_station_${pr}`;
    if (generatedSpriteCache.has(cacheKey)) return generatedSpriteCache.get(cacheKey);
    const sizeDp = 20;
    const { ctx, w, h } = makeCanvas(sizeDp, sizeDp, pr);
    const cx = sizeDp / 2;
    const cy = sizeDp / 2;
    const half = sizeDp * 0.4;

    fillRoundRect(ctx, cx - half, cy - half + 0.8, half * 2, half * 2, 4.5, "rgba(0,0,0,0.28)");
    fillRoundRect(ctx, cx - half, cy - half, half * 2, half * 2, 4.5, "#FFFFFF");

    roundRectPath(ctx, cx - half + 1.0, cy - half + 1.0, half * 2 - 2.0, half * 2 - 2.0, 3.8);
    ctx.strokeStyle = "rgb(0, 112, 189)";
    ctx.lineWidth = 2.0;
    ctx.stroke();

    ctx.fillStyle = "rgb(0, 92, 162)";
    ctx.font = "bold 9.6px system-ui, sans-serif";
    ctx.textAlign = "center";
    ctx.textBaseline = "middle";
    ctx.fillText("M", cx, cy + 0.4);

    const imgData = ctx.getImageData(0, 0, w, h);
    generatedSpriteCache.set(cacheKey, imgData);
    return imgData;
}

function drawMetroExitBadgeSprite(badge, pr) {
    const clean = badge || "出";
    const cacheKey = `metro_exit_${pr}_${clean}`;
    if (generatedSpriteCache.has(cacheKey)) return generatedSpriteCache.get(cacheKey);

    const widthDp = clean.length >= 3 ? 24 : clean.length === 2 ? 20 : 17;
    const heightDp = 17;
    const { ctx, w, h } = makeCanvas(widthDp, heightDp, pr);
    const pad = 1.4;
    const corner = 3.8;

    fillRoundRect(ctx, pad, pad + 0.7, widthDp - pad * 2, heightDp - pad * 2, corner, "rgba(0,0,0,0.31)");
    fillRoundRect(
        ctx,
        pad * 0.4,
        pad * 0.4,
        widthDp - pad * 0.8,
        heightDp - pad * 0.8,
        corner + 0.6,
        "#FFFFFF",
    );
    fillRoundRect(
        ctx,
        pad * 1.25,
        pad * 1.25,
        widthDp - pad * 2.5,
        heightDp - pad * 2.5,
        corner,
        "rgb(255, 214, 0)",
    );

    roundRectPath(
        ctx,
        pad * 1.25,
        pad * 1.25,
        widthDp - pad * 2.5,
        heightDp - pad * 2.5,
        corner,
    );
    ctx.strokeStyle = "rgb(38, 50, 56)";
    ctx.lineWidth = 0.9;
    ctx.stroke();

    ctx.fillStyle = "rgb(20, 26, 33)";
    ctx.font = `bold ${clean.length >= 3 ? 8.4 : 9.4}px system-ui, "Noto Sans TC", sans-serif`;
    ctx.textAlign = "center";
    ctx.textBaseline = "middle";
    ctx.fillText(clean, widthDp / 2, heightDp / 2 + 0.4);

    const imgData = ctx.getImageData(0, 0, w, h);
    generatedSpriteCache.set(cacheKey, imgData);
    return imgData;
}

function drawStopClusterSprite(code, selected, pr) {
    const cacheKey = `cluster_${pr}_${code}_${selected ? 1 : 0}`;
    if (generatedSpriteCache.has(cacheKey)) return generatedSpriteCache.get(cacheKey);
    const baseDp = selected ? 30 : 24;
    const { ctx, w, h } = makeCanvas(baseDp, baseDp, pr);
    const cx = baseDp / 2;
    const cy = baseDp / 2;

    if (selected) {
        ctx.beginPath();
        ctx.arc(cx, cy, baseDp * 0.48, 0, Math.PI * 2);
        ctx.fillStyle = "rgba(13, 110, 213, 0.35)";
        ctx.fill();
    }

    const r = selected ? baseDp * 0.38 : baseDp * 0.42;
    ctx.beginPath();
    ctx.arc(cx, cy + 0.9, r + 0.6, 0, Math.PI * 2);
    ctx.fillStyle = "rgba(0,0,0,0.31)";
    ctx.fill();

    ctx.beginPath();
    ctx.arc(cx, cy, r + 1.4, 0, Math.PI * 2);
    ctx.fillStyle = "#FFFFFF";
    ctx.fill();

    ctx.beginPath();
    ctx.arc(cx, cy, r, 0, Math.PI * 2);
    ctx.fillStyle = selected ? "rgb(13, 110, 213)" : "rgb(216, 67, 21)";
    ctx.fill();

    ctx.fillStyle = "#FFFFFF";
    ctx.font = `bold ${selected ? 12.5 : 10.5}px system-ui, sans-serif`;
    ctx.textAlign = "center";
    ctx.textBaseline = "middle";
    ctx.fillText(code, cx, cy + 0.5);

    const imgData = ctx.getImageData(0, 0, w, h);
    generatedSpriteCache.set(cacheKey, imgData);
    return imgData;
}

const YOUBIKE_TIER_COLORS = [
    { hex: "#2E7D32", rgb: [46, 125, 50] },
    { hex: "#EF6C00", rgb: [239, 108, 0] },
    { hex: "#00838F", rgb: [0, 131, 143] },
    { hex: "#3949AB", rgb: [57, 73, 171] },
    { hex: "#C62828", rgb: [198, 40, 40] },
    { hex: "#546E7A", rgb: [84, 110, 122] },
];

const VALID_YOUBIKE_PAIRS = [
    [0, 3],
    [1, 2],
    [1, 3],
    [2, 2],
    [3, 1],
    [4, 2],
    [4, 3],
    [5, 0],
    [5, 1],
];

function drawYouBikeTemplateSprite(
    colorTierIndex,
    spaceRingTierIndex,
    elcPillTierIndex,
    isDarkTheme,
    selected,
    pr,
) {
    const themeChar = isDarkTheme ? "d" : "l";
    const selFlag = selected ? 1 : 0;
    const id = `ybt_${themeChar}_${colorTierIndex}_${spaceRingTierIndex}_${elcPillTierIndex}_${selFlag}`;
    const cacheKey = `${pr}_${id}`;
    if (generatedSpriteCache.has(cacheKey)) {
        return { id, imgData: generatedSpriteCache.get(cacheKey) };
    }

    const widthDp = 34;
    const heightDp = 38;
    const { ctx, w, h } = makeCanvas(widthDp, heightDp, pr);

    const tierInfo = YOUBIKE_TIER_COLORS[colorTierIndex] || YOUBIKE_TIER_COLORS[5];
    const [tr, tg, tb] = tierInfo.rgb;
    const mainCx = 14.6;
    const mainCy = 22.6;
    const mainR = selected ? 10.6 : 9.6;

    const edgeCx = 24.4;
    const edgeCy = 29.6;
    const edgeR = selected ? 6.6 : 6.0;

    if (selected) {
        ctx.beginPath();
        ctx.arc(mainCx, mainCy, mainR + 3.0, 0, Math.PI * 2);
        ctx.fillStyle = `rgba(${tr}, ${tg}, ${tb}, 0.41)`;
        ctx.fill();
    }

    // Shadow
    ctx.beginPath();
    ctx.arc(mainCx, mainCy + 1.0, mainR + 0.6, 0, Math.PI * 2);
    ctx.fillStyle = isDarkTheme ? "rgba(0,0,0,0.49)" : "rgba(0,0,0,0.29)";
    ctx.fill();

    // Keyline & fill
    ctx.beginPath();
    ctx.arc(mainCx, mainCy, mainR + 1.4, 0, Math.PI * 2);
    ctx.fillStyle = selected ? "#FFEE58" : isDarkTheme ? "rgb(18,25,35)" : "#FFFFFF";
    ctx.fill();

    ctx.beginPath();
    ctx.arc(mainCx, mainCy, mainR, 0, Math.PI * 2);
    ctx.fillStyle = tierInfo.hex;
    ctx.fill();

    // Return space circle
    ctx.beginPath();
    ctx.arc(edgeCx, edgeCy + 0.8, edgeR + 0.5, 0, Math.PI * 2);
    ctx.fillStyle = isDarkTheme ? "rgba(0,0,0,0.47)" : "rgba(0,0,0,0.27)";
    ctx.fill();

    const spaceRingColor =
        spaceRingTierIndex === 0
            ? "rgb(120,144,156)"
            : spaceRingTierIndex === 1
              ? isDarkTheme
                  ? "rgb(159,168,218)"
                  : "rgb(57,73,171)"
              : spaceRingTierIndex === 2
                ? isDarkTheme
                    ? "rgb(77,208,225)"
                    : "rgb(0,131,143)"
                : isDarkTheme
                  ? "rgb(144,202,249)"
                  : "rgb(30,104,184)";

    ctx.beginPath();
    ctx.arc(edgeCx, edgeCy, edgeR + 1.2, 0, Math.PI * 2);
    ctx.fillStyle = spaceRingColor;
    ctx.fill();

    ctx.beginPath();
    ctx.arc(edgeCx, edgeCy, edgeR, 0, Math.PI * 2);
    ctx.fillStyle = isDarkTheme ? "rgb(23,32,44)" : "rgb(250,252,255)";
    ctx.fill();

    // Electric pill above main circle
    const hasElectric = elcPillTierIndex > 0;
    const elcTwoDigits = elcPillTierIndex >= 2;
    const pillCy = 6.8;
    const pillCx = mainCx + 1.0;
    const pillHalfH = 4.6;
    const pillHalfW = elcTwoDigits ? 10.6 : 8.8;
    const pillLeft = pillCx - pillHalfW;
    const pillTop = pillCy - pillHalfH;
    const pillW = pillHalfW * 2;
    const pillH = pillHalfH * 2;
    const borderPad = 1.0;

    fillRoundRect(
        ctx,
        pillLeft - borderPad,
        pillTop - borderPad,
        pillW + borderPad * 2,
        pillH + borderPad * 2,
        pillHalfH + borderPad,
        isDarkTheme ? "rgb(15,22,31)" : "#FFFFFF",
    );
    fillRoundRect(
        ctx,
        pillLeft,
        pillTop,
        pillW,
        pillH,
        pillHalfH,
        hasElectric
            ? isDarkTheme
                ? "rgb(46,33,14)"
                : "rgb(255,244,214)"
            : isDarkTheme
              ? "rgb(28,37,49)"
              : "rgb(236,240,245)",
    );

    const boltCx = pillLeft + 4.4;
    ctx.beginPath();
    ctx.moveTo(boltCx + 0.9, pillCy - 3.3);
    ctx.lineTo(boltCx - 2.0, pillCy + 0.3);
    ctx.lineTo(boltCx - 0.1, pillCy + 0.3);
    ctx.lineTo(boltCx - 1.1, pillCy + 3.4);
    ctx.lineTo(boltCx + 2.1, pillCy - 0.4);
    ctx.lineTo(boltCx + 0.2, pillCy - 0.4);
    ctx.closePath();
    ctx.fillStyle = hasElectric
        ? isDarkTheme
            ? "rgb(255,193,7)"
            : "rgb(239,108,0)"
        : isDarkTheme
          ? "rgb(128,142,158)"
          : "rgb(135,149,165)";
    ctx.fill();

    const imgData = ctx.getImageData(0, 0, w, h);
    generatedSpriteCache.set(cacheKey, imgData);
    return { id, imgData };
}

function addImageIfMissing(map, id, imgData, pr) {
    try {
        if (!map.hasImage(id)) {
            map.addImage(id, imgData, { pixelRatio: pr });
        }
    } catch (_err) {
        // Ignore duplicate/mid-transition addImage errors
    }
}

function ensureAllSprites(map, isDarkTheme, knownExitBadges) {
    const pr = getSpritePixelRatio();
    addImageIfMissing(map, "taipei-bus-top-normal", drawTopViewBusSprite("normal", pr), pr);
    addImageIfMissing(
        map,
        "taipei-bus-top-sameline-opposite",
        drawTopViewBusSprite("sameline-opposite", pr),
        pr,
    );
    addImageIfMissing(map, "taipei-bus-top-sameline", drawTopViewBusSprite("sameline", pr), pr);
    addImageIfMissing(map, "taipei-bus-top-pinned", drawTopViewBusSprite("pinned", pr), pr);
    addImageIfMissing(map, "taipei-bus-top-selected", drawTopViewBusSprite("selected", pr), pr);

    addImageIfMissing(map, "taipei-bus-station-icon", drawStationSprite(false, pr), pr);
    addImageIfMissing(map, "taipei-bus-station-selected-icon", drawStationSprite(true, pr), pr);
    addImageIfMissing(map, "taipei-bus-station-opposite-dot", drawOppositeStationDotSprite(pr), pr);
    addImageIfMissing(map, "taipei-route-direction-arrow", drawDirectionArrowSprite(pr), pr);
    addImageIfMissing(map, "taipei-metro-station-icon", drawMetroStationSprite(pr), pr);

    const commonBadges = new Set(["出", "2A", "3A", "Y1A"]);
    for (let n = 1; n <= 12; n++) commonBadges.add(String(n));
    for (let n = 1; n <= 8; n++) commonBadges.add(`M${n}`);
    for (let n = 1; n <= 11; n++) commonBadges.add(`R${n}`);
    for (let n = 1; n <= 28; n++) commonBadges.add(`Y${n}`);
    for (let n = 1; n <= 10; n++) commonBadges.add(`Z${n}`);
    for (let n = 1; n <= 12; n++) commonBadges.add(`K${n}`);
    for (const b of knownExitBadges) {
        if (b) commonBadges.add(String(b));
    }
    for (const badge of commonBadges) {
        addImageIfMissing(
            map,
            `taipei-metro-exit-${badge}`,
            drawMetroExitBadgeSprite(badge, pr),
            pr,
        );
    }

    for (let codeChar = 65; codeChar <= 90; codeChar++) {
        const code = String.fromCharCode(codeChar);
        addImageIfMissing(
            map,
            `taipei-stop-cluster-${code}-0`,
            drawStopClusterSprite(code, false, pr),
            pr,
        );
        addImageIfMissing(
            map,
            `taipei-stop-cluster-${code}-1`,
            drawStopClusterSprite(code, true, pr),
            pr,
        );
    }

    for (const [colorTier, spaceRingTier] of VALID_YOUBIKE_PAIRS) {
        const maxElc = spaceRingTier === 0 ? 0 : 2;
        for (let elc = 0; elc <= maxElc; elc++) {
            for (const sel of [false, true]) {
                const { id, imgData } = drawYouBikeTemplateSprite(
                    colorTier,
                    spaceRingTier,
                    elc,
                    isDarkTheme,
                    sel,
                    pr,
                );
                addImageIfMissing(map, id, imgData, pr);
            }
        }
    }
}

function addSourceIfMissing(map, id, dataObj, options) {
    if (!map.getSource(id)) {
        map.addSource(id, {
            type: "geojson",
            data: dataObj || EMPTY_FC,
            ...options,
        });
    } else if (dataObj) {
        map.getSource(id).setData(dataObj);
    }
}

function addLayerIfMissing(map, layerDef) {
    if (!map.getLayer(layerDef.id)) {
        map.addLayer(layerDef);
    }
}

function setVis(map, layerId, visible) {
    if (map.getLayer(layerId)) {
        map.setLayoutProperty(layerId, "visibility", visible ? "visible" : "none");
    }
}

function apply3dBuildings(map, enabled, opacityPercent, heightScalePercent) {
    if (!map.getLayer(LAYER_BUILDING_3D)) return;
    const opacity = Math.min(Math.max(opacityPercent / 100, 0.15), 1.0);
    const scale = Math.min(Math.max(heightScalePercent / 100, 0.3), 2.5);
    map.setLayoutProperty(LAYER_BUILDING_3D, "visibility", enabled ? "visible" : "none");
    map.setPaintProperty(LAYER_BUILDING_3D, "fill-extrusion-opacity", opacity);
    map.setPaintProperty(LAYER_BUILDING_3D, "fill-extrusion-height", [
        "interpolate",
        ["linear"],
        ["zoom"],
        13.5,
        0,
        14.2,
        ["*", ["coalesce", ["get", "render_height"], 0], scale],
    ]);
    map.setPaintProperty(LAYER_BUILDING_3D, "fill-extrusion-base", [
        "interpolate",
        ["linear"],
        ["zoom"],
        13.5,
        0,
        14.2,
        ["*", ["coalesce", ["get", "render_min_height"], 0], scale],
    ]);
}

function updateMetroVisibility(map, isMetroEnabled) {
    const customMetroLayers = [
        LAYER_METRO_STRUCTURE_FILL,
        LAYER_METRO_STRUCTURE_OUTLINE,
        LAYER_METRO_VT_INDOOR_WALKWAYS,
        LAYER_METRO_LINES_CASING,
        LAYER_METRO_LINES,
        LAYER_METRO_STATIONS_ICON,
        LAYER_METRO_STATIONS_LABEL,
        LAYER_METRO_EXITS,
    ];
    for (const id of customMetroLayers) {
        setVis(map, id, isMetroEnabled);
    }
    setVis(map, "tunnel_transit_rail", false);
    setVis(map, "tunnel_transit_rail_hatching", false);
    setVis(map, "poi_metro_entrance", false);

    for (const id of [
        "road_transit_rail",
        "road_transit_rail_hatching",
        "bridge_transit_rail",
        "bridge_transit_rail_hatching",
    ]) {
        setVis(map, id, isMetroEnabled);
    }

    if (map.getLayer("poi_transit")) {
        const excludedSubclasses = isMetroEnabled ? ["subway"] : ["subway", "light_rail"];
        map.setFilter("poi_transit", [
            "all",
            ["match", ["get", "class"], ["airport", "railway", "rail"], true, false],
            ["!", ["match", ["get", "subclass"], excludedSubclasses, true, false]],
        ]);
    }
}

function updateBusVisibility(map, isBusEnabled) {
    setVis(map, LAYER_OTHER_BUSES_ICON, isBusEnabled);
    setVis(map, LAYER_OTHER_BUSES_LABEL, isBusEnabled);
}

function updateAllBusStopsVisibility(map, isAllBusStopsEnabled) {
    setVis(map, LAYER_ALL_BUS_STOPS_ICON, isAllBusStopsEnabled);
    setVis(map, LAYER_ALL_BUS_STOPS_LABEL, isAllBusStopsEnabled);
}

function updateYouBikeVisibility(map, isYouBikeEnabled) {
    for (const id of [
        LAYER_YOUBIKE_STATIONS,
        LAYER_YOUBIKE_SPC_TEXT,
        LAYER_YOUBIKE_ELC_TEXT,
        LAYER_YOUBIKE_SELECTED,
        LAYER_YOUBIKE_SELECTED_SPC_TEXT,
        LAYER_YOUBIKE_SELECTED_ELC_TEXT,
    ]) {
        setVis(map, id, isYouBikeEnabled);
    }
}

function setLayerZoomRangeSafe(map, layerId, minzoom, maxzoom) {
    if (map.getLayer(layerId)) {
        map.setLayerZoomRange(layerId, minzoom, maxzoom);
    }
}

function updateSelectionLabelZoomThresholds(map, isStationSelected, isLineSelected) {
    const busLabelMinZoom = isStationSelected ? BUS_LABEL_MIN_ZOOM : 0;
    setLayerZoomRangeSafe(map, LAYER_SAMELINE_BUSES_LABEL, busLabelMinZoom, 24);
    setLayerZoomRangeSafe(map, LAYER_SAMELINE_OPPOSITE_BUSES_LABEL, busLabelMinZoom, 24);

    const stopLabelMinZoom = isLineSelected ? ROUTE_STOP_LABEL_MIN_ZOOM : 0;
    setLayerZoomRangeSafe(map, LAYER_ROUTE_STOPS_LABEL, stopLabelMinZoom, 24);
}

function setupTransitSourcesAndLayers(map, state) {
    const {
        isDarkTheme,
        isBusEnabled,
        isAllBusStopsEnabled,
        isYouBikeEnabled,
        isMetroEnabled,
        is3dBuildingsEnabled,
        building3dOpacityPercent,
        building3dHeightScalePercent,
        sourceDataCache,
        exitBadges,
        userLocation,
    } = state;

    ensureAllSprites(map, isDarkTheme, exitBadges);
    apply3dBuildings(map, is3dBuildingsEnabled, building3dOpacityPercent, building3dHeightScalePercent);

    const busSourceOpts = { maxzoom: 15, buffer: 32 };
    const stationSourceOpts = { maxzoom: 14, buffer: 32 };
    const routeLineSourceOpts = { maxzoom: 14, buffer: 32, tolerance: 0.5 };
    const metroStructureOpts = { maxzoom: 15, buffer: 32, tolerance: 0.5 };

    addSourceIfMissing(map, SOURCE_METRO_STRUCTURES, sourceDataCache.get(SOURCE_METRO_STRUCTURES), metroStructureOpts);
    addSourceIfMissing(map, SOURCE_METRO_LINES, sourceDataCache.get(SOURCE_METRO_LINES), routeLineSourceOpts);
    addSourceIfMissing(map, SOURCE_METRO_STATIONS, sourceDataCache.get(SOURCE_METRO_STATIONS), stationSourceOpts);
    addSourceIfMissing(map, SOURCE_METRO_EXITS, sourceDataCache.get(SOURCE_METRO_EXITS), stationSourceOpts);
    addSourceIfMissing(map, SOURCE_BUSES, sourceDataCache.get(SOURCE_BUSES), busSourceOpts);
    addSourceIfMissing(map, SOURCE_BUSES_HIGHLIGHTED, sourceDataCache.get(SOURCE_BUSES_HIGHLIGHTED), busSourceOpts);
    addSourceIfMissing(map, SOURCE_PINNED_ROUTES_LINE, sourceDataCache.get(SOURCE_PINNED_ROUTES_LINE), routeLineSourceOpts);
    addSourceIfMissing(map, SOURCE_OPPOSITE_ROUTE_LINE, sourceDataCache.get(SOURCE_OPPOSITE_ROUTE_LINE), routeLineSourceOpts);
    addSourceIfMissing(map, SOURCE_OPPOSITE_ROUTE_STOPS, sourceDataCache.get(SOURCE_OPPOSITE_ROUTE_STOPS), stationSourceOpts);
    addSourceIfMissing(map, SOURCE_ROUTE_LINE, sourceDataCache.get(SOURCE_ROUTE_LINE), routeLineSourceOpts);
    addSourceIfMissing(map, SOURCE_ROUTE_STOPS, sourceDataCache.get(SOURCE_ROUTE_STOPS), stationSourceOpts);
    addSourceIfMissing(map, SOURCE_ALL_BUS_STOPS, sourceDataCache.get(SOURCE_ALL_BUS_STOPS), stationSourceOpts);
    addSourceIfMissing(map, SOURCE_YOUBIKE, sourceDataCache.get(SOURCE_YOUBIKE), stationSourceOpts);
    addSourceIfMissing(map, SOURCE_USER_LOCATION, buildUserLocationFeatureCollection(userLocation), { maxzoom: 18 });

    const labelHaloColor = isDarkTheme ? "#111722" : "#FFFFFF";
    const otherBusLabelColor = isDarkTheme ? "#90CAF9" : "#0A3D7A";
    const stopLabelColor = isDarkTheme ? "#F1F5F9" : "#1E293B";
    const metroVis = isMetroEnabled ? "visible" : "none";
    const busVis = isBusEnabled ? "visible" : "none";
    const allBusStopsVis = isAllBusStopsEnabled ? "visible" : "none";
    const youBikeVis = isYouBikeEnabled ? "visible" : "none";

    // 0. Metro layers
    addLayerIfMissing(map, {
        id: LAYER_METRO_STRUCTURE_FILL,
        type: "fill",
        source: SOURCE_METRO_STRUCTURES,
        minzoom: 14.8,
        layout: { visibility: metroVis },
        paint: {
            "fill-color": ["get", "color"],
            "fill-opacity": [
                "interpolate",
                ["linear"],
                ["zoom"],
                14.8,
                0.08,
                16.2,
                isDarkTheme ? 0.26 : 0.2,
                18.0,
                isDarkTheme ? 0.34 : 0.26,
            ],
        },
    });

    addLayerIfMissing(map, {
        id: LAYER_METRO_STRUCTURE_OUTLINE,
        type: "line",
        source: SOURCE_METRO_STRUCTURES,
        minzoom: 14.8,
        layout: { visibility: metroVis },
        paint: {
            "line-color": ["get", "color"],
            "line-width": ["interpolate", ["linear"], ["zoom"], 14.8, 1.1, 17.0, 2.2],
            "line-dasharray": [2.2, 1.4],
            "line-opacity": isDarkTheme ? 0.78 : 0.72,
        },
    });

    if (map.getSource("openmaptiles")) {
        addLayerIfMissing(map, {
            id: LAYER_METRO_VT_INDOOR_WALKWAYS,
            type: "line",
            source: "openmaptiles",
            "source-layer": "transportation",
            minzoom: 15.2,
            filter: ["==", ["get", "indoor"], 1],
            layout: { visibility: metroVis },
            paint: {
                "line-color": isDarkTheme ? "#90A4AE" : "#546E7A",
                "line-width": ["interpolate", ["linear"], ["zoom"], 15.2, 1.4, 17.5, 3.2],
                "line-dasharray": [1.5, 1.5],
                "line-opacity": 0.58,
            },
        });
    }

    addLayerIfMissing(map, {
        id: LAYER_METRO_LINES_CASING,
        type: "line",
        source: SOURCE_METRO_LINES,
        minzoom: 0,
        layout: {
            visibility: metroVis,
            "line-cap": "round",
            "line-join": "round",
        },
        paint: {
            "line-color": isDarkTheme ? "#0B111A" : "#FFFFFF",
            "line-width": ["interpolate", ["linear"], ["zoom"], 7, 2.2, 11, 4.2, 14, 5.8, 17, 8.2],
            "line-opacity": 0.84,
        },
    });

    addLayerIfMissing(map, {
        id: LAYER_METRO_LINES,
        type: "line",
        source: SOURCE_METRO_LINES,
        minzoom: 0,
        layout: {
            visibility: metroVis,
            "line-cap": "round",
            "line-join": "round",
        },
        paint: {
            "line-color": ["get", "color"],
            "line-width": ["interpolate", ["linear"], ["zoom"], 7, 1.4, 10, 2.2, 12, 3.0, 14, 4.2, 17, 6.2],
            "line-opacity": 0.92,
        },
    });

    addLayerIfMissing(map, {
        id: LAYER_METRO_STATIONS_ICON,
        type: "symbol",
        source: SOURCE_METRO_STATIONS,
        minzoom: 11.0,
        layout: {
            visibility: metroVis,
            "icon-image": "taipei-metro-station-icon",
            "icon-size": ["interpolate", ["linear"], ["zoom"], 11.0, 0.65, 14.0, 0.9, 16.5, 1.08],
            "icon-allow-overlap": true,
            "icon-ignore-placement": true,
        },
    });

    addLayerIfMissing(map, {
        id: LAYER_METRO_STATIONS_LABEL,
        type: "symbol",
        source: SOURCE_METRO_STATIONS,
        minzoom: 12.5,
        layout: {
            visibility: metroVis,
            "text-field": ["get", "name"],
            "text-font": ["Noto Sans Bold"],
            "text-size": ["interpolate", ["linear"], ["zoom"], 12.5, 10.8, 15.5, 12.6],
            "text-offset": [0, 1.05],
            "text-anchor": "top",
            "text-optional": true,
        },
        paint: {
            "text-color": isDarkTheme ? "#90CAF9" : "#005A9C",
            "text-halo-color": labelHaloColor,
            "text-halo-width": 1.8,
        },
    });

    addLayerIfMissing(map, {
        id: LAYER_METRO_EXITS,
        type: "symbol",
        source: SOURCE_METRO_EXITS,
        minzoom: 15.0,
        layout: {
            visibility: metroVis,
            "icon-image": ["concat", "taipei-metro-exit-", ["get", "badge"]],
            "icon-size": ["interpolate", ["linear"], ["zoom"], 15.0, 0.78, 16.5, 0.96, 18.0, 1.1],
            "icon-allow-overlap": true,
            "icon-ignore-placement": true,
        },
    });

    updateMetroVisibility(map, isMetroEnabled);

    // 1. Background buses
    addLayerIfMissing(map, {
        id: LAYER_OTHER_BUSES_ICON,
        type: "symbol",
        source: SOURCE_BUSES,
        layout: {
            visibility: busVis,
            "icon-image": "taipei-bus-top-normal",
            "icon-size": ["interpolate", ["linear"], ["zoom"], 10, 0.4, 13, 0.58, 15, 0.78, 17, 0.96],
            "icon-rotate": ["get", "azimuth"],
            "icon-rotation-alignment": "map",
            "icon-allow-overlap": true,
            "icon-ignore-placement": true,
        },
    });

    addLayerIfMissing(map, {
        id: LAYER_OTHER_BUSES_LABEL,
        type: "symbol",
        source: SOURCE_BUSES,
        minzoom: 14.4,
        layout: {
            visibility: busVis,
            "text-field": ["get", "routeName"],
            "text-font": ["Noto Sans Regular"],
            "text-size": ["interpolate", ["linear"], ["zoom"], 14.4, 10, 16.5, 12.5],
            "text-offset": [0, 1.45],
            "text-anchor": "top",
            "text-allow-overlap": true,
            "text-ignore-placement": true,
        },
        paint: {
            "text-color": otherBusLabelColor,
            "text-halo-color": labelHaloColor,
            "text-halo-width": 1.6,
        },
    });

    // 1b. All bus stops layer (visible when toggled on and zoomed in >= 15.0)
    addLayerIfMissing(map, {
        id: LAYER_ALL_BUS_STOPS_ICON,
        type: "symbol",
        source: SOURCE_ALL_BUS_STOPS,
        minzoom: 15.0,
        layout: {
            visibility: allBusStopsVis,
            "icon-image": ["get", "stopIcon"],
            "icon-size": ["interpolate", ["linear"], ["zoom"], 15.0, 0.70, 17.0, 0.96],
            "icon-allow-overlap": true,
            "icon-ignore-placement": true,
        },
    });

    addLayerIfMissing(map, {
        id: LAYER_ALL_BUS_STOPS_LABEL,
        type: "symbol",
        source: SOURCE_ALL_BUS_STOPS,
        minzoom: 15.4,
        layout: {
            visibility: allBusStopsVis,
            "text-field": ["get", "stopLabel"],
            "text-font": ["Noto Sans Regular"],
            "text-size": 10.5,
            "text-offset": [0, 1.15],
            "text-anchor": "top",
            "text-optional": true,
        },
        paint: {
            "text-color": stopLabelColor,
            "text-halo-color": labelHaloColor,
            "text-halo-width": 1.5,
        },
    });

    // 2. YouBike layers
    const spcTextColor = isDarkTheme ? "#EDF2F8" : "#151C24";
    const elcTextColorExpr = [
        "match",
        ["get", "ybHasElc"],
        1,
        isDarkTheme ? "#FFD54F" : "#D84315",
        isDarkTheme ? "#A0AEBE" : "#6E7C8C",
    ];
    const unselectedYbFilter = ["==", ["get", "ybSelected"], 0];
    const selectedYbFilter = ["==", ["get", "ybSelected"], 1];

    addLayerIfMissing(map, {
        id: LAYER_YOUBIKE_STATIONS,
        type: "symbol",
        source: SOURCE_YOUBIKE,
        minzoom: 13.8,
        filter: unselectedYbFilter,
        layout: {
            visibility: youBikeVis,
            "icon-image": ["get", "ybIcon"],
            "icon-anchor": "center",
            "icon-size": ["interpolate", ["linear"], ["zoom"], 13.8, 0.72, 15.5, 0.88, 17.0, 1.02],
            "icon-allow-overlap": true,
            "icon-ignore-placement": true,
            "icon-padding": 0,
            "text-field": ["get", "ybOrd"],
            "text-font": ["Noto Sans Bold"],
            "text-anchor": "center",
            "text-size": ["interpolate", ["linear"], ["zoom"], 13.8, 6.912, 15.5, 8.448, 17.0, 9.792],
            "text-offset": [-0.25, 0.375],
            "text-allow-overlap": true,
            "text-ignore-placement": true,
            "text-padding": 0,
        },
        paint: {
            "text-color": "#FFFFFF",
        },
    });

    addLayerIfMissing(map, {
        id: LAYER_YOUBIKE_SPC_TEXT,
        type: "symbol",
        source: SOURCE_YOUBIKE,
        minzoom: 13.8,
        filter: unselectedYbFilter,
        layout: {
            visibility: youBikeVis,
            "text-field": ["get", "ybSpc"],
            "text-font": ["Noto Sans Bold"],
            "text-anchor": "center",
            "text-size": ["interpolate", ["linear"], ["zoom"], 13.8, 5.472, 15.5, 6.688, 17.0, 7.752],
            "text-offset": [0.9737, 1.3947],
            "text-allow-overlap": true,
            "text-ignore-placement": true,
            "text-padding": 0,
        },
        paint: {
            "text-color": spcTextColor,
        },
    });

    addLayerIfMissing(map, {
        id: LAYER_YOUBIKE_ELC_TEXT,
        type: "symbol",
        source: SOURCE_YOUBIKE,
        minzoom: 13.8,
        filter: unselectedYbFilter,
        layout: {
            visibility: youBikeVis,
            "text-field": ["get", "ybElc"],
            "text-font": ["Noto Sans Bold"],
            "text-anchor": "center",
            "text-size": ["interpolate", ["linear"], ["zoom"], 13.8, 5.328, 15.5, 6.512, 17.0, 7.548],
            "text-offset": [0.1622, -1.6486],
            "text-allow-overlap": true,
            "text-ignore-placement": true,
            "text-padding": 0,
        },
        paint: {
            "text-color": elcTextColorExpr,
        },
    });

    addLayerIfMissing(map, {
        id: LAYER_YOUBIKE_SELECTED,
        type: "symbol",
        source: SOURCE_YOUBIKE,
        minzoom: 13.5,
        filter: selectedYbFilter,
        layout: {
            visibility: youBikeVis,
            "icon-image": ["get", "ybIcon"],
            "icon-anchor": "center",
            "icon-size": 1.12,
            "icon-allow-overlap": true,
            "icon-ignore-placement": true,
            "icon-padding": 0,
            "text-field": ["get", "ybOrd"],
            "text-font": ["Noto Sans Bold"],
            "text-anchor": "center",
            "text-size": 10.752,
            "text-offset": [-0.25, 0.375],
            "text-allow-overlap": true,
            "text-ignore-placement": true,
            "text-padding": 0,
        },
        paint: {
            "text-color": "#FFFFFF",
        },
    });

    addLayerIfMissing(map, {
        id: LAYER_YOUBIKE_SELECTED_SPC_TEXT,
        type: "symbol",
        source: SOURCE_YOUBIKE,
        minzoom: 13.5,
        filter: selectedYbFilter,
        layout: {
            visibility: youBikeVis,
            "text-field": ["get", "ybSpc"],
            "text-font": ["Noto Sans Bold"],
            "text-anchor": "center",
            "text-size": 8.512,
            "text-offset": [0.9737, 1.3947],
            "text-allow-overlap": true,
            "text-ignore-placement": true,
            "text-padding": 0,
        },
        paint: {
            "text-color": spcTextColor,
        },
    });

    addLayerIfMissing(map, {
        id: LAYER_YOUBIKE_SELECTED_ELC_TEXT,
        type: "symbol",
        source: SOURCE_YOUBIKE,
        minzoom: 13.5,
        filter: selectedYbFilter,
        layout: {
            visibility: youBikeVis,
            "text-field": ["get", "ybElc"],
            "text-font": ["Noto Sans Bold"],
            "text-anchor": "center",
            "text-size": 8.288,
            "text-offset": [0.1622, -1.6486],
            "text-allow-overlap": true,
            "text-ignore-placement": true,
            "text-padding": 0,
        },
        paint: {
            "text-color": elcTextColorExpr,
        },
    });

    // 3. Pinned route lines
    addLayerIfMissing(map, {
        id: LAYER_PINNED_ROUTE_CASING,
        type: "line",
        source: SOURCE_PINNED_ROUTES_LINE,
        layout: { visibility: "visible", "line-cap": "round", "line-join": "round" },
        paint: {
            "line-color": isDarkTheme ? "#120A1A" : "#FFFFFF",
            "line-width": ["interpolate", ["linear"], ["zoom"], 11, 5, 16, 9],
            "line-opacity": 0.86,
        },
    });

    addLayerIfMissing(map, {
        id: LAYER_PINNED_ROUTE_LINE,
        type: "line",
        source: SOURCE_PINNED_ROUTES_LINE,
        layout: { visibility: "visible", "line-cap": "round", "line-join": "round" },
        paint: {
            "line-color": isDarkTheme ? "#7C4DFF" : "#651FFF",
            "line-width": ["interpolate", ["linear"], ["zoom"], 11, 3.2, 16, 5.6],
            "line-opacity": 0.86,
        },
    });

    addLayerIfMissing(map, {
        id: LAYER_PINNED_ROUTE_ARROWS,
        type: "symbol",
        source: SOURCE_PINNED_ROUTES_LINE,
        minzoom: 12,
        layout: {
            visibility: "visible",
            "symbol-placement": "line",
            "symbol-spacing": 95,
            "icon-image": "taipei-route-direction-arrow",
            "icon-size": ["interpolate", ["linear"], ["zoom"], 12, 0.65, 16, 0.9],
            "icon-rotation-alignment": "map",
            "icon-allow-overlap": true,
            "icon-ignore-placement": true,
        },
    });

    // 4. Opposite direction of selected line
    addLayerIfMissing(map, {
        id: LAYER_OPPOSITE_ROUTE_CASING,
        type: "line",
        source: SOURCE_OPPOSITE_ROUTE_LINE,
        layout: { visibility: "visible", "line-cap": "round", "line-join": "round" },
        paint: {
            "line-color": isDarkTheme ? "#0D1520" : "#FFFFFF",
            "line-width": ["interpolate", ["linear"], ["zoom"], 11, 4.2, 16, 7.6],
            "line-opacity": 0.68,
        },
    });

    addLayerIfMissing(map, {
        id: LAYER_OPPOSITE_ROUTE_LINE,
        type: "line",
        source: SOURCE_OPPOSITE_ROUTE_LINE,
        layout: { visibility: "visible", "line-cap": "round", "line-join": "round" },
        paint: {
            "line-color": isDarkTheme ? "#A86852" : "#B56E57",
            "line-width": ["interpolate", ["linear"], ["zoom"], 11, 2.6, 16, 4.8],
            "line-opacity": 0.7,
        },
    });

    addLayerIfMissing(map, {
        id: LAYER_OPPOSITE_ROUTE_ARROWS,
        type: "symbol",
        source: SOURCE_OPPOSITE_ROUTE_LINE,
        minzoom: 12,
        layout: {
            visibility: "visible",
            "symbol-placement": "line",
            "symbol-spacing": 105,
            "icon-image": "taipei-route-direction-arrow",
            "icon-size": ["interpolate", ["linear"], ["zoom"], 12, 0.58, 16, 0.82],
            "icon-rotation-alignment": "map",
            "icon-allow-overlap": true,
            "icon-ignore-placement": true,
        },
        paint: {
            "icon-opacity": 0.75,
        },
    });

    addLayerIfMissing(map, {
        id: LAYER_OPPOSITE_ROUTE_STOPS,
        type: "symbol",
        source: SOURCE_OPPOSITE_ROUTE_STOPS,
        layout: {
            visibility: "visible",
            "icon-image": "taipei-bus-station-opposite-dot",
            "icon-size": ["interpolate", ["linear"], ["zoom"], 11, 0.68, 15, 0.96],
            "icon-allow-overlap": true,
            "icon-ignore-placement": true,
        },
    });

    // 5. Primary selected route & stops
    addLayerIfMissing(map, {
        id: LAYER_ROUTE_CASING,
        type: "line",
        source: SOURCE_ROUTE_LINE,
        layout: { visibility: "visible", "line-cap": "round", "line-join": "round" },
        paint: {
            "line-color": isDarkTheme ? "#0D1520" : "#FFFFFF",
            "line-width": ["interpolate", ["linear"], ["zoom"], 11, 6, 16, 11],
            "line-opacity": 0.94,
        },
    });

    addLayerIfMissing(map, {
        id: LAYER_ROUTE_LINE,
        type: "line",
        source: SOURCE_ROUTE_LINE,
        layout: { visibility: "visible", "line-cap": "round", "line-join": "round" },
        paint: {
            "line-color": isDarkTheme ? "#F46838" : "#F25C2A",
            "line-width": ["interpolate", ["linear"], ["zoom"], 11, 3.8, 16, 6.8],
            "line-opacity": 0.9,
        },
    });

    addLayerIfMissing(map, {
        id: LAYER_ROUTE_ARROWS,
        type: "symbol",
        source: SOURCE_ROUTE_LINE,
        layout: {
            visibility: "visible",
            "symbol-placement": "line",
            "symbol-spacing": 85,
            "icon-image": "taipei-route-direction-arrow",
            "icon-size": ["interpolate", ["linear"], ["zoom"], 11, 0.65, 15, 0.92, 17, 1.08],
            "icon-rotation-alignment": "map",
            "icon-allow-overlap": true,
            "icon-ignore-placement": true,
        },
    });

    addLayerIfMissing(map, {
        id: LAYER_ROUTE_STOPS,
        type: "symbol",
        source: SOURCE_ROUTE_STOPS,
        filter: ["==", ["get", "stopSelected"], 0],
        layout: {
            visibility: "visible",
            "icon-image": ["get", "stopIcon"],
            "icon-size": ["interpolate", ["linear"], ["zoom"], 11, 0.72, 15, 1.05],
            "icon-allow-overlap": true,
            "icon-ignore-placement": true,
        },
    });

    addLayerIfMissing(map, {
        id: LAYER_ROUTE_STOPS_LABEL,
        type: "symbol",
        source: SOURCE_ROUTE_STOPS,
        filter: ["==", ["get", "stopSelected"], 0],
        layout: {
            visibility: "visible",
            "text-field": ["get", "stopLabel"],
            "text-font": ["Noto Sans Regular"],
            "text-size": 11.5,
            "text-offset": [0, 1.15],
            "text-anchor": "top",
            "text-optional": true,
        },
        paint: {
            "text-color": stopLabelColor,
            "text-halo-color": labelHaloColor,
            "text-halo-width": 1.6,
        },
    });

    addLayerIfMissing(map, {
        id: LAYER_ROUTE_STOP_SELECTED,
        type: "symbol",
        source: SOURCE_ROUTE_STOPS,
        filter: ["==", ["get", "stopSelected"], 1],
        layout: {
            visibility: "visible",
            "icon-image": ["get", "stopIcon"],
            "icon-size": 1.15,
            "icon-allow-overlap": true,
            "icon-ignore-placement": true,
            "text-field": ["get", "stopLabel"],
            "text-font": ["Noto Sans Regular"],
            "text-size": 13,
            "text-offset": [0, 1.25],
            "text-anchor": "top",
            "text-allow-overlap": true,
            "text-ignore-placement": true,
        },
        paint: {
            "text-color": isDarkTheme ? "#64B5F6" : "#0D6ED5",
            "text-halo-color": labelHaloColor,
            "text-halo-width": 2.0,
        },
    });

    // 6. Highlighted buses (tiers 1..4)
    const busTiers = [
        {
            tier: 1,
            iconLayer: LAYER_SAMELINE_OPPOSITE_BUSES_ICON,
            labelLayer: LAYER_SAMELINE_OPPOSITE_BUSES_LABEL,
            icon: "taipei-bus-top-sameline-opposite",
            sizes: [10, 0.48, 13, 0.66, 15, 0.84, 17, 1.02],
            labelSize: 11.5,
            labelOffset: 1.5,
            labelColor: isDarkTheme ? "#D79A86" : "#8D4028",
            haloWidth: 1.6,
        },
        {
            tier: 2,
            iconLayer: LAYER_SAMELINE_BUSES_ICON,
            labelLayer: LAYER_SAMELINE_BUSES_LABEL,
            icon: "taipei-bus-top-sameline",
            sizes: [10, 0.52, 13, 0.72, 15, 0.9, 17, 1.08],
            labelSize: 12.5,
            labelOffset: 1.55,
            labelColor: isDarkTheme ? "#FF8A65" : "#C62800",
            haloWidth: 1.8,
        },
        {
            tier: 3,
            iconLayer: LAYER_PINNED_BUSES_ICON,
            labelLayer: LAYER_PINNED_BUSES_LABEL,
            icon: "taipei-bus-top-pinned",
            sizes: [10, 0.56, 13, 0.76, 15, 0.95, 17, 1.12],
            labelSize: 13.0,
            labelOffset: 1.6,
            labelColor: isDarkTheme ? "#B388FF" : "#5E35B1",
            haloWidth: 2.0,
        },
        {
            tier: 4,
            iconLayer: LAYER_SELECTED_BUS_ICON,
            labelLayer: LAYER_SELECTED_BUS_LABEL,
            icon: "taipei-bus-top-selected",
            sizes: [10, 0.62, 13, 0.82, 15, 1.02, 17, 1.2],
            labelSize: 14.0,
            labelOffset: 1.65,
            labelColor: isDarkTheme ? "#FFAB91" : "#B71C1C",
            haloWidth: 2.2,
        },
    ];

    for (const cfg of busTiers) {
        addLayerIfMissing(map, {
            id: cfg.iconLayer,
            type: "symbol",
            source: SOURCE_BUSES_HIGHLIGHTED,
            filter: ["==", ["get", "tier"], cfg.tier],
            layout: {
                visibility: "visible",
                "icon-image": cfg.icon,
                "icon-size": ["interpolate", ["linear"], ["zoom"], ...cfg.sizes],
                "icon-rotate": ["get", "azimuth"],
                "icon-rotation-alignment": "map",
                "icon-allow-overlap": true,
                "icon-ignore-placement": true,
            },
        });
        addLayerIfMissing(map, {
            id: cfg.labelLayer,
            type: "symbol",
            source: SOURCE_BUSES_HIGHLIGHTED,
            filter: ["==", ["get", "tier"], cfg.tier],
            layout: {
                visibility: "visible",
                "text-field": ["get", "routeName"],
                "text-font": ["Noto Sans Regular"],
                "text-size": cfg.labelSize,
                "text-offset": [0, cfg.labelOffset],
                "text-anchor": "top",
                "text-allow-overlap": true,
                "text-ignore-placement": true,
            },
            paint: {
                "text-color": cfg.labelColor,
                "text-halo-color": labelHaloColor,
                "text-halo-width": cfg.haloWidth,
            },
        });
    }

    // 7. User GPS location dot
    addLayerIfMissing(map, {
        id: LAYER_USER_LOCATION_HALO,
        type: "circle",
        source: SOURCE_USER_LOCATION,
        paint: {
            "circle-radius": 14,
            "circle-color": "rgba(13, 110, 213, 0.22)",
            "circle-stroke-width": 1,
            "circle-stroke-color": "rgba(13, 110, 213, 0.35)",
        },
    });
    addLayerIfMissing(map, {
        id: LAYER_USER_LOCATION_DOT,
        type: "circle",
        source: SOURCE_USER_LOCATION,
        paint: {
            "circle-radius": 6.5,
            "circle-color": "#0D6ED5",
            "circle-stroke-width": 2.4,
            "circle-stroke-color": "#FFFFFF",
        },
    });

    updateSelectionLabelZoomThresholds(
        map,
        Boolean(state.isStationSelected),
        Boolean(state.isLineSelected),
    );
}

function buildUserLocationFeatureCollection(loc) {
    if (!loc || !Number.isFinite(loc.lat) || !Number.isFinite(loc.lon)) {
        return EMPTY_FC;
    }
    return {
        type: "FeatureCollection",
        features: [
            {
                type: "Feature",
                geometry: { type: "Point", coordinates: [loc.lon, loc.lat] },
                properties: { accuracy: loc.accuracy || 0, bearing: loc.bearing || 0 },
            },
        ],
    };
}

// Screen-space distance (px) from the tap to a point feature's anchor; Infinity if unknown.
function screenDistanceToFeature(map, pt, feature) {
    const c = feature?.geometry?.type === "Point" ? feature.geometry.coordinates : null;
    if (!c) return Infinity;
    const p = map.project([c[0], c[1]]);
    return Math.hypot(p.x - pt.x, p.y - pt.y);
}

// Picks the feature whose anchor is closest to the tap (ties: higher tier first).
function pickNearestFeature(map, pt, features) {
    let best = null;
    let bestDist = Infinity;
    let bestTier = -Infinity;
    for (const f of features) {
        const d = screenDistanceToFeature(map, pt, f);
        const tier = Number(f?.properties?.tier || 0);
        if (d < bestDist - 0.5 || (Math.abs(d - bestDist) <= 0.5 && tier > bestTier)) {
            best = f;
            bestDist = d;
            bestTier = tier;
        }
    }
    return best;
}

function queryRenderedInExistingLayers(map, bbox, layerIds) {
    const existing = layerIds.filter((id) => Boolean(map.getLayer(id)));
    if (existing.length === 0) return [];
    return map.queryRenderedFeatures(bbox, { layers: existing });
}

export function createMapCallbacks(
    onStyleReady,
    onViewportChanged,
    onCameraMoveStarted,
    onCameraIdle,
    onSelectBus,
    onMapStopClicked,
    onMapAllBusStopClicked,
    onMapRouteLineClicked,
    onSelectPinnedLine,
    onSelectYouBike,
) {
    return {
        onStyleReady,
        onViewportChanged,
        onCameraMoveStarted,
        onCameraIdle,
        onSelectBus,
        onMapStopClicked,
        onMapAllBusStopClicked,
        onMapRouteLineClicked,
        onSelectPinnedLine,
        onSelectYouBike,
    };
}

export function createMapInstance(
    containerId,
    initialStyleJson,
    centerLon,
    centerLat,
    initialZoom,
    initialPitch,
    isDarkTheme,
    isBusEnabled,
    isAllBusStopsEnabled,
    isYouBikeEnabled,
    isMetroEnabled,
    is3dBuildingsEnabled,
    building3dOpacityPercent,
    building3dHeightScalePercent,
    hasClickableRouteLinesInitial,
    callbacks,
) {
    installPointerRouter();

    const state = {
        isDarkTheme: Boolean(isDarkTheme),
        isBusEnabled: Boolean(isBusEnabled),
        isAllBusStopsEnabled: Boolean(isAllBusStopsEnabled),
        isYouBikeEnabled: Boolean(isYouBikeEnabled),
        isMetroEnabled: Boolean(isMetroEnabled),
        isStationSelected: false,
        isLineSelected: false,
        is3dBuildingsEnabled: Boolean(is3dBuildingsEnabled),
        building3dOpacityPercent: Number(building3dOpacityPercent),
        building3dHeightScalePercent: Number(building3dHeightScalePercent),
        hasClickableRouteLines: Boolean(hasClickableRouteLinesInitial),
        styleReady: false,
        sourceDataCache: new Map(),
        exitBadges: new Set(),
        userLocation: null,
        watchId: null,
        destroyed: false,
    };

    const parsedInitialStyle = JSON.parse(initialStyleJson);
    const map = new MapLibreMap({
        container: String(containerId),
        style: parsedInitialStyle,
        center: [Number(centerLon), Number(centerLat)],
        zoom: Number(initialZoom),
        minZoom: TAIWAN_MIN_ZOOM,
        maxZoom: TAIWAN_MAX_ZOOM,
        maxBounds: TAIWAN_MAX_BOUNDS,
        pitch: Number(initialPitch),
        bearing: 0,
        attributionControl: false,
        dragRotate: true,
        pitchWithRotate: true,
        touchPitch: true,
        renderWorldCopies: false,
    });

    window.__taipeibusMap = map;

    const emitViewport = () => {
        if (state.destroyed) return;
        try {
            const center = map.getCenter();
            const zoom = map.getZoom();
            const bounds = map.getBounds();
            const clampedZoom = Math.min(Math.max(zoom, 10.0), 18.0);
            const scale = Math.pow(2.0, 14.5 - clampedZoom);
            const maxHalfSpan = Math.min(Math.max(0.036 * scale, 0.005), 0.35);

            const minLat = Math.max(bounds.getSouth(), center.lat - maxHalfSpan);
            const maxLat = Math.min(bounds.getNorth(), center.lat + maxHalfSpan);
            const minLon = Math.max(bounds.getWest(), center.lng - maxHalfSpan);
            const maxLon = Math.min(bounds.getEast(), center.lng + maxHalfSpan);
            callbacks.onViewportChanged(minLat, maxLat, minLon, maxLon, zoom);
        } catch (_err) {
            // ignore before projection is ready
        }
    };

    const onStyleLoad = () => {
        if (state.destroyed) return;
        try {
            setupTransitSourcesAndLayers(map, state);
            state.styleReady = true;
            emitViewport();
            callbacks.onStyleReady();
        } catch (err) {
            console.error("TaipeiBus setupTransitSourcesAndLayers failed", err);
        }
    };

    map.on("style.load", onStyleLoad);
    if (map.isStyleLoaded()) {
        onStyleLoad();
    }

    let lastMoveSyncMs = 0;
    map.on("movestart", (e) => {
        callbacks.onCameraMoveStarted(Boolean(e && e.originalEvent));
    });
    map.on("move", () => {
        const now = performance.now();
        if (now - lastMoveSyncMs >= 120) {
            lastMoveSyncMs = now;
            emitViewport();
        }
    });
    map.on("moveend", () => {
        emitViewport();
        callbacks.onCameraIdle();
    });

    map.on("click", (e) => {
        if (!state.styleReady || state.destroyed) return;
        const pt = e.point;
        const hitBox = [
            [pt.x - 16, pt.y - 16],
            [pt.x + 16, pt.y + 16],
        ];

        // 1. Highlighted buses (highest tier first)
        const highlightedBuses = queryRenderedInExistingLayers(
            map,
            hitBox,
            HIGHLIGHTED_BUS_CLICK_LAYERS,
        );
        if (highlightedBuses.length > 0) {
            const best = pickNearestFeature(map, pt, highlightedBuses);
            const busId = best?.properties?.busId;
            if (busId) {
                callbacks.onSelectBus(String(busId));
                return;
            }
        }

        // 2. Stops & stop clusters
        const stopFeatures = queryRenderedInExistingLayers(map, hitBox, [
            LAYER_ROUTE_STOP_SELECTED,
            LAYER_ROUTE_STOPS,
        ]);
        if (stopFeatures.length > 0) {
            const top = pickNearestFeature(map, pt, stopFeatures) || stopFeatures[0];
            const stopId = Number(top?.properties?.stopId);
            if (Number.isFinite(stopId) && stopId > 0) {
                const clusterCode = top?.properties?.clusterCode
                    ? String(top.properties.clusterCode)
                    : "";
                callbacks.onMapStopClicked(stopId, clusterCode);
                return;
            }
        }

        // 3. Active, opposite, or pinned route lines
        if (state.hasClickableRouteLines) {
            const tightBox = [
                [pt.x - 6, pt.y - 6],
                [pt.x + 6, pt.y + 6],
            ];
            const wideBox = [
                [pt.x - 18, pt.y - 18],
                [pt.x + 18, pt.y + 18],
            ];
            const primaryFeatures =
                queryRenderedInExistingLayers(map, tightBox, [LAYER_ROUTE_LINE, LAYER_ROUTE_CASING])
                    .concat() || [];
            const topPrimary =
                primaryFeatures[0] ||
                queryRenderedInExistingLayers(map, wideBox, [LAYER_ROUTE_LINE, LAYER_ROUTE_CASING])[0];
            if (topPrimary) {
                const p = topPrimary.properties || {};
                callbacks.onMapRouteLineClicked(
                    p.lineKey ? String(p.lineKey) : "",
                    p.goBack ? String(p.goBack) : "",
                    Number.isFinite(Number(p.stopId)) ? Number(p.stopId) : -1,
                    false,
                );
                return;
            }

            const oppLayers = [
                LAYER_OPPOSITE_ROUTE_STOPS,
                LAYER_OPPOSITE_ROUTE_LINE,
                LAYER_OPPOSITE_ROUTE_CASING,
            ];
            const topOpp =
                queryRenderedInExistingLayers(map, tightBox, oppLayers)[0] ||
                queryRenderedInExistingLayers(map, wideBox, oppLayers)[0];
            if (topOpp) {
                const p = topOpp.properties || {};
                callbacks.onMapRouteLineClicked(
                    p.lineKey ? String(p.lineKey) : "",
                    p.goBack ? String(p.goBack) : "",
                    Number.isFinite(Number(p.stopId)) ? Number(p.stopId) : -1,
                    true,
                );
                return;
            }

            const pinnedLayers = [LAYER_PINNED_ROUTE_LINE, LAYER_PINNED_ROUTE_CASING];
            const topPinned =
                queryRenderedInExistingLayers(map, tightBox, pinnedLayers)[0] ||
                queryRenderedInExistingLayers(map, wideBox, pinnedLayers)[0];
            const pinnedKey = topPinned?.properties?.lineKey;
            if (pinnedKey) {
                callbacks.onSelectPinnedLine(String(pinnedKey));
                return;
            }
        }

        // 4. Other buses
        if (state.isBusEnabled) {
            const otherBuses = queryRenderedInExistingLayers(map, hitBox, OTHER_BUS_CLICK_LAYERS);
            const otherBusId = pickNearestFeature(map, pt, otherBuses)?.properties?.busId;
            if (otherBusId) {
                callbacks.onSelectBus(String(otherBusId));
                return;
            }
        }

        // 4b. All bus stops (when toggled on)
        if (state.isAllBusStopsEnabled) {
            const allStopFeatures = queryRenderedInExistingLayers(map, hitBox, [
                LAYER_ALL_BUS_STOPS_ICON,
            ]);
            const topAllStop = pickNearestFeature(map, pt, allStopFeatures) || allStopFeatures[0];
            const allStopId = Number(topAllStop?.properties?.stopId);
            if (Number.isFinite(allStopId) && allStopId > 0) {
                const stopName = topAllStop?.properties?.stopName
                    ? String(topAllStop.properties.stopName)
                    : "";
                callbacks.onMapAllBusStopClicked(allStopId, stopName);
                return;
            }
        }

        // 5. YouBike stations
        const ybFeatures = queryRenderedInExistingLayers(map, hitBox, [
            LAYER_YOUBIKE_SELECTED,
            LAYER_YOUBIKE_STATIONS,
        ]);
        const stationNo = (pickNearestFeature(map, pt, ybFeatures) || ybFeatures[0])?.properties?.stationNo;
        if (stationNo) {
            callbacks.onSelectYouBike(String(stationNo));
        }
    });

    return {
        setStyleJson(styleJson, darkTheme) {
            if (state.destroyed) return;
            state.styleReady = false;
            state.isDarkTheme = Boolean(darkTheme);
            const parsed = JSON.parse(String(styleJson));
            map.setStyle(parsed, { diff: false });
        },
        setSourceGeoJson(sourceId, geoJsonString) {
            if (state.destroyed) return;
            try {
                const obj = JSON.parse(String(geoJsonString));
                state.sourceDataCache.set(String(sourceId), obj);
                const src = map.getSource(String(sourceId));
                if (src && typeof src.setData === "function") {
                    src.setData(obj);
                }
            } catch (_err) {
                // Ignore transient invalid JSON
            }
        },
        ensureMetroExitBadges(badgesCsv) {
            if (!badgesCsv) return;
            const list = String(badgesCsv).split("\n").filter(Boolean);
            for (const b of list) {
                state.exitBadges.add(b);
            }
            if (state.styleReady) {
                const pr = getSpritePixelRatio();
                for (const b of list) {
                    addImageIfMissing(
                        map,
                        `taipei-metro-exit-${b}`,
                        drawMetroExitBadgeSprite(b, pr),
                        pr,
                    );
                }
            }
        },
        setBusEnabled(enabled) {
            state.isBusEnabled = Boolean(enabled);
            if (state.styleReady) updateBusVisibility(map, state.isBusEnabled);
        },
        setAllBusStopsEnabled(enabled) {
            state.isAllBusStopsEnabled = Boolean(enabled);
            if (state.styleReady) updateAllBusStopsVisibility(map, state.isAllBusStopsEnabled);
        },
        setYouBikeEnabled(enabled) {
            state.isYouBikeEnabled = Boolean(enabled);
            if (state.styleReady) updateYouBikeVisibility(map, state.isYouBikeEnabled);
        },
        setMetroEnabled(enabled) {
            state.isMetroEnabled = Boolean(enabled);
            if (state.styleReady) updateMetroVisibility(map, state.isMetroEnabled);
        },
        setSelectionLabelZoomState(isStationSelected, isLineSelected) {
            state.isStationSelected = Boolean(isStationSelected);
            state.isLineSelected = Boolean(isLineSelected);
            if (state.styleReady) {
                updateSelectionLabelZoomThresholds(
                    map,
                    state.isStationSelected,
                    state.isLineSelected,
                );
            }
        },
        set3dBuildingSettings(enabled, opacityPercent, heightScalePercent) {
            state.is3dBuildingsEnabled = Boolean(enabled);
            state.building3dOpacityPercent = Number(opacityPercent);
            state.building3dHeightScalePercent = Number(heightScalePercent);
            if (state.styleReady) {
                apply3dBuildings(
                    map,
                    state.is3dBuildingsEnabled,
                    state.building3dOpacityPercent,
                    state.building3dHeightScalePercent,
                );
            }
        },
        setHasClickableRouteLines(hasLines) {
            state.hasClickableRouteLines = Boolean(hasLines);
        },
        setUserLocation(lat, lon, bearing, accuracy) {
            state.userLocation = {
                lat: Number(lat),
                lon: Number(lon),
                bearing: Number(bearing),
                accuracy: Number(accuracy),
            };
            const src = map.getSource(SOURCE_USER_LOCATION);
            if (src && typeof src.setData === "function") {
                src.setData(buildUserLocationFeatureCollection(state.userLocation));
            }
        },
        jumpToPoint(lon, lat, minZoom) {
            const z = Math.max(map.getZoom(), Number(minZoom));
            map.jumpTo({ center: [Number(lon), Number(lat)], zoom: z });
        },
        easeToPoint(lon, lat, minZoom, durationMs) {
            const z = Math.max(map.getZoom(), Number(minZoom));
            map.easeTo({
                center: [Number(lon), Number(lat)],
                zoom: z,
                duration: Number(durationMs || 420),
            });
        },
        setPitch(pitchDeg, durationMs) {
            map.easeTo({
                pitch: Number(pitchDeg),
                duration: Number(durationMs || 450),
            });
        },
        fitBounds(minLon, minLat, maxLon, maxLat, durationMs) {
            const w = map.getContainer()?.clientWidth || window.innerWidth || 1080;
            const h = map.getContainer()?.clientHeight || window.innerHeight || 1920;
            const isDesktop = w >= 840;
            const padding = isDesktop
                ? {
                      left: Math.min(Math.max(Math.round(w * 0.34), 320), 480),
                      top: Math.min(Math.max(Math.round(h * 0.12), 56), 140),
                      right: Math.min(Math.max(Math.round(w * 0.08), 48), 120),
                      bottom: Math.min(Math.max(Math.round(h * 0.1), 48), 120),
                  }
                : {
                      left: Math.min(Math.max(Math.round(w * 0.13), 32), 140),
                      right: Math.min(Math.max(Math.round(w * 0.13), 32), 140),
                      top: Math.min(Math.max(Math.round(h * 0.12), 48), 220),
                      bottom: Math.min(
                          Math.max(Math.round(h * 0.35), 96),
                          Math.max(Math.round(h * 0.65) - 64, 96),
                      ),
                  };
            map.fitBounds(
                [
                    [Number(minLon), Number(minLat)],
                    [Number(maxLon), Number(maxLat)],
                ],
                { padding, maxZoom: 16.5, duration: Number(durationMs || 700) },
            );
        },
        startGeolocationWatch(onSuccess, onError) {
            if (typeof navigator === "undefined" || !("geolocation" in navigator)) {
                return;
            }
            if (state.watchId !== null) {
                navigator.geolocation.clearWatch(state.watchId);
                state.watchId = null;
            }
            state.watchId = navigator.geolocation.watchPosition(
                (pos) => {
                    onSuccess(
                        pos.coords.latitude,
                        pos.coords.longitude,
                        Number.isFinite(pos.coords.heading) ? pos.coords.heading : 0,
                        Number.isFinite(pos.coords.accuracy) ? pos.coords.accuracy : 0,
                    );
                },
                (err) => {
                    if (onError) onError(err?.code || 0, err?.message || "");
                },
                { enableHighAccuracy: true, maximumAge: 5000, timeout: 15000 },
            );
        },
        stopGeolocationWatch() {
            if (
                state.watchId !== null &&
                typeof navigator !== "undefined" &&
                "geolocation" in navigator
            ) {
                navigator.geolocation.clearWatch(state.watchId);
                state.watchId = null;
            }
        },
        requestSingleGeolocation(onResult) {
            if (typeof navigator === "undefined" || !("geolocation" in navigator)) {
                onResult(false, 0, 0, 0, 0);
                return;
            }
            navigator.geolocation.getCurrentPosition(
                (pos) => {
                    onResult(
                        true,
                        pos.coords.latitude,
                        pos.coords.longitude,
                        Number.isFinite(pos.coords.heading) ? pos.coords.heading : 0,
                        Number.isFinite(pos.coords.accuracy) ? pos.coords.accuracy : 0,
                    );
                },
                () => {
                    onResult(false, 0, 0, 0, 0);
                },
                { enableHighAccuracy: true, maximumAge: 10000, timeout: 15000 },
            );
        },
        destroy() {
            state.destroyed = true;
            if (
                state.watchId !== null &&
                typeof navigator !== "undefined" &&
                "geolocation" in navigator
            ) {
                navigator.geolocation.clearWatch(state.watchId);
                state.watchId = null;
            }
            if (window.__taipeibusMap === map) {
                delete window.__taipeibusMap;
            }
            map.remove();
        },
    };
}
