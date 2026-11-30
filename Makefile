# Everyday commands. Run `make` to list them.
#
# The same targets run in CI (.github/workflows/ci.yml), so "works on my machine"
# and "works in CI" mean the same thing.

# Which platform `make cli` / `make connect` drive: ios or android.
PLATFORM ?= ios

# --- iOS settings ---
IOS_BUNDLE_ID := dev.reflexarch.shop
IOS_LOG_PREDICATE := subsystem == "dev.reflexarch.shop"
# Which iOS simulator to use. "booted" picks a booted one; with several booted, pass a
# name or UDID instead, e.g.  make ios-test-sim SIM="iPhone 17"
SIM ?= booted

# --- Android settings ---
# Android builds use the Java that ships inside Android Studio, unless you've set your own,
# and the Android SDK that Android Studio's setup wizard installed.
export JAVA_HOME ?= /Applications/Android Studio.app/Contents/jbr/Contents/Home
export ANDROID_HOME ?= $(HOME)/Library/Android/sdk
ADB := $(ANDROID_HOME)/platform-tools/adb
EMULATOR := $(ANDROID_HOME)/emulator/emulator
GRADLE := cd android && ./gradlew --console=plain
ANDROID_APP_ID := dev.reflexarch.shop
# Which emulator to boot. Defaults to the first one Android Studio created.
AVD ?= $(shell "$(EMULATOR)" -list-avds 2>/dev/null | head -1)
ANDROID_LOG_TAGS := ReflexShop/ViewModel:V ReflexShop/Navigation:V ReflexShop/Cart:V \
	ReflexShop/Persistence:V ReflexShop/Network:V ReflexShop/Introspection:V

.DEFAULT_GOAL := help
.PHONY: help test cli connect test-contract test-sdk demo \
	ios-project ios-open ios-build ios-run ios-test-swift ios-cli-build test-journeys-ios ios-test-sim ios-logs ios-deeplink \
	android-test-unit android-cli test-journeys-android android-test-app android-open android-emulator android-run \
	android-test-emulator android-logs android-deeplink

help: ## List the available commands
	@grep -E '^[a-z-]+:.*## ' $(MAKEFILE_LIST) | awk 'BEGIN {FS = ":.*## "} {printf "  \033[1m%-22s\033[0m %s\n", $$1, $$2}'

# ---------------------------------------------------------------------------
# Both platforms
# ---------------------------------------------------------------------------

test: ios-test-swift android-test-unit test-journeys-ios test-journeys-android test-contract test-sdk ## Every headless test, both platforms (no simulator or emulator). This is the PR gate.

test-contract: ios-cli-build android-cli ## Both headless cores must give identical answers to one script
	@# LANG=C: a non-UTF-8 locale, so a CLI that relied on the default encoding would garble × and —.
	cd journeys && LANG=C LC_ALL=C node --test contract.test.mjs

test-sdk: ## Tests for the journey SDK itself
	cd journeys && node --test sdk.test.mjs

demo: ## Record the README demo GIF: the same CLI commands driving both apps (both must be running)
	python3 scripts/record-demo.py $(SIM)

cli: ## Drive a headless core interactively (PLATFORM=ios|android)
ifeq ($(PLATFORM),android)
	@$(MAKE) --no-print-directory android-cli
	android/cli/build/install/reflex/bin/reflex --pretty
else
	cd ios/ReflexKit && swift run reflex --pretty
endif

connect: ## Drive the running app interactively (PLATFORM=ios|android)
ifeq ($(PLATFORM),android)
	@$(MAKE) --no-print-directory android-cli
	"$(ADB)" forward tcp:9877 tcp:9876
	android/cli/build/install/reflex/bin/reflex --connect 9877
else
	cd ios/ReflexKit && swift run reflex --connect
endif

# ---------------------------------------------------------------------------
# iOS
# ---------------------------------------------------------------------------

ios-project: ## Generate ios/App/ReflexShop.xcodeproj from ios/App/project.yml
	cd ios/App && xcodegen

ios-open: ios-project ## Generate the Xcode project and open it
	open ios/App/ReflexShop.xcodeproj

ios-test-swift: ## Swift unit + journey tests for the iOS core
	cd ios/ReflexKit && swift test

ios-cli-build:
	cd ios/ReflexKit && swift build --product reflex

test-journeys-ios: ios-cli-build ## Shared journeys against the headless iOS core
	cd journeys && REFLEX_PLATFORM=ios node --test journeys.test.mjs

