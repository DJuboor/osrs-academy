// academy: a cache read archive by archive from the serving origin, for the website's map: a visitor downloads the
// reference tables and the config indices once (the boot bundle) and then only the archives of the squares and looks
// it draws, each URL immutable (the cache's version is in its name). The server answers a list of archives as one
// bundle: per archive its index (u8), archive id (u32), length (u32) and container bytes; an archive it lacks has length 0.
//
// A read of an archive not fetched yet is fetched there and then with a synchronous request (allowed in the workers;
// on the main thread as text, the only way a synchronous request returns bytes there). Callers that know what they
// will read fetch it first in one bundle (prefetch). Inside deferring(), a missing archive is not fetched but noted and
// the read fails: a dry run that lists what a build would read.
import { ApiType } from "../ApiType";
import { CacheStore } from "./CacheStore";

/** Kept archives past this many bytes drop the oldest fetched outside the boot bundle (the HTTP cache keeps them). */
const KEEP_BYTES = 96 << 20;
/** Archives a bundle request names at most (the URL stays a few KB). */
const PER_REQUEST = 400;

const key = (index: number, archive: number) => index * 0x1000000 + archive;

function getSync(url: string): ArrayBuffer {
    const x = new XMLHttpRequest();
    x.open("GET", url, false);
    const inPage = typeof document !== "undefined";
    if (inPage) x.overrideMimeType("text/plain; charset=x-user-defined");
    else x.responseType = "arraybuffer";
    x.send();
    if (x.status !== 200) throw new Error(`${url}: ${x.status}`);
    if (!inPage) return x.response as ArrayBuffer;
    const s = x.responseText;
    const u = new Uint8Array(s.length);
    for (let i = 0; i < s.length; i++) u[i] = s.charCodeAt(i) & 0xff;
    return u.buffer;
}

export class RemoteStore implements CacheStore<ApiType.SYNC> {
    /** The store of this thread (the page's, or a worker's), once one is made. */
    static active: RemoteStore | undefined;

    private have = new Map<number, Int8Array>();
    private boot = new Set<number>();
    private bytes = 0;
    private dry = false;
    private noted = new Set<number>();
    /** Bytes and requests fetched so far (the page reports them). */
    fetched = { bytes: 0, requests: 0 };

    constructor(readonly base: string) {
        RemoteStore.active = this;
    }

    /** The bundle's archives into the store; [boot]: kept for good. */
    add(bundle: ArrayBuffer, boot = false): void {
        const v = new DataView(bundle);
        for (let o = 0; o + 9 <= bundle.byteLength; ) {
            const i = v.getUint8(o), a = v.getUint32(o + 1), n = v.getUint32(o + 5);
            const k = key(i, a);
            if (!this.have.has(k)) {
                this.have.set(k, new Int8Array(bundle.slice(o + 9, o + 9 + n)));
                this.bytes += n;
                if (boot) this.boot.add(k);
            }
            o += 9 + n;
        }
        if (this.bytes > KEEP_BYTES) {
            for (const [k, d] of this.have) {
                if (this.bytes < (KEEP_BYTES * 2) / 3) break;
                if (this.boot.has(k)) continue;
                this.have.delete(k);
                this.bytes -= d.byteLength;
            }
        }
    }

    /** Whether the archive is here and not empty. */
    has(index: number, archive: number): boolean {
        return !!this.have.get(key(index, archive))?.byteLength;
    }

    private url(keys: number[]): string {
        return this.base + "a?k=" + keys.map((k) => `${Math.floor(k / 0x1000000)}.${k % 0x1000000}`).join(",");
    }

    read(index: number, archive: number): Int8Array {
        const k = key(index, archive);
        let d = this.have.get(k);
        if (!d) {
            if (this.dry) {
                this.noted.add(k);
                throw new Error(`academy: archive ${index}.${archive} not fetched yet`);
            }
            const b = getSync(this.url([k]));
            this.fetched.bytes += b.byteLength;
            this.fetched.requests++;
            this.add(b);
            d = this.have.get(k);
        }
        if (!d || d.byteLength === 0) throw new Error(`Archive ${index}.${archive} not found`);
        return d;
    }

    /** Fetches what of [keys] ([index, archive]) is not here, in as few requests as fit. */
    async prefetch(keys: Iterable<number>): Promise<void> {
        const want = [...new Set(keys)].filter((k) => !this.have.has(k)).sort((a, b) => a - b);
        const parts: Promise<void>[] = [];
        for (let i = 0; i < want.length; i += PER_REQUEST) {
            const url = this.url(want.slice(i, i + PER_REQUEST));
            parts.push(
                fetch(url).then(async (r) => {
                    if (!r.ok) throw new Error(`${url}: ${r.status}`);
                    const b = await r.arrayBuffer();
                    this.fetched.bytes += b.byteLength;
                    this.fetched.requests++;
                    this.add(b);
                }),
            );
        }
        await Promise.all(parts);
    }

    /** Runs [fn] without fetching: what it would read and the store lacks is returned (and [fn]'s own result or
     *  failure is of no account). */
    deferring(fn: () => unknown): number[] {
        this.dry = true;
        this.noted.clear();
        try {
            fn();
        } catch (e) {
            // a dry run fails wherever an archive was missing; what it noted up to there is the answer
        } finally {
            this.dry = false;
        }
        return [...this.noted];
    }

    get isDry(): boolean {
        return this.dry;
    }

    static key = key;
}
