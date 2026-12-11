// academy: a world serves this page's data only with its host's operator token (data/academy/operator.token). The page asks
// for the token once and keeps it as a cookie, so every request it makes carries it: its fetches, the two event
// streams and the renderer's workers. A world its config runs open (agent_http_open) asks for nothing.
(async () => {
    let a;
    try { a = await (await fetch('/api/access')).json(); } catch { return; } // a world from before the token
    if (!a.enforced || a.operator) return;
    const had = document.cookie.split('; ').some(c => c.startsWith('academy_token=') || c.startsWith('lab_token='));  // lab_token: its older name, which the world still takes
    const t = prompt(had ? 'That operator token was not accepted. This world\'s operator token:' : 'This world\'s operator token:');
    if (!t || !t.trim()) return;
    document.cookie = `academy_token=${encodeURIComponent(t.trim())}; path=/; max-age=31536000; SameSite=Strict${location.protocol === 'https:' ? '; Secure' : ''}`;
    location.reload();
})();
