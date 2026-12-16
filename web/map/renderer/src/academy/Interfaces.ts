// academy: the 530 interface definitions (cache index 3), decoded the way 2009scape's IfaceDefinition.java does, kept to
// what the map's panels draw: each component's type, place, size, sprite, text, colours and inventory layout. The
// page lays out the side panel tabs and the bank from these, with the sprites the export dumped.
import { CacheIndex } from "../rs/cache/CacheIndex";
import { ByteBuffer } from "../rs/io/ByteBuffer";

export const COMPONENT_TYPES = ["layer", "unknown1", "inventory", "rect", "text", "sprite", "model", "invtext", "unknown8", "line"] as const;

export type IfComponent = {
    id: number;
    iface: number;
    child: number;
    version: 1 | 3;
    type: string;
    parent: number; // the child index of the layer it sits in, or -1
    hidden: boolean;
    x: number;
    y: number;
    w: number;
    h: number;
    dynW: number;
    dynH: number;
    xMode: number;
    yMode: number;
    clientCode: number;
    buttonType: number;
    alpha: number;
    spriteId: number;
    spriteTiling: boolean;
    text: string;
    font: number;
    color: number;
    halign: number;
    valign: number;
    shadowed: boolean;
    filled: boolean;
    scrollMaxH: number;
    scrollMaxV: number;
    invMarginX: number;
    invMarginY: number;
    invOffsetX?: number[];
    invOffsetY?: number[];
    invSprite?: number[];
    modelId: number;
    ops?: string[];
};

function blank(iface: number, child: number): IfComponent {
    return { id: (iface << 16) | child, iface, child, version: 1, type: "layer", parent: -1, hidden: false, x: 0, y: 0, w: 0, h: 0, dynW: 0, dynH: 0, xMode: 0, yMode: 0, clientCode: 0, buttonType: 0, alpha: 0, spriteId: -1, spriteTiling: false, text: "", font: -1, color: 0, halign: 0, valign: 0, shadowed: false, filled: false, scrollMaxH: 0, scrollMaxV: 0, invMarginX: 0, invMarginY: 0, modelId: -1 };
}

function jagString(b: ByteBuffer): string {
    const first = b.readByte();
    if (first === 0) return "";
    let s = String.fromCharCode(first & 0xff);
    for (;;) {
        const c = b.readByte();
        if (c === 0) break;
        s += String.fromCharCode(c & 0xff);
    }
    return s;
}

/** A component type's flag that its model ids are 4 bytes (server/tools/cache/src/Iface.kt, the client's Component.WIDE_MODELS). */
const WIDE_MODELS = 0x40;

