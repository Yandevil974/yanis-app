#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Audit des PUCES EDITH (v39) : vérifie que chaque EdithApp prédéfini de
EdithApps.kt (menus de zones HEAD/CHEST/ARM/LEG/BACK) peut réellement
lancer quelque chose sur le Z Fold 5 de Yanis :
  - au moins UN de ses packages est installé, OU
  - un de ses keywords matche le label d'une appli installée.
Une puce « morte » affichera « X introuvable » (mais depuis la v39 le
tiroir d'applications s'ouvre automatiquement à la place).
Les entrées spéciales (lock, torch, battery-panel, wifi-panel) sont ignorées.
Usage : python3 tools/audit_puces.py
"""
import re
import importlib.util

spec = importlib.util.spec_from_file_location("audit_icones", "tools/audit_icones.py")
m = importlib.util.module_from_spec(spec)
spec.loader.exec_module(m)
INSTALLED = m.INSTALLED

installed_pkgs = {pkg for _, pkg in INSTALLED if pkg}
installed_labels = [lab.upper() for lab, _ in INSTALLED]

src = open("app/src/main/java/com/yanis/arc/EdithApps.kt", encoding="utf-8").read()
chunks = src.split('EdithApp("')[1:]

SPECIALS = {"lock", "torch", "battery-panel", "wifi-panel"}

alive, dead, special = [], [], []
for ch in chunks:
    label = ch.split('"')[0]
    body = ch.split('EdithApp("')[0][:2000]  # jusqu'à l'entrée suivante
    pkgs = [p for p in re.findall(r'"((?:com|org|fr|ai)\.[a-zA-Z0-9_.]+)"', body) if "." in p]
    if any(p in SPECIALS for p in pkgs) or not pkgs:
        special.append(label)
        continue
    if any(p in installed_pkgs for p in pkgs):
        alive.append(label)
        continue
    kw = re.search(r"keywords = listOf\(([^)]*)\)", body)
    kws = re.findall(r'"([^"]+)"', kw.group(1)) if kw else []
    if any(any(k.upper() in lab for lab in installed_labels) for k in kws):
        alive.append(label)
    else:
        dead.append((label, pkgs[:3], kws[:3]))

print(f"Puces analysées    : {len(chunks)}")
print(f"Spéciales (torche…) : {len(special)} -> {', '.join(special)}")
print(f"Fonctionnelles     : {len(alive)}")
print(f"MORTES (tiroir s'ouvrira) : {len(dead)}")
for label, pkgs, kws in dead:
    print(f"  - {label:14s} pkgs: {', '.join(pkgs) or '—'}  keywords: {', '.join(kws) or '—'}")
