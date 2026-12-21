// The live map and replays share the same skill grid, inventory (149) and worn equipment (387).
// Live inspection keeps the game frame. A replay shares one row of tabs across the fighters.
import { useEffect, useRef, useState } from "react";

import type { IfComponent } from "./Interfaces";

export type PanelItem = { slot?: number; id: number; name: string; count?: number };
/** What a panel shows: a pack, worn items by slot, levels by skill, a familiar's pack, hitpoints and prayer. */
export type PanelData = {
    inventory?: PanelItem[];
    worn?: Record<string, PanelItem | null>;
    skills?: Record<string, { level?: number; boosted?: number; xp?: number }>;
    familiar?: { name?: string; items?: PanelItem[] } | null;
    hp?: [number, number];
    prayer?: [number, number];
};

export type Tab = "inventory" | "skills" | "worn" | "familiar";
// each tab: its interface, its icon, and where its icon sits on the frame's middle stone (red under the open tab, 1030)
const TABS: { tab: Tab; label: string; iface: number; icon: number; iconX: number; iconY: number }[] = [
    { tab: "inventory", label: "Inventory", iface: 149, icon: 900, iconX: 3, iconY: -1 },
    { tab: "skills", label: "Levels", iface: 320, icon: 898, iconX: 3, iconY: 0 },
    { tab: "worn", label: "Worn equipment", iface: 387, icon: 901, iconX: 3, iconY: 2 },
    { tab: "familiar", label: "Familiar's pack", iface: 149, icon: 222, iconX: 7, iconY: 5 },
];
// Interface 320 from the client's 601 port. The web cache also serves the older 530 layout.
const SKILLS: [string, number][] = [
    ["Attack", 197], ["Hitpoints", 203], ["Mining", 209],
    ["Strength", 198], ["Agility", 204], ["Smithing", 210],
    ["Defence", 199], ["Herblore", 205], ["Fishing", 211],
    ["Ranged", 200], ["Thieving", 206], ["Cooking", 212],
    ["Prayer", 201], ["Crafting", 207], ["Firemaking", 213],
    ["Magic", 202], ["Fletching", 208], ["Woodcutting", 214],
    ["Runecraft", 215], ["Slayer", 216], ["Farming", 217],
    ["Construction", 221], ["Hunter", 220], ["Summoning", 222],
    ["Dungeoneering", 3028],
];
const EQUIP_SLOTS: Record<string, number> = { head: 0, cape: 1, neck: 2, weapon: 3, body: 4, shield: 5, legs: 7, hands: 9, feet: 10, ring: 12, ammo: 13 };
// the side panel's stone (sprite 1031), as the page serves the game's sprites
const PANEL_BG = { backgroundImage: "url(/sprite/ui/1031.png)" };
const fmt = (n: number) => Number(n).toLocaleString("en-US");
let IFACES: Record<number, unknown> | null = null;
// an item whose sprite is missing shows its name instead (the layout's onerror handler; the page's policy allows it by hash)
(window as any).academyImgFail = (img: HTMLImageElement) => img.replaceWith(Object.assign(document.createElement("span"), { className: "nm", textContent: img.dataset.nm || "?" }));

/** The tabs [d] has something for: the pack and worn items when shown, levels when known, a familiar's pack when it is a
 *  beast of burden. */
export function tabsOf(d?: PanelData | null): Tab[] {
    if (!d) return [];
    return TABS.filter(
        ({ tab }) =>
            (tab === "inventory" && !!d.inventory) ||
            (tab === "skills" && !!d.skills) ||
            (tab === "worn" && !!d.worn) ||
            // a beast of burden's store only: the server sends a familiar's items where the game gives it one
            // (content.skill.summoning.BurdenBeast), none for one that carries nothing (a unicorn, a titan)
            (tab === "familiar" && Array.isArray(d.familiar?.items)),
    ).map((t) => t.tab);
}

function SkillGrid({ d }: { d: PanelData }): JSX.Element {
    const total = SKILLS.reduce((sum, [name]) => sum + (d.skills?.[name]?.level ?? 0), 0);
    return (
        <div className="sp-skills">
            {SKILLS.map(([name, icon]) => {
                const skill = d.skills?.[name];
                const points = name === "Hitpoints" ? d.hp : name === "Prayer" ? d.prayer : undefined;
                const current = points?.[0] ?? skill?.boosted ?? skill?.level;
                const base = skill?.level ?? points?.[1];
                const tip = skill?.xp == null ? name : `${name}: ${fmt(skill.xp)} xp`;
                return (
                    <div className="sp-skill" style={{ backgroundImage: "url(/sprite/ui/3030.png)" }} key={name} data-tip={tip}>
                        <img src={`/sprite/ui/${icon}.png`} alt={name} />
                        <span>{current ?? "–"}</span>
                        <span>{base ?? "–"}</span>
                    </div>
                );
            })}
            <div className="sp-total">Total level: {fmt(total)}</div>
        </div>
    );
}

