# Reflex Shop for Android — design

Date: 2026-11-20 · Status: reviewed; waiting for owner approval

## Intent

Reflex Shop exists today as an iOS learning app built on Shopify's
[Reflex](https://shopify.engineering/reflex) architecture: a UI-free Swift core,
Elm-style ViewModels, JSON introspection of every screen, a `reflex` CLI, and Node
journey tests that run headless or against the simulator.

We're adding an **Android twin, in Kotlin and Jetpack Compose, that behaves identically**.
The point is to show the architecture's real payoff: **one journey test file passing
against two independent native implementations**, headless and on real builds. The
result is published as a **public GitHub repo** (account `GlennBrann`) whose README
teaches how it works and credits the article.

The audience is engineers learning the architecture, including the owner. So the code
must read as a reference: idiomatic Kotlin and Android, with comments that explain *why*.

## Goals

1. A Kotlin core that mirrors the Swift core screen for screen and exposes **exactly the
   same contract**: node names, action names, input schemas, state field names and values,
   and user-facing strings.
2. A Kotlin `reflex` CLI that speaks the same line protocol (`ls`, `do <action> [json]`,
   `tree`, `help`, JSON-command form), in headless mode with fixtures.
3. A Compose Android app with feature parity to iOS: browse, product detail with quantity
   and add-to-cart, cart with remove and checkout, tabs with a badge, persisted cart,
   deep links, haptics, a debug-only socket for driving the real build, previews and
   accessibility.
4. **One** shared journey suite that runs against: iOS headless, Android headless, the
   iOS simulator and the Android emulator. Only an environment setting changes.
5. Android unit and behaviour tests that mirror the Swift ones.
6. A restructured monorepo, a README covering both platforms, CI for both, published
   publicly.

## Non-goals

- Kotlin Multiplatform or any shared business-logic code between platforms. Two native
  cores kept in step by the contract *is* the lesson.
- A real backend, real payments, Play Store release, or signing setup.
- Changing iOS behaviour. iOS only moves folders, and its journeys move to the shared
  location.
- XML views, Fragments, Hilt or Dagger, or RxJava.

## Anti-goals (failure even if it "works")

- **Contract drift:** any difference in names, field sets, null handling or strings that
  forces platform-specific branches in the shared journeys.
- **Core importing `android.*` or `androidx.*`.** It must build and test on a plain JVM
  without the Android SDK, so the headless proof runs on a Linux CI runner.
- **Logic in composables:** a composable deciding enabled/disabled, empty states or
  navigation itself, instead of reading state.
- **The debug server in release builds.**
- **Tests that need the emulator to check logic.**

## Constraints

- Toolchain: Android Studio (installed), whose bundled JBR (Java 25) is the JDK for
  Gradle and the CLI. The Makefile points `JAVA_HOME` at it when unset. No system Java.
- The Android SDK, emulator and licences come from Android Studio's setup wizard, run by
  the owner.
- Versions: latest stable AGP, Kotlin, Compose BOM, Navigation 3, kotlinx.serialization
  and coroutines, compatible with Java 25. The builder picks exact versions. Gradle
  Kotlin DSL with a version catalog (`gradle/libs.versions.toml`).
- `minSdk` 26, `targetSdk`/`compileSdk` the latest stable.
- Port 9876 belongs to the iOS simulator app. The Android app also listens on 9876
  *inside the emulator*, but it's reached from the Mac through `adb forward tcp:9877
  tcp:9876`, so both real builds can run at once.

## Approaches considered

| Approach | Trade-off | Decision |
|---|---|---|
| **Two native cores, one contract, one repo** | Logic written twice; the shared contract and journeys keep them in step | **Chosen.** It's what the article describes and the only option that shows the payoff. |
| One Kotlin Multiplatform core for both apps | Less code, but removes the "two implementations kept honest by a contract" lesson and replaces the Swift core | Rejected |
| Separate Android repo | Simpler layout, but journeys get copied and can drift | Rejected |

## Repo layout (restructure)

```
reflex-shop/                     public repo GlennBrann/reflex-shop (owner approved)
├── README.md                    both platforms; how Reflex works; credits the article
├── LICENSE                      MIT (owner approved)
├── Makefile                     top-level: `make test` runs everything headless
├── docs/
│   ├── contract.md              the shared contract: nodes, actions, inputs, state, strings
│   └── superpowers/specs/       this document
├── journeys/                    was test-sdk/: SDK + the ONE journey file
├── ios/
│   ├── ReflexKit/               unchanged Swift package
│   └── App/                     unchanged app + project.yml
└── android/
    ├── settings.gradle.kts, build.gradle.kts, gradle/libs.versions.toml, gradlew
    ├── core/                    Kotlin/JVM: the Reflex core. No Android.
    ├── introspection/           Kotlin/JVM: nodes, Introspector, line protocol, DebugServer
    ├── fixtures/                Kotlin/JVM: FixtureCatalog, recording haptics, in-memory cart
    ├── cli/                     Kotlin/JVM application: `reflex` (installDist)
    └── app/                     Android application: Compose UI + real platform services
```

**Before anything else**, the two existing commits are rewritten so their author and
committer email is the GitHub no-reply address
(`5156285+GlennBrann@users.noreply.github.com`), and this repo's `user.email` is set to it.
This is safe because nothing has been pushed (owner approved). History is otherwise
kept, and one commit then moves the iOS files with `git mv`.

## The contract (shared by both platforms)

`docs/contract.md` is written first, from the Swift implementation, and is the source of
truth. Summary:

- **Nodes:** `Tabs` → `ProductsStack` → `ProductList` | `ProductDetail`; `Tabs` → `Cart`.
- **Actions:**
  - `ProductList`: `selectProduct {id}`, `retry`
  - `ProductDetail`: `increment`, `decrement`, `addToCart`
  - `Cart`: `remove {productID}`, `checkout`
  - Lent: `goBack` (ProductsStack, only when deeper than the list), `selectTab {tab}` and
    `openURL {url}` (Tabs)
- **State fields** per screen, exactly as Swift encodes them. Nil/null fields are
  **omitted**, not `null`, and fields with default values are **included**. Hidden
  fields (`catalog`, `pendingProductID`) never appear.
- **Responses:** `ok`, `screen`, `path`, `state`, `actions[{name,title,input?,from}]`;
  errors are `{ok:false,error,available?|expected?}`. Key order is *not* part of the
  contract.
- **Strings:** `"$25.00"` (locale-independent), `"Added 2 × Reflex Tee to cart"`,
  `"Order placed — $50.00"`, the catalog error text, `"No products yet. Check back soon."`.
- **Fixtures:** the same four products (`tee`, `mug`, `cap`, `socks`), the same scenarios
  (`standard`, `empty`, `failing`, `flaky`). The demo catalog has the same six products.
- **Deep links:** `reflexshop://product/<id>`, `reflexshop://cart`, with the same
  accept/reject rules as Swift's `DeepLinkTests`.

## Android/Kotlin design (decided)

### Core (`android/core`, Kotlin/JVM)
- **`ViewModel<State, Action, Message, Effect>`**, Reflex's own abstract class, *not*
  `androidx.lifecycle.ViewModel`, because Core can't depend on AndroidX. It exposes
  `state: StateFlow<State>` and `send(action)`. `dispatch(message)` is `internal`, and
  `update(state, message): Next<State, Effect>` is a pure function returning the new
  (immutable `data class`) state plus a list of effects. `perform(effect)` is a `suspend`
  function.
- **Action, Message and Effect are `sealed interface`s.** Every Message type has a `View`
  case wrapping an Action.
- **Concurrency:** all ViewModel state is confined to one thread, the Android equivalent
  of `@MainActor`. Effects launch on a `CoroutineScope` passed in through constructors:
  `Dispatchers.Main` in the app, and a single-threaded dispatcher in the CLI and tests
  (`runTest` where possible). Disk and network work switch to `Dispatchers.IO` inside
  services.
- **Effect tracking:** an `EffectTracker` *owned by `AppRoot`*, not a global as in Swift.
  This is a small improvement that lets tests run in parallel. The Introspector waits on
  it after each `do`.
- **State JSON:** kotlinx.serialization with `encodeDefaults = true` and
  `explicitNulls = false` to match Swift. Hidden fields are `@Transient`.
- **Services are interfaces** passed in through constructors, with no DI framework:
  `CatalogService` (suspend), `Haptics`, `CartPersistence` (sync `load`, suspend
  `save`), plus **`ReflexLog`** (below).
- **Navigation:** `AppRoot` (tabs: `AppTab.PRODUCTS`/`CART`, serialized as
  `"products"`/`"cart"`) and `ProductsStack` (`path: StateFlow<List<ProductDetailViewModel>>`),
  with `select`, `open(DeepLink)`, `push`, `goBack`, `popToRoot`. The same deep-link
  "pending until loaded" rule as Swift.
- **CartStore** with ordered, chained saves, same semantics as Swift.
- **Logging and tracing:** Core can't use `android.util.Log` or `android.os.Trace`, so it
  defines a small `ReflexLog` interface with categories (ViewModel, Navigation, Cart,
  Persistence, Network, Introspection), levels, and begin/end section calls for effect
  tracing. The base ViewModel logs every action, message and state change once, as on
  iOS.
  - The app implements it with Logcat (tag `ReflexShop/<Category>`) and
    `androidx.tracing` async sections, so effects show in Perfetto or Android Studio's
    profiler.
  - Payloads (action arguments, state JSON) are logged **only in debug builds**. That's
    the Android equivalent of `os.Logger`'s privacy redaction, since Logcat has none.
  - The CLI logs to **stderr** only with `--verbose`, because stdout is the protocol.

### Introspection, fixtures, CLI (JVM modules)
- The node, lent-action and focus rules, input decoding and validation (including
  `openURL` rejecting non-Reflex links during decoding), and response shapes all mirror
  Swift.
- `DebugServer` uses `java.net.ServerSocket` bound to `127.0.0.1`, with each command
  handled on the ViewModels' thread.
- The CLI matches the Swift CLI: flags `--catalog`, `--pretty`, `--connect [port]`
  (default 9876), `--verbose`, `--help`. Built with Gradle's `application` plugin;
  `installDist` produces `android/cli/build/install/reflex/bin/reflex`.

### App (`android/app`)
- **Single Activity, Compose and Material 3**, edge-to-edge, with dynamic colour where
  available.
- **Composition root:** an `Application` subclass holds an `AppContainer`, the manual-DI
  pattern Google recommends, that builds `AppRoot` with the real services.
- **UI:** each screen collects `vm.state` with `collectAsStateWithLifecycle()` and calls
  `vm.send(...)`. Nothing more.
- **Navigation 3** (`androidx.navigation3`): the back stack is a list the app owns, so
  `NavDisplay` renders `ProductsStack.path` directly, and system/predictive back calls
  `stack.goBack()`. That's "navigation is state in Core", the Android way.
- **Tabs:** a `NavigationBar` with a cart badge.
- **Services:**
  - `DemoCatalogService` (700 ms delay, the same 6 products).
  - `FileCartPersistence`: JSON in `filesDir` through `androidx.core.util.AtomicFile`
    for atomic writes, sync load at launch. DataStore was considered; its async-only
    read would force `runBlocking` at startup or an async restore that iOS doesn't have.
  - `DeviceHaptics`: platform confirm haptic.
- **Debug-only code lives in `src/debug/`:** the DebugServer startup, the fixture-backed
  previews, and the `reset_state` launch extra. It isn't compiled into release at all,
  which is stronger than iOS's `#if DEBUG`.
- **Deep links:** an intent filter for `reflexshop://`, handled in `onCreate` and
  `onNewIntent` → `DeepLink.parse` → `root.open`.
- **Accessibility:**
  - Content descriptions on icon buttons; quantity controls disabled from state.
  - Cart rows merged into one element with `semantics(mergeDescendants = true)`.
  - The confirmation and order messages announced through a polite live region.
  - Decorative icons hidden from TalkBack.
- **Previews:** `@Preview`s for loaded, loading, error, empty, detail, cart with items and
  empty cart, built from fixtures.

### Shared journeys (`journeys/`)
- `reflex.mjs` picks the platform with `REFLEX_PLATFORM=ios|android` (default `ios`):
  - Headless: it spawns the matching CLI binary.
  - Real builds: it connects to `REFLEX_PORT` (iOS sim 9876, Android emulator 9877 via
    `adb forward`).
- The journey file itself has **no platform branches**.

### Cross-platform contract test (`journeys/contract.test.mjs`) — *builder's call*
The journeys check *behaviour*. They read only the few fields each step needs, so two
cores could drift in the same direction unnoticed. A second, small test checks the
*contract* itself:
- It runs one fixed script of commands through **both** headless CLIs. The script
  visits every screen, action, lent action, error shape (`available`, `expected`),
  `tree` and `help`.
- It requires the parsed JSON responses to be **deep-equal**, with key order ignored.
- It runs only when both CLIs are built, as part of `make test`.

The README presents it as a second kind of proof: one journey file proves both apps
*behave* the same, and the contract test proves they *answer* the same. It's written
first, against the Swift CLI's output, and drives the Kotlin port.

### Make targets (top level)
- `make test`: Swift tests, then Gradle tests, then the journeys headless against iOS,
  then against Android. This is the PR gate.
- iOS: `make ios-open`, `ios-run`, `ios-test-sim` (the existing targets, renamed).
- Android: `make android-open` (Android Studio), `android-run` (installDebug and launch),
  `android-test-emulator` (relaunch with `reset_state`, `adb forward`, run journeys),
  `android-logs` (Logcat filtered to `ReflexShop`), `android-deeplink URL=…`.
- `make cli PLATFORM=android` and `make connect PLATFORM=android`.

### CI
- `core-ios` (macOS): Swift tests and iOS journeys headless.
- `core-android` (Ubuntu, JDK only, **no Android SDK**): Gradle tests for the JVM
  modules and Android journeys headless. This proves the core is plain Kotlin.
- `app-ios` (macOS): build the app.
- `app-android` (Ubuntu with Android SDK): `assembleDebug` and lint.
- Emulator and simulator journeys stay local (documented), as on iOS today.

### Publishing
- **Gate (owner's rule):** no GitHub repo is created and nothing is pushed until the
  owner has reviewed the finished work locally and explicitly says to publish. Until
  then all work stays local. The commit-email rewrite is local and isn't affected.
- On the owner's go-ahead: create the public repo `GlennBrann/reflex-shop` with `gh`,
  push `main`, and confirm the first CI run is green (fix it if not). Since the CI
  workflow can only be fully proven on GitHub, it's the one part checked after
  publishing.
- The README is rewritten for both platforms: what Reflex is (crediting and linking the
  article, noting it's an independent learning project not affiliated with Shopify),
  side-by-side Swift ↔ Kotlin mapping, quick start, the four pillars, modern-app
  practices on each platform, the testing trophy, exercises.
- Commit emails: settled above (no-reply address, rewritten before the restructure).

## Left to the builder

- Exact library versions; the Gradle wrapper bootstrap.
- Internal file and package layout inside each module (package root
  `dev.reflexarch.shop`).
- Exact Compose styling within Material 3, and the icon choices.
- Single-thread dispatcher details for the CLI.
- How the AVD is created after the wizard (e.g. `avdmanager` with the latest stable
  Google APIs image).
