import { memo, useEffect, useRef, useState } from "react";

import { getMapSquareId } from "../../../rs/map/MapFileIndex";
import "./MinimapContainer.css";
import { MinimapImage } from "./MinimapImage";
import compass from "./compass.png";
import minimapBlack from "./minimap-black.png";
import frame from "./minimap-frame.png";

interface Position {
    x: number;
    y: number;
}

/** academy: a dot on the minimap: a tile's south-west corner (x, z) and its colour, as the game's map dots. */
export type MinimapDot = [number, number, string];

// academy: the minimap's own zoom: the game's scale (4 pixels a tile) out to a quarter of it (4 times the tiles across)
const MIN_ZOOM = 0.25;
const MAX_ZOOM = 1;
const RADIUS = 77; // the map's circle, in pixels
const clampZoom = (z: number) => Math.min(MAX_ZOOM, Math.max(MIN_ZOOM, z));

interface MinimapContainerProps {
    yawDegrees: number;

    onCompassClick: () => void;
    onWorldMapClick: () => void;

    getPosition: () => Position;
    loadMapImageUrl: (mapX: number, mapY: number) => string | undefined;
    // academy: dots to draw (players) within a reach in tiles, and a click on the map, given the tile it lands on
    getDots?: (reach: number) => MinimapDot[];
    onMapClick?: (x: number, z: number) => void;
}

