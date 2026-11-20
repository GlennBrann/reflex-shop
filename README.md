# Reflex Shop — learn the Reflex mobile architecture

A small but real iOS app (product list → product detail → cart) built the way Shopify describes in
[Reflex](https://shopify.engineering/reflex), plus the everyday practices of a modern Swift app:
structured logging, persistence, deep links, previews, accessibility, tests and CI.

> **The one-sentence version:** all logic lives in a UI-free Core; every screen is "actions in,
> state out"; every screen can describe itself as JSON; so a CLI (or a test, or an AI agent) can
> drive the whole app — headless or on a real device — without touching a single View.

```
ReflexArch/
├── Makefile                         everyday commands (`make` lists them)
├── .github/workflows/ci.yml         headless tests on every PR + app build
├── ios/ReflexKit/                   Swift package (builds & tests on macOS — no simulator)
│   ├── Sources/ReflexCore/          ① Core: ViewModels, navigation, deep links, logging. No UI.
│   ├── Sources/ReflexIntrospection/ ③ JSON nodes, `ls`/`do` protocol, debug socket
│   ├── Sources/ReflexFixtures/      fake services for CLI, tests and SwiftUI previews
│   ├── Sources/reflex/              ④ the CLI
│   └── Tests/                       Swift Testing: reducers, deep links, persistence, journeys
├── ios/App/                         the iOS app (the "Mobile" layer)
│   ├── project.yml                  XcodeGen spec — the .xcodeproj is generated from this
│   └── Sources/
│       ├── App/                     composition root (ReflexShopApp) + RootView
│       ├── Screens/                 one SwiftUI view per screen, each with previews
│       ├── Services/                real implementations of Core's protocols
│       └── Preview/                 fixture-backed preview data (Debug only)
└── journeys/                        cross-transport journey tests (precondition / do)
```

---

## Quick start

```bash
make ios-open          # generate the Xcode project and open it, then ⌘R
```

```bash
make test          # every headless test: Swift + Node journeys (~seconds, no simulator)
```

```bash
make cli           # drive the headless core: type ls, do selectProduct {"id":"tee"}, …
```

With the app running in the simulator:

```bash
make connect       # same commands, but they move the real app
```

```bash
make ios-logs          # stream the app's os.Logger output
```

```bash
make ios-deeplink URL=reflexshop://product/mug
```

```bash
make ios-test-sim      # relaunch the app fresh (empty cart), then run the Node journeys against it
```

`make ios-run` builds the app, installs it on the simulator and launches it, with no Xcode needed.
With several simulators booted, choose one: `make ios-test-sim SIM="iPhone 17"`.

Run `make` on its own to list every command.

---

## The four Reflex pillars, and where to read them

### ① Core module with no UI — `ReflexKit/Sources/ReflexCore`
Everything except views lives here. Core *declares* what it needs from the outside world as
protocols ([Services.swift](ios/ReflexKit/Sources/ReflexCore/Services.swift)). Implementations are
passed in through constructors: **plain dependency inversion, no DI framework.**

| Core needs… | iOS app provides ([App/Sources/Services](ios/App/Sources/Services)) | CLI, tests & previews use ([Fixtures.swift](ios/ReflexKit/Sources/ReflexFixtures/Fixtures.swift)) |
|---|---|---|
| `CatalogService` | `DemoCatalogService` (700 ms pretend network) | `FixtureCatalog(.standard / .empty / .failing / .flaky)` |
| `Haptics` | `DeviceHaptics` (UIKit) | `RecordingHaptics` |
| `CartPersistence` | `FileCartPersistence` (JSON in Application Support) | `InMemoryCartPersistence`, or none |

The single place real implementations are picked is
[ReflexShopApp.swift](ios/App/Sources/App/ReflexShopApp.swift), the *composition root*.
Proof that Core is UI-free: `swift test` builds and runs it **on macOS**.

### ② Strict ViewModel contract — [ViewModel.swift](ios/ReflexKit/Sources/ReflexCore/ViewModel.swift)
Each screen has the same Elm-style shape. Read
[ProductList.swift](ios/ReflexKit/Sources/ReflexCore/Screens/ProductList.swift) top to bottom:

| Piece | Role | Example |
|---|---|---|
| `State` | everything the screen shows; Views read only this | `isLoading`, `rows`, `errorMessage`, `emptyMessage` |
| `Action` | **public** surface: View *and* CLI call `send(_:)` | `.retry`, `.selectProduct(id:)` |
| `Message` | **internal** surface: wrapped actions, service results, navigation | `.view(action)`, `.loaded(result)`, `.deepLinked(productID:)` |
| `update(&state, message) -> [Effect]` | the reducer, the **only** place state changes; pure | |
| `Effect` + `perform` | side effects through injected services; results come back as Messages | `.fetchProducts` → `.loaded(...)` |

```
tap / CLI ──send(Action)──▶ update(state, .view(action)) ──▶ [Effect] ──perform──▶ services
     ▲                              │                                               │
     └──────── View re-renders ◀── state ◀── update(state, .loaded(result)) ◀──────┘
```

**"Anything visible goes in state"** is stricter than it sounds. The detail screen's −/+ buttons
are disabled at 1 and 10, and that is visible, so `canDecrement`/`canIncrement` live in
`ProductDetailState`. The View never re-implements the rule, and the CLI can see it.

Navigation is **state in Core** too ([ProductsStack.swift](ios/ReflexKit/Sources/ReflexCore/Navigation/ProductsStack.swift),
[AppRoot.swift](ios/ReflexKit/Sources/ReflexCore/Navigation/AppRoot.swift)). SwiftUI's `NavigationStack`
just renders `stack.path`.

### ③ ViewModel introspection — `ReflexKit/Sources/ReflexIntrospection`
[Nodes.swift](ios/ReflexKit/Sources/ReflexIntrospection/Nodes.swift) gives each ViewModel a JSON node:
`name`, `state`, `actions` (each just calls `send`) and `child`. Follow `child` from the root to find
the **focused** screen. Navigators **lend** actions to it: the stack lends `goBack`, and the tabs lend
`selectTab` and `openURL`. Typed inputs are validated *before* reaching the ViewModel.

### ④ The CLI — [main.swift](ios/ReflexKit/Sources/reflex/main.swift)
One protocol, two transports. Headless (`make cli`) builds the real `AppRoot` in-process with
fixtures. Real build (`make connect`) talks to [DebugServer.swift](ios/ReflexKit/Sources/ReflexIntrospection/DebugServer.swift),
a localhost socket the app starts only in Debug.

---

## Modern app practices in this repo

### Logging with `os.Logger` — [Log.swift](ios/ReflexKit/Sources/ReflexCore/Log.swift)
- **One subsystem, one category per area:** `dev.reflexarch.shop` with `ViewModel`, `Navigation`,
  `Cart`, `Persistence`, `Network` and `Introspection`. In Xcode's console, filter by
  subsystem or category. In a terminal, run `make ios-logs`.
- **Levels have meanings:** `.debug` for detail (messages, state), `.info` for the session's story
  (actions, navigation, requests), `.notice` for noteworthy events, `.error` for failures. Debug
  logs aren't kept on device, so chatty logging is cheap.
- **Privacy by default:** interpolated values show as `<private>` unless marked `.public`. The
  rule here: case names, product IDs and counts are public, and anything a user typed stays private.
- **Logged once, in the base class:** `ViewModel.send` and `dispatch` log every action,
  message and state change, so every screen gets logging without writing any. State is logged as
  the same JSON the CLI sees.
- **Signposts:** every Effect is an `OSSignposter` interval. Profile with Instruments →
  *Points of Interest* to see how long each fetch or save took.
- **Why not `print`:** the CLI's stdout is a protocol, with one JSON line per command. Logging there
  would corrupt it. Unified logging keeps diagnostics on a separate channel.

### Persistence through a protocol — [CartStore.swift](ios/ReflexKit/Sources/ReflexCore/CartStore.swift)
The cart survives relaunch. Core only knows `CartPersistence`; the app saves JSON with an `actor`
([FileCartPersistence.swift](ios/App/Sources/Services/FileCartPersistence.swift)) using atomic writes.
Saves are chained so a slow, older save can never overwrite a newer cart. There's a test for exactly
that in [PersistenceTests.swift](ios/ReflexKit/Tests/ReflexCoreTests/PersistenceTests.swift).
SwiftData would also work, but it would put a persistence framework's model types into Core.

### Deep links — [DeepLink.swift](ios/ReflexKit/Sources/ReflexCore/Navigation/DeepLink.swift)
`reflexshop://product/<id>` and `reflexshop://cart`. Because navigation is state, a deep link
is a few lines of state changes in `AppRoot.open`. A link that arrives while the catalog is still
loading is remembered and opened when it loads. That rule is a pure reducer case, unit-tested
without a device. The CLI can fire links too: `do openURL {"url":"reflexshop://cart"}`.

### SwiftUI previews fed by fixtures — [PreviewData.swift](ios/App/Sources/Preview/PreviewData.swift)
Every screen file ends with `#Preview`s: loaded, loading, network error, empty, cart with items.
Each state is one fixture argument away, with no network and no mocks. They're the same fixtures the
CLI and tests use, and they're compiled only in Debug.

### Accessibility
A system `Stepper` for quantity, so VoiceOver gets "adjustable" behaviour for free. Cart rows are
combined into one VoiceOver element. Decorative chevrons are hidden. Confirmations ("Added 2 × …",
"Order placed") are announced with `AccessibilityNotification.Announcement`.

### Swift 6 concurrency
Strict concurrency is on. UI-facing types are `@MainActor`; disk I/O happens in an `actor`;
services are `Sendable` protocols; `@Observable` drives SwiftUI with no Combine.

### Project and tooling
- **Generated project:** `ios/App/project.yml` → `make ios-project`. No merge conflicts in `.pbxproj`, and
  every setting has a comment explaining it.
- **`Makefile`:** one name for every task, used both locally and in CI.
- **CI** ([ci.yml](.github/workflows/ci.yml)): headless tests gate every PR (fast and stable), and
  a second job proves the app still compiles. Simulator journeys are a later stage.

---

## Testing: the "trophy"
- **Few unit tests:** [ReducerTests.swift](ios/ReflexKit/Tests/ReflexCoreTests/ReducerTests.swift),
  [DeepLinkTests.swift](ios/ReflexKit/Tests/ReflexCoreTests/DeepLinkTests.swift). Reducers and parsers are pure, so they're trivial to test.
- **Lots of behaviour tests through the contract:** [JourneyTests.swift](ios/ReflexKit/Tests/ReflexCoreTests/JourneyTests.swift)
  and [journeys.test.mjs](journeys/journeys.test.mjs). They read like transcripts, and the same file
  runs headless or against the simulator.
- `precondition` / `do` in [reflex.mjs](journeys/reflex.mjs) **poll** for the expected state and fail
  with the last state seen. There are no sleeps.

---

## Exercises (do them in order)

1. **Trace one tap.** Run the app from Xcode and type `ProductDetailViewModel` into the console
   filter. Tap "Add to cart", then run `do addToCart` from `make connect`. You'll see identical log lines.
2. **Add an action, test first.** Add `case clear` to `CartAction`. Write the journey test first and
   run it headless (it fails with "not available on Cart"). Then add the reducer case, the effect,
   one line in `Nodes.swift`, and finally the button in `CartView`.
3. **Add a deep link.** Support `reflexshop://cart/checkout`. Parse it in `DeepLink`, handle it in
   `AppRoot.open`, add rows to the table in `DeepLinkTests`, then try `make ios-deeplink`.
4. **Add pull-to-refresh.** `.refreshable` wants an `async` closure, but `send` is synchronous.
   How do you let the spinner wait for the reload to finish without putting `EffectTracker` in the View?
5. **Profile an effect.** Run the app with Instruments (⌘I) using the *Points of Interest* instrument.
   Find the `ProductListViewModel.fetchProducts` interval. Then raise `DemoCatalogService`'s latency and watch it grow.
6. **Let an agent drive.** Ask an AI agent to "use `make cli` to buy the cheapest product and report
   the total". It only needs `ls` and `do`.

## Simplifications vs. Shopify's version
- The input schema is hand-written (`static let schema`). Shopify generates it with an `@IntrospectionInput` macro.
- Nodes are hand-written extensions. Shopify notes they can be generated by a macro.
- `EffectTracker` is a simple global counter used to know when an action has settled.
- iOS only. An Android version would implement the same contract in Kotlin, and `journeys.test.mjs` would run unchanged against it.
- The test SDK uses Node's built-in runner instead of Bun, so there's nothing to install.
- The network is pretend, and prices in the saved cart aren't re-checked on launch.
- User-facing strings live in Core's state as English text. Localizing would mean using `String(localized:)` in Core with a string catalog.
