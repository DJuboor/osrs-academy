// The Prices page (/prices): asks /prices/api, the world's price service through the wiki, for the form's query and
// shows a page of rows; the categories come from /prices/api/categories. The page's ?world= goes with every request.
(() => {
  const form = document.getElementById("prices"), status = document.getElementById("prices-status");
  const table = document.getElementById("prices-table"), pages = document.getElementById("prices-pages");
  const here = new URLSearchParams(location.search), world = here.get("world");
  const LIMIT = 50;
  let offset = 0;

  const api = (path, params) => {
    if (world) params.set("world", world);
    return fetch(`${path}?${params}`).then(r => r.json().then(d => {
      if (!r.ok) throw new Error(d.error || `HTTP ${r.status}`);
      return d;
    }));
  };
  const coins = v => v === null || v === undefined ? "—" : Number(v).toLocaleString("en-US");
  const cell = (tr, text) => { const td = tr.insertCell(); td.textContent = text; return td; };

  api("/prices/api/categories", new URLSearchParams()).then(d => {
    for (const c of Array.isArray(d.categories) ? d.categories : []) {
      const o = new Option(`${c.name} (${c.count})`, c.name);
      form.category.add(o);
    }
  }).catch(() => {});

  const load = () => {
    const params = new URLSearchParams();
    for (const k of ["q", "category", "sort", "order"]) if (form[k].value) params.set(k, form[k].value.trim());
    params.set("limit", LIMIT);
    params.set("offset", offset);
    status.textContent = "Loading…";
    api("/prices/api", params).then(d => {
      const items = d.items || [], total = d.total ?? items.length;
      const body = table.tBodies[0];
      body.replaceChildren();
      for (const i of items) {
        const tr = body.insertRow(), name = tr.insertCell();
        if (i.url) {
          const a = document.createElement("a");
          a.href = world ? `${i.url}?world=${world}` : i.url;
          a.textContent = i.name;
          name.append(a);
        } else name.textContent = i.name;
        if (i.batch) name.append(" ", Object.assign(document.createElement("span"), {className: "pill quiet", textContent: "batched"}));
        cell(tr, coins(i.guide));
        cell(tr, coins(i.botSell));
        cell(tr, i.botBuy ? coins(i.botBuy) : "—");
        cell(tr, coins(i.highAlch));
      }
      table.hidden = !items.length;
      status.textContent = items.length ? `${total.toLocaleString("en-US")} items` : "No items match.";
      pages.hidden = total <= LIMIT;
      pages.querySelector("span").textContent = `${offset + 1}–${offset + items.length} of ${total.toLocaleString("en-US")}`;
      pages.querySelector('[data-step="-1"]').disabled = offset === 0;
      pages.querySelector('[data-step="1"]').disabled = offset + items.length >= total;
    }).catch(e => {
      table.hidden = pages.hidden = true;
      status.textContent = e.message.startsWith("Prices for") ? e.message : `Prices for world ${world || 6} are unavailable right now`;
    });
  };

  form.addEventListener("submit", e => { e.preventDefault(); offset = 0; load(); });
  form.addEventListener("change", e => { if (e.target.tagName === "SELECT") { offset = 0; load(); } });
  pages.addEventListener("click", e => {
    const step = Number(e.target.dataset.step || 0);
    if (step) { offset = Math.max(0, offset + step * LIMIT); load(); }
  });
  if (here.get("q")) form.q.value = here.get("q");
  load();
})();
