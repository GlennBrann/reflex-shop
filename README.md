# Reflex Shop

[![CI](https://github.com/GlennBrann/reflex-shop/actions/workflows/ci.yml/badge.svg)](https://github.com/GlennBrann/reflex-shop/actions/workflows/ci.yml)

The same small store app, built twice: once for **iOS in Swift and SwiftUI**, once for
**Android in Kotlin and Jetpack Compose**. Both follow the mobile architecture Shopify
describes in [**Reflex**](https://shopify.engineering/reflex).

**One journey test file passes against both apps.** It runs headless in milliseconds, or
against the real builds in the iOS simulator and the Android emulator. A second test feeds
one script of commands to both apps and requires **identical answers**.

> An independent learning project based on Shopify Engineering's article. It isn't
> affiliated with or endorsed by Shopify.

### See it run

The same CLI commands driving both apps at once: each command goes to the iOS app in the
simulator **and** the Android app in the emulator, and both answer identically. Nobody
touches either screen.

![The reflex CLI sending the same commands to the iOS and Android apps, which update in step](docs/images/demo.gif)

<sub>[Watch as video](docs/images/demo.mp4) · Recorded with `make demo` ([`scripts/record-demo.py`](scripts/record-demo.py)), so it can be regenerated whenever the apps change.</sub>

### Side by side

| | Product list | Product detail | Cart |
|---|---|---|---|
| **iOS** (SwiftUI) | <img src="docs/images/ios-list.png" width="200" alt="iOS product list"> | <img src="docs/images/ios-detail.png" width="200" alt="iOS product detail"> | <img src="docs/images/ios-cart.png" width="200" alt="iOS cart"> |
| **Android** (Compose) | <img src="docs/images/android-list.png" width="200" alt="Android product list"> | <img src="docs/images/android-detail.png" width="200" alt="Android product detail"> | <img src="docs/images/android-cart.png" width="200" alt="Android cart"> |

Both rows were driven into the same state by the same CLI commands, not by tapping.

---

## The idea in one paragraph

All of an app's logic lives in a **Core with no UI**. Every screen is **actions in, state
out**. Every screen can **describe itself as JSON**: its name, its state, and what you can
do. A small **CLI** speaks that JSON, so a test, a script or an AI agent can drive the
whole app without touching a view. The headless core works the same way as a real device
build, through the same line protocol. Since the contract is the same on both platforms,
**the tests are too**.

```
                         ┌─────────────── one journey file ───────────────┐
                         ▼                                                ▼
                 reflex CLI (Swift)                               reflex CLI (Kotlin)
             ┌─────────┴─────────┐                            ┌─────────┴─────────┐
        headless core     iOS simulator app             headless core     Android emulator app
        (macOS, ~ms)      (debug socket :9876)          (any JVM, ~ms)    (debug socket via adb :9877)
```

---

## Quick start

**You need:** macOS, Xcode with [XcodeGen](https://github.com/yonaskolb/XcodeGen)
(`brew install xcodegen`), Android Studio (run its setup wizard once; it brings Java and
the Android SDK), and Node 20+.

```bash
make test
```

That's every headless test for both platforms: Swift and Kotlin unit tests, the shared
journeys against each core, and the contract test. No simulator or emulator. The tests
themselves take seconds; with the builds it's about a minute, and the very first run takes
a few minutes longer while it downloads dependencies and compiles both platforms.

```bash
make cli PLATFORM=android
```

That drives the Android core in your terminal. `PLATFORM=ios` drives the Swift one. Then type:

```
ls
do selectProduct {"id":"tee"}
do increment
do addToCart
do selectTab {"tab":"cart"}
do checkout
do goBack          ← refused: shows you what *is* available here
```

**Run the real apps and drive them from the terminal:**

| | iOS | Android |
|---|---|---|
| Open the IDE | `make ios-open` | `make android-open` |
| Build, install, launch | `make ios-run` | `make android-emulator` then `make android-run` |
| Drive it from the terminal | `make connect` | `make connect PLATFORM=android` |
| Run the shared journeys on it | `make ios-test-sim` | `make android-test-emulator` |
| Stream its logs | `make ios-logs` | `make android-logs` |
| Fire a deep link | `make ios-deeplink URL=reflexshop://product/mug` | `make android-deeplink URL=reflexshop://product/mug` |

Run `make` on its own to list every command.

---

## Repo map

```
reflex-shop/
├── docs/contract.md            THE CONTRACT: what both apps must answer, exactly
├── journeys/                   the shared tests (Node, no dependencies)
│   ├── journeys.test.mjs       one journey file, any platform, headless or real build
│   ├── contract.test.mjs       both cores, one script, identical answers
│   └── reflex.mjs              the tiny test SDK: precondition / do
├── ios/
│   ├── ReflexKit/              Swift package: Core, Introspection, Fixtures, the `reflex` CLI
│   └── App/                    SwiftUI app + real services (project generated by XcodeGen)
├── android/
│   ├── core/                   Kotlin, plain JVM: Core (no android.* imports at all)
│   ├── introspection/          Kotlin, plain JVM: nodes, line protocol, debug socket
│   ├── fixtures/               Kotlin, plain JVM: fake services
│   ├── cli/                    Kotlin, plain JVM: the `reflex` CLI
│   └── app/                    Compose app + real services (debug-only code in src/debug)
└── Makefile                    every command, used locally and in CI
```

---

## The four pillars, on both platforms

### ① A Core with no UI
Everything except views lives in Core, which declares what it needs from the outside world
as interfaces. Implementations come in through constructors. That's plain dependency
inversion, with no DI framework.

| Core needs… | iOS app provides | Android app provides | CLI, tests and previews use |
|---|---|---|---|
| a catalog | `DemoCatalogService` (700 ms pretend network) | `DemoCatalogService` (same) | `FixtureCatalog(standard / empty / failing / flaky)` |
| haptics | `DeviceHaptics` (UIKit) | `DeviceHaptics` (Vibrator) | `RecordingHaptics` |
| cart storage | `FileCartPersistence` (actor, atomic writes) | `FileCartPersistence` (`AtomicFile`) | `InMemoryCartPersistence` |
| logging | `os.Logger` | `LogcatReflexLog` (Logcat + system trace) | stderr with `--verbose`, or nothing |

**Proof it's UI-free:** the Swift core builds and tests on macOS (`swift test`). The Kotlin
core builds and tests on a Linux CI runner with no Android SDK installed.

### ② One ViewModel shape
Every screen has the same five parts. Read
[`ProductList.swift`](ios/ReflexKit/Sources/ReflexCore/Screens/ProductList.swift) and
[`ProductList.kt`](android/core/src/main/kotlin/dev/reflexarch/shop/core/screens/ProductList.kt)
side by side:

| Piece | Role |
|---|---|
| **State** | everything the screen shows; views read only this |
| **Action** | the *public* surface: the view and the CLI both call `send(action)` |
| **Message** | the *internal* surface: wrapped actions, service results, navigation events |
| **update** | the reducer, the *only* place state changes; pure, returns the new state plus effects |
| **Effect** | side effects run through injected services; results come back as Messages |

"Anything visible goes in state" is stricter than it sounds. The − and + buttons are
disabled at 1 and 10, and that's visible, so `canDecrement` and `canIncrement` live in
state. Neither UI re-implements the rule, and the CLI can see it.

**Navigation is state too.** SwiftUI's `NavigationStack` and Compose's Navigation 3
`NavDisplay` just render `ProductsStack.path`. That's why deep links are a few lines, and
why the CLI can reach every screen.

### ③ Every screen describes itself as JSON
Each ViewModel produces a **node**: `name`, `state` (as JSON), `actions` (each just calls
`send`) and `child`. Follow `child` from the root to find the screen on top. Navigators
**lend** actions to the screen on top: the stack lends `goBack`, the tabs lend `selectTab`
and `openURL`. Inputs are decoded and validated *before* they reach a ViewModel. See
[`Nodes.swift`](ios/ReflexKit/Sources/ReflexIntrospection/Nodes.swift) and
[`Nodes.kt`](android/introspection/src/main/kotlin/dev/reflexarch/shop/introspection/Nodes.kt).

### ④ A CLI that drives it
`ls`, `do <action> [json]`, `tree`. The output is one line of JSON per command, with no
colours or spinners: it's built for scripts and agents first. In **headless** mode the CLI
builds the real app tree in-process with fixtures. With `--connect` it talks to a
localhost socket inside the running app, which exists in debug builds only.

### Swift ↔ Kotlin at a glance

| Concept | iOS (Swift) | Android (Kotlin) |
|---|---|---|
| Observable state | `@Observable` + `private(set) var state` | `StateFlow<State>` |
| Actions, messages, effects | `enum` with associated values | `sealed interface` |
| One-thread confinement | `@MainActor` | everything on `Dispatchers.Main` (one thread in the CLI) |
| Effects | `Task { await perform(effect) }` | `scope.launch { perform(effect) }` |
| State JSON | `Encodable` + `JSONEncoder`, hidden fields via `CodingKeys` | `@Serializable`, hidden fields via `@Transient` |
| Navigation | `NavigationStack(path:)` | Navigation 3 `NavDisplay(backStack)` |
| Debug-only code | `#if DEBUG` | a `src/debug` source set (release doesn't even depend on it) |
| Composition root | `ReflexShopApp.init` | `AppContainer` in the `Application` |
| Logging | `os.Logger`, privacy via `.private` | `ReflexLog` → Logcat; payloads only in debug builds |
| Effect timing | `OSSignposter` (Instruments) | `Trace` async sections (Perfetto) |
| Unit tests | Swift Testing | JUnit 6 + `kotlinx-coroutines-test` |

---

## Testing: two proofs

**1. The apps behave the same.** [`journeys.test.mjs`](journeys/journeys.test.mjs) reads
like a transcript of a user session:

```js
await app.precondition('ProductList', (s) => !s.isLoading && s.rows.length > 0);
await app.do('selectProduct', { id: first.id }, (_, n) => n.screen === 'ProductDetail');
await app.do('increment', undefined, (s) => s.quantity === 2);
await app.do('addToCart', undefined, (s) => s.confirmation === `Added 2 × ${first.title} to cart`);
```

The file has no platform branches. Two environment variables choose what it runs
against: `REFLEX_PLATFORM=ios|android` picks the platform, and `REFLEX_PORT` (if set)
switches from headless to a real build. `precondition` and `do` poll for the expected state
and fail with the last state they saw, so there are no sleeps.

**2. The apps answer the same.** [`contract.test.mjs`](journeys/contract.test.mjs) feeds
one script of commands to both headless CLIs. The script covers every screen, every
action, every error shape, `tree`, `help` and the JSON-command form, and every response
must be **deep-equal**. A renamed field, a `null` instead of a missing key, or a reworded
title fails it, even when no journey would notice. The contract itself is written down in
[`docs/contract.md`](docs/contract.md).

| Layer | What | Where it runs |
|---|---|---|
| Unit | reducers, parsers, money, save ordering | every PR (`make test`) |
| **Behaviour (the bulk)** | journeys through the JSON contract, plus the contract test | every PR, headless, both platforms |
| Real builds | the same journeys on the simulator and emulator | locally (`make ios-test-sim`, `make android-test-emulator`) |

---

## Modern app practices, on each platform

| Practice | iOS | Android |
|---|---|---|
| **Structured logging** | `os.Logger`, one subsystem, a category per area, privacy markers | `ReflexLog` interface in Core → Logcat tags `ReflexShop/<Category>` |
| **Performance tracing** | every Effect is an `OSSignposter` interval | every Effect is a `Trace` async section |
| **Persistence** | cart in Application Support via an `actor` and atomic writes | cart in `filesDir` via `AtomicFile`; saves on `Dispatchers.IO` |
| **Ordered saves** | each save waits for the previous one | same; tested with a deliberately slow first save |
| **Deep links** | `reflexshop://` URL scheme, `.onOpenURL` | intent filter, `singleTop`, `onNewIntent` |
| **System back** | – | Core decides (`handleBack`); predictive back-to-home still works |
| **Previews** | `#Preview` for every state, fed by fixtures | `@Preview` for every state, fed by fixtures |
| **Accessibility** | system `Stepper`, combined rows, spoken confirmations | content descriptions, merged rows, polite live regions, click labels |
| **Concurrency** | Swift 6 strict concurrency | structured coroutines, one-thread state |
| **Survives config changes** | – | the tree lives in the `Application`, not the `Activity` |
| **Dependency injection** | constructors, no framework | constructors + an `AppContainer`, no Hilt |
| **Build setup** | XcodeGen (`project.yml`) | Gradle Kotlin DSL + version catalog |
| **Release hygiene** | debug socket inside `#if DEBUG` | debug socket in `src/debug`; CI checks the release APK has no debug code or `INTERNET` permission |

---

## Exercises

1. **Trace one tap on both platforms.** Put a breakpoint in `update` of
   `ProductDetailViewModel` in Xcode and in Android Studio. Tap "Add to cart", then run
   `do addToCart` from `make connect`. Same line, both ways.
2. **Watch the contract catch drift.** Change one action title in
   `android/introspection/.../Nodes.kt`, run `make test-contract`, and read the failure.
   Then change it back.
3. **Add an action to both apps, test first.** Add `clear` to the cart. Write the journey
   first (it fails with "not available on Cart"), then implement it in Swift and Kotlin
   until the journey **and** the contract test pass.
4. **Add a deep link.** Support `reflexshop://cart/checkout`. Parse it in both
   `DeepLink`s, add rows to both deep-link tests, and try it with `make android-deeplink`.
5. **Profile an effect.** Record a trace (Instruments' *Points of Interest* on iOS, Android
   Studio's profiler on Android) and find the `ProductListViewModel.FetchProducts` interval.
6. **Let an agent drive.** Ask an AI agent to "use `make cli PLATFORM=android` to buy the
   cheapest product and report the total". It only needs `ls` and `do`.

## Simplifications vs. Shopify's version

- Input schemas and introspection nodes are written by hand; Shopify generates them with
  macros and annotations.
- Effect tracking is a simple counter, used to know when an action has settled.
- The test SDK uses Node's built-in runner instead of Bun, so there's nothing to install.
- The network is pretend, and prices in a saved cart aren't re-checked on launch.
- User-facing strings live in Core state as English text; localizing would need string
  resources on both sides.
- Simulator and emulator journeys run locally, not in CI.

## Credits and license

Architecture from [Reflex](https://shopify.engineering/reflex) by Shopify Engineering.
This is an independent learning project, not affiliated with Shopify.
Code released under the [MIT License](LICENSE).
