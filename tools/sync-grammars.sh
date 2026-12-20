#!/usr/bin/env bash
# Refresh the TextMate grammars and the styles of portable-text-highlight-jvm.
#
# The grammars are from the language pack of Eclipse TM4E, and what it lacks from the npm package
# tm-grammars, which names their licences. Only those under a permissive licence are taken. The
# styles are those of Rouge. The package is data here: nothing in it is run.
#
# Needs curl, git, python3, and ruby with the rouge gem.
set -euo pipefail

VERSION=1.32.22
SHA1=e870c595d9e23799b69740e05658730f8b74476d
TM4E=f00869ef0d5bc4fa1cda5e5ae82864a8260406ca

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
OUT="$ROOT_DIR/portable-text-highlight-jvm/src/main/resources/com/calpano/portabletext/highlight/jvm"
WORK="$(cd "$(mktemp -d)" && pwd -P)"
trap 'rm -rf "$WORK"' EXIT

curl -sSf -o "$WORK/package.tgz" "https://registry.npmjs.org/tm-grammars/-/tm-grammars-$VERSION.tgz"
[ "$(shasum "$WORK/package.tgz" | cut -d' ' -f1)" = "$SHA1" ] || { echo "not the package that is pinned" >&2; exit 1; }
tar xzf "$WORK/package.tgz" -C "$WORK"
git clone --quiet --filter=blob:none https://github.com/eclipse-tm4e/tm4e.git "$WORK/tm4e"
git -C "$WORK/tm4e" checkout --quiet "$TM4E"
rm -rf "$OUT" && mkdir -p "$OUT/grammars" "$OUT/styles"
python3 -I "$ROOT_DIR/tools/grammars/collect.py" "$WORK/package" \
  "$WORK/tm4e/org.eclipse.tm4e.language_pack/syntaxes" "$OUT"
ruby -rrouge -e 'Rouge::Theme.registry.each {|name, theme| File.write File.join(ARGV[0], "#{name}.css"), theme.render(scope: "pre.rouge") }
  File.write File.join(ARGV[0], "..", "styles.txt"), Rouge::Theme.registry.keys.sort.join("\n") + "\n"
  puts "#{Rouge::Theme.registry.size} styles of Rouge #{Rouge.version}"' "$OUT/styles"
