import React from "react";
import ReactDOM from "react-dom/client";
import { BrowserRouter } from "react-router-dom";

import "./index.css";
import MapViewerApp from "./mapviewer/MapViewerApp";
import { Bzip2 } from "./rs/compression/Bzip2";
import { Gzip } from "./rs/compression/Gzip";

Bzip2.initWasm();
Gzip.initWasm();

window.wallpaperPropertyListener = {
    applyGeneralProperties: (properties: any) => {
        if (properties.fps) {
            window.wallpaperFpsLimit = properties.fps;
        }
    },
};

// academy: at /map the bundle is the website's live map (src/academy/LiveMapApp.tsx), at /map/export the sprite export
// (src/academy/Export.ts); anywhere else it is the upstream viewer, kept for comparing against the real world.
if (window.location.pathname === "/map/export") {
    // academy: the sprite export: item icons, the sprite archive and the map's squares, posted to the serving origin
    import("./academy/Export").then((m) => m.runExport(document.getElementById("root") as HTMLElement));
} else if (window.location.pathname === "/map") {
    // academy: the website's live map, the viewer's own app with the live panels (src/academy/LiveMapApp.tsx)
    import("./academy/LiveMapApp").then((m) => m.mount(document.getElementById("root") as HTMLElement));
} else {
const root = ReactDOM.createRoot(document.getElementById("root") as HTMLElement);
root.render(
    // <React.StrictMode>
    <BrowserRouter>
        <MapViewerApp />
    </BrowserRouter>,
    // </React.StrictMode>,
);
}

