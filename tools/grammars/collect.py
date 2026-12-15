"""Takes grammars out of tm-grammars and TM4E: collect.py PACKAGE TM4E_SYNTAXES OUT"""
import glob
import json
import os
import re
import sys

package, syntaxes, out = sys.argv[1:]
PERMISSIVE = {'MIT', 'Apache-2.0', 'ISC', 'BSD-3-Clause'}
# From the language pack: the file, and what documents call the language. Its README names where each is from.
PACK = {
    'bat': 'batch cmd', 'clojure': 'clj', 'coffeescript': 'coffee', 'c': '', 'cpp': 'c++', 'source.c.platform': '',
    'csharp': 'c# cs', 'css': '', 'dart': '', 'diff': 'patch', 'dockerfile': 'docker', 'dotenv': '',
    'fsharp': 'f# fs', 'git-commit': '', 'git-rebase': '', 'ignore': 'gitignore', 'go': 'golang', 'groovy': 'gradle',
    'handlebars': 'hbs', 'hlsl': '', 'text.html.basic': 'html xhtml', 'html': '', 'ini': 'properties', 'java': '',
    'javascript': 'js mjs cjs', 'javascriptreact': 'jsx', 'json': '', 'jsonc': '', 'jsonl': '', 'julia': 'jl',
    'cpp_embedded_latex': '', 'latex': '', 'tex': '', 'bibtex': 'bib', 'less': '', 'lua': '', 'makefile': 'make',
    'markdown': 'md', 'objective-c': 'objc objectivec', 'objective-cpp': 'objcpp', 'perl': 'pl', 'raku': '', 'php': '',
    'powershell': 'ps ps1 pwsh', 'jade': 'pug', 'python': 'py python3', 'source.regexp.python': 'regexp regex',
    'r': '', 'razor': 'cshtml', 'restructuredtext': 'rst', 'ruby': 'rb', 'rust': 'rs', 'scss': '',
    'source.sassdoc': '', 'shaderlab': '', 'shellscript': 'bash sh shell zsh ksh', 'sql': '', 'swift': '',
    'typescript': 'ts mts cts', 'typescriptreact': 'tsx', 'vb': 'vbnet', 'xml': 'svg', 'xsl': 'xslt', 'yaml': 'yml'}
# From the package, what the language pack does not have. Other grammars of the package have patterns that TM4E
# does not take.
PACKAGE = 'cypher erlang gherkin graphql haskell http json5 kotlin proto scala shellsession zig'.split()
MORE = {'shellsession': ['console'], 'proto': ['protobuf'], 'kotlin': ['kts']}
# Patterns that joni does not take, and what does for them.
REPAIRS = {
    r'|^await\s+using|[^\._$[:alnum:]]await\s+using)': r'|^await\susing|[^\._$[:alnum:]]await\susing)',
    r'(?<={|{\s+|[^A-Za-z0-9_:@$]do|^do|[^A-Za-z0-9_:@$]do\s+|^do\s+)':
        r'(?<={|{\s|[^A-Za-z0-9_:@$]do|^do|[^A-Za-z0-9_:@$]do\s|^do\s)',
    r'(?<!\\)(~{2,})(?!(?<=\w~~)_)((?:[^~]|(?!(?<![~\\])\1(?!~))~)*+)(\1)(?!(?<=_\1)\w)':
        r'(?<!\\)(~{2,})(?!_)((?:[^~])*+)(\1)'}

notice = open(os.path.join(package, 'NOTICE'), encoding='utf-8').read()
licences = {}
for part in re.split(r'\n={50,}\n', notice):
    head = re.match(r'Files:\s+(.*?)\nLicense: (.*?)\nSPDX:\s+(.*?)\n', part, re.S)
    if head:
        for file in re.findall(r'([\w.+-]+)\.json', head.group(1)):
            licences[file] = (head.group(3).strip(), part)
index = open(os.path.join(package, 'index.js'), encoding='utf-8').read()
aliases = {}
for entry in re.split(r'\n  \{\n', index)[1:]:
    name = re.search(r"^    name: '([^']*)'", entry, re.M).group(1)
    listed = re.search(r'^    aliases: \[(.*?)^    \]', entry, re.M | re.S)
    aliases[name] = re.findall(r"'([^']*)'", listed.group(1)) if listed else []

lines, texts = [], {}


def repaired(node):
    if isinstance(node, dict):
        # Some write captures as a list, which TM4E does not take.
        return {key: repaired({str(i): item for i, item in enumerate(value)}
                              if key.lower().endswith('captures') and isinstance(value, list) else value)
                for key, value in node.items()}
    if isinstance(node, list):
        return [repaired(item) for item in node]
    if isinstance(node, str):
        for pattern, repair in REPAIRS.items():
            node = node.replace(pattern, repair)
    return node


def take(name, file, names):
    grammar = repaired(json.load(open(file, encoding='utf-8')))
    with open(os.path.join(out, 'grammars', name + '.json'), 'w', encoding='utf-8') as file:
        json.dump(grammar, file, ensure_ascii=False, separators=(',', ':'))
    lines.append('\t'.join([name, grammar['scopeName'], ' '.join(sorted(set([name] + names)))]))


for name, names in PACK.items():
    [file] = glob.glob(os.path.join(syntaxes, '*', name + '.tmLanguage.json'))
    take(name, file, names.split())
for name in PACKAGE:
    spdx, text = licences.get(name, (None, None))
    if spdx not in PERMISSIVE:
        sys.exit(f'{name}: licence {spdx}')
    texts.setdefault(text, []).append(name)
    take(name, os.path.join(package, 'grammars', name + '.json'), aliases.get(name, []) + MORE.get(name, []))

with open(os.path.join(out, 'languages.tsv'), 'w', encoding='utf-8') as file:
    file.write('\n'.join(sorted(lines)) + '\n')
with open(os.path.join(out, 'NOTICE'), 'w', encoding='utf-8') as file:
    file.write('The grammars are from the language pack of Eclipse TM4E, which has them from Visual Studio Code,\n'
               'under the MIT license: Copyright (c) 2015 - present Microsoft Corporation.\n'
               f'From the npm package tm-grammars are {", ".join(PACKAGE)}, under the licences below.\n'
               'The styles are those of Rouge, under the MIT license: Copyright (c) 2012 Jeanine Adkisson.\n')
    for text in texts:
        file.write('\n' + '=' * 100 + '\n' + text.strip() + '\n')
print(len(lines), 'grammars')
