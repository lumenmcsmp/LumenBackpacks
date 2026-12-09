#!/usr/bin/env python3
"""Offline converter: Traveler's Backpack -> LumenBackpacks migration claims.  (Python 3 stdlib only; run with `python3 -I`.)

  scan    <playerdata_dir> [--world-backups DIR] [--usercache FILE]      list what would be migrated, writes nothing
  convert <playerdata_dir> --out DIR [--apply] [--orphan-owner UUID] [--region-scan [--region-dir DIR ...]]
                           [--clean-playerdata] [--usercache FILE]         dry-run unless --apply

Source of truth is the LIVE player data (never the world/backpacks backups): the equipped backpack (Fabric attachment
`travelersbackpack:travelers_backpack`) plus any Traveler's backpack carried in Inventory / EnderItems. Everything a person has goes
into ONE claim `<out>/lumenbackpacks/migration/<uuid>.nbt` (gzip NBT, the format of MigrationClaim.java:
`{version:1, source, type, items:[ItemStack...], claimed:false}`), already laid out for one 54-slot backpack (overflow in new shulker boxes). Own items (`travelersbackpack:*`), upgrade contents and fluids are
dropped and accounted for in a per-item BALANCE (input == claim + dropped); the run fails (exit 1) when it does not close.
Nothing is ever written next to the inputs; region files (.mca) are only read.
"""
import argparse
import collections
import copy
import datetime
import hashlib
import os
import re
import struct
import sys
import zlib

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))  # python3 -I does not put the script dir on sys.path
import lumen_nbt as nbt  # noqa: E402

PREFIX = 'travelersbackpack:'
ATTACHMENT = 'travelersbackpack:travelers_backpack'
BLOCK_ENTITY = 'travelersbackpack:travelers_backpack'
CLAIM_VERSION = 1
CLAIM_SOURCE = 'travelers-backpack'
MAX_FILE_BYTES = 8 * 1024 * 1024   # MigrationClaim.MAX_FILE_BYTES
MAX_ITEMS = 20_000                 # MigrationClaim.MAX_ITEMS
BUCKET = 81000                     # Fabric fluid droplets per bucket
CLAIM_SLOTS = 54                   # MigrationClaim.CLAIM_SLOTS: the one backpack a player receives
BOX_SLOTS = 27
MAX_BACKPACK_BYTES = 1_000_000     # BackpackSize.MAX_BYTES (measured here on the NBT, an upper estimate)
ITEM_LIST_COMPONENTS = ('minecraft:container', 'minecraft:bundle_contents', 'minecraft:charged_projectiles')
NOT_BACKPACKS = {'hose', 'hose_nozzle', 'sleeping_bag'}
# Upgrades whose `backpack_container` holds FILTER COPIES (Traveler's FilterSlotItemHandler is "fake": it stores a copy and keeps the
# real item where it was). Anything else with contents (crafting grid, stonecutter, anvil, furnaces, jukebox) holds real items.
FILTER_UPGRADES = {PREFIX + n + '_upgrade' for n in ('magnet', 'pickup', 'void', 'refill', 'feeding')}
UUID_RE = re.compile(r'^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$')


class MigrationError(Exception):
    pass


# ------------------------------------------------------------------ item helpers
def count_of(stack):
    return int(stack.get('count', 1))


def is_travelers(stack):
    return isinstance(stack, dict) and str(stack.get('id', '')).startswith(PREFIX)


def is_backpack(stack):
    """A Traveler's backpack item (not an upgrade, hose...). Upgrades also carry a backpack_container, so ids decide first."""
    if not is_travelers(stack):
        return False
    name = stack['id'][len(PREFIX):]
    if name.endswith('_upgrade') or name in NOT_BACKPACKS:
        return False
    comps = stack.get('components', {})
    return any(k in comps for k in (PREFIX + 'storage_slots', PREFIX + 'tier', PREFIX + 'backpack_container', PREFIX + 'tools_container', PREFIX + 'upgrades'))


def inner_stacks(item):
    """The REAL item stacks stored in a Traveler's item: storage, tools, installed upgrades, or what an upgrade holds."""
    comps = item.get('components') or {}
    out = [] if item.get('id') in FILTER_UPGRADES else entries(comps.get(PREFIX + 'backpack_container'))
    for key in ('tools_container', 'upgrades', 'starter_upgrades'):
        out = out + entries(comps.get(PREFIX + key))
    return out


def has_real_items(stack):
    """True when something that is not Traveler's own is stored in this item, at any depth."""
    if is_travelers(stack):
        return any(not is_travelers(s) or has_real_items(s) for s in inner_stacks(stack))
    return any(is_travelers(s) and has_real_items(s) or has_real_items(s) for _l, _i, s, _e in nested_stacks(stack))


def travelers_in(value, path=''):
    """(path, compound) of the outermost Traveler's items anywhere in an NBT tree."""
    if isinstance(value, dict):
        if isinstance(value.get('id'), str) and is_travelers(value):
            yield path, value
            return
        for k, v in value.items():
            yield from travelers_in(v, path + '/' + str(k))
    elif isinstance(value, list):
        for i, v in enumerate(value):
            yield from travelers_in(v, path + '[%d]' % i)


