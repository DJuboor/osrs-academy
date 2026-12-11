// academy: how the page runs in the browser that has it open, for finding what makes it slow there (POST /api/client-log,
// kept in data/logs/live/client.jsonl). Every 10 s a batch: tab switches (click to content shown, ms), input delay (how
// late a pointer event reached the page), the main thread's stalls (a 100 ms timer's lateness), frames per second,
// errors, and what the page holds (tiles, rail lines, tab age). Nothing about who uses it beyond the browser's name.
(() => {
const T0 = performance.now();
let nav = [], inputs = [], stalls = [], errs = [], frames = 0, worstLag = 0, lagSum = 0, lagN = 0;
const view = () => [...document.querySelectorAll('.view')].find(v => !v.hidden)?.dataset.view || '?';

// a tab switch: from the hash changing to the new view showing something
addEventListener('hashchange', () => {
    const start = performance.now(), want = location.hash.replace(/^#/, '').split(/[/?]/)[0] || 'live';
    const sec = document.querySelector(`.view[data-view="${want}"]`);
    const check = () => {
        const t = performance.now() - start;
        if (sec && !sec.hidden && (sec.innerText || '').length > 80) { nav.push([want, Math.round(t)]); return; }
        if (t > 30000) { nav.push([want, -1]); return; }
        setTimeout(check, 30);
    };
    check();
});
// how late input reaches the page: the event's own time against when the page handles it
for (const type of ['pointerdown', 'click']) addEventListener(type, e => {
    const late = performance.now() - e.timeStamp;
    if (late > 16) inputs.push([type, Math.round(late), e.target?.closest?.('a')?.getAttribute('href') || e.target?.tagName || '']);
}, true);
// the main thread's stalls
let last = performance.now();
setInterval(() => {
    const n = performance.now(), lag = n - last - 100;
    last = n;
    if (lag > 0) { lagSum += lag; lagN++; worstLag = Math.max(worstLag, lag); }
    if (lag > 150) stalls.push([Math.round(lag), view()]);
}, 100);
const raf = () => { frames++; requestAnimationFrame(raf); };
requestAnimationFrame(raf);
addEventListener('error', e => errs.push(String(e.message).slice(0, 200) + ' @' + String(e.filename || '').split('/').pop() + ':' + e.lineno));
addEventListener('unhandledrejection', e => errs.push('rejection: ' + String(e.reason?.message || e.reason).slice(0, 200)));

let sent = performance.now();
setInterval(() => {
    const now = performance.now(), secs = (now - sent) / 1000;
    const row = {
        at: Date.now(), ua: navigator.userAgent.replace(/.*(Safari|Chrome|Firefox)\/([\d.]+).*/, '$1 $2'), view: view(),
        ageS: Math.round((now - T0) / 1000), dpr: devicePixelRatio, w: innerWidth, h: innerHeight, hidden: document.hidden,
        fps: Math.round(frames / secs), lagAvgMs: lagN ? Math.round(lagSum / lagN) : 0, lagWorstMs: Math.round(worstLag),
        nav, inputs: inputs.slice(0, 20), stalls: stalls.slice(0, 20), errs: errs.slice(0, 10),
        tiles: document.querySelectorAll('#grid .tile').length, rail: document.querySelectorAll('#raillist li').length,
        dom: document.getElementsByTagName('*').length, resources: performance.getEntriesByType('resource').length,
    };
    nav = []; inputs = []; stalls = []; errs = []; frames = 0; worstLag = 0; lagSum = 0; lagN = 0; sent = now;
    try { navigator.sendBeacon('/api/client-log', JSON.stringify(row)); } catch { /* the log is best effort */ }
    // the resource timing buffer fills after 150 entries and then records nothing: keep it empty between batches
    try { performance.clearResourceTimings(); } catch { /* older browsers */ }
}, 10000);
})();
