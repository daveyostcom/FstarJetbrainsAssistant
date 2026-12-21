# Fstar Assistant

JetBrains Rider and CLion adaptation of
[fstar-vscode-assistant](https://github.com/FStarLang/fstar-vscode-assistant), bundling its F*
language server and TextMate grammar with a native JetBrains client. Provides F* (`.fst` and
`.fsti`) syntax highlighting, incremental verification, gutter verification markers, a live tactic
proof-state tool window, and solver status bar integration.

- **Status:** Provided as-is and **unsupported**. Anyone interested in maintaining or taking over this plugin is invited to reach out via [GitHub Issues](https://github.com/daveyostcom/FstarJetbrainsAssistant/issues).
- **Repository & Contact:** https://github.com/daveyostcom/FstarJetbrainsAssistant (open an issue or discussion on GitHub to get in touch).
- **Prebuilt Plugin ZIP:** [dist/FstarJetbrainsAssistant-1.0.0.zip](dist/FstarJetbrainsAssistant-1.0.0.zip) — install directly via **Settings -> Plugins -> Gear icon -> Install Plugin from Disk...** without building from source.
- **Tutorial:** See [PluginTutorial.md](PluginTutorial.md) for a step-by-step walkthrough.
- **Changelog:** See [CHANGELOG.md](CHANGELOG.md).
- **Marketplace Listing Preview & Upload:** Self-contained reusable preview generator in [marketplace-preview/](marketplace-preview/README.md) (`./gradlew generateMarketplacePreview` -> `build/marketplace/listing-preview.html`); upload instructions in [docs/MARKETPLACE_UPLOAD.md](docs/MARKETPLACE_UPLOAD.md).
- **License & Notices:** MIT License ([LICENSE](LICENSE)); bundles assets from `fstar-vscode-assistant` under Apache License 2.0 (see [NOTICE](NOTICE)).

## IDEs

- **IntelliJ IDEA — main repository directory:** Open the repository root in IntelliJ IDEA to develop, build, test, and verify the plugin (configured with shared `.idea/` Gradle linkage and run configurations).
- **JetBrains Rider / CLion — `examples/`:** Open the `examples/` directory in JetBrains Rider or CLion to try out the F\* plugin against `Playground.fst` and `Playground.fsti` without mixing workspace files into the main IDEA project.

## How the plugin was built

The plugin is a Kotlin/JVM IntelliJ Platform project configured in `build.gradle.kts` and
`gradle.properties`:

- **Build toolchain:** Gradle 9.9.4 (`./gradlew`), Kotlin 2.2.21 (API and language level 2.2),
  and IntelliJ Platform Gradle Plugin 2.20.1. Gradle can run on JDK 21 or newer (for example,
  JDK 24) and compiles to Java 21 bytecode (`options.release = 21`).
- **Target IDEs and plugin dependencies:** Built against Rider `2025.3` (`pluginSinceBuild=253`,
  with `untilBuild` left open for `2026.3+`) and verified against both Rider `2025.3` and CLion
  `2025.3`. Depends on the bundled TextMate plugin (`org.jetbrains.plugins.textmate`), optional
  bundled JSON module (`com.intellij.modules.json` for config schemas), and Marketplace plugin
  LSP4IJ (`com.redhat.devtools.lsp4ij` `0.30.3`). Version properties live in `gradle.properties`.
- **Plugin metadata & icons:** `build.gradle.kts` patches `META-INF/plugin.xml` via
  `patchPluginXml` with Marketplace-ready description, `<change-notes>`, `<vendor>` link, and
  `<idea-version>`. 40×40 SVG plugin icons live in `src/main/resources/META-INF/pluginIcon.svg`
  and `pluginIcon_dark.svg`.

### Bundled `fstar-vscode-assistant` assets

`prepareSandbox` in `build.gradle.kts` copies two resource directories into the root of the plugin
distribution zip (`FstarJetbrainsAssistant/fstar-lsp/` and
`FstarJetbrainsAssistant/textmate/fstar/`):

- `src/main/resources/fstar-lsp/main.js` — standalone esbuild bundle of `fstar-vscode-assistant`
  v0.25.4 (`lspserver/out/main.js`), with all npm dependencies inlined into a single file.
- `src/main/resources/fstar-lsp/stdio-shim.js` — Node.js preload script passed via `node -r`.
  Under `--stdio`, `vscode-languageserver` patches `console.log`, `warn`, `error`, and `debug`,
  but leaves `console.info` writing raw text to `stdout`, which corrupts LSP `Content-Length`
  framing whenever `documentState.ts` calls `console.info(...)`. The shim redirects `console.info`
  away from `stdout`.
- `src/main/resources/textmate/fstar/` — `package.json`, `language-configuration.json`, and
  `syntaxes/fstar.tmLanguage.json` from `fstar-vscode-assistant` v0.25.4.

At runtime, `FStarResourceLocator` loads these files directly from the installed plugin directory.
During development or unit tests when no installed plugin directory exists, it extracts them from
classpath resources into `<Rider-system-dir>/FstarJetbrainsAssistant/<version>/`.

### Kotlin source layout

All plugin sources live under `src/main/kotlin/com/github/daveyostcom/fstarjetbrainsassistant/`:

- `FStarPluginConstants.kt` and `FStarResourceLocator.kt` — plugin IDs, icon descriptors, and
  bundled asset path resolution.
- `lang/` — registers the F* language (`FStarLanguage`), associates `.fst` and `.fsti` extensions
  (`FStarFileType`, distinct from F# `.fs`/`.fsi`/`.fsx`), tokenizes F* buffers into per-token PSI
  leaves (`FStarLexer`, `FStarTokenTypes`, `FStarParserDefinition`) so hover updates smoothly
  between symbols, configures line/block commenting (`FStarCommenter`), and exposes the bundled
  TextMate grammar (`FStarTextMateBundleProvider`).
- `editor/` — provides F* editing ergonomics (`FStarTypedHandler` for `()`, `{}`, `[]`, `(| |)`,
  `""`, and selection wrapping; `FStarBackspaceHandler` for empty-pair deletion;
  `FStarEnterHandler` for F*-aware indentation and `(* ... *)` continuation), code folding
  (`FStarFoldingBuilder`), the **Structure** tool window and `Cmd+F12` declaration outline
  (`FStarStructureView`), live template context (`FStarLiveTemplateContext` with
  `liveTemplates/FStar.xml` structural snippets and Unicode math shortcuts), and whole-file
  formatting via `textDocument/rangeFormatting` (`FStarFormattingService`).
- `lsp/` — integrates with LSP4IJ:
  - `FStarLanguageServerFactory` wires the connection provider, client, and custom server
    interface into LSP4IJ.
  - `FStarPalDocumentMatcher` conditionally maps `.c` and `.h` files to `fstarLanguageServer`
    (`languageId="c"`) only when an enclosing directory up to the project root contains
    `pal.config.json`, leaving normal C/C++ projects untouched.
  - `FStarServerConnectionProvider` launches `node -r <stdio-shim.js> <main.js> --stdio` with the
    parent directories of `fstar.exe` and `node` prepended to `PATH`. If a Unix user points
    settings to a binary named `fstar` instead of `fstar.exe`, it creates a private
    `fstar.exe -> <binary>` symlink and prepends that directory to `PATH` so
    `fstar-vscode-assistant` finds `fstar.exe` when no `*.fst.config.json` overrides `fstar_exe`.
  - `FStarLanguageServer` and `FStarLspModels` declare the custom `$/fstar/*` JSON-RPC methods,
    status fragment kinds, and `fstarVSCodeAssistant` settings payload.
  - `FStarLanguageClient`, `FStarLspService`, and `FStarUriUtils` handle incoming `$/fstar/status`
    notifications, answer `workspace/configuration` requests, and dispatch verification, hover,
    range formatting, and `$/fstar/getFStarExe` calls.
- `verification/` — `FStarVerificationStateService` renders gutter icons, editor line tints, and
  right-hand scrollbar stripes for verified, lax-verified, light-checked, in-progress, queued,
  and failed regions (gating only `light-ok` behind `showLightCheckIcon`);
  `RangeInvalidationTracker` clears stale markers when text is edited.
- `ui/` — `FStarProofStateToolWindow` and `ProofStateParser` display tactic goals, cached
  toolchain info, and proof state in the right-hand **F\* Proof State** tool window;
  `FStarStatusBarWidget` shows solver progress and cached `fstar.exe` details in the bottom status
  bar.
- `actions/` — `FStarActions` registers the **Tools -> F\*** menu and editor context-menu actions
  (Verify to Cursor `Ctrl+.`, Lax-Verify to Cursor `Ctrl+Shift+.`, Verify Whole File
  `Ctrl+; Ctrl+V`, Cancel Current Verification `Ctrl+; Ctrl+X`, Restart Z3 / F* Solver
  `Ctrl+; Ctrl+C`, Restart F* Process `Ctrl+; Ctrl+.`, Kill All F* Processes
  `Ctrl+; Ctrl+Shift+C`, Format File, Show F* Toolchain Info, and Switch to Translated F* File).
- `settings/` — `FStarSettingsState` (app defaults in `fstar-rider-plugin.xml`),
  `FStarProjectSettingsState` and `FStarProjectConfigurable` (per-project overrides in
  `fstar-project-settings.xml` under **Settings -> Languages & Frameworks -> F\* -> Project
  Overrides**), `FStarConfigurable`, `FStarExecutableDetector`, `FStarToolchainInfoService`,
  `FStarConfigJsonSchemaProviderFactory` (bundled JSON Schemas for `*.fst.config.json` and
  `pal.config.json`), and `FStarConfigFileWatcher` (VFS watcher offering a one-click
  **Restart F\* Processes** notification when config files change).

Tests live under `src/test/kotlin/com/github/daveyostcom/fstarjetbrainsassistant/` and cover lexer/PSI boundaries, editor
ergonomics, folding, Structure view extraction, live templates, visual status mapping and
bottom-up `TextEdit` application, project settings/schemas, toolchain discovery, PAL document
matching, proof-state parsing, range invalidation, executable auto-detection, LSP JSON-RPC
serialization, and an end-to-end stdio integration test against the bundled `main.js` +
`stdio-shim.js`.

## Prerequisites

### For building and testing

- **JDK 21 or newer:** Used to run Gradle and compile to Java 21 bytecode (`--release 21`).
- **Node.js 18 or newer:** Required by `FStarBundledServerIntegrationTest` to run the bundled
  `stdio-shim.js` and `main.js` checks during `./gradlew test`.
- **Network access on the first build:** Needed once to download Gradle, Rider SDK artifacts, and
  LSP4IJ into `~/.gradle`. Subsequent builds can pass `--offline`.

### For running in Rider

- **JetBrains Rider 2025.3 or newer** (`build >= 253`).
- **Required Rider plugins:**
  - **LSP4IJ** (`com.redhat.devtools.lsp4ij`) installed from Marketplace and enabled.
  - **TextMate Bundles** (`org.jetbrains.plugins.textmate`, bundled with Rider) enabled.
- **Node.js 18 or newer:** Auto-detected on `PATH`, or in `/opt/homebrew/bin`, `/usr/local/bin`,
  `/usr/bin`, `~/.nvm/versions/node/*/bin`, `~/.volta/bin`, `~/.asdf/shims`, or
  `~/.fnm/current/bin`.
- **F\* (`fstar.exe` or `fstar`) and matching Z3:** Auto-detected on `PATH`, or in `~/.local/bin`,
  `~/.opam/default/bin`, `~/.opam/*/bin`, `/opt/homebrew/bin`, `/usr/local/bin`, or `/usr/bin`.
  - Binary F* releases (such as `~/.local/fstar`) include their own matching Z3 binary (for
    example, `lib/fstar/z3-5.3.0/bin/z3`). Additional `z3-<version>` binaries in `~/.local/bin`
    or on `PATH` support projects that request older Z3 versions.
  - You can verify what the plugin detected — or override either executable manually — in
    **Settings -> Languages & Frameworks -> F\*** (each field shows the currently detected path
    underneath and provides an **Auto-detect** button).
- **Standard Unix utilities (`make` and `ps`):** Included on macOS (`/usr/bin/make`, `/bin/ps`).
  `fstar-vscode-assistant` calls `make <file>-in` when a Makefile is present and `ps` to find and
  terminate child `z3` processes on solver restart.

## Rebuilding after changes

Run these commands from the repository root:

```sh
# Build the installable plugin zip -> build/distributions/FstarJetbrainsAssistant-1.0.0.zip
./gradlew buildPlugin

# Rebuild using cached dependencies only (faster; skip remote repo checks)
./gradlew buildPlugin --offline

# Run all unit tests plus the bundled Node.js LSP stdio integration test
./gradlew test

# Launch a separate sandboxed Rider instance with this plugin loaded
./gradlew runIde

# Run JetBrains Plugin Verifier against Rider and CLion 2025.3
./gradlew verifyPlugin

# Generate (or regenerate) the local JetBrains Marketplace listing preview page
# -> build/marketplace/listing-preview.html (also runs automatically after buildPlugin)
./gradlew generateMarketplacePreview
```

Notes when rebuilding:

- **Offline vs online builds:** Pass `--offline` for routine code or resource edits once
  `~/.gradle` caches are populated. Omit `--offline` whenever you change dependency or plugin
  versions in `build.gradle.kts` or `gradle.properties`.
- **Version bumps:** Edit `pluginVersion` in `gradle.properties` (and update `changeNotes` in
  `build.gradle.kts` and `CHANGELOG.md`) to cut a new release version; the output zip name
  changes to `build/distributions/FstarJetbrainsAssistant-<pluginVersion>.zip`.
- **Build duration:** `buildPlugin` runs `buildSearchableOptions`, which launches a brief headless
  Rider process to index Settings labels, so a full plugin build typically takes ~30–60 seconds.
- **Sandboxed testing (`runIde`):** `./gradlew runIde` uses `.intellijPlatform/sandbox/` and does
  not modify your main Rider installation or settings.

## Installing the plugin into Rider

### Installing through Rider UI

- Open **Settings -> Plugins**, click the **Gear icon**, and select **Install Plugin from Disk...**
- Choose the prebuilt `dist/FstarJetbrainsAssistant-1.0.0.zip` (or
  `build/distributions/FstarJetbrainsAssistant-<pluginVersion>.zip` if you rebuilt the plugin
  locally).
- Click **Apply** or **OK** so Rider finishes staging the plugin (installing over an existing
  version of `com.github.daveyostcom.fstarjetbrainsassistant` replaces the previous copy).
- Quit and relaunch Rider when prompted so the newly installed JAR and resources are loaded.

### Installing from the command line (macOS, Rider 2026.3)

```sh
RIDER_PLUGINS="$HOME/Library/Application Support/JetBrains/Rider2026.3/plugins"
mkdir -p "$RIDER_PLUGINS"
rm -rf "$RIDER_PLUGINS/FstarJetbrainsAssistant" "$RIDER_PLUGINS/FstarJetbrainsSupport" "$RIDER_PLUGINS/fstar-rider-plugin"
unzip -q dist/FstarJetbrainsAssistant-1.0.0.zip -d "$RIDER_PLUGINS"
```

- If you rebuilt the plugin locally, substitute
  `build/distributions/FstarJetbrainsAssistant-<pluginVersion>.zip` in the `unzip` command.
- Replace `Rider2026.3` in `RIDER_PLUGINS` if you run a different Rider release (you can check the
  exact `idea.plugins.path` line near startup in
  `~/Library/Logs/JetBrains/Rider<version>/idea.log`).
- Deleting `$RIDER_PLUGINS/FstarJetbrainsAssistant` before unzipping prevents leftover JARs or assets
  from an older build from remaining in the plugin directory.
- Quit and relaunch Rider after unpacking so it picks up the updated plugin.

## Putting the plugin through its paces

This repository includes a self-contained F* test module pair and a step-by-step walkthrough:

- `examples/Playground.fsti` and `examples/Playground.fst` — verified F* examples (tested with
  `F* 2026.12.06` and `z3-5.3.0`) covering refinement types, stdlib imports, induction, an
  uncommentable intentional Z3 failure, tactic `dump` proof states, and an uncommentable slow Z3
  query for testing cancellation.
- `PluginTutorial.md` — full interactive tutorial walking through every exercise in Rider.

### Quick CLI toolchain check

Before opening Rider, confirm `fstar.exe` and Z3 verify the playground module cleanly on the
command line:

```sh
fstar.exe --include examples examples/Playground.fst
```

Expected final output:

```text
Verified i'face (or impl+i'face): Playground
Verified module: Playground
All verification conditions discharged successfully
```

### Minimal standalone F* test snippet

If you want a quick scratch file in another Rider project, save the following as `Smoke.fst`:

```fstar
module Smoke

open FStar.Tactics.V2

let inc (x:int) : y:int{y = x + 1} = x + 1

let split_demo (x:int) (y:int)
  : Lemma (requires x > 0 /\ y > 0) (ensures x + y > 1 /\ x * y > 0)
  = assert (x + y > 1 /\ x * y > 0) by (
      split ();
      dump "two subgoals after split";
      smt ();
      smt ()
    )
```

### Rider verification checklist

Open `examples/Playground.fst` in Rider and exercise each plugin subsystem (see
`PluginTutorial.md` for full details on each step):

- **Syntax highlighting, commenting, and file type:** Confirm `.fst`/`.fsti` icons, TextMate
  coloring, `Cmd+/` line comments, `Cmd+Option+/` block comments, and the `F*: Idle` widget in the
  bottom status bar.
- **Hover, Go to Definition, and completion:** Hover over `append_length` in `list_append_length`,
  press `Cmd+B` (or `Cmd+Click`) to jump into `FStar.List.Tot.Properties.fsti`, and test
  `Ctrl+Space` completion.
- **Incremental verification (`Ctrl+.`):** Run **Verify to Cursor** after `abs_int`, then again
  after `sum_to_formula`, checking green gutter checkmarks (`F*: Verified`) and fragment counts in
  the status bar tooltip.
- **Edit invalidation:** Edit a line inside `factorial` and verify that highlights clear from
  `factorial` downward while verified declarations above it stay green.
- **Lax-verify vs Z3 failure (`Ctrl+Shift+.` vs `Ctrl+.`):** Uncomment `broken_claim` in section 3
  of `examples/Playground.fst`. Lax-verify paints it light blue (`F*: Lax-verified`); full verify
  paints it red (`F*: Error`) with a diagnostic underline.
- **Live tactic proof states:** Open the right-hand **F\* Proof State** tool window, run **Verify
  Whole File** (`Ctrl+; Ctrl+V`), and move the cursor between the two `assert (...) by (` lines in
  `tactic_demo` to watch the tool window switch between `single goal` (1 goal) and
  `two subgoals after split` (2 goals).
- **Cancel and solver restart (`Ctrl+; Ctrl+X`, `Ctrl+; Ctrl+C`):** Uncomment `slow_solver_test`
  in section 5, run `Ctrl+; Ctrl+V`, and cancel while the amber hourglass (`F*: Checking...`) is
  active; verify that sections 1–4 remain green.

## Updating the bundled `fstar-vscode-assistant` server

The plugin bundles a single-file Node.js language server (`main.js`) and TextMate grammar from
https://github.com/FStarLang/fstar-vscode-assistant (currently v0.25.4).

### Preparing the new server bundle

You can obtain the updated server and grammar files in either of two ways:

- **Option A — Extract from a published `.vsix` package (no Node build required):**
  - Download the `.vsix` release archive for `fstar-vscode-assistant` from GitHub Releases or the
    VS Code Marketplace.
  - Unpack it into a temporary directory (a `.vsix` is a standard zip file):
    ```sh
    unzip -q fstar-vscode-assistant-*.vsix -d /tmp/fstar-vsix
    ```
  - The files you need are inside `/tmp/fstar-vsix/extension/`:
    - `extension/lspserver/out/main.js`
    - `extension/syntaxes/fstar.tmLanguage.json`
    - `extension/language-configuration.json`
    - `extension/package.json` (to confirm the upstream version string)
- **Option B — Compile from a git checkout:**
  - Clone or pull https://github.com/FStarLang/fstar-vscode-assistant and check out the target
    release tag or commit.
  - Install dependencies (`npm install`) and run the repository's compile/bundle script from its
    `package.json` to generate `lspserver/out/main.js`.
  - Confirm `lspserver/out/main.js` is a standalone single-file CommonJS bundle with `node_modules`
    inlined (as esbuild produces). The Rider plugin ships only `main.js` and `stdio-shim.js` with
    no `node_modules/` folder alongside them, so an unbundled `main.js` that calls
    `require('vscode-languageserver')` at runtime will fail to start.

### Copying updated assets into this repository

Copy the new files into `src/main/resources/` and update the two version references:

- **Language server bundle:** Copy `lspserver/out/main.js` to
  `src/main/resources/fstar-lsp/main.js`.
- **Stdio preload shim:** Keep `src/main/resources/fstar-lsp/stdio-shim.js` unchanged unless
  upstream removes all `console.info(...)` calls under `--stdio` (leaving the shim in place is
  safe even if upstream stops calling `console.info`).
- **TextMate grammar:** If syntax rules or F* keywords changed, copy
  `syntaxes/fstar.tmLanguage.json` to
  `src/main/resources/textmate/fstar/syntaxes/fstar.tmLanguage.json`.
- **Language configuration:** If comment delimiters, brackets, or auto-closing pairs changed, copy
  `language-configuration.json` to `src/main/resources/textmate/fstar/language-configuration.json`.
- **Version labels:** Update the upstream version string in two places:
  - `"version"` in `src/main/resources/textmate/fstar/package.json`.
  - The checkbox text in `src/main/kotlin/com/github/daveyostcom/fstarjetbrainsassistant/settings/FStarConfigurable.kt`
    (`Use bundled fstar-vscode-assistant language server (v...)`).

### Checking protocol compatibility

Before building, compare upstream `lspserver/src/fstarLspExtensions.ts` (and server configuration
keys) against the Kotlin LSP code in this repository to make sure method names and JSON fields
still match:

- `src/main/kotlin/com/github/daveyostcom/fstarjetbrainsassistant/lsp/FStarLanguageServer.kt` — client-to-server `$/fstar/*`
  `@JsonNotification` and `@JsonRequest` methods (`verifyToPosition`, `verifyAll`, `restart`,
  `killAndRestartSolver`, `killAll`, `getTranslatedFst`, `getFStarExe`).
- `src/main/kotlin/com/github/daveyostcom/fstarjetbrainsassistant/lsp/FStarLspModels.kt` — Gson payload classes,
  `FStarStatusKind` wire strings (`ok`, `lax-ok`, `light-ok`, `in-progress`, `failed`,
  `light-failed`, `started`), and `FStarServerSettings` fields sent under the
  `fstarVSCodeAssistant` section (`verifyOnOpen`, `verifyOnSave`, `flyCheck`, `debug`,
  `showLightCheckIcon`).
- `src/main/kotlin/com/github/daveyostcom/fstarjetbrainsassistant/lsp/FStarLanguageClient.kt` — handlers for
  server-to-client `$/fstar/status` notifications and `workspace/configuration` requests.
- `FStarActions.kt`, `FStarVerificationStateService.kt`, and `FStarConfigurable.kt` — update
  these only if upstream added new commands, gutter verification states, or user settings you want
  exposed in Rider.

### Verifying and packaging

- Run `./gradlew test` to execute `FStarBundledServerIntegrationTest` and the unit test suite:
  - Confirms `stdio-shim.js` redirects `console.info(...)` to `stderr` instead of `stdout`.
  - Launches the new `main.js --stdio` under Node.js, completes a JSON-RPC `initialize` ->
    `shutdown` -> `exit` lifecycle, and asserts the expected LSP capabilities (`textDocumentSync`,
    `hoverProvider`, `definitionProvider`, `documentRangeFormattingProvider`, and
    `completionProvider`).
- Run `./gradlew buildPlugin` (or `./gradlew buildPlugin --offline`) to produce
  `build/distributions/FstarJetbrainsAssistant-<pluginVersion>.zip`.
- Re-install the rebuilt zip into Rider (using either install method above) and restart Rider.
- Open a `.fst` file in Rider and smoke-test:
  - TextMate syntax highlighting and block/line commenting.
  - **Tools -> F\* -> Verify Whole File** (`Ctrl+; Ctrl+V`) and **Verify to Cursor** (`Ctrl+.`).
  - Gutter checkmarks / failure icons, the right-side **F\* Proof State** tool window, and the
    bottom status bar solver indicator.
- If the language server fails to start or verify, enable **Enable verbose language server debug
  logging (debug)** in **Settings -> Languages & Frameworks -> F\*** and inspect the LSP4IJ
  console (**Tools -> Language Servers**) or Rider's `idea.log`.

### Testing an external `main.js` without rebuilding

You can test a newly compiled or extracted `fstar-vscode-assistant` server directly in Rider
before copying it into `src/main/resources/` or rebuilding the plugin:

- Open **Settings -> Languages & Frameworks -> F\*** in Rider.
- Under the **F\* Language Server (fstar-vscode-assistant)** group, uncheck **Use bundled
  fstar-vscode-assistant language server (v0.25.4)**. Unchecking this enables the
  **Custom server.js / main.js:** field directly below it.
- In the **Custom server.js / main.js:** field, type or browse to the full absolute path of your
  external standalone `main.js` file — for example:
  - `/path/to/fstar-vscode-assistant/lspserver/out/main.js` (from a local git checkout),
    or
  - `/tmp/fstar-vsix/extension/lspserver/out/main.js` (extracted from a `.vsix` archive).
- Click **Apply** (or **OK**):
  - Rider saves the setting to `fstar-rider-plugin.xml`.
  - `FStarConfigurable.apply()` detects that the server path changed and immediately restarts the
    F* LSP server for all open projects (no plugin rebuild or Rider restart needed).
  - `FStarServerConnectionProvider` still preloads the plugin's `stdio-shim.js`
    (`node -r <stdio-shim.js> <your-custom-main.js> --stdio`), so `console.info` remains guarded.
- Open a `.fst` file and run verification actions to test the external server.
- To return to the plugin's bundled server when finished, re-check **Use bundled
  fstar-vscode-assistant language server** and click **Apply** (Rider restarts the server using
  the bundled copy; you can leave or clear the custom path in the disabled field).