def hidden_backpacks(value, known=(), path=''):
    """Paths of Traveler's backpacks WITH items anywhere in an NBT tree, except the `known` ones (by identity).
    Those are not migrated automatically: the run fails."""
    if isinstance(value, dict):
        if any(value is k for k in known):
            return []
        if isinstance(value.get('id'), str) and is_backpack(value) and has_real_items(value):
            return ['%s (%s)' % (path, value['id'])]
        return [h for k, v in value.items() for h in hidden_backpacks(v, known, path + '/' + str(k))]
    if isinstance(value, list):
        return [h for i, v in enumerate(value) for h in hidden_backpacks(v, known, path + '[%d]' % i)]
    return []


def entries(lst):
    """Entries of a `{slot,item}` list sorted by slot -> item stacks."""
    out = [e for e in (lst or []) if isinstance(e, dict) and isinstance(e.get('item'), dict)]
    return [e['item'] for e in sorted(out, key=lambda e: int(e.get('slot', 0)))]


def nested_stacks(item):
    """(list, index, stack) for each item stack inside a vanilla item's container-like components."""
    comps = item.get('components') or {}
    for key in ITEM_LIST_COMPONENTS:
        lst = comps.get(key)
        if not isinstance(lst, list):
            continue
        for i, e in enumerate(lst):
            if isinstance(e, dict) and isinstance(e.get('item'), dict) and 'id' not in e:
                yield lst, i, e['item'], e
            elif isinstance(e, dict) and 'id' in e:
                yield lst, i, e, None


def fluids_in(value, acc):
    """Fluid stacks `{amount, fluidVariant:{fluid}}` anywhere in a component tree -> acc['fluid:<id>'] += amount."""
    if isinstance(value, dict):
        if 'amount' in value and isinstance(value.get('fluidVariant'), dict):
            amt = int(value['amount'])
            if amt > 0:
                acc['fluid:' + str(value['fluidVariant'].get('fluid', 'unknown'))] += amt
        else:
            for v in value.values():
                fluids_in(v, acc)
    elif isinstance(value, list):
        for v in value:
            fluids_in(v, acc)


def own_fluids(item, acc):
    """Fluids of this item itself, not of the items stored in it (those are counted when they are visited)."""
    stored = tuple(PREFIX + k for k in ('backpack_container', 'tools_container', 'upgrades', 'starter_upgrades'))
    fluids_in({k: v for k, v in (item.get('components') or {}).items() if k not in stored}, acc)


def count_all(item):
    """Counter id -> total for a stack and every real item inside it (filter copies are not items); fluids as `fluid:<id>`.
    This is the INPUT side of the balance and deliberately does not share code with the conversion below."""
    c = collections.Counter()
    c[item['id']] += count_of(item)
    if is_travelers(item):
        for s in inner_stacks(item):
            c.update(count_all(s))
        own_fluids(item, c)
    else:
        for _lst, _i, stack, _e in nested_stacks(item):
            c.update(count_all(stack))
    return c


def strip(item, dropped, rescued, allow_backpack=False):
    """Takes a Traveler's item apart: it (and its fluids) goes to `dropped`, every other item stored in it to `rescued`."""
    if is_backpack(item) and not allow_backpack and has_real_items(item):
        raise MigrationError('a Traveler\'s backpack with contents sits inside another container (%s); extract it by hand' % item['id'])
    dropped[item['id']] += count_of(item)
    own_fluids(item, dropped)
    for s in inner_stacks(item):
        kept = scrub(s, dropped, rescued)
        if kept is not None:
            rescued.append(kept)


def scrub(item, dropped, rescued):
    """Deep-copied item without any Traveler's item inside its containers; None when the item itself is a Traveler's one.
    Traveler's items go to `dropped` (Counter); whatever else they held is appended to `rescued`."""
    if is_travelers(item):
        strip(item, dropped, rescued)
        return None
    item = copy.deepcopy(item)
    _scrub_in_place(item, dropped, rescued)
    return item


def _scrub_in_place(item, dropped, rescued):
    comps = item.get('components') or {}
    for key in ITEM_LIST_COMPONENTS:
        lst = comps.get(key)
        if not isinstance(lst, list):
            continue
        keep = nbt.TList([], lst.et if isinstance(lst, nbt.TList) else 0)
        for e in lst:
            stack = e['item'] if (isinstance(e, dict) and isinstance(e.get('item'), dict) and 'id' not in e) else e
            if is_travelers(stack):
                strip(stack, dropped, rescued)
                continue
            _scrub_in_place(stack, dropped, rescued)
            keep.append(e)
        comps[key] = keep


def filter_copies(item):
    """Filter entries stored in filter upgrades anywhere inside `item` (informational: they are not items)."""
    if is_travelers(item):
        if item['id'] in FILTER_UPGRADES:
            yield from entries((item.get('components') or {}).get(PREFIX + 'backpack_container'))
        for s in inner_stacks(item):
            yield from filter_copies(s)
    else:
        for _lst, _i, stack, _e in nested_stacks(item):
            yield from filter_copies(stack)


def leftover_refs(value, path=''):
    """Paths of any string/key starting with 'travelersbackpack:' still present (must be none in a claim)."""
    found = []
    if isinstance(value, dict):
        for k, v in value.items():
            if str(k).startswith(PREFIX):
                found.append(path + '/' + k)
            found += leftover_refs(v, path + '/' + str(k))
    elif isinstance(value, list):
        for i, v in enumerate(value):
            found += leftover_refs(v, path + '[%d]' % i)
    elif isinstance(value, str) and value.startswith(PREFIX):
        found.append(path + '=' + value)
    return found


