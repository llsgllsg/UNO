# -*- coding: utf-8 -*-
"""Create src/main/resources/lang/zh_cn.txt: the Simplified Chinese phrase table.

The plugin source itself is written in Simplified Chinese and every other table
(en_us, fr_fr, de_de, ja_jp, es_es) is keyed by the Chinese source literals.  zh_cn.txt
lists exactly the same keys, mapped to themselves, so Chinese is a real language file
too (and serves as the reference list of translatable strings).
"""
import io
import os

BASE = r"F:\uno"
LANG_DIR = os.path.join(BASE, "src", "main", "resources", "lang")
REF = os.path.join(LANG_DIR, "en_us.txt")
OUT = os.path.join(LANG_DIR, "zh_cn.txt")

lines = io.open(REF, encoding="utf-8").read().splitlines()
out = ["# UNO zh_cn phrase table: <Simplified Chinese key>\\t<translation>. Auto-generated."]
n = 0
for line in lines:
    if not line or line.startswith("#"):
        continue
    if "\t" not in line:
        continue
    key = line.split("\t", 1)[0]
    out.append(key + "\t" + key)
    n += 1
io.open(OUT, "w", encoding="utf-8", newline="\n").write("\n".join(out) + "\n")
print("zh_cn.txt keys:", n, "->", OUT)
