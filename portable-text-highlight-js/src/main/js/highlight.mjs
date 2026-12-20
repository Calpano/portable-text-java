/**
 * Colours for source code, from TextMate grammars, with the engine of Visual Studio Code. The grammars, the styles
 * and which token is of which kind are those of portable-text-highlight-jvm.
 *
 *   import { createHighlighter } from './highlight.mjs';
 *   const highlighter = await createHighlighter();
 *   highlighter.tokens('int x;', 'java');   // [['kt', 'int', null, ' x', 'p', ';']]
 */
import textmate from 'vscode-textmate';
import oniguruma from 'vscode-oniguruma';
import { kindOf } from './scopes.mjs';

const PATIENCE = 1000;

/** Reads a file that is next to this one. */
async function read(name, binary) {
  const url = new URL(name, import.meta.url);
  if (url.protocol === 'file:') {
    const { readFile } = await import('node:fs/promises');
    return readFile(url, binary ? undefined : 'utf8');
  }
  const response = await fetch(url);
  if (!response.ok) {
    throw new Error(`${url}: ${response.status}`);
  }
  return binary ? response.arrayBuffer() : response.text();
}

async function wasmOf(given) {
  if (given) {
    return given;
  }
  if (new URL(import.meta.url).protocol === 'file:') {
    const { createRequire } = await import('node:module');
    const { readFile } = await import('node:fs/promises');
    return readFile(createRequire(import.meta.url).resolve('vscode-oniguruma/release/onig.wasm'));
  }
  throw new Error('say where onig.wasm is, or what is in it, with the option wasm');
}

let engine;

/**
 * @param {Object} [options]
 * @param {string[]} [options.languages] the languages to be ready for, rather than all
 * @param {string[]} [options.styles] the styles to be ready for, rather than all
 * @param {ArrayBuffer|Uint8Array|Response} [options.wasm] what is in onig.wasm of vscode-oniguruma
 * @param {function(string, boolean)} [options.read] reads a file by its name, as text or as bytes
 * @returns a highlighter, which does not wait for anything
 */
export async function createHighlighter(options = {}) {
  const load = options.read ?? read;
  engine ??= oniguruma.loadWASM(await wasmOf(options.wasm));
  await engine;
  const files = new Map();
  const scopes = new Map();
  for (const line of (await load('languages.tsv', false)).trim().split('\n')) {
    const [file, scope, names] = line.split('\t');
    files.set(scope, `grammars/${file}.json`);
    names.split(' ').forEach(name => scopes.set(name, scope));
  }
  const registry = new textmate.Registry({
    onigLib: Promise.resolve({
      createOnigScanner: patterns => new oniguruma.OnigScanner(patterns),
      createOnigString: text => new oniguruma.OnigString(text),
    }),
    loadGrammar: async scope => {
      const file = files.get(scope);
      return file ? textmate.parseRawGrammar(await load(file, false), file) : null;
    },
  });
  const grammars = new Map();
  const wanted = options.languages ? options.languages.map(it => scopes.get(it.toLowerCase())).filter(it => it) : files.keys();
  for (const scope of new Set(wanted)) {
    grammars.set(scope, await registry.loadGrammar(scope));
  }
  const styles = new Map();
  for (const style of options.styles ?? (await load('styles.txt', false)).trim().split('\n')) {
    styles.set(style, await load(`styles/${style}.css`, false));
  }
  return {
    /** The tokens of each line, as kinds and texts in turns. */
    tokens(source, language) {
      // Rouge takes options after a question mark.
      const grammar = language ? grammars.get(scopes.get(language.split('?')[0].toLowerCase())) : undefined;
      let state = null;
      return source.split('\n').map(line => {
        if (!grammar) {
          return line ? [null, line] : [];
        }
        const found = grammar.tokenizeLine(line, state, PATIENCE);
        state = found.ruleStack;
        return tokensOf(line, found.tokens);
      });
    },
    stylesheet(style) {
      return styles.get(style) ?? null;
    },
  };
}

function tokensOf(line, found) {
  const out = [];
  const add = (given, text) => {
    const kind = given !== null && !text.trim() && !(out.length && out[out.length - 2] === given) ? null : given;
    if (out.length && out[out.length - 2] === kind) {
      out[out.length - 1] += text;
    } else {
      out.push(kind, text);
    }
  };
  let at = 0;
  for (const token of found) {
    const end = Math.min(token.endIndex, line.length);
    if (end > at) {
      add(kindOf(token.scopes), line.slice(at, end));
      at = end;
    }
  }
  if (at < line.length) {
    add(null, line.slice(at));
  }
  return out;
}