# ------------------------------------------------------------------ layout (one backpack, gift shulker boxes)
def is_shulker(stack):
    return str(stack.get('id', '')).endswith('shulker_box')


def _size(stack):
    return len(nbt.dumps(stack, compress=False))


def _load(stacks):
    """-> (storage of one backpack: loose stacks, own shulkers, gift boxes; number of gift boxes). Same rule as MigrationClaim."""
    own = [s for s in stacks if is_shulker(s)]
    others = [s for s in stacks if not is_shulker(s)]
    free = CLAIM_SLOTS - len(own)
    boxes = 0 if len(others) <= free else (len(others) - free + BOX_SLOTS - 2) // (BOX_SLOTS - 1)
    direct = min(len(others), free - boxes)
    out = others[:direct] + own
    gifts = 0
    for i in range(direct, len(others), BOX_SLOTS):
        inner = nbt.TList([{'slot': nbt.Int(n), 'item': s} for n, s in enumerate(others[i:i + BOX_SLOTS])], nbt.TAG_COMPOUND)
        out.append({'id': 'minecraft:shulker_box', 'count': nbt.Int(1), 'components': {'minecraft:container': inner}})
        gifts += 1
    return out, gifts


class Layout:
    """What the player receives: `stored` (the one backpack), `waiting` (stays in the claim), `items` = both, as written."""
    def __init__(self, items):
        original = items
        too_big = [s for s in items if _size(s) > MAX_BACKPACK_BYTES]   # the mod hands these over loose
        items = [s for s in items if _size(s) <= MAX_BACKPACK_BYTES]
        n, own, others, size = 0, 0, 0, 0
        for s in items:
            own += is_shulker(s)
            others += not is_shulker(s)
            size += _size(s)
            fits = own + others <= CLAIM_SLOTS or (own < CLAIM_SLOTS and others <= (CLAIM_SLOTS - own) * BOX_SLOTS)
            if not fits or size > MAX_BACKPACK_BYTES:
                break
            n += 1
        self.stored, self.gifts = _load(items[:n])
        while n > 0 and sum(map(_size, self.stored)) > MAX_BACKPACK_BYTES:
            n -= 1
            self.stored, self.gifts = _load(items[:n])
        self.waiting = items[n:] + too_big
        self.items = self.stored + self.waiting
        self._verify(original)

    def _verify(self, original):
        """Every stack, component for component, must be there exactly once: loose, in a gift box or waiting."""
        found = collections.Counter()
        gift_start = len(self.stored) - self.gifts
        for i, s in enumerate(self.items):
            if gift_start <= i < len(self.stored):
                found.update(nbt.dumps(e['item'], compress=False) for e in s['components']['minecraft:container'])
            else:
                found[nbt.dumps(s, compress=False)] += 1
        if found != collections.Counter(nbt.dumps(s, compress=False) for s in original):
            raise MigrationError('layout does not hold exactly the items of the claim')
        if len(self.stored) > CLAIM_SLOTS:
            raise MigrationError('layout uses %d slots' % len(self.stored))


# ------------------------------------------------------------------ sources
class Source:
    def __init__(self, kind, stack, where=''):
        self.kind = kind          # attachment | inventory | enderchest | equipment | block
        self.stack = stack
        self.where = where
        comps = stack.get('components') or {}
        self.type = stack['id'][len(PREFIX):]
        self.tier = int(comps.get(PREFIX + 'tier', 0))
        self.storage_slots = int(comps.get(PREFIX + 'storage_slots', 0))
        self.contents = entries(comps.get(PREFIX + 'backpack_container'))
        self.tools = entries(comps.get(PREFIX + 'tools_container'))
        self.upgrades = entries(comps.get(PREFIX + 'upgrades')) + entries(comps.get(PREFIX + 'starter_upgrades'))
        self.input = count_all(stack)

    def convert(self):
        """-> (items for the claim, Counter of what was dropped)."""
        dropped = collections.Counter()
        dropped[self.stack['id']] += count_of(self.stack)
        own_fluids(self.stack, dropped)
        items, rescued = [], []
        for s in self.tools + self.contents:   # tools first: they stay loose in the backpack, not in a gift shulker
            cleaned = scrub(s, dropped, rescued)
            if cleaned is not None:
                items.append(cleaned)
        for u in self.upgrades:   # what sat in the upgrades (crafting grid, furnace, disc...) comes along
            strip(u, dropped, rescued)
        return items + rescued, dropped


def _carried(data):
    """Every stack the player carries: Inventory, EnderItems and equipment."""
    return list(data.get('Inventory') or []) + list(data.get('EnderItems') or []) + list((data.get('equipment') or {}).values())


def sources_of_player(data):
    """Live sources of one player: equipped attachment, carried backpacks (Inventory, equipment = offhand / armor slots,
    EnderItems), plus loose Traveler's items."""
    srcs, loose = [], []
    att = (data.get('fabric:attachments') or {}).get(ATTACHMENT)
    if isinstance(att, dict) and is_backpack(att):
        srcs.append(Source('attachment', att, 'equipped'))
    for key, kind in (('Inventory', 'inventory'), ('EnderItems', 'enderchest')):
        for st in sorted(data.get(key) or [], key=lambda s: int(s.get('Slot', 0))):
            if not is_travelers(st):
                continue
            if is_backpack(st):
                srcs.append(Source(kind, st, '%s slot %d' % (key, int(st.get('Slot', 0)))))
            else:
                loose.append((key, int(st.get('Slot', 0)), st))
    for slot, st in sorted((data.get('equipment') or {}).items()):
        if not is_travelers(st):
            continue
        if is_backpack(st):
            srcs.append(Source('equipment', st, 'equipment ' + slot))
        else:
            loose.append(('equipment', slot, st))
    return srcs, loose


