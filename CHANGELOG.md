# Changelog

All notable changes to **Fstar Assistant** will be documented in this file.

## [1.0.0] - 2026-12-19

### Added
- Initial release of Fstar Assistant for JetBrains Rider and CLion (`2025.3`+).
- Bundled `fstar-vscode-assistant` v0.25.4 Node.js language server (`main.js` + `stdio-shim.js`) and TextMate grammar for `.fst` and `.fsti` files.
- Interactive F* verification actions: Verify to Cursor, Lax-Verify to Cursor, Verify Whole File, Cancel Current Verification, Restart Z3 / F* Solver, Restart F* Process, and Kill All F* Processes.
- Gutter verification markers, line status indicators, live **F* Proof State** tool window, and status bar solver indicator.
- Editor ergonomics: auto-close/surround pairs, indentation on Enter, code folding, structure view, live templates, commenting, and whole-file formatting.
- Application and project-level F* settings with auto-detection for Node.js, F*, and Z3, plus JSON schemas for `*.fst.config.json` and `pal.config.json`.
- Conditional PAL C/header support scoped by `pal.config.json` and **Switch to Translated F* File** navigation.
