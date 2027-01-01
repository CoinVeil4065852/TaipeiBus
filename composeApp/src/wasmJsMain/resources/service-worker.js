const CACHE_PREFIX = "taipeibus-pwa-";
const CACHE_NAME = `${CACHE_PREFIX}v2`;
const APP_ROOT = new URL("./", self.location.href);

self.addEventListener("install", (event) => {
    event.waitUntil((async () => {
        const cache = await caches.open(CACHE_NAME);
        await cache.add(APP_ROOT.href);
        await self.skipWaiting();
    })());
});

self.addEventListener("activate", (event) => {
    event.waitUntil((async () => {
        const cacheNames = await caches.keys();
        await Promise.all(
            cacheNames
                .filter((name) => name.startsWith(CACHE_PREFIX) && name !== CACHE_NAME)
                .map((name) => caches.delete(name)),
        );
        await self.clients.claim();
    })());
});

function shouldRevalidate(pathname) {
    return (
        pathname === "/"
        || pathname === "/index.html"
        || pathname === "/taipeiBusWeb.js"
        || pathname.startsWith("/composeResources/")
        || pathname === "/assets/taipei_3d_style.json"
        || pathname === "/assets/taipei_metro.json"
    );
}

self.addEventListener("fetch", (event) => {
    const request = event.request;
    const url = new URL(request.url);

    if (
        request.method !== "GET"
        || url.origin !== self.location.origin
        || url.pathname === "/healthz"
        || url.pathname === "/v1"
        || url.pathname.startsWith("/v1/")
    ) {
        return;
    }

    if (url.pathname.startsWith("/assets/fonts/")) {
        event.respondWith((async () => {
            const cache = await caches.open(CACHE_NAME);
            const cached = await cache.match(request);
            if (cached) {
                return cached;
            }
            const response = await fetch(request);
            if (response.ok) {
                await cache.put(request, response.clone());
            }
            return response;
        })());
        return;
    }

    event.respondWith((async () => {
        const cache = await caches.open(CACHE_NAME);

        try {
            const response = shouldRevalidate(url.pathname)
                ? await fetch(request, { cache: "no-cache" })
                : await fetch(request);
            if (response.ok) {
                await cache.put(request, response.clone());
            }
            return response;
        } catch (error) {
            const cached = await cache.match(request);
            if (cached) {
                return cached;
            }
            if (request.mode === "navigate") {
                const cachedAppRoot = await cache.match(APP_ROOT.href);
                if (cachedAppRoot) {
                    return cachedAppRoot;
                }
            }
            throw error;
        }
    })());
});