/** In a replay the gear ends at the boots. Leave out the stats and death buttons, and
 *  move the two outer columns with their slots and connecting lines. */
function replayGear(c: IfComponent): IfComponent {
    if (c.type === "inventory") {
        const shift: Record<number, number> = { 3: -12, 5: 12, 9: -12, 12: 12 };
        return { ...c, invOffsetX: c.invOffsetX?.map((x, i) => x + (shift[i] ?? 0)) };
    }
    if (c.x === 22 || c.x === 134) return { ...c, x: c.x + (c.x === 22 ? -12 : 12) };
    if (c.child === 8 || c.child === 9) return { ...c, x: c.x - (c.child === 8 ? 12 : 0), w: c.w + 12 };
    return c;
}

function draw(box: HTMLElement, d: PanelData, tab: Tab, inline: boolean): void {
    const ifaces = (window as any).academyIfaces;
    if (!IFACES || !ifaces) return;
    const hooks: Record<string, unknown> = {};
    let comps = IFACES[TABS.find((t) => t.tab === tab)!.iface] as IfComponent[];
    if (inline && tab === "worn") {
        hooks.hide = (c: IfComponent) => c.child > 22 && c.type !== "inventory";
        comps = comps.map(replayGear);
    } else if (inline) {
        comps = comps.map(c => ({ ...c, x: 7, y: 3, invMarginX: 16 }));
    }
    if (tab === "inventory") hooks.items = () => d.inventory || [];
    if (tab === "worn")
        hooks.items = () =>
            Object.entries(d.worn || {})
                .filter(([s, it]) => it && EQUIP_SLOTS[s] != null)
                .map(([s, it]) => ({ ...it!, slot: EQUIP_SLOTS[s] }));
    ifaces.render(box, comps, hooks);
}

/** One tab's contents, drawn when [d] or [tab] changes. */
function Contents({ d, tab, ready, inline = false }: { d: PanelData; tab: Tab; ready: boolean; inline?: boolean }): JSX.Element {
    const box = useRef<HTMLDivElement>(null);
    useEffect(() => {
        if (ready && box.current) draw(box.current, d, tab, inline);
    });
    if (tab === "skills") return <SkillGrid d={d} />;
    // Cache interfaces write innerHTML. The keyed Contents boundary discards their DOM on every tab change.
    if (tab === "familiar") {
        const pack = new Map((d.familiar?.items ?? []).map((it, i) => [it.slot ?? i, it]));
        return <>
            <div className="sp-pack-title">{d.familiar?.name} · {pack.size} stacks</div>
            <div className="sp-pack-grid">
                {Array.from({length: Math.max(30, ...Array.from(pack.keys(), k => k + 1))}, (_, i) => {
                    const it = pack.get(i);
                    return <div key={i} className="sp-pack-cell" data-tip={it?.name}>
                        {it && <img src={`/sprite/item/${it.id}.png`} alt={it.name} draggable={false} />}
                        {it?.count != null && it.count > 1 && <b>{it.count}</b>}
                    </div>;
                })}
            </div>
        </>;
    }
    return <div className="sp-if" ref={box} />;
}

/** A status as RuneLite's Status Bars plugin draws it (statusbars/BarRenderer): a translucent black bar with a 1 px
 *  rim, its fill in the status's colour grown from the bottom (or, lying down, from the left) as its current is of its
 *  maximum, the status's icon at its top (the client's orb icons: 1197 hitpoints, 1198 prayer) and its counter under the
 *  icon in the small font (the plugin's "Show counters"). */
