# Everyday commands. Run `make` to list them.
#
# The same targets run in CI (.github/workflows/ci.yml), so "works on my machine"
# and "works in CI" mean the same thing.

SIM_LOG_PREDICATE := subsystem == "dev.reflexarch.shop"

.DEFAULT_GOAL := help
.PHONY: help project open test test-swift test-journeys test-sim cli connect build-cli build-app logs deeplink

help: ## List the available commands
	@grep -E '^[a-z-]+:.*## ' $(MAKEFILE_LIST) | awk 'BEGIN {FS = ":.*## "} {printf "  \033[1m%-14s\033[0m %s\n", $$1, $$2}'

project: ## Generate App/ReflexShop.xcodeproj from App/project.yml
	cd App && xcodegen

open: project ## Generate the project and open it in Xcode
	open App/ReflexShop.xcodeproj

test: test-swift test-journeys ## Run every headless test (no simulator). This is the PR gate.

test-swift: ## Swift unit + journey tests for the core
	cd ReflexKit && swift test

test-journeys: build-cli ## Node journey tests against the headless CLI
	cd test-sdk && node --test

test-sim: build-cli ## The same Node journeys against the app running in the simulator
	cd test-sdk && REFLEX_PORT=9876 node --test

build-cli:
	cd ReflexKit && swift build --product reflex

build-app: project ## Build the iOS app for the simulator (no signing)
	xcodebuild -project App/ReflexShop.xcodeproj -scheme ReflexShop \
		-destination 'generic/platform=iOS Simulator' CODE_SIGNING_ALLOWED=NO build

cli: ## Drive the headless core interactively
	cd ReflexKit && swift run reflex --pretty

connect: ## Drive the app running in the simulator interactively
	cd ReflexKit && swift run reflex --connect

logs: ## Stream the app's os.Logger output from the booted simulator
	xcrun simctl spawn booted log stream --level debug --style compact --predicate '$(SIM_LOG_PREDICATE)'

deeplink: ## Open a deep link in the simulator, e.g. make deeplink URL=reflexshop://product/mug
	xcrun simctl openurl booted '$(or $(URL),reflexshop://product/tee)'
