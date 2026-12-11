"use strict";

const path = require("path");

// Work around WebKit Bug 329421 / JetBrains CMP-10986: a try-return prevents
// proper tail-call optimization from corrupting float arguments passed to Wasm.
// Remove this once affected WebKit versions and generated Kotlin/Skiko glue are fixed.
module.exports = function skikoNoTailCallLoader(source) {
    const resourcePath = this.resourcePath || "";
    const isSkiko = path.basename(resourcePath) === "skiko.mjs";
    let matchedWrappers = 0;
    let rewritten = source;

    if (isSkiko) {
        rewritten = rewritten.replace(
            /((?:export\s+)?let\s+([$A-Z_a-z][$\w]*)\s*=\s*(?:\([^)]*\)|[$A-Z_a-z][$\w]*)\s*=>\s*)\(\s*\2\s*=\s*(loadedWasm\s*\.\s*_\s*\[[^\]]+\])\s*\)\s*\(([^()]*)\)/g,
            (_match, arrow, name, wasmExport, args) => {
                matchedWrappers += 1;
                return `${arrow}{ try { return (${name} = ${wasmExport})(${args}); } catch (e) { throw e; } }`;
            },
        );

        if (matchedWrappers === 0) {
            throw new Error(
                `skiko-no-tail-call-loader: no Skiko Wasm wrappers matched in ${resourcePath}; ` +
                "review the generated Skiko glue after upgrades.",
            );
        }
    } else {
        rewritten = rewritten.replace(
            /return\s+(wasmExports\s*\[\s*(["'])__callFunction_[^"']+\2\s*\]\s*\([^;]*?\))\s*;/g,
            (_match, wasmCall) => {
                matchedWrappers += 1;
                return `try { return ${wasmCall}; } catch (e) { throw e; }`;
            },
        );

        rewritten = rewritten.replace(
            /((?:\([^)]*\)|[$A-Z_a-z][$\w]*)\s*=>\s*)(wasmExports\s*\[\s*(["'])__callFunction_[^"']+\3\s*\]\s*\([^()]*\))/g,
            (_match, arrow, wasmCall) => {
                matchedWrappers += 1;
                return `${arrow}{ try { return ${wasmCall}; } catch (e) { throw e; } }`;
            },
        );
    }

    return rewritten;
};
