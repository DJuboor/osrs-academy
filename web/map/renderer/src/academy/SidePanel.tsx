// academy: a player's side panel, the live map's followed player's and a replay's fighter's: the game's own tab contents
// (ifaces.js draws the 530 interfaces: Inventory 149, Levels 320, Worn equipment 387, a familiar's pack in the
// inventory's grid) alone on the panel's dark stone (sprite 1031), as a resizable game window shows its open tab, with
// a row of its tabs' icons above it (the open one on the frame's red stone, 1030) and the player's hitpoints and prayer
// as RuneLite's Status Bars beside it. Hovering a tab shows it beside the panel, faded, without switching.
import { useEffect, useRef, useState } from "react";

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
const SKILL_TEXTS: Record<string, number> = { Attack: 77, Strength: 79, Defence: 81, Ranged: 83, Prayer: 85, Magic: 87, Runecraft: 89, Construction: 91, Hitpoints: 93, Agility: 95, Herblore: 97, Thieving: 99, Crafting: 101, Fletching: 103, Slayer: 105, Hunter: 107, Mining: 109, Smithing: 111, Fishing: 113, Cooking: 115, Firemaking: 117, Woodcutting: 119, Farming: 121, Summoning: 123 };
// the levels tab as the game lays it out: the three columns of eight cells centred on the panel, at their own
// proportions, and the total level under them (the tab's own line, above its scrolling grid in the cache), all in the
// panel's 190 x 261 without a scroll
const SKILL_GRID = { x: 12, y: 0, h: 243 };
const SKILL_TOTAL = { x: 4, y: 243, w: 182, h: 16, halign: 1 };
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

/** Draws [tab] of [d] into [box] (190 x 261, the side panel's content). */
function draw(box: HTMLElement, d: PanelData, tab: Tab): void {
    const ifaces = (window as any).academyIfaces;
    if (!IFACES || !ifaces) return;
    const hooks: Record<string, unknown> = {};
    if (tab === "skills") {
        const sk = d.skills || {},
            text: Record<number, string> = {},
            title: Record<number, string> = {};
        for (const [s, ch] of Object.entries(SKILL_TEXTS)) {
            const v = sk[s];
            text[ch] = String(v?.boosted ?? v?.level ?? 1);
            text[ch + 1] = String(v?.level ?? 1);
            if (v?.xp != null) title[ch] = title[ch + 1] = `${s}: ${fmt(v.xp)} xp`;
        }
        // These counters are separate from boosted skill levels in recorded kits.
        if (d.hp) text[SKILL_TEXTS.Hitpoints] = String(d.hp[0]);
        if (d.prayer) text[SKILL_TEXTS.Prayer] = String(d.prayer[0]);
        // Dungeoneering counts toward the server total but has no cell in interface 320.
        const total = Object.keys(SKILL_TEXTS).reduce((n, s) => n + (sk[s]?.level ?? 1), 0);
        text[4] = `Total level: ${fmt(total + (sk.Dungeoneering?.level ?? 0))}`;
        hooks.text = (c: any) => text[c.child];
        if (sk.Dungeoneering?.level != null) title[4] = `Dungeoneering: ${fmt(sk.Dungeoneering.level)}`;
        hooks.attrs = (c: any) => {
            const attr = c.child === 4 ? "data-total" : text[c.child] ? "data-lv" : "";
            return title[c.child] ? `${attr} data-tip="${title[c.child]}"` : attr;
        };
        hooks.hide = (c: any) => c.child <= 3; // the backing box behind the grid, which the client hides
        hooks.fit = (c: any) => c.child === 149; // the eight rows in the tab's height, no scroll
    }
    const comps = (IFACES[TABS.find((t) => t.tab === tab)!.iface] as any[]).map((c) =>
        tab !== "skills" ? c : c.child === 149 ? { ...c, ...SKILL_GRID } : c.child === 4 ? { ...c, ...SKILL_TOTAL } : c,
    );
    if (tab === "inventory") hooks.items = () => d.inventory || [];
    if (tab === "familiar") hooks.items = () => (d.familiar?.items || []).map((it, i) => ({ ...it, slot: it.slot ?? i }));
    if (tab === "worn")
        hooks.items = () =>
            Object.entries(d.worn || {})
                .filter(([s, it]) => it && EQUIP_SLOTS[s] != null)
                .map(([s, it]) => ({ ...it!, slot: EQUIP_SLOTS[s] }));
    ifaces.render(box, comps, hooks);
}

/** One tab's contents, drawn when [d] or [tab] changes. */
function Contents({ d, tab, ready }: { d: PanelData; tab: Tab; ready: boolean }): JSX.Element {
    const box = useRef<HTMLDivElement>(null);
    useEffect(() => {
        if (ready && box.current) draw(box.current, d, tab);
    });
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
                    title={labels ? undefined : t.label + (familiar && t.tab === "familiar" ? `: ${familiar}` : "")}
                    onClick={() => setTab(t.tab)}
                    onPointerEnter={(e) => e.pointerType === "mouse" && setPeek(t.tab)}
                    onPointerLeave={() => setPeek(undefined)}
                >
                    {labels ? labels[t.tab] : (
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
                <div className="sp-box" style={PANEL_BG}>
                    {d && open ? <Contents d={d} tab={open} ready={ready} /> : <p className="sp-note">{note}</p>}
                    {!inline && d && peek && peek !== open && (
                        <div className="sp-box sp-peek" style={PANEL_BG} aria-hidden>
                            <Contents d={d} tab={peek} ready={ready} />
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
