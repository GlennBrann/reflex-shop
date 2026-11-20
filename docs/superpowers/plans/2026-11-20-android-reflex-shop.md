# Reflex Shop for Android Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build a Kotlin and Jetpack Compose twin of Reflex Shop that answers the same
Reflex contract as the iOS app, so one journey file (plus a cross-platform contract test)
passes against both platforms, headless and on real builds.

**Architecture:** Two native cores in one repo. The Kotlin core, introspection, fixtures
and CLI are plain JVM modules (no Android) that mirror the Swift package one to one. A
Compose app renders the core's state and starts a debug-only socket. A shared `journeys/`
folder drives either platform's CLI or real build, chosen by environment variable.

**Tech Stack:** Kotlin (JVM + Android), Gradle Kotlin DSL with a version catalog,
kotlinx.coroutines, kotlinx.serialization, JUnit + kotlinx-coroutines-test,
Jetpack Compose with Material 3, Navigation 3, androidx.lifecycle (collectAsStateWithLifecycle),
androidx.core AtomicFile, androidx.tracing. Node's built-in test runner for journeys.
Android Studio's bundled JBR (Java 25) is the JDK.

**Spec:** `docs/superpowers/specs/2026-11-20-android-reflex-shop-design.md`

## Global Constraints

- **The contract is byte-for-byte the Swift one.** Node names, action names and titles,
  input schemas, state field names and values, response shapes, and strings, as listed in
  `docs/contract.md` (Task 1). Key order is not part of the contract.
- Nil fields are **omitted** and default-valued fields are **included** in state JSON
  (kotlinx.serialization: `encodeDefaults = true`, `explicitNulls = false`).
- Strings, verbatim: `"$25.00"` (`Money.format`, locale-independent),
  `"Added 2 × Reflex Tee to cart"` (U+00D7), `"Order placed — $50.00"` (U+2014),
  `"Couldn't reach the store. Check your connection."`, `"No products yet. Check back soon."`.
- `android/core`, `introspection`, `fixtures` and `cli` import nothing from `android.*`
  or `androidx.*`.
- Package root: `dev.reflexarch.shop`. Application id: `dev.reflexarch.shop`.
- `minSdk` 26. `compileSdk`/`targetSdk`: latest stable.
- Ports: iOS simulator app 9876. Android app listens on 9876 inside the emulator and is
  reached on host port **9877** via `adb forward tcp:9877 tcp:9876`.
- Debug-only code lives in `android/app/src/debug/`. Release builds get a no-op twin in
  `src/release/`.
- No DI framework; constructor injection only.
- **No GitHub repo is created and nothing is pushed until the owner says so** (Task 13).
- Commits use the no-reply email `5156285+GlennBrann@users.noreply.github.com` and end
  with `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.

## Review Focus

1. **Non-ASCII through the CLI pipe.** `×` and `—` must reach the tests intact even when
   the JVM's default stdout encoding isn't UTF-8 (e.g. `LANG` unset on CI). The CLI writes
   through an explicit UTF-8 stream. Pinned by the contract test in Task 9, run with `LANG=C`.
2. **Activity recreation (rotation, dark mode, process kept).** The tree must survive, and
   the debug socket must keep driving the *same* tree, so `AppRoot` lives in the
   `Application`'s container, never in the Activity. Pinned by the rotation check in Task 11.
3. **System back on Android,** which iOS doesn't have:
   - On a product detail screen: pop.
   - On the Cart tab: switch to Products.
   - On the product list: leave the app (default behaviour).

   Pinned by `BackBehaviourTest` in Task 10.
4. **Deep link on a cold start while the catalog is still loading,** and on a warm start
   (`onNewIntent`). Both must land on the product. Pinned by the `adb am start` checks in
   Task 11.
5. **The debug socket under rough use:** a client disconnecting mid-command, and two
   clients in a row. The app must not crash, and commands must run one at a time on the
   main thread. Pinned by `DebugServerTest` in Task 8.

---

## File structure (end state)

```
ios/ReflexKit/…, ios/App/…          moved unchanged from ReflexKit/, App/
journeys/                            was test-sdk/
  reflex.mjs                         + REFLEX_PLATFORM, binary per platform
  journeys.test.mjs                  unchanged content
  contract.test.mjs                  NEW: one script through both CLIs, deep-equal
  contract-script.mjs                NEW: the scripted command list
docs/contract.md                     NEW: the shared contract
android/
  settings.gradle.kts                includes :app unless -Preflex.jvmOnly=true
  build.gradle.kts, gradle.properties, gradle/libs.versions.toml, gradlew(+wrapper)
  core/src/main/kotlin/dev/reflexarch/shop/core/
    Models.kt        Product, Money, CartLine
    Services.kt      CatalogService, CatalogError, Haptics, CartPersistence, Dependencies
    Logging.kt       ReflexLog, LogCategory, LogLevel
    Runtime.kt       ReflexRuntime, EffectTracker
    ViewModel.kt     ViewModel base, Next
    CartStore.kt
    screens/ProductList.kt, ProductDetail.kt, Cart.kt
    navigation/DeepLink.kt, ProductsStack.kt, AppRoot.kt
  core/src/test/kotlin/…             DeepLinkTest, ReducerTest, PersistenceTest, NavigationTest
  fixtures/src/main/kotlin/dev/reflexarch/shop/fixtures/Fixtures.kt
  introspection/src/main/kotlin/dev/reflexarch/shop/introspection/
    Node.kt, Nodes.kt, Introspector.kt, DebugServer.kt
  introspection/src/test/kotlin/…    JourneyTest, DebugServerTest
  cli/src/main/kotlin/dev/reflexarch/shop/cli/Main.kt, SocketClient.kt
  app/src/main/…                     Application, AppContainer, MainActivity, ui/, services/
  app/src/debug/…                    DebugHooks (server + reset_state), Previews
  app/src/release/…                  DebugHooks no-op
  app/src/test/…                     BackBehaviourTest
