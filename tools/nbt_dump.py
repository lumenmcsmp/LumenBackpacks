#!/usr/bin/env python3
"""Minimal read-only NBT reader (stdlib only). Usage: python3 -I nbt_dump.py FILE [--max-depth N]
Auto-detects gzip. Prints the tree as indented text."""
import gzip, struct, sys

NAMES = {1:'byte',2:'short',3:'int',4:'long',5:'float',6:'double',7:'byte[]',8:'string',9:'list',10:'compound',11:'int[]',12:'long[]'}

def load(path):
    raw = open(path, 'rb').read()
    if raw[:2] == b'\x1f\x8b':
        raw = gzip.decompress(raw)
    return parse(raw)

def parse(buf):
    pos = 0
    def u(fmt, n):
        nonlocal pos
        v = struct.unpack_from('>' + fmt, buf, pos)[0]; pos += n; return v
    def string():
        nonlocal pos
        n = u('H', 2); s = buf[pos:pos+n].decode('utf-8', 'replace'); pos += n; return s
    def payload(t):
        nonlocal pos
        if t == 1: return u('b', 1)
        if t == 2: return u('h', 2)
        if t == 3: return u('i', 4)
        if t == 4: return u('q', 8)
        if t == 5: return u('f', 4)
        if t == 6: return u('d', 8)
        if t == 7:
            n = u('i', 4); v = list(buf[pos:pos+n]); pos += n; return v
        if t == 8: return string()
        if t == 9:
            et = u('B', 1); n = u('i', 4); return [payload(et) for _ in range(n)]
        if t == 10:
            d = {}
            while True:
                tt = u('B', 1)
                if tt == 0: return d
                k = string(); d[k] = payload(tt)
        if t == 11:
            n = u('i', 4); return [u('i', 4) for _ in range(n)]
        if t == 12:
            n = u('i', 4); return [u('q', 8) for _ in range(n)]
        raise ValueError('bad tag %d at %d' % (t, pos))
    t = u('B', 1)
    string()  # root name
    return payload(t)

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