const BARS = {
    hp: { label: "Hitpoints", colour: "rgba(225, 35, 0, 0.49)", icon: 1197 },
    prayer: { label: "Prayer", colour: "rgba(50, 200, 200, 0.69)", icon: 1198 },
    spec: { label: "Special attack", colour: "rgba(3, 153, 0, 0.76)", icon: 0 },
};
export const Bar = ({ kind, v, across, text }: { kind: keyof typeof BARS; v?: [number, number]; across?: boolean; text?: string }) => {
    const [c, m] = v ?? [0, 0];
    const f = m ? Math.max(0, Math.min(1, c / m)) : 0;
    const o = BARS[kind];
    return (
        <div className={"sp-bar" + (across ? " across" : "")} data-tip={`${o.label} ${c}/${m}`}>
            <i style={{ background: o.colour, [across ? "width" : "height"]: `${100 * f}%` }} />
            {o.icon > 0 && <img src={`/sprite/ui/${o.icon}.png`} alt="" />}
            <b>{text ?? c}</b>
        </div>
    );
};

export function PanelTabs({ tabs, open, setTab, setPeek, familiar, labels }: {
    tabs: Tab[];
    open?: Tab;
    setTab: (tab: Tab) => void;
    setPeek: (tab?: Tab) => void;
    familiar?: string;
    labels?: Record<Tab, string>;
}): JSX.Element {
    const stones = TABS.filter((t) => tabs.includes(t.tab));
    return (
        <div className={labels ? "rp-view-tabs" : "sp-stones"} role="tablist" aria-label="Player details">
            {stones.map((t) => (
                <button type="button" aria-label={labels?.[t.tab] ?? t.label}
                    key={t.tab}
                    role="tab"
                    aria-selected={t.tab === open}
                    className={labels ? "rp-view" : "sp-stone"}
                    title={labels?.[t.tab] ?? (t.label + (familiar && t.tab === "familiar" ? `: ${familiar}` : ""))}
                    onClick={() => setTab(t.tab)}
                    onPointerEnter={(e) => e.pointerType === "mouse" && setPeek(t.tab)}
                    onPointerLeave={() => setPeek(undefined)}
                >
                    {labels ? <img src={`/sprite/ui/${t.icon}.png`} alt="" /> : (
                        <>
                            {t.tab === open && <img src="/sprite/ui/1030.png" alt="" />}
                            <img src={`/sprite/ui/${t.icon}.png`} alt="" style={{ left: t.iconX, top: t.iconY }} />
                        </>
                    )}
                </button>
            ))}
        </div>
    );
}

/** The panel: [d]'s open tab on the panel's stone, its tabs over it, its hitpoints' bar left of it and its prayer's
 *  right (the plugin's defaults); [note] while [d] is not there yet. */
export function SidePanel({ d, note, inline }: { d?: PanelData | null; note: string; inline?: Tab }): JSX.Element {
    const [ready, setReady] = useState(!!IFACES);
    const [tab, setTab] = useState<Tab>("inventory");
    const [peek, setPeek] = useState<Tab>();
    useEffect(() => {
        if (IFACES) return;
        (window as any).academyIfaces?.load().then((x: Record<number, unknown>) => {
            IFACES = x;
            setReady(true);
        });
    }, []);
    const tabs = tabsOf(d);
    const open = inline ? (tabs.includes(inline) ? inline : undefined) : tabs.includes(tab) ? tab : tabs[0];
    return (
        <div className="sp-panel">
            {!inline && d?.hp && <Bar kind="hp" v={d.hp} />}
            <div className="sp-column">
            {!inline && <PanelTabs tabs={tabs} open={open} setTab={setTab} setPeek={setPeek} familiar={d?.familiar?.name} />}
            <div className="sp-body">
                <div className="sp-box" data-view={inline} style={inline ? undefined : PANEL_BG}>
                    {d && open ? <Contents key={open} d={d} tab={open} ready={ready} inline={!!inline} /> : <p className="sp-note">{note}</p>}
                    {!inline && d && peek && peek !== open && (
                        <div className="sp-box sp-peek" style={PANEL_BG} aria-hidden>
                            <Contents key={peek} d={d} tab={peek} ready={ready} />
                        </div>
                    )}
                </div>
            </div>
            </div>
            {!inline && d?.prayer && <Bar kind="prayer" v={d.prayer} />}
        </div>
    );
}

/** A live map player's panel (/api/map/player) as a panel's data: its levels, pack and worn items, its bars from them. */
export function livePanel(p: any): PanelData | null {
    if (!p) return null;
    const lv = (s: string): [number, number] | undefined =>
        p.skills?.[s] ? [p.skills[s].boosted ?? p.skills[s].level, p.skills[s].level] : undefined;
    return {
        skills: p.skills,
        inventory: p.private ? undefined : p.inventory || [],
        worn: p.private ? undefined : p.worn || {},
        familiar: p.private ? undefined : p.familiar,
        hp: lv("Hitpoints"),
        prayer: lv("Prayer"),
    };
}