Makefile                             top level, ios-*/android-* targets
.github/workflows/ci.yml             4 jobs
README.md, LICENSE
```

---

### Task 0: Rewrite commit emails and restructure the repo

**Files:**
- Move: `ReflexKit/` → `ios/ReflexKit/`, `App/` → `ios/App/`, `test-sdk/` → `journeys/`
- Modify: `Makefile`, `.github/workflows/ci.yml`, `.gitignore`, `README.md` (paths only),
  `journeys/reflex.mjs` (binary path), `ios/App/project.yml` (package path stays `../ReflexKit`)
- Add: the spec and this plan under `docs/superpowers/`

**Interfaces:** Produces the folder layout every later task uses.

- [ ] **Step 1: Set the repo email and rewrite both commits**

```bash
git config user.email "5156285+GlennBrann@users.noreply.github.com"
git rebase --root --exec 'git commit --amend --no-edit --reset-author'
git log --format='%h %ae %ce %s'
```
Expected: both commits show the no-reply address as author and committer, and the
working tree changes are still there (stash first if `rebase` refuses).

- [ ] **Step 2: `git mv` the folders and update every path**
  - Makefile: `cd ReflexKit` → `cd ios/ReflexKit`, `App/` → `ios/App/`,
    `test-sdk` → `journeys`.
  - Rename the iOS targets so Android can sit next to them:
    - `project` → `ios-project`, `open` → `ios-open`, `run` → `ios-run`
    - `build-app` → `ios-build`, `test-sim` → `ios-test-sim`, `logs` → `ios-logs`
    - `deeplink` → `ios-deeplink`, `test-swift` → `ios-test-swift`
    - `test-journeys` → `test-journeys-ios`
    - `test`, `cli` and `connect` keep their names (`cli`/`connect` get
      `PLATFORM ?= ios`).
  - ci.yml and `.gitignore` likewise (`ios/App/ReflexShop.xcodeproj/`,
    `ios/App/Support/Info.plist`).
  - In `reflex.mjs`, `BINARY` becomes `../ios/ReflexKit/.build/debug/reflex`.
  - README: the path table, the links and the target names.

- [ ] **Step 3: Verify iOS still works**

Run: `make test && make ios-build`
Expected: 17 Swift tests pass, 4 journeys pass, `** BUILD SUCCEEDED **`.

- [ ] **Step 4: Commit** `Move iOS into ios/ and journeys into journeys/` (including
  the spec and plan docs).

---

### Task 1: Write the contract and the contract test (against iOS)

**Files:**
- Create: `docs/contract.md`, `journeys/contract-script.mjs`, `journeys/contract.test.mjs`
- Modify: `journeys/reflex.mjs`

**Interfaces:**
- Produces:
  - `REFLEX_PLATFORM=ios|android` (default `ios`).
  - `Reflex.launch({ catalog, platform })`.
  - `export const BINARIES = { ios: '../ios/ReflexKit/.build/debug/reflex', android: '../android/cli/build/install/reflex/bin/reflex' }`.
  - `export async function runScript(platform, scenario, commands): Promise<object[]>`
    sends each raw line to a fresh headless CLI for that scenario and returns the parsed
    responses.

- [ ] **Step 1: Write `docs/contract.md`** from the Swift sources (`Nodes.swift`,
  `Introspector.swift`, the screen State types, `Fixtures.swift`, `DeepLink.swift`):
  - Every node with its state fields and types (`Tabs.cartBadge` is a **string**,
    `ProductsStack.depth` is a number).
  - Every action with its title, schema and owner, and the lend order (focused node's
    actions, then the nearest ancestor's lends).
  - Each command and response shape, including `help`, `tree`, the JSON-command form, and
    every error string: unknown command, usage, `Malformed JSON command`,
    `'do' needs an 'action'`, not-available + `available`, and invalid input + `expected`.
  - Fixtures, demo catalog, the deep-link accept/reject table, and the exact strings
    (Global Constraints).

- [ ] **Step 2: Write `contract-script.mjs`.** It exports scenarios `{ standard: [...], empty: [...], flaky: [...], failing: [...] }`.
  - `standard` covers: `help`, `ls`, `tree`, `nonsense`, `do`, `{oops`,
    `{"cmd":"do"}`, `{"cmd":"ls"}`, `do checkout` (refused),
    `do selectProduct {"oops":1}` (invalid), `do selectProduct {"id":"nope"}`,
    `do selectProduct {"id":"tee"}`, `do decrement`, 10× `do increment` (to the max),
    `do addToCart`, `do goBack`, `do selectProduct {"id":"mug"}`, `do addToCart`,
    `do openURL {"url":"https://x"}` (invalid), `do openURL {"url":"reflexshop://cart"}`,
    `tree`, `do remove {"productID":"tee"}`, `do checkout`, `do checkout` (empty, no-op),
    `do selectTab {"tab":"nope"}`, `do openURL {"url":"reflexshop://product/cap"}`,
    `{"cmd":"do","action":"goBack"}`.
  - `empty`, `flaky` and `failing` each cover `ls`, `do retry` and `ls`.

- [ ] **Step 3: Write `contract.test.mjs`.**
  - For each scenario, `runScript('ios', …)` and `runScript('android', …)`, then
    `assert.deepStrictEqual` on each response pair, with the message naming the command.
  - If a platform's binary is missing, `t.skip("build the <platform> CLI first: make …")`.
  - Add one sanity test that always runs against iOS alone: the standard script's
    responses contain the strings `×` and `—` (this pins Review Focus 1 on the reader side).

- [ ] **Step 4: Run**

Run: `cd journeys && node --test`
Expected: the journeys pass; the contract test is **skipped** ("build the android CLI
first"); the iOS sanity test passes.

- [ ] **Step 5: Commit** `Add the shared contract and a cross-platform contract test`.

---

### Task 2: Gradle scaffold for the JVM modules

**Files:**
- Create: `android/settings.gradle.kts`, `android/build.gradle.kts`,
  `android/gradle.properties`, `android/gradle/libs.versions.toml`, the wrapper,
  `android/{core,introspection,fixtures,cli}/build.gradle.kts`, `android/.gitignore`
- Modify: `Makefile` (an `android-test-unit` target; `JAVA_HOME` defaults to
  `/Applications/Android Studio.app/Contents/jbr/Contents/Home`)

**Interfaces:**
- Produces Gradle projects `:core`, `:introspection` (→ core), `:fixtures` (→ core), and
  `:cli` (application, `mainClass = dev.reflexarch.shop.cli.MainKt`,
  `applicationName = reflex`, → core, introspection, fixtures).
- `:app` is included only when the Gradle property `reflex.jvmOnly` isn't `true` (Task 10
  adds it).

- [ ] **Step 1: Bootstrap the wrapper.** Use `brew install gradle` (one time) and then
  `gradle wrapper` in `android/`, choosing the newest stable Gradle that runs on Java 25.
  Then pick the latest stable Kotlin, kotlinx.coroutines, kotlinx.serialization and JUnit
  in the version catalog. Set the JVM bytecode target to 17.
- [ ] **Step 2: Add a placeholder test** in `:core`
  (`ScaffoldTest.kt`, `assertEquals(2, 1 + 1)`).
- [ ] **Step 3: Run** `make android-test-unit`. Expected: `BUILD SUCCESSFUL`, 1 test passed.
- [ ] **Step 4: Commit** `Scaffold the Android Gradle build (JVM modules)`.

---

### Task 3: Core models, money and deep links

**Files:**
- Create: `core/…/Models.kt`, `core/…/navigation/DeepLink.kt`
- Test: `core/src/test/…/DeepLinkTest.kt`, `MoneyTest.kt` (delete `ScaffoldTest.kt`)

**Interfaces (Produces):**
- `@Serializable data class Product(val id: String, val title: String, val summary: String, val priceCents: Int)`
- `object Money { fun format(cents: Int): String }`
- `@Serializable data class CartLine(val product: Product, val quantity: Int)`
- `sealed interface DeepLink { data class Product(val id: String) : DeepLink; data object Cart : DeepLink; companion object { const val SCHEME = "reflexshop"; fun parse(url: String): DeepLink? } }`
  This parses with `java.net.URI` (case-insensitive scheme; host + path segments).

- [ ] **Step 1: Write the failing tests.** These mirror `DeepLinkTests.swift` row for row:
  - Accepted: `reflexshop://product/tee` → `Product("tee")`, `reflexshop://cart` → `Cart`,
    and `REFLEXSHOP://cart` → `Cart`.
  - Rejected (`null`): `https://example.com/product/tee`, `reflexshop://product`,
    `reflexshop://product/tee/extra`, `reflexshop://cart/extra`, `reflexshop://settings`.
  - Also: `parse("not a url")` returns `null` and doesn't throw.
  - `MoneyTest`: `format(0)=="$0.00"`, `format(905)=="$9.05"`, `format(2500)=="$25.00"`.
- [ ] **Step 2: Run** `make android-test-unit`. Expected: compile failure (types missing).
- [ ] **Step 3: Implement** the types above.
- [ ] **Step 4: Run** the tests. Expected: all pass.
- [ ] **Step 5: Commit** `Core: models, money and deep links`.

---

### Task 4: Runtime, logging and the ViewModel base

**Files:**
- Create: `core/…/Logging.kt`, `core/…/Runtime.kt`, `core/…/ViewModel.kt`,
  `core/…/Services.kt`
- Test: `core/src/test/…/ViewModelTest.kt`

**Interfaces (Produces):**
- `enum class LogCategory { ViewModel, Navigation, Cart, Persistence, Network, Introspection }`
- `enum class LogLevel { Debug, Info, Notice, Error }`
- The `ReflexLog` interface:
  - `val includePayloads: Boolean`
  - `fun log(category: LogCategory, level: LogLevel, message: () -> String)`
  - `fun beginSection(name: String, cookie: Int)`
  - `fun endSection(name: String, cookie: Int)`
  - `companion object { val None: ReflexLog }`
- `val ReflexJson: Json` (in `Runtime.kt`; `encodeDefaults = true`, `explicitNulls = false`).
  It's shared by state encoding, introspection input decoding and persistence.
- `class EffectTracker { val pending: Int; internal fun begin(); internal fun end(); suspend fun awaitIdle(timeout: Duration = 5.seconds): Boolean }`
- `class ReflexRuntime(val scope: CoroutineScope, val log: ReflexLog = ReflexLog.None, val tracker: EffectTracker = EffectTracker())`
- `data class Next<S, E>(val state: S, val effects: List<E> = emptyList())`
- `abstract class ViewModel<S, A, M, E>(initial: S, protected val runtime: ReflexRuntime, private val stateSerializer: KSerializer<S>, private val wrap: (A) -> M)`:
  - `val state: StateFlow<S>`
  - `fun send(action: A)`
  - `internal fun dispatch(message: M)`
  - `internal abstract fun update(state: S, message: M): Next<S, E>`
  - `protected abstract suspend fun perform(effect: E)`
  - `fun stateJson(): JsonElement`, using `ReflexJson`
- Services:
  - `interface CatalogService { suspend fun fetchProducts(): List<Product> }`
  - `class CatalogError(override val message: String) : Exception(message)`, with
    equality on the message
  - `interface Haptics { fun success() }`
  - `interface CartPersistence { fun load(): List<CartLine>; suspend fun save(lines: List<CartLine>) }`
  - `class Dependencies(val catalog: CatalogService, val haptics: Haptics, val cartPersistence: CartPersistence? = null, val log: ReflexLog = ReflexLog.None)`

Behaviour (as in Swift `ViewModel.swift`):
- `dispatch` runs `update`, publishes the new state only if it changed, and launches each
  effect on `runtime.scope`, wrapped in `tracker.begin/end` and `log.beginSection/endSection("Effect", cookie)`.
- It logs actions at Info (the case name, plus the payload only if `includePayloads`), and
  messages and state at Debug (state as `stateJson()`).

- [ ] **Step 1: Write the failing test** `ViewModelTest`. It uses a tiny counter VM
  defined in the test:
  - `send(Increment)` updates `state.value`.
  - An effect's result message arrives after `tracker.awaitIdle()` returns true.
  - An unchanged state doesn't emit (collect into a list under
    `runTest(UnconfinedTestDispatcher())`).
  - `pending` returns to 0.
