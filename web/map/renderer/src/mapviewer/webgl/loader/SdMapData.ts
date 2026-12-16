import { CollisionData } from "../../../rs/scene/CollisionMap";
import { DrawRange } from "../DrawRange";
import { LocAnimatedData } from "../loc/LocAnimatedData";
import { NpcData } from "../npc/NpcData";

export type SdMapData = {
    mapX: number;
    mapY: number;

    cacheName: string;

    maxLevel: number;
    loadObjs: boolean;
    loadNpcs: boolean;

    smoothTerrain: boolean;

    borderSize: number;

    tileRenderFlags: Uint8Array[][];
    collisionDatas: CollisionData[];

    minimapBlob: Blob;
    /** academy: the planes above the ground's minimaps, by plane (1-3), where the square has tiles on them */
    academyMinimapUpper: (Blob | undefined)[];

    vertices: Uint8Array;
    indices: Int32Array;

    modelTextureData: Uint16Array;
    modelTextureDataAlpha: Uint16Array;

    modelTextureDataLod: Uint16Array;
    modelTextureDataLodAlpha: Uint16Array;

    modelTextureDataInteract: Uint16Array;
    modelTextureDataInteractAlpha: Uint16Array;

    modelTextureDataInteractLod: Uint16Array;
    modelTextureDataInteractLodAlpha: Uint16Array;

    heightMapTextureData: Int16Array;

    drawRanges: DrawRange[];
    drawRangesAlpha: DrawRange[];

    drawRangesLod: DrawRange[];
    drawRangesLodAlpha: DrawRange[];

    drawRangesInteract: DrawRange[];
    drawRangesInteractAlpha: DrawRange[];

    drawRangesInteractLod: DrawRange[];
    drawRangesInteractLodAlpha: DrawRange[];

    locsAnimated: LocAnimatedData[];
    npcs: NpcData[];

    loadedTextures: Map<number, Int32Array>;

    academyLocs: number; // academy: the square's locs built (the map's loc check counts them)
    academyGround?: boolean; // academy: the ground alone, the whole square to follow
};
