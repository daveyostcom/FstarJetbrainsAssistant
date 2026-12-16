'use strict';

// Preload shim for fstar-vscode-assistant when running with --stdio.
// vscode-languageserver patches console.log/warn/error/debug under --stdio,
// but leaves console.info writing raw text directly to process.stdout, which
// corrupts LSP Content-Length framing when documentState.ts calls console.info().
const originalConsoleLog = console.log;
console.info = function fstarRiderSafeConsoleInfo(...args) {
  if (console.log !== originalConsoleLog) {
    return console.log.apply(console, args);
  }
  const message = args.map((arg) => (typeof arg === 'string' ? arg : String(arg))).join(' ');
  process.stderr.write(message + '\n');
};
