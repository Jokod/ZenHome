# Zen Home / Android TV kit
ROOT     := $(abspath $(dir $(lastword $(MAKEFILE_LIST))))
APP      := $(ROOT)/app
APK      := $(ROOT)/dist/ZenHome.apk
BT       := $(ROOT)/.local/build-tools
JAVA_HOME_PORTABLE := $(firstword $(wildcard $(BT)/jdk-17*))
ADB      ?= $(firstword $(wildcard $(ROOT)/.local/platform-tools/adb) $(shell command -v adb 2>/dev/null))
TV       ?=

.PHONY: help build apk clean tools doctor web web-dev web-check install-tv ha-docs release-check rollback deploy test-tools test test-web lint check-paths safe-mode reset-limits test-cli test-install release-keygen release-package pin-adb

help:
	@echo "Available targets:"
	@echo "  make build       Build and sign ZenHome.apk (-> dist/ZenHome.apk)"
	@echo "  make apk         Alias of build"
	@echo "  make web         Build the web panel with Vite -> app/src/main/assets/web/"
	@echo "  make web-dev     Vite dev server (API proxy: ZEN_TV=http://IP:8080)"
	@echo "  make release-check   Gate before shipping the APK (signature, versionCode, manifest, tests)"
	@echo "  make rollback TAG=v2.7 [INSTALLED=9]   Rebuild an old version with a higher versionCode"
	@echo "  make test-tools  Download portable Maven + test libraries into .local/test-tools/"
	@echo "  make test        Java tests (Robolectric) + JaCoCo coverage, fails below 100 %"
	@echo "  make test-web    JS tests (Vitest), 100 % coverage required"
	@echo "  make check-paths Fail if a doc, script or CI file cites a path that does not exist"
	@echo "  make lint        javac -Xlint:all, bash -n, shellcheck, PSScriptAnalyzer (when installed)"
	@echo "  make test-cli    Test the toolkit/unbloat.sh command line (fake adb)"
	@echo "  make test-install  Test install.sh end to end (test key, local HTTPS server, booby-trapped archives)"
	@echo "  make release-keygen   Create the release signing key (private key outside the repo, public key committed)"
	@echo "  make release-package  Package and sign the kit for the one-command install (dist/release/)"
	@echo "  make pin-adb     Update the pinned adb version (toolkit/adb-pins.txt)"
	@echo "  make safe-mode TV=192.168.1.50 MODE=on|off|status   Force, lift or show the TV's safe mode"
	@echo "  make reset-limits TV=192.168.1.50   Reset the attempt limits (PIN, APK, screenshots) by restarting Zen Home"
	@echo "  make clean       Remove app/out/ and local build artifacts"
	@echo "  make tools       Download JDK + Android build-tools into .local/build-tools/"
	@echo "  make doctor      Check the required tools"
	@echo "  make web-check   List the web panel assets"
	@echo "  make install-tv TV=192.168.1.50   Install the APK over ADB (network)"
	@echo "  make deploy TV=192.168.1.50   Bump versionCode, rebuild panel + APK, install on the TV"
	@echo "  make ha-docs     Print the path of the Home Assistant examples"

doctor:
	@echo "ROOT=$(ROOT)"
	@printf "javac: "; command -v javac >/dev/null && javac -version 2>&1 || (test -n "$(JAVA_HOME_PORTABLE)" && echo "portable $(JAVA_HOME_PORTABLE)" || echo MISSING)
	@printf "aapt : "; command -v aapt >/dev/null && echo OK || (test -x "$(BT)/android-14/aapt" && echo "portable OK" || echo MISSING)
	@printf "d8   : "; command -v d8 >/dev/null && echo OK || (test -x "$(BT)/android-14/d8" && echo "portable OK" || echo MISSING)
	@printf "adb  : "; test -n "$(ADB)" && echo "$(ADB)" || echo MISSING
	@printf "apk  : "; test -f "$(APK)" && ls -lh "$(APK)" || echo "missing - run make build"

tools:
	@mkdir -p "$(BT)"
	@if [ -z "$(JAVA_HOME_PORTABLE)" ]; then \
	  echo "-> JDK 17..."; \
	  curl -fsSL -o "$(BT)/jdk17.tar.gz" "https://api.adoptium.net/v3/binary/latest/17/ga/linux/x64/jdk/hotspot/normal/eclipse?project=jdk"; \
	  tar -xzf "$(BT)/jdk17.tar.gz" -C "$(BT)"; rm -f "$(BT)/jdk17.tar.gz"; \
	fi
	@if [ ! -x "$(BT)/android-14/aapt" ]; then \
	  echo "-> Android build-tools..."; \
	  curl -fsSL -o "$(BT)/build-tools.zip" "https://dl.google.com/android/repository/build-tools_r34-linux.zip"; \
	  unzip -q -o "$(BT)/build-tools.zip" -d "$(BT)"; rm -f "$(BT)/build-tools.zip"; \
	fi
	@if [ ! -f "$(BT)/android-6.0/android.jar" ]; then \
	  echo "-> android.jar (API 23)..."; \
	  curl -fsSL -o "$(BT)/platform23.zip" "https://dl.google.com/android/repository/platform-23_r03.zip"; \
	  unzip -q -o "$(BT)/platform23.zip" -d "$(BT)"; rm -f "$(BT)/platform23.zip"; \
	fi
	@echo "OK tools in $(BT)"

build apk: doctor
	@bash "$(ROOT)/dev/build/build-apk.sh"
	@ls -lh "$(APK)"

