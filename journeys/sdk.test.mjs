// Tests for the test SDK itself (reflex.mjs).

import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createServer } from 'node:net';
import { createInterface } from 'node:readline';

// Through `adb forward`, connecting to the host port ALWAYS succeeds (adb accepts it), and
// adb then drops the connection if the app isn't listening yet. So "connected" doesn't mean
// "ready": the SDK must keep trying until the app actually answers.
test('connecting waits until the app answers, not just until the port accepts', async () => {
  let dropped = 0;
  const server = createServer((socket) => {
    if (dropped < 3) {
      dropped++;
      socket.destroy(); // like adb forward before the app's server is up
      return;
    }
    createInterface({ input: socket }).on('line', (line) => {
      const reply = line.trim() === 'ls' ? { ok: true, screen: 'ProductList' } : { ok: true, commands: [] };
      socket.write(JSON.stringify(reply) + '\n');
    });
  });
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));

  process.env.REFLEX_PORT = String(server.address().port);
  try {
    const { Reflex } = await import('./reflex.mjs');
    const app = await Reflex.launch();
    const screen = await app.ls();
    assert.equal(screen.screen, 'ProductList');
    assert.equal(dropped, 3);
    app.close();
  } finally {
    delete process.env.REFLEX_PORT;
    server.close();
  }
});

// Right after `adb install`, `am start -W` returns before the app is up, and a cold start
// (Android optimising the new code) can take several seconds. The SDK must wait that out.
test('connecting waits for an app that takes several seconds to start', { timeout: 30_000 }, async () => {
  const startsAnsweringAt = Date.now() + 6000; // slower than the old 5 s budget
  const server = createServer((socket) => {
    if (Date.now() < startsAnsweringAt) {
      socket.destroy(); // like adb forward while the app is still starting
      return;
    }
    createInterface({ input: socket }).on('line', () => socket.write(JSON.stringify({ ok: true, screen: 'ProductList' }) + '\n'));
  });
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));

  process.env.REFLEX_PORT = String(server.address().port);
  try {
    const { Reflex } = await import('./reflex.mjs');
    const app = await Reflex.launch();
    assert.equal((await app.ls()).screen, 'ProductList');
    app.close();
  } finally {
    delete process.env.REFLEX_PORT;
    server.close();
  }
});
