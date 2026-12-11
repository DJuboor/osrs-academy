// A table of class "sortable" sorts by a column when its heading is clicked; again reverses. Numbers sort as numbers
// ("12,500", "−130"), the rest as text, blanks and dashes last.
document.querySelectorAll("table.sortable").forEach(t => {
  [...t.rows[0].cells].forEach((th, i) => {
    th.style.cursor = "pointer";
    th.title = "Sort";
    th.addEventListener("click", () => {
      const key = r => {
        const s = r.cells[i].textContent.trim(), n = parseFloat(s.replace(/,/g, "").replace("−", "-"));
        return isNaN(n) ? s.toLowerCase() : n;
      };
      const dir = th.dataset.dir = th.dataset.dir === "1" ? "-1" : "1";
      const rows = [...t.rows].slice(1).map(r => [key(r), r]);
      rows.sort(([a], [b]) => {
        const blank = x => x === "" || x === "—" || x === "no limit";
        if (blank(a) || blank(b)) return blank(a) - blank(b);
        if (typeof a !== typeof b) return typeof a === "number" ? -1 : 1;
        return (a < b ? -1 : a > b ? 1 : 0) * dir;
      });
      rows.forEach(([, r]) => r.parentNode.appendChild(r));
    });
  });
});
