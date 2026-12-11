// The live map (/map): the orb's renderer (research/orb/renderer, built for this page at /map/renderer/) draws the world
// from the game's own cache with its players on it, five minutes behind, as its own app (src/academy/LiveMapApp.tsx):
// the minimap and the world map, the Live panel (the world, who is online, find and follow a player), names over heads,
// and the followed player's game panels. This loads it into the page's root.
// The map owns every pinch and wheel, from the loading screen on, so the page itself never zooms: Safari ignores the
// viewport's user-scalable=no (its own gesture events are cancelled), a second finger never scrolls or scales the page,
// and a trackpad's pinch (a wheel with ctrl) zooms the map, not the page.
for (const g of ['gesturestart', 'gesturechange', 'gestureend']) document.addEventListener(g, e => e.preventDefault(), { passive: false });
document.addEventListener('touchmove', e => { if (e.touches.length > 1) e.preventDefault(); }, { passive: false });
document.addEventListener('wheel', e => { if (e.ctrlKey) e.preventDefault(); }, { passive: false });
(async () => {
    const root = document.getElementById('root');
    try {
        const manifest = await (await fetch('/map/renderer/asset-manifest.json', { cache: 'no-store' })).json();
        const files = manifest.files || {};
        if (files['main.css']) { const l = document.createElement('link'); l.rel = 'stylesheet'; l.href = files['main.css']; document.head.appendChild(l); }
        const s = document.createElement('script');
        s.src = files['main.js'];
        s.onerror = () => { root.textContent = 'The map could not load here.'; };
        document.body.appendChild(s);
    } catch (e) {
        root.textContent = 'The map could not load here: ' + (e?.message || e);
    }
})();