class PlayerPlan:
    def __init__(self, uuid, name, data):
        self.uuid, self.name = uuid, name
        self.data_version = int(data.get('DataVersion', 0))
        self.sources, self.loose = sources_of_player(data)
        known = [s.stack for s in self.sources]
        self.hidden = hidden_backpacks(data, known)
        self.items = []
        self.type = ''
        self.dropped = collections.Counter()
        self.input = collections.Counter()
        self.orphans = []   # OrphanPlan merged into this claim
        self.filters = collections.Counter()
        for s in self.sources:
            its, drp = s.convert()
            self.items += its
            self.dropped.update(drp)
            self.input.update(s.input)
        handled = list(known)
        for key, slot, st in self.loose:   # loose Traveler's items: they go away with the mod, what they hold is migrated
            handled.append(st)
            if is_backpack(st):
                continue
            self.input.update(count_all(st))
            strip(st, self.dropped, self.items)
        # Traveler's items tucked inside the shulkers / bundles the player carries: the game deletes them, so rescue their items
        for st in _carried(data):
            if is_travelers(st) or hidden_backpacks(st):
                continue
            for _path, inside in travelers_in(st):
                handled.append(inside)
                self.input.update(count_all(inside))
            _scrub_in_place(copy.deepcopy(st), self.dropped, self.items)
        for st in handled:
            self.filters.update(f['id'] for f in filter_copies(st))
        # anything else holding items (a ridden chest boat, another mod's storage) is not understood: fail, do not lose it
        self.hidden += ['%s (%s)' % (path, st['id']) for path, st in travelers_in(data)
                        if not any(st is h for h in handled) and not is_backpack(st) and has_real_items(st)]
        if self.sources:
            self.type = self.sources[0].type

    def add_orphan(self, orphan):
        self.orphans.append(orphan)
        self.items += orphan.items
        self.dropped.update(orphan.dropped)
        self.input.update(orphan.input)
        if not self.type:
            self.type = orphan.type

    @property
    def has_claim(self):
        return bool(self.sources) or bool(self.orphans) or bool(self.items)

    def layout(self):
        return Layout(self.items)

    def output(self):
        c = collections.Counter()
        for it in self.layout().items:
            c.update(count_all(it))
        return c

    def gifted(self):
        return collections.Counter({'minecraft:shulker_box': self.layout().gifts})


class OrphanPlan:
    """Items with no known owner: a backpack placed as a block, or a loose upgrade holding items in a container or entity."""
    def __init__(self, dim, x, y, z, stack, where=''):
        self.dim, self.pos = dim, (x, y, z)
        key = '%s:%d,%d,%d' % (dim, x, y, z) + (':' + where if where else '')
        self.uid = hashlib.sha1(key.encode()).hexdigest()[:8]
        if is_backpack(stack):
            source = Source('block', stack, 'block entity')
            self.items, self.dropped = source.convert()
            self.type = source.type
        else:
            self.items, self.dropped, self.type = [], collections.Counter(), ''
            strip(stack, self.dropped, self.items)
        self.input = count_all(stack)

    layout = PlayerPlan.layout
    output = PlayerPlan.output
    gifted = PlayerPlan.gifted


# ------------------------------------------------------------------ claim files
def claim_root(items, type_):
    return {
        'version': nbt.Int(CLAIM_VERSION),
        'source': CLAIM_SOURCE,
        'type': type_,
        'items': nbt.TList(items, nbt.TAG_COMPOUND),
        'claimed': nbt.Byte(0),
    }


def claim_bytes(items, type_):
    leftovers = []
    for i, it in enumerate(items):
        leftovers += leftover_refs(it, 'items[%d]' % i)
    if leftovers:
        raise MigrationError('claim still references Traveler\'s ids: %s' % leftovers[:5])
    if len(items) > MAX_ITEMS:
        raise MigrationError('claim has %d items (> %d the mod accepts)' % (len(items), MAX_ITEMS))
    raw = nbt.dumps(claim_root(items, type_))
    if len(raw) > MAX_FILE_BYTES:
        raise MigrationError('claim file is %d bytes (> %d the mod accepts)' % (len(raw), MAX_FILE_BYTES))
    return raw


