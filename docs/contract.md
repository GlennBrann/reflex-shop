# The Reflex Shop contract

Both apps, iOS (Swift) and Android (Kotlin), answer this contract **exactly**. It's what
the shared journeys and the CLI see, so it's the one thing the two codebases must agree on.
Everything else (language, UI toolkit, storage) is each platform's own business.

Two tests enforce it:
- `journeys/journeys.test.mjs` checks the apps **behave** the same: one journey file runs
  against both.
- `journeys/contract.test.mjs` checks they **answer** the same: one script of commands
  runs through both headless CLIs, and every response must be identical.

The reference implementation is the Swift one in `ios/ReflexKit`. When in doubt, run the
command against `make cli PLATFORM=ios` and match it.

## Transport

- **Line protocol:** one command per line in, exactly one line of JSON out per command,
  encoded as UTF-8.
- **Headless:** the CLI reads stdin and writes stdout. stdout carries **only** protocol
  responses; diagnostics go to the platform log or stderr.
- **Real builds:** a localhost TCP socket in Debug builds only. The app listens on
  `127.0.0.1:9876`. From the Mac, the iOS simulator is on port 9876 and the Android
  emulator is on 9877 (`adb forward tcp:9877 tcp:9876`).
- **Key order inside JSON objects is not part of the contract.** Both platforms happen to
  sort keys, but tests compare parsed values.

## Commands

| Command | Meaning |
|---|---|
| `ls` | The focused screen: name, path, state, available actions |
| `do <action> [json]` | Run an action, wait for its effects to finish, then answer like `ls` |
| `tree` | Every node from the root to the focused screen |
| `help` (or an empty line) | List the commands |
| `{"cmd":"ls"}`, `{"cmd":"tree"}`, `{"cmd":"do","action":"…","input":{…}}` | The same commands as JSON. Any other `cmd` value answers like `help`. `input` may be any JSON value: a plain action ignores it, and an input action treats anything but the right object as invalid input. |

The CLI itself (not the protocol) also accepts `exit` and `quit`, and skips blank lines.

## Responses

**`ls`, and a successful `do`:**
```json
{
  "ok": true,
  "screen": "ProductDetail",
  "path": ["Tabs", "ProductsStack", "ProductDetail"],
  "state": { … the focused node's state … },
  "actions": [ { "name": "increment", "title": "Increase quantity", "from": "ProductDetail" },
               { "name": "selectTab", "title": "Switch tab", "input": { "tab": "products | cart" }, "from": "Tabs" } ]
}
```
- `actions` lists the focused node's own actions in declaration order, then the actions
  **lent** by each ancestor, nearest ancestor first. A lent name already present is
  skipped.
- `input` is present only on actions that take one.
- If effects are still running after 5 seconds, a successful `do` also carries
  `"warning": "effects still running after timeout"`.

**`tree`:**
```json
{ "ok": true, "nodes": [ { "name": "Tabs", "state": {…}, "actions": [ {name,title,input?} ], "lends": [ {name,title,input?} ] }, … ] }
```

**`help`:**
```json
{ "ok": true, "commands": ["ls", "do <action> [json]", "tree", "help"] }
```

**Errors.** Every error has `"ok": false` and an `"error"` string. The exact strings are:

| Situation | Response |
|---|---|
| Unknown command `foo` | `"error": "Unknown command 'foo'. Try: ls, do <action> [json], tree"` |
| `do` with no action | `"error": "usage: do <action> [json]"` |
| Line starts with `{` but isn't a JSON object with a string `cmd` | `"error": "Malformed JSON command"` |
| `{"cmd":"do"}` without `action` | `"error": "'do' needs an 'action'"` |
| Action not focused or lent | `"error": "Action 'checkout' is not available on ProductList"`, `"available": ["selectProduct", "retry", "selectTab", "openURL"]` |
| Input missing, malformed or invalid | `"error": "Invalid input for 'selectProduct'"`, `"expected": {"id": "string"}` |

An input that decodes fine but refers to something that doesn't exist (e.g.
`selectProduct {"id":"nope"}`) is **not** an error. The ViewModel ignores it and the
answer is a normal `ls`.

## The tree

```
Tabs ──► ProductsStack ──► ProductList            (path empty)
     │                └──► ProductDetail          (top of path)
     └─► Cart                                     (cart tab)
```

## Nodes

### `Tabs`: the root, a tab navigator
- **State:** `{"selectedTab": "products" | "cart", "cartBadge": "<item count as a STRING>"}`
- **Own actions:** none.
- **Lends:**
  - `selectTab`, title "Switch tab", input `{"tab": "products | cart"}`. Any other tab
    value is invalid input.
  - `openURL`, title "Open a deep link", input
    `{"url": "reflexshop://product/<id> | reflexshop://cart"}`. A URL that isn't a valid
    deep link (see below) is invalid input.

