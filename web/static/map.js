// The live map (/map): the orb's renderer (research/orb/renderer, built for this page at /map/renderer/) draws the world
// from the game's own cache with its players on it, five minutes behind, as its own app (src/academy/LiveMapApp.tsx):
// the minimap and the world map, the Live panel (the world, who is online, find and follow a player), names over heads,
// and the followed player's game panels. This loads it into the page's root.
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