function decodeIf1(c: IfComponent, b: ByteBuffer): void {
    // no leading byte in this cache's if1 files: the first byte is the type (2009scape's reader skips one, which it
    // never actually uses for the interfaces it reads)
    c.version = 1;
    const type = b.readUnsignedByte();
    const wide = (type & WIDE_MODELS) !== 0;
    c.type = COMPONENT_TYPES[type & ~WIDE_MODELS] ?? "unknown";
    c.buttonType = b.readUnsignedByte();
    c.clientCode = b.readUnsignedShort();
    c.x = b.readSignedShort();
    c.y = b.readSignedShort();
    c.w = b.readUnsignedShort();
    c.h = b.readUnsignedShort();
    c.alpha = b.readUnsignedByte();
    const over = b.readUnsignedShort();
    c.parent = over === 65535 ? -1 : over;
    b.readUnsignedShort();
    const cmp = b.readUnsignedByte();
    for (let i = 0; i < cmp; i++) { b.readUnsignedByte(); b.readUnsignedShort(); }
    const scripts = b.readUnsignedByte();
    for (let i = 0; i < scripts; i++) { const n = b.readUnsignedShort(); for (let j = 0; j < n; j++) b.readUnsignedShort(); }
    if (c.type === "layer") { c.scrollMaxV = b.readUnsignedShort(); c.hidden = b.readUnsignedByte() === 1; }
    if (c.type === "unknown1") { b.readUnsignedShort(); b.readUnsignedByte(); }
    if (c.type === "inventory") {
        b.readUnsignedByte(); b.readUnsignedByte(); b.readUnsignedByte(); b.readUnsignedByte();
        c.invMarginX = b.readUnsignedByte();
        c.invMarginY = b.readUnsignedByte();
        c.invOffsetX = []; c.invOffsetY = []; c.invSprite = [];
        for (let i = 0; i < 20; i++) {
            if (b.readUnsignedByte() === 1) { c.invOffsetX[i] = b.readSignedShort(); c.invOffsetY[i] = b.readSignedShort(); c.invSprite[i] = b.readInt(); }
            else c.invSprite[i] = -1;
        }
        c.ops = [];
        for (let i = 0; i < 5; i++) c.ops[i] = jagString(b);
    }
    if (c.type === "rect") c.filled = b.readUnsignedByte() === 1;
    if (c.type === "text" || c.type === "unknown1") {
        c.halign = b.readUnsignedByte(); c.valign = b.readUnsignedByte(); b.readUnsignedByte();
        const font = b.readUnsignedShort(); c.font = font === 65535 ? -1 : font;
        c.shadowed = b.readUnsignedByte() === 1;
    }
    if (c.type === "text") { c.text = jagString(b); jagString(b); }
    if (c.type === "unknown1" || c.type === "rect" || c.type === "text") c.color = b.readInt();
    if (c.type === "rect" || c.type === "text") { b.readInt(); b.readInt(); b.readInt(); }
    if (c.type === "sprite") { c.spriteId = b.readInt(); b.readInt(); }
    if (c.type === "model") {
        const m = wide ? b.readInt() : b.readUnsignedShort(); c.modelId = !wide && m === 65535 ? -1 : m;
        if (wide) b.readInt(); else b.readUnsignedShort();
        b.readUnsignedShort(); b.readUnsignedShort(); b.readUnsignedShort(); b.readUnsignedShort(); b.readUnsignedShort();
    }
    if (c.type === "invtext") {
        c.halign = b.readUnsignedByte();
        const font = b.readUnsignedShort(); c.font = font === 65535 ? -1 : font;
        c.shadowed = b.readUnsignedByte() === 1;
        c.color = b.readInt();
        c.invMarginX = b.readSignedShort(); c.invMarginY = b.readSignedShort();
        b.readUnsignedByte();
        c.ops = [];
        for (let i = 0; i < 5; i++) c.ops[i] = jagString(b);
    }
    if (c.type === "unknown8") c.text = jagString(b);
    if (c.buttonType === 2 || c.type === "inventory") { jagString(b); jagString(b); b.readUnsignedShort(); }
    if (c.buttonType === 1 || c.buttonType === 4 || c.buttonType === 5 || c.buttonType === 6) jagString(b);
}

function if3Args(b: ByteBuffer): void {
    const n = b.readUnsignedByte();
    for (let i = 0; i < n; i++) { const t = b.readUnsignedByte(); if (t === 0) b.readInt(); else if (t === 1) jagString(b); }
}
function if3Triggers(b: ByteBuffer): void {
    const n = b.readUnsignedByte();
    for (let i = 0; i < n; i++) b.readInt();
}