- [ ] **Step 2: Run.** Expected: compile failure.
- [ ] **Step 3: Implement** the interfaces above.
- [ ] **Step 4: Run.** Expected: pass.
- [ ] **Step 5: Commit** `Core: runtime, logging and the ViewModel base`.

---

### Task 5: Fixtures

**Files:**
- Create: `fixtures/src/main/kotlin/dev/reflexarch/shop/fixtures/Fixtures.kt`
- Modify: `core/build.gradle.kts` (`testImplementation(project(":fixtures"))`; Gradle
  resolves this fine because `:fixtures` depends only on `:core`'s main code)

**Interfaces (Produces):**
- `class FixtureCatalog(val scenario: Scenario = Scenario.STANDARD, val latency: Duration = Duration.ZERO) : CatalogService`
  - `enum class Scenario { STANDARD, EMPTY, FAILING, FLAKY; companion object { fun parse(name: String): Scenario? } }`,
    parsing lowercase names
  - `companion object { val PRODUCTS: List<Product> }`, holding the 4 Swift fixture
    products verbatim (ids, titles, summaries, cents)
  - FLAKY fails only the first call
- `class RecordingHaptics : Haptics { var successCount: Int; private set }`
- `class InMemoryCartPersistence(initial: List<CartLine> = emptyList()) : CartPersistence { val savedLines: List<CartLine> }` (thread-safe)
- `fun fixtureDependencies(scenario: FixtureCatalog.Scenario = STANDARD, cart: CartPersistence? = null, log: ReflexLog = ReflexLog.None): Dependencies`

- [ ] **Step 1: Write the failing test** `core/src/test/…/FixtureCatalogTest.kt`:
  - `flakyFailsOnceThenSucceeds`: the first call throws a
    `CatalogError("Couldn't reach the store. Check your connection.")`, and the second
    returns 4 products.
  - `parseIsLowercase`: `parse("flaky") == FLAKY`, `parse("FLAKY") == null`.
- [ ] **Step 2: Run.** Expected: compile failure. **Step 3: Implement. Step 4: Run.** Expected: pass.
- [ ] **Step 5: Commit** `Fixtures: catalog scenarios, recording haptics, in-memory cart`.

---

### Task 6: Screens and the cart store

**Files:**
- Create: `core/…/CartStore.kt`, `core/…/screens/{ProductList,ProductDetail,Cart}.kt`
- Test: `core/src/test/…/ReducerTest.kt`, `PersistenceTest.kt` (using the fixtures)

**Interfaces (Produces):** Names and fields mirror Swift exactly.

- **ProductList**
  - `@Serializable data class ProductListState(isLoading=true, rows: List<Row>=emptyList(), errorMessage: String?=null, emptyMessage: String?=null, @Transient catalog: List<Product>=emptyList(), @Transient pendingProductID: String?=null)`
    with `@Serializable data class Row(id, title, price)`.
  - `sealed interface ProductListAction { data object Retry; data class SelectProduct(val id: String) }`
  - `sealed interface ProductListMessage { data class View(val action: ProductListAction); data object Started; data class Loaded(val result: Result<List<Product>>); data class DeepLinked(val productID: String) }`
  - `sealed interface ProductListEffect { data object FetchProducts; data class OpenProduct(val product: Product) }`
  - `class ProductListViewModel(catalog: CatalogService, runtime: ReflexRuntime, onOpenProduct: (Product) -> Unit)`,
    with `internal fun open(productID: String)`. It dispatches `Started` in `init`.
- **ProductDetail**
  - `@Serializable data class ProductDetailState private constructor(productID, title, summary, price, quantity: Int, canDecrement: Boolean, canIncrement: Boolean, confirmation: String? = null)`.
    A private constructor (with consistent copy visibility) means quantity can only change
    through `fun withQuantity(value: Int): ProductDetailState`, which clamps to
    `1..MAX_QUANTITY` and sets the flags.
    Also `companion object { const val MAX_QUANTITY = 10; fun initial(product: Product): ProductDetailState }`.
  - `sealed interface ProductDetailAction { Increment; Decrement; AddToCart }`
  - `ProductDetailMessage { View(action); Added(quantity: Int) }`
  - `ProductDetailEffect { AddToCart(quantity: Int) }`
  - `class ProductDetailViewModel(product: Product, cart: CartStore, haptics: Haptics, runtime: ReflexRuntime)`
- **Cart**
  - `@Serializable data class CartState(lines: List<Line>=emptyList(), itemCount: Int=0, total: String="$0.00", orderConfirmation: String?=null)`
    with `Line(productID, title, quantity, lineTotal)`.
  - `CartAction { Remove(productID); Checkout }`
  - `CartMessage { View(action); CartChanged(lines: List<CartLine>); OrderPlaced(totalCents: Int) }`
  - `CartEffect { Remove(productID); Checkout }`
  - `class CartViewModel(cart: CartStore, haptics: Haptics, runtime: ReflexRuntime)`
- **CartStore**
  - `class CartStore(persistence: CartPersistence?, runtime: ReflexRuntime)`
  - `val lines: List<CartLine>`, `val totalCents: Int`, `val itemCount: Int`
  - `fun observe(observer: (List<CartLine>) -> Unit)` calls the observer immediately
  - `fun add(product: Product, quantity: Int)`, `fun remove(productID: String)`, `fun clear()`
  - `suspend fun awaitPendingSave()`
  - Saves are chained: each save job joins the previous one before writing.

The reducer rules are copied from the Swift screens: the pending deep link,
`emptyMessage`, checkout ignored on an empty cart, a non-empty `CartChanged` clearing
`orderConfirmation`, and the strings in Global Constraints.

- [ ] **Step 1: Write the failing tests.** These mirror `ReducerTests.swift` and
  `PersistenceTests.swift`:
  - `quantityIsClampedAndButtonsFollow`
  - `addToCartIsAnEffectNotAStateChange` (quantity 2)
  - `checkoutWithEmptyCartDoesNothing`
  - `deepLinkWhileLoadingOpensProductOnceLoaded` ("mug")
  - `emptyCatalogSaysSo`
  - `confirmationText`: after `Added(2)` on "Reflex Tee",
    `confirmation == "Added 2 × Reflex Tee to cart"` and `quantity == 1`
  - `cartIsSavedAndRestoredOnNextLaunch` (itemCount 2, total `"$50.00"`), using
    `InMemoryCartPersistence`
  - `rapidChangesSaveInOrder` (saved ids `["mug","cap","socks"]`)
- [ ] **Step 2: Run.** Expected: compile failure.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run.** Expected: pass.
- [ ] **Step 5: Commit** `Core: screens and cart store`.

---

### Task 7: Navigation

**Files:**
- Create: `core/…/navigation/{ProductsStack,AppRoot}.kt`
- Test: `core/src/test/…/NavigationTest.kt`

**Interfaces (Produces):**
- `@Serializable enum class AppTab { @SerialName("products") PRODUCTS, @SerialName("cart") CART }`
- `class ProductsStack(catalog: CatalogService, cart: CartStore, haptics: Haptics, runtime: ReflexRuntime)`:
  - `val root: ProductListViewModel`
  - `val path: StateFlow<List<ProductDetailViewModel>>`
  - `fun push(product: Product)`, `fun goBack()` (no-op when empty), `fun popToRoot()`
  - `fun setPath(newPath: List<ProductDetailViewModel>)`
- `class AppRoot(dependencies: Dependencies, scope: CoroutineScope)`:
  - `val runtime: ReflexRuntime`
  - `val selectedTab: StateFlow<AppTab>`
  - `val cartStore: CartStore`, `val products: ProductsStack`, `val cart: CartViewModel`
  - `fun select(tab: AppTab)` (no-op when it's already selected)
  - `fun open(link: DeepLink)`
  - `fun handleBack(): Boolean` (Review Focus 3): pops when the path isn't empty;
    otherwise on CART selects PRODUCTS; otherwise returns `false`

- [ ] **Step 1: Write the failing tests:**
  - `deepLinkToProductFromCartTab` lands on detail "cap" with tab PRODUCTS.
  - `deepLinkToCart` selects CART.
  - `handleBackPopsThenSwitchesTabThenExits`: a sequence of states with return values
    `true, true, false`.
- [ ] **Step 2: Run.** Expected: compile failure. **Step 3: Implement. Step 4: Run.** Expected: pass.
- [ ] **Step 5: Commit** `Core: navigation, deep links and back handling`.

---

### Task 8: Introspection and the debug server

**Files:**
- Create: `introspection/…/{Node,Nodes,Introspector,DebugServer}.kt`
- Test: `introspection/src/test/…/JourneyTest.kt`, `DebugServerTest.kt`

**Interfaces (Produces):**
- `class IntrospectionAction(val name: String, val title: String, val inputSchema: Map<String, String>?, internal val invoke: (JsonElement?) -> Unit)`, with factories:
  - `plain(name, title, body: () -> Unit)`
  - `inline fun <reified I> input(name, title, schema: Map<String,String>, crossinline body: (I) -> Unit)`.
    This decodes with `ReflexJson` and throws `InvalidInput(name, schema)` on any failure.
- `class IntrospectionNode(val name: String, val state: JsonElement, val actions: List<IntrospectionAction> = emptyList(), val lends: List<IntrospectionAction> = emptyList(), val child: IntrospectionNode? = null)`
- `fun AppRoot.introspect(): IntrospectionNode`, plus internal node builders per VM and
  for `ProductsStack`. Tabs state: `{"selectedTab": "...", "cartBadge": "<itemCount as string>"}`.
  The ProductsStack state is `{"depth": n}`. Inputs are `@Serializable` classes:
  `ProductIdInput(id)`, `CartLineInput(productID)`, `TabInput(tab: AppTab)`, and
  `DeepLinkInput(url: String)`, which is validated through `DeepLink.parse` (invalid →
  `InvalidInput`).
- `class Introspector(private val root: () -> IntrospectionNode, private val tracker: EffectTracker, private val log: ReflexLog = ReflexLog.None)`:
  - `suspend fun handle(line: String, pretty: Boolean = false): String`
  - It must be called on the ViewModels' thread.
  - `companion object { fun forApp(app: AppRoot): Introspector }`
- `class DebugServer(private val introspector: Introspector, private val vmDispatcher: CoroutineDispatcher, private val port: Int = DEFAULT_PORT, private val log: ReflexLog = ReflexLog.None)`:
  - `fun start(scope: CoroutineScope)`, `fun stop()`, `val boundPort: Int`
  - `companion object { const val DEFAULT_PORT = 9876 }`
  - It binds `127.0.0.1`, accepts on `Dispatchers.IO`, and handles one client at a time,
    reading lines and running `withContext(vmDispatcher) { introspector.handle(line) }`.
  - It survives client disconnects and `IOException`s.

Command parsing, lend merging, error strings and response shapes come verbatim from
`docs/contract.md`.

- [ ] **Step 1: Write the failing tests.** `JourneyTest` ports `JourneyTests.swift` one to
  one, using an in-process driver on a single-thread dispatcher:
  - `browseAddAndCheckout` (`"$50.00"`, `"Order placed — $50.00"`, haptics 1)
  - `goBackIsLentByTheStackOnlyWhenThereIsSomewhereToGo`
  - `unavailableActionsAreRefusedWithAList`
  - `malformedInputNeverReachesTheViewModel` (`expected == {"id":"string"}`)
  - `deepLinksNavigateFromAnywhere`
  - `emptyCatalogTellsTheUser`
  - `networkFailureThenRetry`

  `DebugServerTest` (Review Focus 5) starts the server on port 0:
  - Client A sends `ls`, reads a line, and disconnects mid-way through a second command.
  - Client B then sends `do selectProduct {"id":"tee"}` and gets `"screen":"ProductDetail"`.
  - Assert no exceptions escaped.
- [ ] **Step 2: Run.** Expected: compile failure. **Step 3: Implement. Step 4: Run.** Expected: pass.
- [ ] **Step 5: Commit** `Introspection: nodes, line protocol and debug server`.

---

### Task 9: The Kotlin CLI, plus shared journeys and the contract on Android headless

**Files:**
- Create: `cli/…/Main.kt`, `cli/…/SocketClient.kt`
- Modify: `Makefile` (`android-cli`, `test-journeys` per platform, `test-contract`, `test`),
  `journeys/package.json` scripts

**Interfaces:**
- Consumes `fixtureDependencies`, `AppRoot`, `Introspector.forApp`, `DebugServer.DEFAULT_PORT`.
- Produces `android/cli/build/install/reflex/bin/reflex` with the flags
  `--catalog <scenario>`, `--pretty`, `--connect [port]`, `--verbose` and `--help`. The
  behaviour matches Swift `main.swift`:
  - Wait for idle before reading.
  - Skip blank lines; `exit` or `quit` ends the session.
  - One response line per command, through an explicit
    `PrintStream(FileOutputStream(FileDescriptor.out), true, UTF_8)`.
  - `--verbose` logs to stderr.

- [ ] **Step 1: Run the contract test to see it fail usefully.** Build the CLI stub first
  (`main` prints nothing), then run
  `cd journeys && REFLEX_PLATFORM=android node --test`.
  Expected: journeys fail (no output); the contract test runs and fails on the first
  command.
- [ ] **Step 2: Implement** `Main.kt` and `SocketClient.kt` (blocking `java.net.Socket`,
  UTF-8, same messages as Swift `SocketClient`).
- [ ] **Step 3: Run everything headless, under a hostile locale** (Review Focus 1):

Run: `LANG=C LC_ALL=C make test`
Expected: Swift tests, Gradle tests, journeys ×2 platforms and the contract test all pass,
with 0 skipped in the contract test.

- [ ] **Step 4: Commit** `CLI for Android: one journey file and one contract, two cores`.

---

### Task 10: The Compose app

**Files:**
- Modify: `android/settings.gradle.kts` (include `:app`), `libs.versions.toml` (AGP,
  Compose BOM, Navigation 3, lifecycle, activity-compose, core-ktx, tracing)
- Create, in `app/src/main/kotlin/dev/reflexarch/shop/`:
  - `ReflexShopApplication.kt`, `AppContainer.kt`, `MainActivity.kt`
  - `ui/theme/Theme.kt`
  - `ui/{RootScreen,ProductListScreen,ProductDetailScreen,CartScreen}.kt`
  - `services/{DemoCatalogService,FileCartPersistence,DeviceHaptics,LogcatReflexLog}.kt`
  - `AndroidManifest.xml` with the `reflexshop://` intent filter, `singleTop`
- Create: `app/src/release/kotlin/…/DebugHooks.kt` (no-op), and
  `app/src/debug/kotlin/…/DebugHooks.kt` (filled in Task 11; for now the same no-op),
  `app/src/debug/kotlin/…/Previews.kt`
- Create: `app/src/main/kotlin/…/ui/BackNavigation.kt` with
  `fun handleSystemBack(root: AppRoot, finish: () -> Unit)`. It calls `finish()` only when
  `root.handleBack()` returns `false`. `MainActivity`'s back callback is a one-line call
  to it.
- Test: `app/src/test/kotlin/…/BackBehaviourTest.kt`, a plain JVM unit test of
  `handleSystemBack` with fixture dependencies:
  - detail → `finish` isn't called and the path is empty
  - Cart tab → `finish` isn't called and the tab is PRODUCTS
  - product list → `finish` is called once

**Interfaces:**
- `class AppContainer(context: Context)`:
  - `val root: AppRoot`, built with `DemoCatalogService` (700 ms delay and the 6 Swift demo
    products verbatim), `DeviceHaptics`, `FileCartPersistence(context.filesDir)` and
    `LogcatReflexLog(includePayloads = BuildConfig.DEBUG)`.
  - `val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)`
- `object DebugHooks { fun onAppCreated(container: AppContainer); fun onLaunchIntent(intent: Intent, container: AppContainer) }`
- `FileCartPersistence(dir: File)`: `AtomicFile(File(dir, "cart.json"))`. `load` is sync
  and returns `[]` on a missing or corrupt file (logging an Error); `save` runs on
  `Dispatchers.IO`. It also has `fun deleteSavedCart()`.
- `LogcatReflexLog`: tag `ReflexShop/<Category>`, and `androidx.tracing.Trace.beginAsyncSection/endAsyncSection`.
- The UI follows the iOS screens one to one:
  - Edge-to-edge (`enableEdgeToEdge()`), Material 3 with dynamic colour on Android 12
    and later, and large top bars.
  - `ProductList`: loading / error with a Retry button / empty / list.
  - Detail: quantity buttons enabled from `canIncrement`/`canDecrement`, Add to cart, and a
    confirmation row with `liveRegion = Polite`.
  - Cart: swipe to remove plus a Remove action, total, Checkout, order confirmation, and
    rows using `mergeDescendants`.
  - `NavigationBar` with a badge.
  - `NavDisplay` over `products.path`.
  - `BackHandler`/predictive back → `root.handleBack()`, and the activity finishes on
    `false`.
- Previews: loaded, loading, error, empty, detail, cart with items and empty cart, from
  `fixtureDependencies` (`debugImplementation(project(":fixtures"))`).

- [ ] **Step 1: Write `BackBehaviourTest`; run** `cd android && ./gradlew :app:testDebugUnitTest`.
  Expected: fail.
- [ ] **Step 2: Implement** the app.
- [ ] **Step 3: Run** `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease :app:lintDebug`.
  Expected: pass, and both APKs build.
- [ ] **Step 4: Prove the debug server isn't in release:**

Run: `unzip -p app/build/outputs/apk/release/*.apk classes*.dex | strings | grep -c DebugServer`
Expected: `0`.
- [ ] **Step 5: Commit** `Android app: Compose UI on the Reflex core`.

---

### Task 11: Real build on the emulator

**Files:**
- Modify: `app/src/debug/…/DebugHooks.kt`. It starts `DebugServer(Introspector.forApp(root), Dispatchers.Main.immediate)`
  on `onAppCreated`, and on `onLaunchIntent` with the extra `reset_state=true`, it deletes
  the saved cart before the root loads. **The order matters:** `AppContainer` reads the
  extra through `DebugHooks` before building `AppRoot`.
- Modify: `Makefile` with these targets:
  - `android-emulator`: create AVD `ReflexShop` from the latest stable Google APIs arm64
    image via `sdkmanager`/`avdmanager` if missing, then boot it.
  - `android-run`: `installDebug`, then
    `adb shell am start -n dev.reflexarch.shop/.MainActivity`.
  - `android-test-emulator`: force-stop, start with `--ez reset_state true`, run
    `adb forward tcp:9877 tcp:9876`, then
    `REFLEX_PLATFORM=android REFLEX_PORT=9877 node --test`.
  - `android-logs`: `adb logcat -s 'ReflexShop/*'`.
  - `android-deeplink URL=…`: `adb shell am start -a android.intent.action.VIEW -d …`.
  - `connect PLATFORM=android`: the CLI with `--connect 9877`.

- [ ] **Step 1: Boot and install:** `make android-emulator && make android-run`.
  Expected: the app is on screen, and Logcat shows
  `Debug server listening on 127.0.0.1:9876`.
- [ ] **Step 2: Shared journeys on the emulator:** `make android-test-emulator`.
  Expected: 3 pass, 1 skipped (the fixture-only network test). Then
  `make ios-test-sim`, expecting the same result, with **the same journey file**.
- [ ] **Step 3: Review Focus 4 (deep links):**
  - Cold start: `adb shell am force-stop dev.reflexarch.shop`, then
    `make android-deeplink URL=reflexshop://product/mug`. Within 3 s, `connect` with `ls`
    shows `ProductDetail` / `"productID":"mug"`.
  - Warm start: with the app on the Cart tab, `make android-deeplink URL=reflexshop://product/cap`
    lands on "cap".
- [ ] **Step 4: Review Focus 2 (rotation):** on the detail screen with quantity 3,
  `adb shell settings put system accelerometer_rotation 0 && adb shell settings put system user_rotation 1`.
  Expected: `ls` still shows `ProductDetail` with quantity 3, and the socket still answers.
  Rotate back.
- [ ] **Step 5: Screenshots** of the list, detail and cart on both platforms, for the README.
- [ ] **Step 6: Commit** `Android: debug socket, emulator journeys, deep links`.

---

### Task 12: README, CI, licence, and local review

**Files:**
- Create: `LICENSE` (MIT, `Copyright (c) 2026 GlennBrann`), `docs/images/*.png`
- Modify: `README.md` (rewritten), `.github/workflows/ci.yml`

- [ ] **Step 1: CI with four jobs:**
  - `core-ios` (macos-latest): `make ios-test-swift test-journeys-ios`.
  - `core-android` (ubuntu-latest, `actions/setup-java` temurin 21, **no Android SDK**):
    `./gradlew -Preflex.jvmOnly=true :core:test :introspection:test :fixtures:test :cli:installDist`,
    then `REFLEX_PLATFORM=android node --test` in `journeys/`.
  - `app-ios` (macos-latest): `make ios-build`.
  - `app-android` (ubuntu-latest + `android-actions/setup-android`):
    `./gradlew :app:assembleDebug :app:lintDebug`.

  The contract test is local-only for now; it needs both CLIs on one machine. Document
  that.
- [ ] **Step 2: Rewrite the README.**
  - What Reflex is, with a link and credit to the article, plus the line "an independent
    learning project, not affiliated with Shopify".
  - The repo map and the four pillars.
  - A side-by-side Swift ↔ Kotlin table (ViewModel, State, Action/Message, Effect,
    Observation ↔ StateFlow, `@MainActor` ↔ main-thread confinement,
    `os.Logger` ↔ `ReflexLog`/Logcat, signposts ↔ Perfetto sections,
    `#if DEBUG` ↔ `src/debug`, NavigationStack ↔ Navigation 3).
  - "Two proofs" (journeys and contract).
  - Quick start for each platform; the modern practices on each platform; the testing
    trophy; exercises (including "add a field to one platform and watch the contract
    test catch it"); simplifications.
  - Screenshots.
- [ ] **Step 3: Run the full local verification:** `make test`, `make ios-build`,
  `cd android && ./gradlew :app:assembleDebug :app:lintDebug`, and
  `make android-test-emulator`. Expected: all green.
- [ ] **Step 4: Commit** `README for both platforms, CI and MIT licence`.
- [ ] **Step 5: Hand to the owner for review.** Stop here. Don't create a repo.

---

### Task 13: Publish (only on the owner's explicit go-ahead)

- [ ] **Step 1:** `gh repo create GlennBrann/reflex-shop --public --source=. --remote=origin --description "<one line>" --push`
- [ ] **Step 2:** Watch the first CI run; fix anything that fails and push the fixes.
- [ ] **Step 3:** Report the repo URL and the CI status to the owner.
