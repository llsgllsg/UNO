# -*- coding: utf-8 -*-
"""Extract player-facing Chinese phrases from Java string literals for translation tables."""
import json
import os
import re
import sys

ROOT = r"F:\uno\src\main\java"
OUT = r"F:\uno\target\i18n"
os.makedirs(OUT, exist_ok=True)

CJK = re.compile(r"[\u2e80-\u9fff\uf900-\ufaff\u3000-\u303f\uff00-\uffef\u2460-\u24ff]")
STR = re.compile(r'"(?:\\.|[^"\\])*"', re.S)
BLOCK = re.compile(r'"""(?:\\.|[^\\])*?"""', re.S)


def decode(lit):
    if lit.startswith('"""'):
        body = lit[3:-3]
        body = body.replace('\\"""', '"""')
        body = body.replace('\\\n', '')
    else:
        body = lit[1:-1]
    try:
        return json.loads('"' + body.replace('"', '\\"').replace('\\"', '"').replace('\\\\""', '\\"') + '"')
    except Exception:
        try:
            return bytes(body, "utf-8").decode("unicode_escape")
        except Exception:
            return body


def decode_simple(lit):
    # manually decode standard Java escapes
    if lit.startswith('"""'):
        body = lit[3:-3]
    else:
        body = lit[1:-1]
    out = []
    i = 0
    while i < len(body):
        c = body[i]
        if c == '\\' and i + 1 < len(body):
            n = body[i + 1]
            mapping = {'n': '\n', 't': '\t', '"': '"', "'": "'", '\\': '\\', 'r': '\r', 'b': '\b', 'f': '\f'}
            if n in mapping:
                out.append(mapping[n])
                i += 2
                continue
            if n == 'u' and i + 6 <= len(body):
                try:
                    out.append(chr(int(body[i + 2:i + 6], 16)))
                    i += 6
                    continue
                except ValueError:
                    pass
            out.append(n)
            i += 2
            continue
        out.append(c)
        i += 1
    return ''.join(out)


def main():
    keys = {}
    for base, _, files in os.walk(ROOT):
        for fn in files:
            if not fn.endswith('.java'):
                continue
            p = os.path.join(base, fn)
            src = open(p, encoding='utf-8').read()
            # skip comments (rough): only check literal matches; comments with Chinese are often without quotes
            for m in BLOCK.finditer(src):
                v = decode_simple(m.group())
                if CJK.search(v):
                    keys.setdefault(v, []).append(fn)
            src2 = BLOCK.sub('""', src)
            for m in STR.finditer(src2):
                v = decode_simple(m.group())
                if CJK.search(v):
                    keys.setdefault(v, []).append(fn)
    keys = {k: v for k, v in keys.items() if k.strip()}
    with open(os.path.join(OUT, 'keys.json'), 'w', encoding='utf-8') as f:
        json.dump(sorted(keys.keys()), f, ensure_ascii=False, indent=0)
    with open(os.path.join(OUT, 'keys_plain.txt'), 'w', encoding='utf-8') as f:
        for k in sorted(keys.keys()):
            f.write(k.replace('\n', '\\n') + '\n')
    print('distinct phrases:', len(keys))
    print('total chars:', sum(len(k) for k in keys))
    # show some
    for k in list(sorted(keys.keys()))[:30]:
        print(repr(k[:120]))


if __name__ == '__main__':
    main()
