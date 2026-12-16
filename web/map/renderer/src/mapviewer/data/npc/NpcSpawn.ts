import { CacheInfo } from "../../../rs/cache/CacheInfo";
import npcSpawns2009Url from "./npc-spawns-2009.json?url";

export interface NpcSpawn {
    id: number;
    name?: string;
    x: number;
    y: number;
    level: number;
}

// this world's cache is build 530: the 2009 spawns are the only list it shows
export function getNpcSpawnsUrl(_cacheInfo: CacheInfo): string {
    return npcSpawns2009Url;
}

export async function fetchNpcSpawns(url: string): Promise<NpcSpawn[]> {
    const response = await fetch(url);
    return await response.json();
}

export function getMapNpcSpawns(
    spawns: NpcSpawn[],
    maxLevel: number,
    mapX: number,
    mapY: number,
): NpcSpawn[] {
    return spawns.filter((obj) => {
        const npcMapX = (obj.x / 64) | 0;
        const npcMapY = (obj.y / 64) | 0;
        return mapX === npcMapX && mapY === npcMapY && obj.level <= maxLevel;
    });
}
