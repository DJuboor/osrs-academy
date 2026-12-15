import { AcademyScenery } from "../../../rs/scene/SceneBuilder";
export type SdMapLoaderInput = {
    mapX: number;
    mapY: number;

    maxLevel: number;
    loadObjs: boolean;
    loadNpcs: boolean;

    smoothTerrain: boolean;

    minimizeDrawCalls: boolean;

    loadedTextureIds: Set<number>;

    /** academy: an instance's chunks about this square, built from their templates (SceneBuilder.buildScene) */
    academyChunks?: number[][];
    academyScenery?: AcademyScenery;
    /** academy: the ground alone (tiles, underlays and overlays, the minimap), built before the whole square, whose locs'
     *  models may still be on their way */
    academyGround?: boolean;
};