clean:
	rm -rf "$(APP)/out"
	@echo "Cleaned $(APP)/out"

web:
	@command -v npm >/dev/null || (echo "Node.js/npm required"; exit 1)
	@test -d "$(APP)/web/node_modules/vite" || (cd "$(APP)/web" && npm install --no-fund --no-audit)
	@cd "$(APP)/web" && npm run build
	@ls -la "$(APP)/src/main/assets/web/"

web-dev:
	@command -v npm >/dev/null || (echo "Node.js/npm required"; exit 1)
	@test -d "$(APP)/web/node_modules/vite" || (cd "$(APP)/web" && npm install --no-fund --no-audit)
	@echo "API proxy -> $${ZEN_TV:-http://127.0.0.1:8080}"
	@cd "$(APP)/web" && npm run dev

web-check:
	@ls -la "$(APP)/src/main/assets/web/"
	@unzip -l "$(APK)" 2>/dev/null | grep 'assets/web/' || echo "(APK missing or without web assets - run make build)"

install-tv:
	@test -n "$(TV)" || (echo "Usage: make install-tv TV=192.168.x.x"; exit 1)
	@test -n "$(ADB)" || (echo "adb not found - run install/linux/start.sh (or install/macos/start.command) once first"; exit 1)
	@test -f "$(APK)" || (echo "APK missing - run make build"; exit 1)
	@$(ADB) connect "$(TV):5555"
	@$(ADB) -s "$(TV):5555" install -r "$(APK)"
	@echo "Installed. Open Zen Home - panel http://$(TV):8080"

deploy:
	@test -n "$(TV)" || (echo "Usage: make deploy TV=192.168.x.x"; exit 1)
	@ADB="$(ADB)" bash "$(ROOT)/dev/release/deploy.sh" "$(TV)"

ha-docs:
	@echo "$(ROOT)/docs/home-assistant.yaml"
	@echo "$(ROOT)/docs/mqtt.md"

release-check:
	@bash "$(ROOT)/dev/release/release-check.sh"

rollback:
	@test -n "$(TAG)" || (echo "Usage: make rollback TAG=<tag-or-commit> [INSTALLED=<versionCode on the TV>]"; exit 2)
	@bash "$(ROOT)/dev/release/rollback.sh" "$(TAG)" "$(INSTALLED)"

test-tools:
	@bash "$(ROOT)/dev/test/setup-test-tools.sh"

test: doctor
	@test -d "$(ROOT)/.local/test-tools" || bash "$(ROOT)/dev/test/setup-test-tools.sh"
	@bash "$(ROOT)/dev/test/test.sh"

test-web:
	@command -v npm >/dev/null || (echo "Node.js/npm required"; exit 1)
	@test -d "$(APP)/web/node_modules/vitest" || (cd "$(APP)/web" && npm install --no-fund --no-audit)
	@cd "$(APP)/web" && npm run coverage

lint:
	@bash "$(ROOT)/dev/check/lint.sh"

test-cli:
	@bash "$(ROOT)/dev/test/test-cli.sh"

test-install:
	@bash "$(ROOT)/dev/test/test-install.sh"

release-keygen:
	@bash "$(ROOT)/dev/release/release-keygen.sh"

release-package:
	@bash "$(ROOT)/dev/release/package-release.sh"

pin-adb:
	@bash "$(ROOT)/dev/release/pin-adb.sh"

check-paths:
	@python3 "$(ROOT)/dev/check/check-paths.py"

safe-mode:
	@test -n "$(TV)" || (echo "Usage: make safe-mode TV=192.168.x.x MODE=on|off|status"; exit 2)
	@test -n "$(ADB)" || (echo "adb not found - run install/linux/start.sh (or install/macos/start.command) once first"; exit 1)
	@case "$(MODE)" in on|off|status) ;; *) echo "Usage: make safe-mode TV=$(TV) MODE=on|off|status"; exit 2;; esac
	@$(ADB) connect "$(TV):5555" >/dev/null
	@if [ "$(MODE)" = "status" ]; then \
	  echo "zenhome_safe = $$($(ADB) -s "$(TV):5555" shell settings get global zenhome_safe | tr -d '\r')"; \
	else \
	  v=1; if [ "$(MODE)" = "off" ]; then v=0; fi; \
	  $(ADB) -s "$(TV):5555" shell settings put global zenhome_safe $$v; \
	  $(ADB) -s "$(TV):5555" shell am force-stop tv.zenhome; \
	  $(ADB) -s "$(TV):5555" shell am start -a android.intent.action.MAIN -c android.intent.category.HOME -n tv.zenhome/.Home >/dev/null; \
	  echo "Safe mode $(MODE): zenhome_safe = $$v, home restarted."; \
	fi

# Attempt counters live in the Zen Home process memory: restarting it clears them.
# PIN, settings and safe mode are untouched.
reset-limits:
	@test -n "$(TV)" || (echo "Usage: make reset-limits TV=192.168.x.x"; exit 2)
	@test -n "$(ADB)" || (echo "adb not found - run install/linux/start.sh (or install/macos/start.command) once first"; exit 1)
	@$(ADB) connect "$(TV):5555" >/dev/null
	@$(ADB) -s "$(TV):5555" shell am force-stop tv.zenhome
	@$(ADB) -s "$(TV):5555" shell am start -a android.intent.action.MAIN -c android.intent.category.HOME -n tv.zenhome/.Home >/dev/null
	@echo "Limits reset (Zen Home restarted). PIN and settings unchanged."