export const MinimapContainer = memo(function MinimapContainer({
    yawDegrees,
    onCompassClick,
    onWorldMapClick,

    getPosition,
    loadMapImageUrl,
    getDots,
    onMapClick,
}: MinimapContainerProps) {
    const [minimapImages, setMinimapImages] = useState<JSX.Element[]>([]);
    const [minimapDots, setMinimapDots] = useState<JSX.Element[]>([]);
    const requestRef = useRef<number | undefined>();
    // academy: the frame loop reads the latest props, not those of the first render
    const latest = useRef({ getPosition, loadMapImageUrl, getDots });
    latest.current = { getPosition, loadMapImageUrl, getDots };
    // academy: the zoom (1 the game's scale), changed by the wheel or a pinch over the minimap, or its + and - buttons
    const [zoom, setZoomState] = useState(1);
    const zoomRef = useRef(1);
    const setZoom = (z: number) => {
        zoomRef.current = clampZoom(z);
        setZoomState(zoomRef.current);
    };
    const container = useRef<HTMLDivElement>(null);
    useEffect(() => {
        const el = container.current!;
        let pinch: { d: number; z: number } | undefined;
        const spread = (t: TouchList) => Math.hypot(t[0].clientX - t[1].clientX, t[0].clientY - t[1].clientY);
        const wheel = (e: WheelEvent) => {
            e.preventDefault();
            e.stopPropagation();
            setZoom(zoomRef.current * Math.exp(-e.deltaY * (e.ctrlKey ? 0.01 : 0.002)));
        };
        const start = (e: TouchEvent) => {
            if (e.touches.length === 2) pinch = { d: spread(e.touches), z: zoomRef.current };
        };
        const move = (e: TouchEvent) => {
            if (!pinch || e.touches.length !== 2) return;
            e.preventDefault();
            setZoom(pinch.z * (spread(e.touches) / pinch.d));
        };
        const end = (e: TouchEvent) => {
            if (e.touches.length < 2) pinch = undefined;
        };
        el.addEventListener("wheel", wheel, { passive: false });
        el.addEventListener("touchstart", start, { passive: true });
        el.addEventListener("touchmove", move, { passive: false });
        el.addEventListener("touchend", end);
        el.addEventListener("touchcancel", end);
        return () => {
            el.removeEventListener("wheel", wheel);
            el.removeEventListener("touchstart", start);
            el.removeEventListener("touchmove", move);
            el.removeEventListener("touchend", end);
            el.removeEventListener("touchcancel", end);
        };
    }, []);

    const animate = (time: DOMHighResTimeStamp) => {
        const { getPosition, loadMapImageUrl, getDots } = latest.current;
        const pos = getPosition();

        const cameraX = pos.x;
        const cameraY = pos.y;

        const cameraMapX = cameraX >> 6;
        const cameraMapY = cameraY >> 6;

        const offsetX = (-128 + (cameraX % 64) * 4) | 0;
        const offsetY = (-128 + (cameraY % 64) * 4) | 0;

        const images: JSX.Element[] = [];
        // academy: zoomed out, as many squares about the camera's as the circle reaches
        const z = zoomRef.current;
        const reach = RADIUS / (4 * z);
        const span = Math.ceil(reach / 64);

        for (let mx = 1 - span; mx < 2 + span; mx++) {
            for (let my = 1 - span; my < 2 + span; my++) {
                const mapX = cameraMapX - 1 + mx;
                const mapY = cameraMapY - 1 + my;

                const mapId = getMapSquareId(mapX, mapY);

                const minimapUrl = loadMapImageUrl(mapX, mapY) ?? minimapBlack;
                if (minimapUrl) {
                    const x = mx * 255 - offsetX;
                    const y = 255 * 2 - my * 255 + offsetY;

                    images.push(<MinimapImage key={mapId} src={minimapUrl} left={x} top={y} />);
                }
            }
        }

        // academy: the dots, at the map's scale (4 pixels a tile at the game's zoom) but always their own size, the
        // camera's spot at (383, 383)
        const dots: JSX.Element[] = [];
        for (const [i, [x, y, color]] of (getDots?.(reach + 1) ?? []).entries()) {
            dots.push(
                <div
                    key={"dot" + i}
                    className="minimap-dot"
                    style={{ left: 383 + (x + 0.5 - cameraX) * 4 * z - 2, top: 383 - (y + 0.5 - cameraY) * 4 * z - 2, background: color }}
                />,
            );
        }

        setMinimapImages(images);
        setMinimapDots(dots);

        requestRef.current = requestAnimationFrame(animate);
    };

    useEffect(() => {
        requestRef.current = requestAnimationFrame(animate);
        return () => cancelAnimationFrame(requestRef.current!);
    }, []);

    return (
        <div className="minimap-container" ref={container}>
            <img src={frame} />

            <div
                className="minimap"
                style={{
                    transform: `rotate(${yawDegrees}deg)`,
                }}
                onClick={(e) => {
                    // academy: the tile under the click: from the camera's spot (98, 82 in the frame), turned back by
                    // the map's rotation, 4 pixels a tile
                    if (!onMapClick) return;
                    const box = e.currentTarget.parentElement!.getBoundingClientRect();
                    const dx = e.clientX - box.left - 98,
                        dy = e.clientY - box.top - 82;
                    const a = (yawDegrees * Math.PI) / 180;
                    const mx = dx * Math.cos(a) + dy * Math.sin(a),
                        my = -dx * Math.sin(a) + dy * Math.cos(a);
                    const pos = getPosition();
                    onMapClick(pos.x + mx / (4 * zoomRef.current), pos.y - my / (4 * zoomRef.current));
                }}
            >
                <div className="minimap-images" style={{ transform: `scale(${zoom})` }}>
                    {minimapImages}
                </div>
                <div className="minimap-dots">{minimapDots}</div>
            </div>

            <img
                className="compass"
                style={{
                    transform: `rotate(${yawDegrees}deg)`,
                }}
                src={compass}
                onClick={onCompassClick}
            />

            <div className="worldmap-icon" onClick={onWorldMapClick} />

            <button className="minimap-zoom in" aria-label="Zoom the minimap in" disabled={zoom >= MAX_ZOOM} onClick={() => setZoom(zoom * 1.5)}>
                +
            </button>
            <button className="minimap-zoom out" aria-label="Zoom the minimap out" disabled={zoom <= MIN_ZOOM} onClick={() => setZoom(zoom / 1.5)}>
                -
            </button>
        </div>
    );
});