function decodeIf3(c: IfComponent, b: ByteBuffer): void {
    b.readUnsignedByte();
    c.version = 3;
    let type = b.readUnsignedByte();
    if ((type & 0x80) !== 0) { type &= 0x7f; jagString(b); }
    const wide = (type & WIDE_MODELS) !== 0;
    c.type = COMPONENT_TYPES[type & ~WIDE_MODELS] ?? "unknown";
    c.clientCode = b.readUnsignedShort();
    c.x = b.readSignedShort();
    c.y = b.readSignedShort();
    c.w = b.readUnsignedShort();
    c.h = b.readUnsignedShort();
    c.dynW = b.readByte();
    c.dynH = b.readByte();
    c.yMode = b.readByte();
    c.xMode = b.readByte();
    const over = b.readUnsignedShort();
    c.parent = over === 65535 ? -1 : over;
    c.hidden = b.readUnsignedByte() === 1;
    switch (c.type) {
        case "layer": c.scrollMaxH = b.readUnsignedShort(); c.scrollMaxV = b.readUnsignedShort(); b.readUnsignedByte(); break;
        case "sprite": {
            c.spriteId = b.readInt(); b.readUnsignedShort();
            const flags = b.readUnsignedByte(); c.spriteTiling = (flags & 1) !== 0;
            c.alpha = b.readUnsignedByte(); b.readUnsignedByte(); b.readInt(); b.readUnsignedByte(); b.readUnsignedByte();
            break;
        }
        case "model": {
            const m = wide ? b.readInt() : b.readUnsignedShort(); c.modelId = !wide && m === 65535 ? -1 : m;
            b.readSignedShort(); b.readSignedShort(); b.readUnsignedShort(); b.readUnsignedShort(); b.readUnsignedShort(); b.readUnsignedShort(); b.readUnsignedShort();
            b.readUnsignedByte(); b.readUnsignedShort(); b.readUnsignedShort(); b.readUnsignedByte();
            if (c.dynW !== 0) b.readUnsignedShort();
            if (c.dynH !== 0) b.readUnsignedShort();
            break;
        }
        case "text": {
            const font = b.readUnsignedShort(); c.font = font === 65535 ? -1 : font;
            c.text = jagString(b); b.readUnsignedByte();
            c.halign = b.readUnsignedByte(); c.valign = b.readUnsignedByte(); c.shadowed = b.readUnsignedByte() === 1; c.color = b.readInt();
            break;
        }
        case "rect": c.color = b.readInt(); c.filled = b.readUnsignedByte() === 1; c.alpha = b.readUnsignedByte(); break;
        case "line": b.readUnsignedByte(); c.color = b.readInt(); b.readUnsignedByte(); break;
    }
    const flags = b.readUnsignedMedium();
    let n = b.readUnsignedByte();
    if (n !== 0) {
        while (n !== 0) { n = b.readUnsignedByte() | (n << 8); n &= 0xfff; b.readByte(); b.readByte(); n = b.readUnsignedByte(); }
    }
    jagString(b);
    const ops = b.readUnsignedByte();
    const opCount = ops & 0xf;
    if (opCount > 0) { c.ops = []; for (let i = 0; i < opCount; i++) c.ops.push(jagString(b)); }
    const extra = ops >> 4;
    if (extra > 0) { b.readUnsignedByte(); b.readUnsignedShort(); }
    if (extra > 1) { b.readUnsignedByte(); b.readUnsignedShort(); }
    b.readUnsignedByte(); b.readUnsignedByte(); b.readUnsignedByte();
    jagString(b);
    if (((flags >> 11) & 0x7f) !== 0) { b.readUnsignedShort(); b.readUnsignedShort(); b.readUnsignedShort(); }
    for (let i = 0; i < 20; i++) if3Args(b);
    for (let i = 0; i < 5; i++) if3Triggers(b);
}

/** Every component of interface `id`, in child order. */
export function decodeInterface(index: CacheIndex, id: number): IfComponent[] {
    const out: IfComponent[] = [];
    const fileIds = index.getFileIds(id);
    if (!fileIds) return out;
    const count = index.getFileCount(id);
    for (let child = 0; child < count; child++) {
        const c = blank(id, child) as IfComponent & { raw?: string; error?: string };
        let file: { data: Int8Array } | undefined;
        try {
            file = index.getFile(id, child) as { data: Int8Array } | undefined;
            if (file && file.data.length) {
                const b = new ByteBuffer(file.data);
                if (file.data[0] === -1) decodeIf3(c, b);
                else decodeIf1(c, b);
            }
        } catch (e) {
            c.type = "broken";
            c.error = String(e);
        }
        // the first bytes, to check a decode against the format by hand
        if (file && file.data.length) c.raw = Array.from(file.data.subarray(0, 40), (v) => (v & 0xff).toString(16).padStart(2, "0")).join(" ");
        out.push(c);
    }
    return out;
}