ios-build: ios-project ## Build the iOS app for the simulator (no signing)
	xcodebuild -project ios/App/ReflexShop.xcodeproj -scheme ReflexShop \
		-destination 'generic/platform=iOS Simulator' CODE_SIGNING_ALLOWED=NO build

ios-run: ios-project ## Build the iOS app, install it on the simulator and launch it
	xcodebuild -project ios/App/ReflexShop.xcodeproj -scheme ReflexShop \
		-destination 'generic/platform=iOS Simulator' -derivedDataPath .build-app -quiet build
	xcrun simctl install $(SIM) .build-app/Build/Products/Debug-iphonesimulator/ReflexShop.app
	xcrun simctl launch --terminate-running-process $(SIM) $(IOS_BUNDLE_ID)

ios-test-sim: ios-cli-build ## Relaunch the iOS app fresh in the simulator, then run the shared journeys against it
	@# --terminate-running-process: start from a fresh process, even if the app is open.
	@# --reset-state: the app (Debug only) deletes its saved cart before loading.
	xcrun simctl launch --terminate-running-process $(SIM) $(IOS_BUNDLE_ID) --reset-state > /dev/null \
		|| (echo "Couldn't launch $(IOS_BUNDLE_ID) on '$(SIM)'. Install it first with: make ios-run" && exit 1)
	cd journeys && REFLEX_PLATFORM=ios REFLEX_PORT=9876 node --test journeys.test.mjs

ios-logs: ## Stream the iOS app's os.Logger output from the booted simulator
	xcrun simctl spawn $(SIM) log stream --level debug --style compact --predicate '$(IOS_LOG_PREDICATE)'

ios-deeplink: ## Open a deep link in the simulator, e.g. make ios-deeplink URL=reflexshop://product/mug
	xcrun simctl openurl $(SIM) '$(or $(URL),reflexshop://product/tee)'

# ---------------------------------------------------------------------------
# Android
# ---------------------------------------------------------------------------

android-test-unit: ## Kotlin unit + journey tests for the Android core (plain JVM, no Android SDK needed)
	$(GRADLE) -Preflex.jvmOnly=true test

android-cli: ## Build the Android `reflex` CLI (android/cli/build/install/reflex/bin/reflex)
	$(GRADLE) -q -Preflex.jvmOnly=true :cli:installDist

test-journeys-android: android-cli ## Shared journeys against the headless Android core
	cd journeys && REFLEX_PLATFORM=android node --test journeys.test.mjs

android-test-app: ## Android app unit tests, debug + release builds, lint, and a check that release has no debug code
	$(GRADLE) :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease :app:lintDebug
	scripts/check-release-apk.sh android/app/build/outputs/apk/release/app-release-unsigned.apk

android-open: ## Open the Android project in Android Studio
	open -a "Android Studio" android

android-emulator: ## Boot the Android emulator and wait until it's ready (AVD=<name> to pick one)
	@scripts/android-emulator.sh "$(EMULATOR)" "$(ADB)" "$(AVD)"

android-run: ## Build the Android app, install it on the emulator and launch it
	$(GRADLE) :app:installDebug
	"$(ADB)" shell am start -n $(ANDROID_APP_ID)/.MainActivity

android-test-emulator: android-cli ## Relaunch the Android app fresh on the emulator, then run the shared journeys against it
	@# force-stop + reset_state: a fresh process with an empty cart. -W waits until it's up.
	"$(ADB)" shell am force-stop $(ANDROID_APP_ID)
	"$(ADB)" shell am start -W -n $(ANDROID_APP_ID)/.MainActivity --ez reset_state true > /dev/null \
		|| (echo "Couldn't launch $(ANDROID_APP_ID). Install it first with: make android-run" && exit 1)
	"$(ADB)" forward tcp:9877 tcp:9876
	cd journeys && REFLEX_PLATFORM=android REFLEX_PORT=9877 node --test journeys.test.mjs

android-logs: ## Stream the Android app's Reflex logs (Logcat, every ReflexShop/* tag)
	"$(ADB)" logcat -v time $(ANDROID_LOG_TAGS) '*:S'

android-deeplink: ## Open a deep link on the emulator, e.g. make android-deeplink URL=reflexshop://product/mug
	"$(ADB)" shell am start -a android.intent.action.VIEW -d '$(or $(URL),reflexshop://product/tee)' $(ANDROID_APP_ID)
