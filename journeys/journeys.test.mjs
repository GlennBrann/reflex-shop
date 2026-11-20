// Journey tests read like transcripts of a user session.
//
//   make test-journeys-ios headless (milliseconds, no simulator)
//   make ios-test-sim    against the app in the simulator
//
// Against the real app, every test shares ONE running app, so state carries over between
// tests. `make ios-test-sim` relaunches the app with `--reset-state` first, so a run always
// starts on the product list with an empty cart. Each test also returns the app to the
// product list when it's done.

import { test, after } from 'node:test';
import assert from 'node:assert/strict';
import { Reflex } from './reflex.mjs';

const sessions = [];
after(() => sessions.forEach((s) => s.close()));
async function launch(opts) {
  const app = await Reflex.launch(opts);
  sessions.push(app);
  return app;
}

test('a shopper buys two of the first product', async () => {
  const app = await launch();

  const list = await app.precondition('ProductList', (s) => !s.isLoading && s.rows.length > 0);
  const first = list.state.rows[0];

  await app.do('selectProduct', { id: first.id }, (_, n) => n.screen === 'ProductDetail');
  await app.do('increment', undefined, (s) => s.quantity === 2);
  await app.do('addToCart', undefined, (s) => s.confirmation === `Added 2 × ${first.title} to cart`);

  await app.do('selectTab', { tab: 'cart' }, (_, n) => n.screen === 'Cart');
  const cart = await app.precondition('Cart', (s) => s.itemCount === 2);
  assert.equal(cart.state.lines[0].title, first.title);

  await app.do('checkout', undefined, (s) => s.orderConfirmation?.startsWith('Order placed'));
  await app.precondition('Cart', (s) => s.itemCount === 0);

  // leave the app where we found it
  await app.do('selectTab', { tab: 'products' });
  await app.do('goBack', undefined, (_, n) => n.screen === 'ProductList');
});

test('a deep link opens a product from the cart tab', async () => {
  const app = await launch();
  const list = await app.precondition('ProductList', (s) => !s.isLoading && s.rows.length > 0);
  const last = list.state.rows.at(-1);

  await app.do('selectTab', { tab: 'cart' }, (_, n) => n.screen === 'Cart');
  await app.do('openURL', { url: `reflexshop://product/${last.id}` },
    (s, n) => n.screen === 'ProductDetail' && s.productID === last.id);

  // leave the app where we found it
  await app.do('goBack', undefined, (_, n) => n.screen === 'ProductList');
});

test('the CLI refuses actions that are not on screen', async () => {
  const app = await launch();
  await app.precondition('ProductList');
  await assert.rejects(app.do('checkout'), /not available on ProductList/);
});

// Fixture-driven edge case: only meaningful headless, where we choose the services.
test('a network failure shows an error, and Retry recovers', { skip: !!process.env.REFLEX_PORT }, async () => {
  const app = await launch({ catalog: 'flaky' });
  await app.precondition('ProductList', (s) => typeof s.errorMessage === 'string');
  await app.do('retry', undefined, (s) => s.rows.length === 4 && s.errorMessage === undefined);
});
