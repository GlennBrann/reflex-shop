// A zero-dependency Reflex test SDK.
//
// Shopify's version is built on Bun's test runner; this one uses Node's built-in `node:test`
// so there's nothing to install. Same idea: speak the JSON line protocol, and give tests
// two verbs:
//
//   precondition(screen, check?)   wait until the focused screen is `screen` (and `check` passes)
//   do(action, input?, until?)     run an action, then wait until `until(screen)` passes
//
// Both POLL for a few seconds, then fail with the last state seen. No sleeps in tests.
//
// Transport is picked by env var, so ONE test file runs against either:
//   (default)          headless core:   ../ReflexKit/.build/debug/reflex --catalog <scenario>
//   REFLEX_PORT=9876   the running iOS app in the simulator (Debug build)

import { spawn } from 'node:child_process';
import { createConnection } from 'node:net';
import { createInterface } from 'node:readline';
import { fileURLToPath } from 'node:url';
import path from 'node:path';

const here = path.dirname(fileURLToPath(import.meta.url));
const BINARY = path.resolve(here, '../ios/ReflexKit/.build/debug/reflex');
const TIMEOUT_MS = 3000;

export class Reflex {
  static async launch({ catalog = 'standard' } = {}) {
    if (process.env.REFLEX_PORT) {
      const socket = await connectWhenReady(Number(process.env.REFLEX_PORT));
      return new Reflex(socket, socket, () => socket.end());
    }
    const child = spawn(BINARY, ['--catalog', catalog], { stdio: ['pipe', 'pipe', 'inherit'] });
    return new Reflex(child.stdout, child.stdin, () => child.kill());
  }

  constructor(readable, writable, close) {
    this.writable = writable;
    this.close = close;
    this.waiting = [];
    createInterface({ input: readable }).on('line', (line) => this.waiting.shift()?.(JSON.parse(line)));
  }

  /** Send one raw command line, resolve with the JSON response. */
  send(command) {
    return new Promise((resolve) => {
      this.waiting.push(resolve);
      this.writable.write(command + '\n');
    });
  }

  ls() {
    return this.send('ls');
  }

  async precondition(screen, check = () => true) {
    return this.#poll(`precondition(${screen})`, (s) => s.screen === screen && check(s.state, s));
  }

  async do(action, input, until = () => true) {
    const command = input === undefined ? `do ${action}` : `do ${action} ${JSON.stringify(input)}`;
    const result = await this.send(command);
    if (!result.ok) {
      throw new Error(`do ${action} failed: ${result.error}` +
        (result.available ? `\n  available: ${result.available.join(', ')}` : '') +
        (result.expected ? `\n  expected input: ${JSON.stringify(result.expected)}` : ''));
    }
    return this.#poll(`do(${action})`, (s) => until(s.state, s));
  }

  async #poll(label, predicate) {
    const deadline = Date.now() + TIMEOUT_MS;
    let last;
    while (Date.now() < deadline) {
      last = await this.ls();
      if (predicate(last)) return last;
      await new Promise((r) => setTimeout(r, 25));
    }
    throw new Error(`${label} timed out. Last screen: ${last?.screen}\n${JSON.stringify(last?.state, null, 2)}`);
  }
}

/**
 * Connect to the app's debug server, retrying while it starts up.
 * `make test-sim` relaunches the app just before the tests, so the first attempts can
 * land before the server is listening. Poll for the condition, never a fixed sleep.
 */
async function connectWhenReady(port, timeoutMs = 5000) {
  const deadline = Date.now() + timeoutMs;
  for (;;) {
    try {
      return await new Promise((resolve, reject) => {
        const socket = createConnection({ host: '127.0.0.1', port });
        socket.once('connect', () => resolve(socket)).once('error', reject);
      });
    } catch (error) {
      if (error.code !== 'ECONNREFUSED' || Date.now() >= deadline) {
        throw new Error(
          `Couldn't reach the app on 127.0.0.1:${port} (${error.code}).\n` +
          `  Is Reflex Shop running in the simulator, as a Debug build?\n` +
          `  Start it with ⌘R in Xcode or \`make run\`, or use \`make test-sim\`, which relaunches it for you.`
        );
      }
      await new Promise((r) => setTimeout(r, 100));
    }
  }
}
