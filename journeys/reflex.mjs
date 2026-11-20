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
// Two environment variables pick what ONE test file runs against:
//
//   REFLEX_PLATFORM=ios|android   which platform's core (default ios)
//   REFLEX_PORT=<port>            unset: spawn that platform's headless CLI with fixtures
//                                 set:   connect to that platform's running real build
//                                        (iOS simulator 9876, Android emulator 9877)

import { spawn } from 'node:child_process';
import { existsSync } from 'node:fs';
import { createConnection } from 'node:net';
import { createInterface } from 'node:readline';
import { fileURLToPath } from 'node:url';
import path from 'node:path';

const here = path.dirname(fileURLToPath(import.meta.url));
const TIMEOUT_MS = 3000;

/** Each platform's headless CLI, relative to this folder. */
export const BINARIES = {
  ios: '../ios/ReflexKit/.build/debug/reflex',
  android: '../android/cli/build/install/reflex/bin/reflex',
};

/** How to build each platform's CLI, for "missing binary" messages. */
export const BUILD_HINTS = {
  ios: 'make ios-cli-build',
  android: 'make android-cli',
};

export const PLATFORM = process.env.REFLEX_PLATFORM ?? 'ios';

// The Android CLI is a JVM program. If JAVA_HOME isn't set (there may be no system Java),
// fall back to the Java bundled with Android Studio.
const STUDIO_JAVA = '/Applications/Android Studio.app/Contents/jbr/Contents/Home';
const CLI_ENV = { ...process.env };
if (!CLI_ENV.JAVA_HOME && existsSync(STUDIO_JAVA)) CLI_ENV.JAVA_HOME = STUDIO_JAVA;

export function binaryPath(platform) {
  const relative = BINARIES[platform];
  if (!relative) throw new Error(`Unknown REFLEX_PLATFORM '${platform}'. Use one of: ${Object.keys(BINARIES).join(', ')}`);
  return path.resolve(here, relative);
}

export function hasBinary(platform) {
  return existsSync(binaryPath(platform));
}

export class Reflex {
  static async launch({ catalog = 'standard', platform = PLATFORM } = {}) {
    if (process.env.REFLEX_PORT) {
      const socket = await connectWhenReady(Number(process.env.REFLEX_PORT));
      return new Reflex(socket, socket, () => socket.end());
    }
    if (!hasBinary(platform)) {
      throw new Error(`No ${platform} CLI at ${binaryPath(platform)}. Build it first: ${BUILD_HINTS[platform]}`);
    }
    const child = spawn(binaryPath(platform), ['--catalog', catalog], { stdio: ['pipe', 'pipe', 'inherit'], env: CLI_ENV });
    return new Reflex(child.stdout, child.stdin, () => child.kill());
  }

  constructor(readable, writable, close) {
    this.writable = writable;
    this.close = close;
    this.waiting = [];
    this.closed = false;
    const lines = createInterface({ input: readable });
    lines.on('line', (line) => {
      const next = this.waiting.shift();
      if (!next) return;
      try {
        next.resolve(JSON.parse(line));
      } catch {
        next.reject(new Error(`Not a JSON response: ${line}`));
      }
    });
    // If the CLI exits or the app drops the connection, fail every waiting command now
    // instead of hanging the test run forever.
    lines.on('close', () => {
      this.closed = true;
      for (const next of this.waiting.splice(0)) next.reject(new Error('The CLI or app closed the connection without answering.'));
    });
  }

  /** Send one raw command line, resolve with the JSON response. */
  send(command) {
    if (this.closed) return Promise.reject(new Error('The CLI or app closed the connection without answering.'));
    return new Promise((resolve, reject) => {
      this.waiting.push({ resolve, reject });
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
 *
 * `make ios-test-sim` / `make android-test-emulator` relaunch the app just before the tests,
 * so the first attempts can land before the server is listening. "Connected" isn't enough:
 * through `adb forward` the host port ALWAYS accepts, and adb drops the connection if the
 * app isn't listening yet. So a connection only counts once the app has ANSWERED a probe
 * (`help`). Poll for that condition; never a fixed sleep.
 */
// How long to wait for a real build to answer. Generous on purpose: right after an install,
// `adb shell am start -W` returns before the app is up, and the first cold start (Android
// optimising the new code) measured 3-6 s. Waiting costs nothing when the app is ready; it
// only delays the error message when it genuinely isn't running.
const CONNECT_TIMEOUT_MS = 20_000;

async function connectWhenReady(port, timeoutMs = CONNECT_TIMEOUT_MS) {
  const deadline = Date.now() + timeoutMs;
  let lastProblem = 'no answer';
  while (Date.now() < deadline) {
    const socket = await tryConnect(port).catch((error) => {
      lastProblem = error.code ?? error.message;
      return null;
    });
    if (socket) {
      if (await answers(socket)) return socket;
      lastProblem = 'connection dropped before the app answered';
      socket.destroy();
    }
    await new Promise((r) => setTimeout(r, 100));
  }
  throw new Error(
    `Couldn't reach the app on 127.0.0.1:${port} (${lastProblem}).\n` +
    `  Is Reflex Shop running as a Debug build?\n` +
    `  iOS: make ios-run, or make ios-test-sim (relaunches it).  Android: make android-run, or make android-test-emulator.`
  );
}

function tryConnect(port) {
  return new Promise((resolve, reject) => {
    const socket = createConnection({ host: '127.0.0.1', port });
    socket.once('connect', () => resolve(socket)).once('error', reject);
  });
}

/** Sends `help` and resolves true once a full reply line arrives, false if the socket closes. */
function answers(socket, timeoutMs = 1000) {
  return new Promise((resolve) => {
    let buffered = '';
    const finish = (ok) => {
      clearTimeout(timer);
      socket.off('data', onData).off('close', onClose).off('error', onClose);
      socket.pause(); // hand the socket over to Reflex's line reader without losing data
      resolve(ok);
    };
    const onData = (chunk) => {
      buffered += chunk.toString('utf8');
      if (buffered.includes('\n')) finish(true);
    };
    const onClose = () => finish(false);
    const timer = setTimeout(() => finish(false), timeoutMs);
    socket.on('data', onData).once('close', onClose).once('error', onClose);
    socket.write('help\n');
  });
}

/**
 * Run a fixed list of raw command lines through a FRESH headless CLI of one platform and
 * return the parsed responses, one per command. Always headless (ignores REFLEX_PORT),
 * because the contract test compares two cores built from the same fixtures.
 */
export async function runScript(platform, scenario, commands) {
  const child = spawn(binaryPath(platform), ['--catalog', scenario], { stdio: ['pipe', 'pipe', 'inherit'], env: CLI_ENV });
  const app = new Reflex(child.stdout, child.stdin, () => child.kill());
  try {
    const responses = [];
    for (const command of commands) responses.push(await app.send(command));
    return responses;
  } finally {
    app.close();
  }
}
