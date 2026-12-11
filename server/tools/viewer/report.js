// The viewer's bar over a set's viewer (index.html): back to all sets, Report (the canvas as a PNG, a comment and the
// full view state, kept as a report by serve.py), and Looks right when the page was opened from a review entry
// (#...&review=<id>; &report=1 opens the report box at once). It reads the viewer's own globals: renderer, scene,
// camera, orbit, P and VIEWER.index.
(() => {
  const q = new URLSearchParams(location.hash.slice(1));
  const set = location.pathname.split('/').filter(Boolean)[0] || '';
  const review = q.get('review');
  const css = document.createElement('style');
  css.textContent = `
    #labbar { position: absolute; top: 8px; left: 8px; right: 8px; display: flex; gap: 6px; align-items: center; pointer-events: none; }
    #labbar > * { pointer-events: auto; width: auto; margin: 0; }
    #labbar a { color: var(--text); background: #1f1d19cc; border: 1px solid var(--line); border-radius: 4px; padding: 6px 10px; text-decoration: none; }
    #labbar .gap { flex: 1; pointer-events: none; }
    #labbar button { background: #1f1d19cc; padding: 6px 12px; }
    #labbar button.ok { border-color: #6a8f4e; }
    #labmsg { color: var(--accent); font-size: 12px; background: #1f1d19cc; padding: 4px 8px; border-radius: 4px; }
    #labbox { position: absolute; top: 48px; right: 8px; width: min(340px, calc(100% - 16px)); background: var(--panel);
      border: 1px solid var(--line); border-radius: 6px; padding: 10px; display: none; }
    #labbox textarea { width: 100%; height: 90px; background: #1f1d19; color: var(--text); border: 1px solid var(--line);
      border-radius: 4px; font: inherit; padding: 6px; }
    #labbox img { width: 100%; border-radius: 4px; margin: 6px 0; }`;
  document.head.appendChild(css);
  const bar = document.createElement('div'); bar.id = 'labbar';
  bar.innerHTML = `<a href="../">All sets</a><span class="gap"></span><span id="labmsg" hidden></span>` +
    (review ? '<button class="ok" id="labok">Looks right</button>' : '') + '<button id="labreport">Report</button>';
  const box = document.createElement('div'); box.id = 'labbox';
  box.innerHTML = `<div class="note">What looks wrong? (optional)</div><textarea id="labtext"></textarea>
    <img id="labshot" alt=""><div class="row"><button id="labcancel">Cancel</button><button id="labsend">File it</button></div>`;
  stage.appendChild(bar); stage.appendChild(box);
  const say = t => { const m = document.getElementById('labmsg'); m.hidden = false; m.innerHTML = t; };
  const r1 = x => Math.round(x * 10) / 10;

  // what is on screen, and a link that opens the viewer exactly so
  function state() {
    const o = VIEWER.index.outfits.find(o => o.name === $('outfit').value) || {};
    const it = P.item ? VIEWER.index.items.find(i => i.id === P.item) : null;
    return { set, setTitle: VIEWER.index.title || set, outfit: o.name, label: it ? it.name : o.label,
      anim: P.item ? null : $('anim').value, seq: P.item ? null : P.anim && P.anim.seqid, item: P.item || null,
      frame: P.item ? null : P.step, yaw: r1(orbit.yaw), pitch: r1(orbit.pitch), dist: r1(orbit.dist),
      tx: r1(orbit.target.x), ty: r1(orbit.target.y), tz: r1(orbit.target.z) };
  }
  function link(s) {
    const h = new URLSearchParams();
    for (const k of ['outfit', 'anim', 'item', 'frame', 'yaw', 'pitch', 'dist', 'tx', 'ty', 'tz']) if (s[k] !== null && s[k] !== undefined) h.set(k, s[k]);
    return `${location.origin}/${set}/#${h}`;
  }
  let shot = null;
  function open() {
    P.playing = false; $('play').textContent = 'Play';
    renderer.render(scene, camera); shot = renderer.domElement.toDataURL('image/png');  // same task as the render: no preserved buffer needed
    document.getElementById('labshot').src = shot; box.style.display = 'block'; document.getElementById('labtext').focus();
  }
  document.getElementById('labreport').onclick = open;
  document.getElementById('labcancel').onclick = () => { box.style.display = 'none'; };
  document.getElementById('labsend').onclick = async () => {
    const s = state(), send = document.getElementById('labsend');
    send.disabled = true; send.textContent = 'Filing...';
    try {
      const r = await fetch('/api/report', { method: 'POST', headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ png: shot, comment: document.getElementById('labtext').value, state: s, link: link(s), review }) });
      const a = await r.json();
      if (!r.ok) throw new Error(a.error || r.status);
      box.style.display = 'none'; document.getElementById('labtext').value = '';
      say(`Kept as ${a.id}: just bugs inbox`);
    } catch (e) { say('Did not file: ' + e.message); }
    send.disabled = false; send.textContent = 'File it';
  };
  if (review) document.getElementById('labok').onclick = async () => {
    const r = await fetch('/api/marks', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ id: review, state: 'ok' }) });
    say(r.ok ? 'Marked: looks right' : 'Not marked (' + r.status + ')');
  };
  if (q.get('report') === '1') setTimeout(open, 1500);  // once the model is in
})();