# ------------------------------------------------------------------ region scan (read only)
def scan_region_file(path):
    """-> dict(hits=[(x,y,z,Backpack stack)], chunks=int, lz4=int, errors=int, other=Counter(id), dim=str). Read only."""
    res = {'hits': [], 'chunks': 0, 'lz4': 0, 'errors': 0, 'other': collections.Counter(), 'hidden': [], 'upgrades': [], 'path': path}
    needle = PREFIX.encode()
    try:
        f = open(path, 'rb')
    except OSError:
        res['errors'] += 1
        return res
    with f:
        head = f.read(8192)
        if len(head) < 8192:
            return res
        for i in range(1024):
            o = struct.unpack_from('>I', head, i * 4)[0]
            if not o:
                continue
            res['chunks'] += 1
            try:
                f.seek((o >> 8) * 4096)
                length, comp = struct.unpack('>IB', f.read(5))
                raw = f.read(length - 1)
                if comp & 128:   # chunk stored in an external c.<x>.<z>.mcc file
                    m = re.match(r'r\.(-?\d+)\.(-?\d+)\.mca$', os.path.basename(path))
                    cx, cz = int(m.group(1)) * 32 + (i % 32), int(m.group(2)) * 32 + (i // 32)
                    with open(os.path.join(os.path.dirname(path), 'c.%d.%d.mcc' % (cx, cz)), 'rb') as g:
                        raw = g.read()
                    comp &= 127
                if comp == 1:
                    import gzip
                    raw = gzip.decompress(raw)
                elif comp == 2:
                    raw = zlib.decompress(raw)
                elif comp == 3:
                    pass
                else:
                    res['lz4'] += 1
                    continue
                if needle not in raw:
                    continue
                root = nbt.parse(raw)[1]
            except Exception:
                res['errors'] += 1
                continue
            others = []   # (type id, position, compound) of everything that is not a placed backpack
            for be in root.get('block_entities') or []:
                if be.get('id') == BLOCK_ENTITY and isinstance(be.get('Backpack'), dict):
                    res['hits'].append((int(be['x']), int(be['y']), int(be['z']), be['Backpack']))
                else:
                    others.append((be.get('id'), [be.get('x', 0), be.get('y', 0), be.get('z', 0)], be))
            for ent in root.get('Entities') or []:   # entities/*.mca: dropped items, item frames, chest minecarts and boats...
                others.append((ent.get('id'), ent.get('Pos') or [0, 0, 0], ent))
            for kind, pos, tag in others:
                x, y, z = (int(c) for c in pos)
                res['hidden'] += ['%s at %d,%d,%d: %s' % (kind, x, y, z, h) for h in hidden_backpacks(tag)]
                for where, st in travelers_in(tag):
                    if not is_backpack(st) and has_real_items(st):   # a loose upgrade still holding items
                        res['upgrades'].append((x, y, z, st, '%s %s' % (kind, where)))
            for sid in _all_ids(root):
                res['other'][sid] += 1
    return res


def _all_ids(value):
    if isinstance(value, dict):
        sid = value.get('id')
        if isinstance(sid, str) and sid.startswith(PREFIX):
            yield sid
        for v in value.values():
            yield from _all_ids(v)
    elif isinstance(value, list):
        for v in value:
            yield from _all_ids(v)


def find_region_dirs(playerdata_dir):
    world = os.path.dirname(os.path.dirname(os.path.abspath(playerdata_dir.rstrip('/'))))
    cands = [(os.path.join(world, 'dimensions', 'minecraft', d, 'region'), 'minecraft:' + d) for d in ('overworld', 'the_nether', 'the_end')]
    cands += [(os.path.join(world, 'dimensions', 'minecraft', d, 'entities'), 'minecraft:' + d) for d in ('overworld', 'the_nether', 'the_end')]
    cands += [(os.path.join(world, 'region'), 'minecraft:overworld'), (os.path.join(world, 'entities'), 'minecraft:overworld')]
    return [(p, d) for p, d in cands if os.path.isdir(p)]


def region_scan(dirs, workers=None):
    """dirs: [(path, dimension)] -> (orphans, stats). Uses all cores; files are only read."""
    import concurrent.futures
    jobs = []
    for d, dim in dirs:
        jobs += [(os.path.join(d, n), dim) for n in sorted(os.listdir(d)) if n.endswith('.mca')]
    stats = {'files': len(jobs), 'chunks': 0, 'lz4': 0, 'errors': 0, 'other': collections.Counter(), 'hidden': []}
    orphans = []
    with concurrent.futures.ProcessPoolExecutor(max_workers=workers) as ex:
        for (path, dim), res in zip(jobs, ex.map(scan_region_file, [j[0] for j in jobs], chunksize=4)):
            stats['chunks'] += res['chunks']
            stats['lz4'] += res['lz4']
            stats['errors'] += res['errors']
            stats['other'].update(res['other'])
            stats['hidden'] += res['hidden']
            for x, y, z, stack in res['hits']:
                if is_backpack(stack):
                    orphans.append(OrphanPlan(dim, x, y, z, stack))
            for x, y, z, stack, where in res['upgrades']:
                orphans.append(OrphanPlan(dim, x, y, z, stack, where))
    orphans.sort(key=lambda o: (o.dim, o.pos))
    return orphans, stats


# ------------------------------------------------------------------ player data
def load_usercache(path):
    names = {}
    if path and os.path.isfile(path):
        import json
        for e in json.load(open(path, encoding='utf-8')):
            names[e.get('uuid', '').lower()] = e.get('name', '')
    return names


def load_players(playerdata_dir, usercache=None):
    names = load_usercache(usercache)
    plans = []
    for fn in sorted(os.listdir(playerdata_dir)):
        stem, ext = os.path.splitext(fn)
        if ext != '.dat' or not UUID_RE.match(stem):
            continue
        data = nbt.load(os.path.join(playerdata_dir, fn))
        plans.append((PlayerPlan(stem, names.get(stem, ''), data), data))
    return plans


def clean_player_data(data):
    """Copy of a player's data without the Traveler's attachment and without Traveler's items in Inventory / EnderItems."""
    data = copy.deepcopy(data)
    att = data.get('fabric:attachments')
    if isinstance(att, dict):
        att.pop(ATTACHMENT, None)
    removed = collections.Counter()
    for key in ('Inventory', 'EnderItems'):
        lst = data.get(key)
        if not isinstance(lst, list):
            continue
        keep = nbt.TList([], lst.et)
        for st in lst:
            if is_travelers(st):
                strip(st, removed, [], allow_backpack=True)
                continue
            _scrub_in_place(st, removed, [])
            keep.append(st)
        data[key] = keep
    equipment = data.get('equipment')
    if isinstance(equipment, dict):
        for slot, st in list(equipment.items()):
            if is_travelers(st):
                strip(st, removed, [], allow_backpack=True)
                del equipment[slot]
            else:
                _scrub_in_place(st, removed, [])
    return data, removed


# ------------------------------------------------------------------ report
def fmt_amount(key, n):
    return '%g buckets (%d)' % (n / BUCKET, n) if key.startswith('fluid:') else str(n)


def describe(item):
    comps = item.get('components') or {}
    extra = sorted(k for k in comps if k not in ITEM_LIST_COMPONENTS)
    s = '%s x%d' % (item['id'], count_of(item))
    if extra:
        s += ' [' + ', '.join(extra) + ']'
    inner = [st for _l, _i, st, _e in nested_stacks(item)]
    if inner:
        s += ' {contains %d stacks / %d items: %s}' % (len(inner), sum(count_of(x) for x in inner),
                                                       ', '.join('%s x%d' % (x['id'], count_of(x)) for x in inner[:12]) + (' ...' if len(inner) > 12 else ''))
    return s


def balance_rows(inp, out, drp, gifted=None):
    """(id, input, claim, dropped, ok): input + gifted shulker boxes == claim + dropped."""
    gifted = gifted or collections.Counter()
    ids = sorted(set(inp) | set(out) | set(drp))
    return [(i, inp[i], out[i], drp[i], inp[i] + gifted[i] == out[i] + drp[i] and (not drp[i] or i.startswith((PREFIX, 'fluid:'))))
            for i in ids if inp[i] or out[i] or drp[i]]


def build_report(plans, orphans, rstats, args, errors):
    L = []
    now = datetime.datetime.now().strftime('%Y-%m-%d %H:%M')
    L.append('# Traveler\'s Backpack -> LumenBackpacks migration report (PRIVATE)')
    L.append('')
    L.append('Generated %s, mode: %s. Contains player data: never commit or publish.' % (now, 'APPLY' if args.apply else 'DRY-RUN'))
    L.append('')
    claimers = [p for p in plans if p.has_claim]
    L.append('## Players')
    L.append('')
    L.append('| Player | UUID | Skin type | Backpacks found | Stacks migrated | Items | Slots used (of 54) | Gift shulkers | Left waiting | Balance |')
    L.append('|---|---|---|---|---|---|---|---|---|---|')
    all_ok = True
    for p in claimers:
        rows = balance_rows(p.input, p.output(), p.dropped, p.gifted())
        ok = all(r[4] for r in rows)
        all_ok &= ok
        src = '; '.join('%s (%s, tier %d, %d slots)' % (s.where, s.type, s.tier, s.storage_slots) for s in p.sources)
        if p.orphans:
            src += '; + %d orphan block(s)' % len(p.orphans)
        stacks = len(p.items)
        qty = sum(count_of(i) for i in p.items)
        lay = p.layout()
        L.append('| %s | `%s` | %s | %s | %d | %d | %d | %d | %d | %s |' % (p.name or '?', p.uuid, p.type, src, stacks, qty, len(lay.stored), lay.gifts,
                 len(lay.waiting), 'CLOSED' if ok else '**FAILED**'))
    L.append('')
    L.append('Each player gets ONE 54-slot backpack; the rest goes into new shulker boxes inside it. The mod also merges partial stacks of identical')
    L.append('items, so it may use fewer slots. "Left waiting" stacks do not fit even so: they stay in the claim file until the player has no backpack.')
    L.append('')
    for p in claimers:
        L.append('## %s (`%s`)' % (p.name or '?', p.uuid))
        L.append('')
        L.append('Sources: ' + '; '.join('%s = %s tier %d, %d storage stacks, %d tool stacks, %d upgrades' % (s.where, s.type, s.tier, len(s.contents), len(s.tools), len(s.upgrades)) for s in p.sources))
        if p.loose:
            L.append('')
            L.append('Loose Traveler\'s items in player data (not migrated, removed only by --clean-playerdata): ' + ', '.join('%s[%s] %s x%d' % (k, sl, st['id'], count_of(st)) for k, sl, st in p.loose))
        foreign = sorted({i['id'].split(':')[0] for it in p.items for i in [it] if not i['id'].startswith('minecraft:')})
        L.append('')
        L.append('Items from other mods in the claim: %s' % (', '.join(foreign) if foreign else 'none'))
        L.append('')
        dr = sorted(p.dropped.items())
        L.append('Dropped Traveler\'s items and fluids: ' + (', '.join('%s x%s' % (k, fmt_amount(k, v)) for k, v in dr) if dr else 'none'))
        if p.filters:
            L.append('')
            L.append('Filter entries of filter upgrades (copies, not items): ' + ', '.join('%s x%d' % kv for kv in sorted(p.filters.items())))
        L.append('')
        lay = p.layout()
        if lay.waiting:
            L.append('**DOES NOT FIT** (stays in the claim, nothing lost): ' + '; '.join(describe(i) for i in lay.waiting[:40]) + (' ...' if len(lay.waiting) > 40 else ''))
            L.append('')
        L.append('### Balance (input + gifted = claim + dropped)')
        L.append('')
        L.append('Gifted new shulker boxes: %d' % lay.gifts)
        L.append('')
        L.append('| Item id | Input | Claim | Dropped | OK |')
        L.append('|---|---|---|---|---|')
        for i, a, b, c, ok in balance_rows(p.input, p.output(), p.dropped, p.gifted()):
            L.append('| %s | %s | %s | %s | %s |' % (i, fmt_amount(i, a), fmt_amount(i, b), fmt_amount(i, c), 'ok' if ok else '**MISMATCH**'))
        L.append('')
    if orphans:
        L.append('## Orphans (placed backpack blocks, loose upgrades holding items)')
        L.append('')
        L.append('Region data was only read. Blocks stay in the world; remove them by hand. Coordinates are private.')
        L.append('')
        L.append('| Id | Dimension | Position | Type | Stacks | Items | Dropped | Balance |')
        L.append('|---|---|---|---|---|---|---|---|')
        for o in orphans:
            rows = balance_rows(o.input, o.output(), o.dropped, o.gifted())
            ok = all(r[4] for r in rows)
            all_ok &= ok
            L.append('| `%s` | %s | %d,%d,%d | %s | %d | %d | %s | %s |' % (o.uid, o.dim, *o.pos, o.type, len(o.items), sum(count_of(i) for i in o.items),
                     ', '.join('%s x%s' % (k, fmt_amount(k, v)) for k, v in sorted(o.dropped.items()) if k.startswith(PREFIX)) or 'none', 'CLOSED' if ok else '**FAILED**'))
        L.append('')
        for o in orphans:
            if not o.items:
                continue
            L.append('### Orphan `%s` content dump (%s at %d,%d,%d)' % (o.uid, o.type, *o.pos))
            L.append('')
            for n, it in enumerate(o.items):
                L.append('%3d. %s' % (n + 1, describe(it)))
            L.append('')
            L.append('Balance:')
            L.append('')
            L.append('| Item id | Input | Claim | Dropped | OK |')
            L.append('|---|---|---|---|---|')
            for i, a, b, c, ok in balance_rows(o.input, o.output(), o.dropped, o.gifted()):
                L.append('| %s | %s | %s | %s | %s |' % (i, fmt_amount(i, a), fmt_amount(i, b), fmt_amount(i, c), 'ok' if ok else '**MISMATCH**'))
            L.append('')
    if rstats:
        L.append('## Region scan')
        L.append('')
        L.append('%d region files, %d chunks read; lz4/unsupported chunks skipped: %d; unreadable chunks: %d.' % (rstats['files'], rstats['chunks'], rstats['lz4'], rstats['errors']))
        L.append('')
        L.append('Traveler\'s ids found anywhere in the chunks that mention them (chunk-level mentions, informational; loose upgrades without items are ignored): ' +
                 (', '.join('%s x%d' % kv for kv in sorted(rstats['other'].items())) or 'none'))
        L.append('')
    if errors:
        L.append('## ERRORS')
        L.append('')
        L += ['- ' + e for e in errors]
        L.append('')
    L.append('**RESULT: %s**' % ('all balances closed' if all_ok and not errors else 'FAILED, nothing was written as claim'))
    L.append('')
    return '\n'.join(L), all_ok and not errors


# ------------------------------------------------------------------ commands
def cmd_scan(args):
    plans = load_players(args.playerdata, args.usercache)
    print('%-16s %-36s %-10s %-28s %7s' % ('player', 'uuid', 'type', 'sources', 'stacks'))
    for p, _d in plans:
        if not (p.sources or p.loose):
            continue
        print('%-16s %-36s %-10s %-28s %7d%s' % (p.name or '?', p.uuid, p.type or '-', ','.join(s.where for s in p.sources) or '-', len(p.items),
              ('  loose: ' + ','.join(st['id'] for _k, _s, st in p.loose)) if p.loose else ''))
    print('\n%d player files, %d with a backpack to migrate.' % (len(plans), sum(1 for p, _ in plans if p.sources)))
    if args.world_backups and os.path.isdir(args.world_backups):
        print('\nbackups under %s (informational, NOT used):' % args.world_backups)
        for d in sorted(os.listdir(args.world_backups)):
            fs = [f for f in os.listdir(os.path.join(args.world_backups, d)) if f.endswith('.dat')]
            if fs:
                print('  %s: %d file(s)' % (d, len(fs)))
    return 0


def cmd_convert(args):
    if args.orphan_owner and not UUID_RE.match(args.orphan_owner.lower()):
        raise SystemExit('--orphan-owner must be a UUID')
    if os.path.commonpath([os.path.abspath(args.out), os.path.abspath(args.playerdata)]) == os.path.abspath(args.playerdata):
        raise SystemExit('--out must not be inside the playerdata dir')
    if args.orphan_owner and not args.region_scan:
        print('note: --orphan-owner has no effect without --region-scan', file=sys.stderr)
    plans_data = load_players(args.playerdata, args.usercache)
    plans = [p for p, _d in plans_data]
    datas = {p.uuid: d for p, d in plans_data}
    orphans, rstats = [], None
    if args.region_scan:
        dirs = [(d, 'minecraft:overworld') for d in (args.region_dir or [])] if args.region_dir else find_region_dirs(args.playerdata)
        if not dirs:
            raise SystemExit('--region-scan: no region dirs found; pass --region-dir DIR')
        orphans, rstats = region_scan(dirs)
    errors = []
    for p in plans:
        errors += ['%s: backpack with contents that nothing migrates, move it out by hand: %s' % (p.name or p.uuid, h) for h in p.hidden]
    if rstats:
        errors += ['world: backpack with contents that nothing migrates, move it out by hand: ' + h for h in rstats['hidden']]
    by_uuid = {p.uuid: p for p in plans}
    standalone = []
    full = orphans
    contents = [o for o in full if o.items]
    if args.orphan_owner:
        owner = by_uuid.get(args.orphan_owner.lower())
        if owner is None:
            raise SystemExit('--orphan-owner %s has no player data file' % args.orphan_owner)
        for o in contents:
            owner.add_orphan(o)
    else:
        standalone = contents
    claims = {}   # filename -> bytes
    for p in plans:
        if p.has_claim:
            try:
                claims[p.uuid + '.nbt'] = claim_bytes(p.layout().items, p.type)
            except MigrationError as e:
                errors.append('%s: %s' % (p.name or p.uuid, e))
    sa = {}
    for o in standalone:
        try:
            sa['orphan-%s.nbt' % o.uid] = claim_bytes(o.layout().items, o.type)
        except MigrationError as e:
            errors.append('orphan %s: %s' % (o.uid, e))
    report, ok = build_report(plans, full, rstats, args, errors)
    print(report)
    if args.apply:
        out = os.path.abspath(args.out)
        os.makedirs(out, exist_ok=True)
        with open(os.path.join(out, 'report.md'), 'w', encoding='utf-8') as f:
            f.write(report)
        if not ok:
            print('FAILED: balance did not close, no claims written (report.md written).', file=sys.stderr)
            return 1
        mig = os.path.join(out, 'lumenbackpacks', 'migration')
        os.makedirs(mig, exist_ok=True)
        for name, raw in claims.items():
            _write(os.path.join(mig, name), raw)
        if sa:
            od = os.path.join(out, 'orphans')
            os.makedirs(od, exist_ok=True)
            for name, raw in sa.items():
                _write(os.path.join(od, name), raw)
        if args.clean_playerdata:
            cd = os.path.join(out, 'playerdata-cleaned')
            os.makedirs(cd, exist_ok=True)
            for p in plans:
                if not (p.sources or p.loose):
                    continue
                cleaned, _removed = clean_player_data(datas[p.uuid])
                left = [x for x in leftover_refs({k: cleaned[k] for k in ('fabric:attachments', 'Inventory', 'EnderItems', 'equipment') if k in cleaned})]
                if left:
                    print('FAILED: cleaned data of %s still references Traveler\'s ids: %s' % (p.uuid, left[:3]), file=sys.stderr)
                    return 1
                nbt.save(os.path.join(cd, p.uuid + '.dat'), cleaned)
        print('Written to %s: %d claim(s), %d orphan file(s)%s.' % (out, len(claims), len(sa), ', playerdata-cleaned/' if args.clean_playerdata else ''), file=sys.stderr)
    else:
        print('\n(dry run: nothing written; use --apply)', file=sys.stderr)
    return 0 if ok else 1


def _write(path, raw):
    with open(path, 'wb') as f:
        f.write(raw)
    back = nbt.load(path)   # verify what was written
    if back.get('claimed') != 0 or back.get('version') != CLAIM_VERSION:
        raise MigrationError('verification of %s failed' % path)


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = ap.add_subparsers(dest='cmd', required=True)
    s = sub.add_parser('scan', help='list the cases, writes nothing')
    s.add_argument('playerdata')
    s.add_argument('--world-backups')
    s.add_argument('--usercache')
    c = sub.add_parser('convert', help='build claims (dry-run unless --apply)')
    c.add_argument('playerdata')
    c.add_argument('--out', required=True)
    c.add_argument('--apply', action='store_true', help='write files (default is a dry-run)')
    c.add_argument('--dry-run', action='store_true', help='explicit dry-run (the default)')
    c.add_argument('--orphan-owner', help='UUID that receives the contents of placed backpack blocks (merged into its claim)')
    c.add_argument('--region-scan', action='store_true', help='read .mca files to find placed backpack blocks')
    c.add_argument('--region-dir', action='append', help='region dir to scan (repeatable); default: the world next to playerdata')
    c.add_argument('--clean-playerdata', action='store_true', help='RISKY: also write cleaned copies of the .dat files (never over the originals)')
    c.add_argument('--usercache')
    args = ap.parse_args(argv)
    if args.cmd == 'convert' and args.apply and args.dry_run:
        ap.error('--apply and --dry-run are exclusive')
    try:
        return cmd_scan(args) if args.cmd == 'scan' else cmd_convert(args)
    except MigrationError as e:
        print('ERROR: %s' % e, file=sys.stderr)
        return 1


if __name__ == '__main__':
    sys.exit(main())
