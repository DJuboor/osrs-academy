// The page's timers while its tab is not seen (page.js).
onmessage = (e) => setTimeout(() => postMessage(e.data[0]), e.data[1]);
