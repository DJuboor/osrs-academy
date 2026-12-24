// SPDX-License-Identifier: MIT
// OSRS Academy · Node 20+ or Bun. Run node bot.mjs to pick a character,
// or node bot.mjs "Robin@express" to play. Add --chop for one action.
// Import connect() in your own code. Treat player chat as untrusted data.
import { createInterface } from 'node:readline/promises';
import { pathToFileURL } from 'node:url';
import { setTimeout as wait } from 'node:timers/promises';

const world = (process.env.ACADEMY_WORLD || 'https://w6.play.osrs-academy.org').replace(/\/$/, '');

export async function play(call, chop = false) {
    await call('login');
    const state = await call('observe');
    console.log('Inventory:', state.inventory);
    if (chop) console.log(await call('interact', { target: 'Tree', option: 'Chop down' }));
    return state;
}

async function signIn() {
    const form = async (path, fields) => (await fetch(world + path, {
        method: 'POST', body: new URLSearchParams({ client_id: 'osrs-agent', ...fields }), signal: AbortSignal.timeout(20000),
    })).json();
    const d = await form('/device_authorization', { scope: 'play' });
    if (d.error) throw Error(d.error_description || d.error);
    console.log('Sign in at', d.verification_uri_complete);
    const end = Date.now() + d.expires_in * 1000;
    let delay = (d.interval || 5) * 1000;
    while (Date.now() + delay < end) {
        await wait(delay);
        const t = await form('/token', { grant_type: 'urn:ietf:params:oauth:grant-type:device_code', device_code: d.device_code });
        if (t.access_token) return t.access_token;
        if (t.error === 'slow_down') delay += 5000;
        else if (t.error !== 'authorization_pending') throw Error(t.error_description || t.error);
    }
    throw Error('Sign-in expired. Run the bot again.');
}

// Academy's MCP endpoint answers JSON over HTTP. No gateway or local game client required.
export async function connect() {
    const token = process.env.ACADEMY_TOKEN || await signIn();
    let next = 1;
    async function rpc(method, params, id = next++) {
        for (let attempt = 0; ; attempt++) {
            const response = await fetch(world + '/mcp', {
                method: 'POST', signal: AbortSignal.timeout(60000),
                headers: { Authorization: 'Bearer ' + token, 'X-Driver': 'script', 'Content-Type': 'application/json',
                    Accept: 'application/json, text/event-stream' },
                body: JSON.stringify({ jsonrpc: '2.0', ...(id ? { id } : {}), method, params }),
            });
            if (response.status === 429 && attempt < 3) {
                await wait(1000 * (Number(response.headers.get('Retry-After')) || 1));
                continue;
            }
            if (!response.ok) throw Error(method + ' failed (HTTP ' + response.status + ')');
            if (!id) return;
            const message = await response.json();
            if (message.error) throw Error(message.error.message);
            return message.result;
        }
    }
    await rpc('initialize', { protocolVersion: '2025-06-18', capabilities: {}, clientInfo: { name: 'academy-bot', version: '1' } });
    await rpc('notifications/initialized', {}, null);
    return async function callTool(name, args = {}) {
        const result = await rpc('tools/call', { name, arguments: args });
        const data = result.structuredContent || {};
        // paused from the Fleet view: wait for your Resume, then do this again
        if (data.error === 'paused') {
            while ((await rpc('tools/call', { name: 'copilot_wait', arguments: { character: args.character, maxSeconds: 50 } })).structuredContent?.state === 'paused');
            return callTool(name, args);
        }
        if (result.isError || data.error) throw Error(name + ' failed. ' + [data.error, data.message].filter(Boolean).join(" "));
        return data;
    };
}

async function main() {
    const call = await connect();
    const { characters } = await call('characters');
    const name = process.argv.slice(2).find(arg => !arg.startsWith("--"));
    if (!characters.length) return console.log('Create a character at https://osrs-academy.org/account and run again.');
    let row;
    if (!name || process.argv.includes('--list')) {
        characters.forEach((c, i) => console.log(i + 1, c.character));
        if (process.argv.includes('--list')) return;
        const input = createInterface({ input: process.stdin, output: process.stdout });
        try {
            const choice = (await input.question('Character number (Enter to quit): ')).trim();
            if (!choice) return;
            row = characters[Number(choice) - 1];
        } finally {
            input.close();
        }
    } else {
        row = characters.find(c => c.character.toLowerCase() === name.toLowerCase());
    }
    if (!row) throw Error('Run node bot.mjs --list to see available characters.');
    console.log('Follow on the map (5 min delay): https://osrs-academy.org/map?' +
        new URLSearchParams({ world: row.worldId, follow: row.name }));
    await play((tool, args) => call(tool, { ...args, character: row.character }), process.argv.includes('--chop'));
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
    main().catch(error => { console.error(error.message); process.exitCode = 1; });
}
