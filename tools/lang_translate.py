# -*- coding: utf-8 -*-
"""Build lang/<code>.txt phrase tables from target/i18n/keys.json via the public Google
translate endpoint (translate.googleapis.com, client=gtx). Tags and newlines are masked with
private-use markers so MiniMessage tags survive translation untouched."""
import json
import os
import re
import sys
import time
import urllib.parse
import urllib.request

BASE = r"F:\uno"
I18N = os.path.join(BASE, "target", "i18n")
OUTDIR = os.path.join(BASE, "src", "main", "resources", "lang")
os.makedirs(OUTDIR, exist_ok=True)

TAG = re.compile(r"<[^>]+>")
TOKEN = re.compile("\ue000\\s*(\\d+)\\s*\ue000")
NL = "\ue010"
LANGS = [("en_us", "en"), ("de_de", "de"), ("fr_fr", "fr"), ("es_es", "es"), ("ja_jp", "ja")]


def mask(text):
    tags = []

    def rep(m):
        tags.append(m.group())
        return "\ue000" + str(len(tags) - 1) + "\ue000"

    text = text.replace("\n", NL)
    return TAG.sub(rep, text), tags


def unmask(text, tags):
    text = text.replace(NL, "\n").replace(" \n", "\n")
    ok = True

    def rep(m):
        i = int(m.group(1))
        return tags[i] if i < len(tags) else m.group()

    out = TOKEN.sub(rep, text)
    if "\ue000" in out or "\ue001" in out or "\ue010" in out:
        ok = False
    for t in tags:
        if t not in out:
            ok = False
    return out, ok


def call(text, tl):
    url = ("https://translate.googleapis.com/translate_a/single?client=gtx&sl=zh-CN&tl=" + tl
           + "&dt=t&q=" + urllib.parse.quote(text))
    req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"})
    with urllib.request.urlopen(req, timeout=40) as r:
        data = json.loads(r.read().decode("utf-8"))
    return "".join(x[0] for x in data[0] if x and x[0])


def translate_batch(items, tl):
    """items: list of (masked_text, tags). Returns list of str or None."""
    joined = "\n".join(m for m, _ in items)
    for attempt in range(3):
        try:
            out = call(joined, tl)
            break
        except Exception as e:
            print("   retry", tl, e, file=sys.stderr)
            time.sleep(2.0 + attempt * 2)
    else:
        return [None] * len(items)
    lines = out.split("\n")
    if len(lines) != len(items):
        return [None] * len(items)
    res = []
    for (masked, tags), line in zip(items, lines):
        tr, ok = unmask(line, tags)
        res.append(tr if ok and tr.strip() else None)
    return res


def single(masked, tags, tl):
    for attempt in range(3):
        try:
            out = call(masked, tl)
            tr, ok = unmask(out, tags)
            if ok and tr.strip():
                return tr
        except Exception as e:
            print("   single retry", tl, e, file=sys.stderr)
            time.sleep(1.5 + attempt)
    return None


def esc(s):
    return s.replace("\\", "\\\\").replace("\n", "\\n").replace("\t", "\\t").replace("\r", "\\r")


def main():
    keys = json.load(open(os.path.join(I18N, "keys.json"), encoding="utf-8"))
    only = sys.argv[1:] or [c for c, _ in LANGS]
    for code, tl in LANGS:
        if code not in only:
            continue
        jpath = os.path.join(I18N, "translated_" + code + ".json")
        result = json.load(open(jpath, encoding="utf-8")) if os.path.exists(jpath) else {}
        todo = [k for k in keys if k not in result]
        print(code, "todo", len(todo), "of", len(keys))
        pending = []
        for k in todo:
            m, t = mask(k)
            pending.append((k, m, t))
        # batches
        i = 0
        n_fallback = 0
        while i < len(pending):
            batch = []
            size = 0
            while i < len(pending) and len(batch) < 18 and (size + len(pending[i][1]) + 1 <= 1400):
                batch.append(pending[i])
                size += len(pending[i][1]) + 1
                i += 1
            if not batch:
                batch = [pending[i]]
                i += 1
            trs = translate_batch([(b[1], b[2]) for b in batch], tl)
            for (k, m, t), tr in zip(batch, trs):
                if tr is None:
                    n_fallback += 1
                    tr = single(m, t, tl)
                if tr is not None:
                    result[k] = tr
            if (i // 18) % 4 == 0:
                json.dump(result, open(jpath, "w", encoding="utf-8"), ensure_ascii=False, indent=0)
                print("   progress", code, len(result), "/", len(keys), flush=True)
            time.sleep(0.15)
        json.dump(result, open(jpath, "w", encoding="utf-8"), ensure_ascii=False, indent=0)
        missing = [k for k in keys if k not in result]
        print(code, "translated", len(result), "missing", len(missing), "fallback singles", n_fallback)
        with open(os.path.join(OUTDIR, code + ".txt"), "w", encoding="utf-8", newline="\n") as f:
            f.write("# UNO " + code + " phrase table: <Simplified Chinese key>\\t<translation>. Auto-generated.\n")
            for k in keys:
                if k in result:
                    f.write(esc(k) + "\t" + esc(result[k]) + "\n")


if __name__ == "__main__":
    main()
