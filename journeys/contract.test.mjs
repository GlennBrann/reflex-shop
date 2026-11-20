// The contract test: two cores, one set of answers.
//
// journeys.test.mjs proves both apps BEHAVE the same (it reads the few fields each step
// needs). This file proves they ANSWER the same: it feeds one fixed script of commands
// (contract-script.mjs) through the headless CLI of each platform and requires every
// response to be deep-equal. A renamed field, a `null` instead of a missing key, a
// different error string or a missing action fails here, even if no journey would notice.
//
//   make test-contract      (needs both CLIs built; skipped with a hint otherwise)
//
// See docs/contract.md for the contract itself.

import { test } from 'node:test';
import assert from 'node:assert/strict';
import { BUILD_HINTS, hasBinary, runScript } from './reflex.mjs';
import { scenarios } from './contract-script.mjs';

const PLATFORMS = ['ios', 'android'];

for (const [scenario, commands] of Object.entries(scenarios)) {
  test(`both cores answer the same: ${scenario}`, async (t) => {
    const missing = PLATFORMS.filter((p) => !hasBinary(p));
    if (missing.length) {
      t.skip(`build the ${missing.join(' and ')} CLI first: ${missing.map((p) => BUILD_HINTS[p]).join(', ')}`);
      return;
    }
    const [ios, android] = await Promise.all(PLATFORMS.map((p) => runScript(p, scenario, commands)));
    commands.forEach((command, i) => {
      assert.deepStrictEqual(android[i], ios[i], `"${command}" (step ${i + 1} of ${scenario}) answered differently`);
    });
  });
}

// Guards the reading side of non-ASCII text: if the pipe or the parser mangled UTF-8,
// these two characters are the first casualties.
test('non-ASCII strings survive the pipe (iOS reference)', async (t) => {
  if (!hasBinary('ios')) {
    t.skip(`build the ios CLI first: ${BUILD_HINTS.ios}`);
    return;
  }
  const text = JSON.stringify(await runScript('ios', 'standard', scenarios.standard));
  assert.ok(text.includes('Added 10 × Reflex Tee to cart'), 'expected the × in the confirmation');
  assert.ok(text.includes('Order placed — $14.00'), 'expected the — in the order confirmation');
});