### `ProductsStack`: a push navigator
- **State:** `{"depth": <number: path length + 1>}`
- **Own actions:** none.
- **Lends:** `goBack`, title "Go back", **only when the path isn't empty**.

### `ProductList`
- **State:**

  | Field | Type | Notes |
  |---|---|---|
  | `isLoading` | bool | `true` until the first fetch finishes |
  | `rows` | `[{id, title, price}]` | `price` is a formatted string, e.g. `"$25.00"` |
  | `errorMessage` | string | **omitted** when there's no error |
  | `emptyMessage` | string | `"No products yet. Check back soon."` when the fetch returned no products; otherwise **omitted** |

- **Actions:**
  - `selectProduct`, title "Open a product", input `{"id": "string"}`. It pushes
    `ProductDetail` if the product is loaded. While still loading, the id is remembered
    and opened when the catalog arrives.
  - `retry`, title "Retry loading". It clears the error and empty message, sets
    `isLoading`, and fetches again.

### `ProductDetail`
- **State:**

  | Field | Type | Notes |
  |---|---|---|
  | `productID`, `title`, `summary`, `price` | string | `price` formatted |
  | `quantity` | number | 1 to 10, starts at 1 |
  | `canDecrement` | bool | `quantity > 1` |
  | `canIncrement` | bool | `quantity < 10` |
  | `confirmation` | string | after adding: `"Added <n> × <title> to cart"` (`×` is U+00D7). Cleared by increment or decrement; **omitted** when absent |

- **Actions:**
  - `increment`, title "Increase quantity"
  - `decrement`, title "Decrease quantity"
  - `addToCart`, title "Add to cart": adds `quantity`, fires the success haptic, sets
    `confirmation`, and resets `quantity` to 1.

### `Cart`
- **State:**

  | Field | Type | Notes |
  |---|---|---|
  | `lines` | `[{productID, title, quantity, lineTotal}]` | in the order first added; `lineTotal` formatted |
  | `itemCount` | number | sum of quantities |
  | `total` | string | formatted; `"$0.00"` when empty |
  | `orderConfirmation` | string | after checkout: `"Order placed — <total>"` (`—` is U+2014). Cleared when the cart becomes non-empty; **omitted** when absent |

- **Actions:**
  - `remove`, title "Remove a line", input `{"productID": "string"}`
  - `checkout`, title "Place order": does nothing when the cart is empty. Otherwise it
    clears the cart, fires the success haptic and sets `orderConfirmation`.

## State encoding rules

- Fields with a value that's absent (`nil`/`null`) are **omitted**, never `null`.
- Fields with default values are **always included** (e.g. `isLoading`, `quantity`,
  `itemCount`, `total`).
- Data the screen doesn't show (the loaded catalog, a pending deep link) never appears.
- Money is formatted as `$<dollars>.<two-digit cents>` from integer cents, the same in
  every locale: `0 → "$0.00"`, `905 → "$9.05"`, `2500 → "$25.00"`.

## Deep links

| URL | Result |
|---|---|
| `reflexshop://product/tee` | Products tab, pop to root, open `tee` (after loading if needed) |
| `reflexshop://cart` | Cart tab |
| `REFLEXSHOP://cart` | Cart tab (the scheme is case-insensitive) |
| `https://example.com/product/tee`, `reflexshop://product`, `reflexshop://product/tee/extra`, `reflexshop://cart/extra`, `reflexshop://settings` | Rejected |

## Fixtures (headless CLI, `--catalog <scenario>`)

| Scenario | Behaviour |
|---|---|
| `standard` (default) | Returns the four products below |
| `empty` | Returns no products |
| `failing` | Always fails with `"Couldn't reach the store. Check your connection."` |
| `flaky` | Fails the first call with that message, then succeeds |

| id | title | summary | price |
|---|---|---|---|
| `tee` | Reflex Tee | Soft cotton. Renders headlessly. | 2500 |
| `mug` | State Mug | Holds exactly one source of truth. | 1400 |
| `cap` | Action Cap | Send it. | 2000 |
| `socks` | Message Socks | Internal surface only. | 900 |

## Demo catalog (the real apps, 700 ms simulated latency)

| id | title | summary | price |
|---|---|---|---|
| `hoodie` | Elm Hoodie | Warm, cozy, unidirectional. | 5800 |
| `tee` | Reflex Tee | Soft cotton. Renders headlessly. | 2500 |
| `mug` | State Mug | Holds exactly one source of truth. | 1400 |
| `notebook` | Reducer Notebook | Pure pages. No side effects. | 1200 |
| `cap` | Action Cap | Send it. | 2000 |
| `socks` | Message Socks | Internal surface only. | 900 |

## Debug launch options (real builds, Debug only)

| Platform | Reset the saved cart before loading |
|---|---|
| iOS | launch argument `--reset-state` |
| Android | intent extra `--ez reset_state true` |
