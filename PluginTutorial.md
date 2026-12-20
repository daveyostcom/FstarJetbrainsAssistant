# Fstar Assistant tutorial

Hands-on walkthrough of every feature in **Fstar Assistant** (`com.github.daveyostcom.fstarjetbrainsassistant`)
for JetBrains Rider and CLion using `examples/Playground.fsti` and `examples/Playground.fst`. All examples are tested against
`F* 2026.12.06` (`z3-5.3.0`) and Rider `2026.3`.

## Before you start

Confirm the plugin and toolchain are active in Rider or CLion:

- Open **Settings -> Plugins** and confirm **Fstar Assistant** (`Dave Yost`) and **LSP4IJ**
  are installed and enabled, and that bundled **TextMate Bundles** is enabled.
  - On Rider/CLion 2026.3+, a yellow **Cannot update plugin** notification (*Unable to identify where
    Fstar Assistant was installed from*) is expected for locally installed plugins and does
    not affect plugin loading. Click **Choose where to get updates from** to disable update checks
    for it, or dismiss the notification.
- Open **Settings -> Languages & Frameworks -> F\*** and verify:
  - **F\* executable:** Leave blank if the auto-detected path underneath points to your `fstar.exe`
    (for example `~/.local/bin/fstar.exe`), or click **Auto-detect** / browse to it.
  - **Node.js executable:** Leave blank if the auto-detected path underneath points to Node.js 18+
    (for example `/opt/homebrew/bin/node`), or click **Auto-detect** / browse to it.
  - **Use bundled fstar-vscode-assistant language server (v0.25.4)** is checked.
- Open the `examples/` directory from this repository in Rider or CLion (or copy `examples/Playground.fsti` and
  `examples/Playground.fst` into any project).

## Opening the playground files

Open both `examples/Playground.fsti` (interface) and `examples/Playground.fst` (implementation) in
Rider, then leave `examples/Playground.fst` focused.

Check these four baseline behaviors immediately:

- **File type separation:** Rider recognizes `.fst` and `.fsti` as F* files with the F* icon,
  separate from F# (`.fs`, `.fsi`, `.fsx`).
