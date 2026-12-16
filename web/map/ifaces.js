// academy: draws a 530 interface from its decoded components (ui/interfaces.json, renderer/src/academy/Interfaces.ts) as
// HTML at the components' own places and sizes: sprites from the export (/sprite/ui/{id}.png), rects, text in the
// client's fonts, inventories as slots the page fills with item icons. What client scripts would supply (the levels
// on the skills tab, the items of an inventory, which prayers glow) comes through hooks.
(() => {
const FONTS = { 494: '400 11px/12px Arial, sans-serif', 495: '400 12px/14px Arial, sans-serif', 496: '700 12px/14px Arial, sans-serif', 497: '400 11px/12px Arial, sans-serif' };
const esc = s => String(s ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[c]);
const color = c => '#' + (c & 0xffffff).toString(16).padStart(6, '0');
const count = n => n >= 10000000 ? [`${Math.floor(n / 1000000)}M`, 'm'] : n >= 100000 ? [`${Math.floor(n / 1000)}K`, 'k'] : [String(n), ''];
let cache = null;

/** All exported interfaces, keyed by id. */
async function load() {
    if (!cache) cache = (await fetch('/sprite/ui/interfaces.json')).json();
    return cache;
}

/** The absolute position of a component in its interface, through its layers. */
function place(comps, c) {
    let x = c.x, y = c.y, p = c.parent, guard = 0;
    while (p >= 0 && comps[p] && guard++ < 20) { x += comps[p].x; y += comps[p].y; p = comps[p].parent; }
    return [x, y];
}
function under(comps, c, roots) {
    let p = c.child, guard = 0;
    while (p >= 0 && guard++ < 20) { if (roots.includes(p)) return true; p = comps[p] ? comps[p].parent : -1; }
    return false;
}

/** The markup of an item in a 32x32 slot, with its count the way the client draws it. */
function item(it) {
    if (!it) return '';
    const [n, cls] = count(it.count);
    return `<img src="/sprite/item/${it.id}.png" alt="" data-nm="${esc(it.name)}" onerror="academyImgFail(this)">${it.count > 1 ? `<span class="n ${cls}">${n}</span>` : ''}`;
}

/** Lays the interface out in `box`. hooks: text(c) the text of a text component; color(c) its colour; sprite(c) a
 *  sprite component's sprite; y(c) a component's y in its layer (what a client script would place); items(c) the
 *  items of an inventory ([{slot, id, name, count}]); hide(c) / show(c) override a component's hidden flag; attrs(c)
 *  extra attributes; fit(c) a layer whose content is scaled to fit it rather than scrolled; within: child ids whose descendants alone are drawn; origin: [x, y] subtracted from every
 *  position. Layers are drawn as boxes holding their children; one whose children reach past its height scrolls, as
 *  the client's scroll layers do. */
function render(box, comps, hooks = {}) {
    const [ox, oy] = hooks.origin || [0, 0];
    const hidden = new Set();
    for (const c of comps) {
        const h = hooks.show && hooks.show(c) ? false : hooks.hide && hooks.hide(c) ? true : c.hidden;
        if (h) hidden.add(c.child);
    }
    const kids = new Map();
    for (const c of comps) { if (!kids.has(c.parent)) kids.set(c.parent, []); kids.get(c.parent).push(c); }
    const yOf = c => { const y = hooks.y ? hooks.y(c) : undefined; return y ?? c.y; };
    const emit = (c, x, y) => {
        if (hidden.has(c.child)) return '';
        const extra = hooks.attrs ? hooks.attrs(c) || '' : '';
        const base = `left:${x}px;top:${y}px;width:${c.w}px;height:${c.h}px;`;
        if (c.type === 'layer') {
            const inner = kids.get(c.child) || [];
            const shown = inner.filter(k => !hidden.has(k.child));
            const tall = Math.max(0, ...shown.map(k => yOf(k) + k.h));
            const html = inner.map(k => emit(k, k.x, yOf(k))).join('');
            if (c.h > 0 && tall > c.h + 2 && hooks.fit && hooks.fit(c)) {
                // fit: the whole content scaled down into the layer, centred across it, instead of a scroll
                const k = c.h / tall;
                return `<div class="ic ly" ${extra} style="${base}"><div style="position:absolute;left:${((c.w * (1 - k)) / 2).toFixed(1)}px;top:0;width:${c.w}px;height:${tall}px;transform:scale(${k.toFixed(4)});transform-origin:0 0">${html}</div></div>`;
            }
            const scrolls = c.h > 0 && tall > c.h + 2;
            return `<div class="ic ly${scrolls ? ' scroll' : ''}" ${extra} style="${base}">${html}</div>`;
        }
        if (c.type === 'sprite') {
            const sprite = hooks.sprite ? hooks.sprite(c) ?? c.spriteId : c.spriteId;
            if (sprite < 0) return '';
            if (c.spriteTiling) return `<div class="ic" ${extra} style="${base}background:url(/sprite/ui/${sprite}.png)"></div>`;
            return `<img class="ic" ${extra} src="/sprite/ui/${sprite}.png" alt="" style="${base}${c.alpha ? `opacity:${1 - c.alpha / 255}` : ''}" onerror="this.remove()">`;
        }
        if (c.type === 'rect') return `<div class="ic" ${extra} style="${base}${c.filled ? `background:${color(c.color)}` : `box-shadow:inset 0 0 0 1px ${color(c.color)}`};${c.alpha ? `opacity:${1 - c.alpha / 255}` : ''}"></div>`;
        if (c.type === 'text') {
            const text = hooks.text ? (hooks.text(c) ?? c.text) : c.text;
            if (!text) return '';
            const col = hooks.color ? hooks.color(c) ?? c.color : c.color;
            const align = c.halign === 1 ? 'center' : c.halign === 2 ? 'flex-end' : 'flex-start';
            const valign = c.valign === 1 ? 'center' : c.valign === 2 ? 'flex-end' : 'flex-start';
            return `<div class="ic it" ${extra} style="${base}font:${FONTS[c.font] || FONTS[495]};color:${color(col)};justify-content:${align};align-items:${valign};${c.shadowed ? 'text-shadow:1px 1px 0 #000' : ''}">${esc(text).replace(/&lt;br&gt;/g, '<br>')}</div>`;
        }
        if (c.type === 'inventory') {
            const items = hooks.items ? hooks.items(c) || [] : [];
            const pitchX = 32 + c.invMarginX, pitchY = 32 + c.invMarginY;
            let html = '';
            for (let i = 0; i < c.w * c.h; i++) {
                const col = i % c.w, row = (i / c.w) | 0;
                const sx = x + col * pitchX + (c.invOffsetX?.[i] || 0), sy = y + row * pitchY + (c.invOffsetY?.[i] || 0);
                const it = items.find(v => v.slot === i);
                const bg = c.invSprite && c.invSprite[i] >= 0 && !it ? `<img src="/sprite/ui/${c.invSprite[i]}.png" alt="" onerror="this.remove()">` : '';
                html += `<div class="ic slot" data-slot="${i}" style="left:${sx}px;top:${sy}px" ${it ? `data-tip="${esc(it.name)}${it.count > 1 ? ' x ' + it.count.toLocaleString('en-GB') : ''}"` : ''}>${bg}${item(it)}</div>`;
            }
            return html;
        }
        return '';
    };
    // the top: the interface's roots, or the `within` components (each at its place in the interface, less the origin)
    const covered = c => { let p = c.parent, guard = 0; while (p >= 0 && guard++ < 20) { if (hidden.has(p)) return true; p = comps[p] ? comps[p].parent : -1; } return false; };
    const tops = hooks.within
        ? hooks.within.map(id => comps[id]).filter(c => c && !covered(c) && !hooks.within.some(r => r !== c.child && under(comps, comps[c.parent] || { child: -1 }, [r])))
        : kids.get(-1) || [];
    box.innerHTML = tops.map(c => { const [ax, ay] = place(comps, c); return emit(c, ax - ox, (c.parent < 0 ? yOf(c) - c.y : 0) + ay - oy); }).join('');
    if (at) hover(document.elementFromPoint(at[0], at[1])); // what was under the pointer is redrawn
}

// whatever carries data-tip (an item in a slot: its name and count) says it at once beside the pointer, as the game's
// hover text does: the browser's own title waits a second and is lost each time a panel is redrawn
const tip = document.createElement('div');
tip.className = 'hstip';
tip.hidden = true;
document.body.append(tip);
let at = null;
function hover(el) {
    el = at && el?.closest?.('[data-tip]');
    tip.hidden = !el;
    if (!el) return;
    tip.textContent = el.dataset.tip;
    tip.style.left = `${Math.min(at[0] + 14, innerWidth - tip.offsetWidth - 4)}px`;
    tip.style.top = `${Math.min(at[1] + 16, innerHeight - tip.offsetHeight - 4)}px`;
}
document.addEventListener('mousemove', e => { at = [e.clientX, e.clientY]; hover(e.target); });
document.documentElement.addEventListener('mouseleave', () => { at = null; hover(null); });

window.academyIfaces = { load, render, place, item, count };
})();
