// SPDX-License-Identifier: MIT
// Chops trees where the character stands, banks the logs at the nearest bank and walks back.
// Keep it beside bot.mjs. node woodcutter.mjs "Robin@express" 2 (two full packs)
import { connect } from './bot.mjs';

const [character, packs = '1'] = process.argv.slice(2);
if (!character) throw Error('Usage: node woodcutter.mjs "Robin@express" 2');
const tool = await connect();
const call = (name, args) => tool(name, { ...args, character });

// One travel_to walks for 40 seconds at most: in_progress and in_danger both mean call again.
async function travel(to) {
    for (;;) {
        const trip = await call('travel_to', { x: to.x, y: to.y, z: to.z });
        if (trip.result === 'arrived') return;
        if (!['in_progress', 'in_danger'].includes(trip.result)) throw Error(`${trip.result}: ${trip.reason}`);
    }
}

await call('login');
const { x, y, z } = await call('observe');
for (let pack = 1; pack <= Number(packs); pack++) {
    while ((await call('observe', { kinds: [] })).freeSlots > 0) {
        await call('interact', { target: 'Tree', option: 'Chop down' });
    }
    const { nearest } = await call('find', { name: 'Bank booth', option: 'Open' });
    await travel(nearest.find(booth => booth.reachable));
    const { deposited } = await call('bank_deposit', { item: 'Logs', amount: 28 });
    console.log('Pack', pack, 'banked:', deposited);
    await travel({ x, y, z });
}
await call('logout');
