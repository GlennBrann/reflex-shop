// The contract script: raw command lines, grouped by fixture scenario.
//
// contract.test.mjs feeds each list to BOTH headless CLIs and requires identical answers.
// It's designed to touch every screen, every action (own and lent), every input schema,
// every error shape, `tree`, `help` and the JSON-command form. If you add an action or a
// state field, add a line here that reaches it.

const increments = Array.from({ length: 10 }, () => 'do increment'); // walks quantity to the max

export const scenarios = {
  standard: [
    // Commands and their error shapes
    'help',
    'ls',
    'tree',
    'nonsense',
    'do',
    '{oops',
    '{"cmd":"do"}',
    '{"cmd":"ls"}',
    'do checkout',                        // not on this screen → refused with `available`
    'do selectProduct {"oops":1}',        // malformed input → `expected` schema
    'do selectProduct {"id":"nope"}',     // valid input, unknown product → no-op
    // Product detail
    'do selectProduct {"id":"tee"}',
    'do decrement',                       // already at 1 → canDecrement stays false
    ...increments,                        // to 10 → canIncrement false
    'do addToCart',                       // "Added 10 × Reflex Tee to cart"
    'do goBack',                          // lent by ProductsStack
    'do selectProduct {"id":"mug"}',
    'do addToCart',
    // Deep links and tabs
    'do openURL {"url":"https://x"}',     // rejected while decoding
    'do openURL {"url":"reflexshop://cart"}',
    'tree',                               // the Cart branch of the tree
    'do remove {"productID":"tee"}',
    'do checkout',                        // "Order placed — $14.00"
    'do checkout',                        // empty cart → no-op
    'do selectTab {"tab":"nope"}',        // invalid enum value → `expected`
    'do openURL {"url":"reflexshop://product/cap"}',
    '{"cmd":"do","action":"goBack"}',     // JSON-command form of `do`
  ],
  empty: ['ls', 'do retry', 'ls'],
  flaky: ['ls', 'do retry', 'ls'],
  failing: ['ls', 'do retry', 'ls'],
};
