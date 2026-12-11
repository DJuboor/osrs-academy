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

interface MinimapContainerProps {
    yawDegrees: number;

    onCompassClick: () => void;
    onWorldMapClick: () => void;

    getPosition: () => Position;
    loadMapImageUrl: (mapX: number, mapY: number) => string | undefined;
    // academy: dots to draw (players), and a click on the map, given the tile it lands on
    getDots?: () => MinimapDot[];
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
    const requestRef = useRef<number | undefined>();
    // academy: the frame loop reads the latest props, not those of the first render
    const latest = useRef({ getPosition, loadMapImageUrl, getDots });
    latest.current = { getPosition, loadMapImageUrl, getDots };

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

        for (let mx = 0; mx < 3; mx++) {
            for (let my = 0; my < 3; my++) {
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

        // academy: the dots, 4 pixels a tile as the map is, the camera's spot at (383, 383)
        for (const [i, [x, z, color]] of (getDots?.() ?? []).entries()) {
            images.push(
                <div
                    key={"dot" + i}
                    className="minimap-dot"
                    style={{ left: 383 + (x - cameraX) * 4, top: 383 - (z + 1 - cameraY) * 4, background: color }}
                />,
            );
        }

        setMinimapImages(images);

        requestRef.current = requestAnimationFrame(animate);
    };

    useEffect(() => {
        requestRef.current = requestAnimationFrame(animate);
        return () => cancelAnimationFrame(requestRef.current!);
    }, []);

    return (
        <div className="minimap-container">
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
                    onMapClick(pos.x + mx / 4, pos.y - my / 4);
                }}
            >
                <div className="minimap-images">{minimapImages}</div>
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
        </div>
    );
});