- **Syntax highlighting, brace matching, editing ergonomics, and commenting:**
  - TextMate highlights keywords (`module`, `open`, `val`, `let`, `rec`, `assert`, `by`), comments,
    refinement braces, and logical operators (`/\`, `\/`, `==`).
  - Typing `(`, `{`, `[`, `(|`, or `"` auto-closes the matching delimiter and wraps active
    selections; pressing Backspace inside an empty pair deletes both halves; pressing Enter
    indents after `=`, `->`, `then`, `else`, `with`, `by (`, `begin`, `do`, or `in` and aligns
    `(* ... *)` block comments.
  - Multi-line `(* ... *)` comments and top-level declarations can be folded in the gutter.
  - Press `Cmd+F12` (or open the **Structure** tool window) to browse and jump between top-level
    declarations.
  - Type live template abbreviations (`lemma`, `lemreq`, `letrec`, `assertby`, `pushopt`, `match`,
    `val`) or Unicode math shortcuts (`\forall`, `\exists`, `\lambda`, `\to`, `\land`, `\lor`,
    `\neg`, `\neq`, `\le`, `\ge`, `\alpha`, `\beta`) followed by `Tab`.
  - Press `Cmd+/` to toggle `//` line comments and `Cmd+Option+/` to toggle `(* ... *)` block
    comments.
- **Bottom status bar widget:** Look in the lower-right status bar for `F*: Idle` (visible
  whenever an `.fst` or `.fsti` tab is active). Clicking it opens the **F\* Verification** popup
  menu with all verification actions, **Open F\* Proof State Tool Window**, and
  **F\* Settings...**.
- **Right-hand proof-state tool window:** Open **F\* Proof State** from Rider's right tool window
  stripe (or via the status bar popup -> **Open F\* Proof State Tool Window**). Its top toolbar
  provides one-click buttons for Refresh Proof State, Verify to Cursor, Lax-Verify to Cursor,
  Verify Whole File, Cancel Verification, and Restart Z3 / F* Solver.

### Visual markers at a glance

| Icon | Cue | Meaning |
|---|---|---|
| ![F*][ico-fstar] | Blue `F*` badge | `.fst`/`.fsti` file icon; `F*: Idle` |
| ![Verified][ico-ok] | Green gutter bar + tint + stripe | Verified by F* and Z3 (`ok`) |
| ![Lax][ico-lax] | Solid blue bar + tint + stripe | Explicit lax-verify (`lax-ok`) |
| ![Light][ico-light] | Dashed cyan bar + tint + stripe | Background flycheck (`light-ok`) |
| ![Checking][ico-run] | Amber hourglass + tint + stripe | Verifying / Z3 running (`in-progress`) |
| ![Queued][ico-wait] | Three gray dots + tint + stripe | Queued behind active step (`started`) |
| ![Failed][ico-fail] | Solid red bar + tint + stripe | Typecheck or Z3 failure (`failed`) |
| ![LightFail][ico-lfail] | Dashed coral bar + tint + stripe | Flycheck failure (`light-failed`) |
| ![Tool][ico-tw] | Monochrome `F*` icon | Right-hand **F\* Proof State** stripe |

[ico-fstar]: src/main/resources/icons/fstar.svg
[ico-ok]: src/main/resources/icons/checked.svg
[ico-lax]: src/main/resources/icons/laxcheck.svg
[ico-light]: src/main/resources/icons/lightcheck.svg
[ico-run]: src/main/resources/icons/hourglass.svg
[ico-wait]: src/main/resources/icons/started.svg
[ico-fail]: src/main/resources/icons/failed.svg
[ico-lfail]: src/main/resources/icons/lightfailed.svg
[ico-tw]: src/main/resources/icons/fstarToolWindow.svg

## Exercise 1 — Hover, Go to Definition, and completion

Focus section 1 of `examples/Playground.fst` (`abs_int`, `clamp`, and `list_append_length`).
Background flycheck starts automatically when you open the file; if hover returns nothing on the
first try, press `Ctrl+.` once after `list_append_length` so the server finishes initializing.

- **Hover type info:**
  - Hover the mouse over `append_length` or `length` inside `list_append_length` to see its full
    type signature in a tooltip. On `append_length`, Rider displays:
    ```fstar
    FStar.List.Tot.Properties.append_length:
    l1: list 'a -> l2: list 'a
      -> Lemma (ensures length (l1 @ l2) = length l1 + length l2) [SMTPat (length (l1 @ l2))]
    ```
  - Click on `append_length` and look at the **F\* Proof State** tool window: its header shows
    `Playground.fst  [22:7]  —  Idle` (or `Verified`) and the body displays `Symbol / Type Info`
    for `append_length` followed by a `Document Verification Summary`.
- **Go to Definition:**
  - Put the cursor on `append_length` and press `Cmd+B` (or `Cmd+Click`).
  - Rider jumps directly into the F* standard library file `FStar.List.Tot.Properties.fsti` inside
    `~/.local/fstar/lib/fstar/ulib/`.
  - Press `Cmd+[` to navigate back to `examples/Playground.fst`.
- **Code completion:**
  - On a temporary line inside `list_append_length` (or a new `let` definition), type `append_`
    and press `Ctrl+Space` to view LSP completion candidates, then undo the edit (`Cmd+Z`).

## Exercise 2 — Incremental verification (`Verify to Cursor`)

F* verifies buffers from the top downward and caches already-checked definitions so you do not wait
for the whole file on every edit.

- Place the cursor on the blank line immediately below `abs_int` and press `Ctrl+.` (or
  **Tools -> F\* -> Verify to Cursor**, or right-click in the editor -> **F\* -> Verify to
  Cursor**).
  - The status bar changes briefly to `F*: Checking...` (amber hourglass) and then to
    `F*: Verified` (green vertical bar).
  - Lines from `module Playground` through `abs_int` receive a faint green background tint and
    green vertical gutter bars (`F*: Verified`).
  - Everything below `abs_int` stays unhighlighted.
- Hover over `F*: Verified` in the bottom status bar to see the fragment breakdown (`Verified`,
  `Lax`, `Checking`, `Errors`).
- Move the cursor below `sum_to_formula` (end of section 2) and press `Ctrl+.` again.
  - F* checks `clamp`, `list_append_length`, `factorial`, `sum_to`, and the inductive proof
    `sum_to_formula` while keeping the earlier prefix cached.
  - All declarations through `sum_to_formula` now show green vertical gutter bars.

## Exercise 3 — Live edit invalidation

When you edit an F* buffer, `RangeInvalidationTracker` immediately clears highlights from the
edited declaration downward while leaving verified declarations above the edit green.

- With sections 1 and 2 verified green, edit `factorial` (for example, change `if n = 0 then 1` to
  `if n = 0 then 2`).
- Observe immediately (before triggering verification):
  - `factorial`, `sum_to`, and `sum_to_formula` lose their green gutter bars and green tint.
  - `abs_int`, `clamp`, and `list_append_length` above `factorial` remain green.
- Undo the edit (`Cmd+Z`) and press `Ctrl+.` below `sum_to_formula` to restore green gutter bars
  through section 2.

## Exercise 4 — Lax-verify vs full verification and diagnostics

Lax-checking verifies syntax and types while admitting SMT proof obligations. It is useful for fast
typechecking before proving difficult lemmas with Z3.

- In section 3 of `examples/Playground.fst`, uncomment `broken_claim`:
  ```fstar
  let broken_claim (x:int) : Lemma (x + 1 > x + 2) = ()
  ```
- **Run Lax-Verify to Cursor:** Place the cursor just below `broken_claim` and press
  `Ctrl+Shift+.` (**Tools -> F\* -> Lax-Verify to Cursor**).
  - Because `broken_claim` is well-typed and lax mode skips Z3, `broken_claim` turns light blue
    with light-blue gutter markers (`F*: Lax-verified (admit SMT queries)`).
  - The status bar displays `F*: Lax-verified`.
  - To hide or show light-blue markers, toggle **Show light-blue gutter markers for lax-verified
    regions (showLightCheckIcon)** in **Settings -> Languages & Frameworks -> F\***.
- **Run full Verify to Cursor:** Keep the cursor below `broken_claim` and press `Ctrl+.`
  (**Tools -> F\* -> Verify to Cursor**).
  - Z3 rejects `x + 1 > x + 2`.
  - `broken_claim` turns faint red with a red gutter icon (`F*: Verification failed`), a red error
    underline, a diagnostic entry in Rider's **Problems** tool window, and `F*: Error` in the
    status bar.
- Re-comment `broken_claim` (or fix it to `x + 1 > x`) before continuing to Exercise 5.

## Exercise 5 — Inspecting live tactic proof states

The **F\* Proof State** tool window parses `### Proof state` Markdown returned by
`fstar-vscode-assistant` for `dump "label"` calls inside tactics.

- Make sure the right-hand **F\* Proof State** tool window is open.
- Run **Verify Whole File** with `Ctrl+; Ctrl+V` (or press `Cmd+S`, since **Verify entire file when
  saved (verifyOnSave)** is enabled by default).
- Wait until `tactic_demo` in section 4 turns green.
- Click on the first `assert` line inside `tactic_demo`:
  ```fstar
  assert (x + y > 1) by (
  ```
  - Within ~250 ms, **F\* Proof State** updates to:
    ```text
    PROOF STATE — (single goal)
    ====================================================

    Goals (1):

    --- Goal 1 of 1 ---
      x : int
      y : int
      uu___ : squash (x > 0 /\ y > 0)
      ------------------ (*?u7*)_
      squash (x + y > 1)
    ```
- Now move the cursor down to the second `assert` line:
  ```fstar
  assert (x + y > 1 /\ x * y > 0) by (
  ```
  - **F\* Proof State** updates to `PROOF STATE — (two subgoals after split)` with `Goals (2)`:
    - `Goal 1 of 2`: target `squash (x + y > 1)`
    - `Goal 2 of 2`: target `squash (x * y > 0)`
- Why the cursor goes on the `assert (...) by (` line: F* reports each tactic `dump` location at
  the enclosing `assert` expression, and `fstar-vscode-assistant` matches proof states by that line
  number. Putting distinct `dump` steps inside separate `assert (...) by (...)` statements on
  separate lines lets you inspect each proof state by moving the cursor between them.
- If you turn off **Automatically update F\* Proof State tool window on cursor move** in Settings,
  click the **Refresh Proof State** icon in the tool window toolbar to refresh manually.

## Exercise 6 — Cancelling verification and managing F* / Z3 processes

When a Z3 query runs too long or an upstream `.fsti` changes, you can interrupt Z3 without losing
your verified prefix or restart the F* process cleanly.

- In section 5 of `examples/Playground.fst`, uncomment `slow_solver_test` (including its
  `#push-options` and `#pop-options` lines):
  ```fstar
  #push-options "--z3rlimit 400 --fuel 8 --ifuel 4"
  let slow_solver_test (a b c d : pos)
    : Lemma ((a + b) * (c + d) * (a + c) * (b + d) >= 16 * a * b * c * d)
    = ()
  #pop-options
  ```
- Press `Ctrl+; Ctrl+V` (**Verify Whole File**).
- While `slow_solver_test` shows the amber hourglass gutter icon (`F*: Verifying...`) and the
  status bar reads `F*: Checking...`, test the process commands:
  - **Cancel Current Verification (`Ctrl+; Ctrl+X`):** Immediately clears the in-progress amber
    highlight and kills/restarts the Z3 subprocess while preserving the green verified markers on
    sections 1–4.
  - **Restart Z3 / F\* Solver (`Ctrl+; Ctrl+C`):** Kills and respawns the active Z3 subprocess for
    the current buffer while keeping verified fragments intact.
  - **Restart F\* Process (`Ctrl+; Ctrl+.`):** Clears all verification markers for the active file
    and respawns its `fstar.exe` processes from scratch. Use this after editing an imported `.fsti`
    or `.fst` module (such as `examples/Playground.fsti`) or modifying a `.fst.config.json`.
  - **Kill All F\* Processes (`Ctrl+; Ctrl+Shift+C`):** Stops all `fstar.exe` processes across
    every open F* document in the project and resets all verification highlights.
- Re-comment `slow_solver_test` when finished so `Playground.fst` stays fast to verify.

## Multi-file projects and `.fst.config.json`

Standalone files (and single-directory `.fsti`/`.fst` pairs like `examples/Playground.*`) work with
no configuration file. For multi-directory F* projects, `fstar-vscode-assistant` resolves flags in
this order:

1. The nearest `*.fst.config.json` in the file's directory or any parent directory inside the Rider
   workspace.
2. A `Makefile` rule `make <filename>-in` if no `*.fst.config.json` is found.
3. Default `fstar.exe` on `PATH` with no extra flags.

Example `project.fst.config.json` placed at a project root:

```json
{
  "fstar_exe": "fstar.exe",
  "options": ["--z3rlimit", "20", "--fuel", "2", "--ifuel", "1"],
  "include_dirs": ["src", "lib"]
}
```

After editing a `*.fst.config.json` or `pal.config.json` (both of which get JSON Schema completion
and validation in Rider), the plugin shows a non-intrusive notification with a one-click
**Restart F\* Processes** action so warm Z3 caches are never wiped unexpectedly on focus-loss
autosave. You can also override F* settings per project under **Settings -> Languages & Frameworks
-> F\* -> Project Overrides**, inspect the resolved `fstar.exe` and config via **Tools -> F\* ->
Show F\* Toolchain Info**, or open PAL `.c`/`.h` files inside directories containing
`pal.config.json` to get verification markers and **Switch to Translated F\* File** without
affecting ordinary C/C++ projects.

## Settings and keyboard shortcuts reference

### Settings (`Settings -> Languages & Frameworks -> F*`)

| Setting | Default | Behavior |
|---|---|---|
| F* executable | blank (auto) | Overrides auto-detected `fstar.exe` / `fstar`. |
| Node.js executable | blank (auto) | Overrides auto-detected `node` (requires Node.js >= 18). |
| Use bundled server | on | Uses bundled `fstar-vscode-assistant` `main.js`. |
| Custom server.js / main.js | blank | Path to an external `main.js` when bundled server is off. |
| Enable Flycheck | on | Runs background lax-checking as you edit. |
| Verify on open | off | Runs full verification automatically when opening a file. |
| Verify on save | on | Runs full verification automatically on `Cmd+S`. |
| Show light-blue markers | on | Renders light-blue gutter markers for lax-checked lines. |
| Auto-update Proof State | on | Queries hover/proof state automatically on cursor move. |
| Verbose debug logging | off | Enables detailed `fstar-vscode-assistant` LSP logging. |

### Keyboard shortcuts and triggers

All actions are also available in **Tools -> F\***, the editor right-click **F\*** menu, and the
bottom status bar `F*` popup (verification and solver actions also appear in the **F\* Proof
State** toolbar):

| Action | Default shortcut | LSP command |
|---|---|---|
| Verify to Cursor | `Ctrl+.` | `$/fstar/verifyToPosition` (`lax=false`) |
| Lax-Verify to Cursor | `Ctrl+Shift+.` | `$/fstar/verifyToPosition` (`lax=true`) |
| Verify Whole File | `Ctrl+; Ctrl+V` | `$/fstar/verifyAll` |
| Cancel Current Verification | `Ctrl+; Ctrl+X` | `$/fstar/killAndRestartSolver` |
| Restart Z3 / F* Solver | `Ctrl+; Ctrl+C` | `$/fstar/killAndRestartSolver` |
| Restart F* Process | `Ctrl+; Ctrl+.` | `$/fstar/restart` |
| Kill All F* Processes | `Ctrl+; Ctrl+Shift+C` | `$/fstar/killAll` |
| Format File | **Reformat Code** / menu | `textDocument/rangeFormatting` |
| Show F* Toolchain Info | menu / status popup | `$/fstar/getFStarExe` |
| Switch to Translated F* File | menu only | `$/fstar/getTranslatedFst` (PAL C/H) |

## Troubleshooting

- **`fstar.exe` or `node` not found:** Open **Settings -> Languages & Frameworks -> F\***, click
  **Auto-detect** (or browse directly to `~/.local/bin/fstar.exe` and
  `/opt/homebrew/bin/node`), then click **Apply** to restart the LSP server immediately.
- **No tactic proof state in the tool window:** Verify past the tactic first (`Ctrl+.` or
  `Ctrl+; Ctrl+V`) and place the cursor on the enclosing `assert (...) by (` line rather than on
  the inner `dump` line.
- **Stale errors after editing a `.fsti` file:** Save the `.fsti` file, switch to the `.fst` file,
  and run **Restart F\* Process** (`Ctrl+; Ctrl+.`).
- **Inspecting raw LSP logs:** Enable **Enable verbose language server debug logging (debug)** in
  **Settings -> Languages & Frameworks -> F\***, click **Apply**, and inspect **Tools -> Language
  Servers** (LSP4IJ console) or `~/Library/Logs/JetBrains/Rider<version>/idea.log`.
