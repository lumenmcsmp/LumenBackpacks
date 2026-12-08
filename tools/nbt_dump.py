#!/usr/bin/env python3
"""Minimal read-only NBT reader (stdlib only). Usage: python3 -I nbt_dump.py FILE [--max-depth N]
Auto-detects gzip. Prints the tree as indented text."""
import os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))  # python3 -I does not add the script dir
from lumen_nbt import load, parse  # noqa: F401  (typed reader/writer shared with travelers_migrate.py)

def dump(v, ind=0, depth=99, key=None):
    p = '  ' * ind + (f'{key}: ' if key is not None else '')
    if isinstance(v, dict):
        if ind >= depth: print(p + '{...}'); return
        print(p + '{'); 
        for k, x in v.items(): dump(x, ind+1, depth, k)
        print('  ' * ind + '}')
    elif isinstance(v, list) and v and isinstance(v[0], (dict, list)):
        if ind >= depth: print(p + f'[{len(v)} items]'); return
        print(p + '['); 
        for i, x in enumerate(v): dump(x, ind+1, depth, i)
        print('  ' * ind + ']')
    else:
        s = repr(v); print(p + (s if len(s) < 300 else s[:300] + '...'))

if __name__ == '__main__':
    a = sys.argv[1:]
    depth = int(a[a.index('--max-depth')+1]) if '--max-depth' in a else 99
    dump(load(a[0]), 0, depth)
