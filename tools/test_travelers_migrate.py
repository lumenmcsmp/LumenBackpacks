"""Tests for tools/travelers_migrate.py. Everything is synthetic: invented NBT, fake UUIDs, fake coordinates.

Run:  python3 -I -m unittest discover -s tools -p 'test_*.py'
"""
import collections
import contextlib
import gzip
import io
import os
import struct
import sys
import tempfile
import unittest
import zlib

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import lumen_nbt as nbt  # noqa: E402
import travelers_migrate as tm  # noqa: E402

U1 = '00000000-0000-4000-8000-000000000001'
U2 = '00000000-0000-4000-8000-000000000002'
U3 = '00000000-0000-4000-8000-000000000003'
P = tm.PREFIX


def item(id_, count=None, **components):
    d = {'id': id_}
    if count is not None:
        d['count'] = nbt.Int(count)
    if components:
        d['components'] = components
    return d


def entry(slot, stack):
    return {'slot': nbt.Int(slot), 'item': stack}


def tlist(xs):
    return nbt.TList(xs, nbt.TAG_COMPOUND)


def shulker(*stacks, slots=None):
    return item('minecraft:shulker_box', 1, **{'minecraft:container': tlist([entry(i if slots is None else slots[i], s) for i, s in enumerate(stacks)])})


def backpack(type_='standard', contents=(), tools=(), upgrades=(), tier=0):
    comps = {
        P + 'tier': nbt.Int(tier),
        P + 'storage_slots': nbt.Int(154),
        P + 'backpack_container': tlist([entry(s, st) for s, st in contents]),
        P + 'tools_container': tlist([entry(s, st) for s, st in tools]),
        P + 'upgrades': tlist([entry(i, u) for i, u in enumerate(upgrades)]),
    }
    return item(P + type_, 1, **comps)


SWORD = item('minecraft:diamond_sword', 1, **{'minecraft:enchantments': {'minecraft:sharpness': nbt.Int(5)}, 'minecraft:custom_name': 'Fake Blade',
                                              'minecraft:damage': nbt.Int(7), 'minecraft:custom_data': {'a': nbt.Byte(1), 'xs': nbt.IntArray([1, 2])}})
MAGNET = item(P + 'magnet_upgrade', 1, **{P + 'backpack_container': tlist([entry(0, item('minecraft:poppy'))])})
TANKS = item(P + 'tanks_upgrade', 1, **{P + 'fluids': {'leftFluidStack': {'amount': nbt.Long(162000), 'fluidVariant': {'fluid': 'minecraft:water'}},
                                                         'rightFluidStack': {'amount': nbt.Long(0), 'fluidVariant': {'fluid': 'minecraft:empty'}}}})


def player(att=None, inventory=(), ender=()):
    d = {'DataVersion': nbt.Int(4999), 'Inventory': nbt.TList([], nbt.TAG_COMPOUND), 'EnderItems': nbt.TList([], nbt.TAG_COMPOUND), 'fabric:attachments': {'other:thing': nbt.Int(1)}}
    if att is not None:
        d['fabric:attachments'][tm.ATTACHMENT] = att
    for key, lst in (('Inventory', inventory), ('EnderItems', ender)):
        d[key] = tlist([dict(st, Slot=nbt.Byte(slot)) for slot, st in lst])
    return d


def plan(data, uuid=U1, name='Fake'):
    return tm.PlayerPlan(uuid, name, data)


def balance_ok(p):
    return all(r[4] for r in tm.balance_rows(p.input, p.output(), p.dropped, p.gifted()))


def leaves(items):
    """Every non-shulker stack, looking inside shulker boxes."""
    for i in items:
        if tm.is_shulker(i):
            yield from leaves([e['item'] for e in i.get('components', {}).get('minecraft:container', [])])
        else:
            yield i


def swords(n):
    return [item('minecraft:diamond_sword', 1, **{'minecraft:damage': nbt.Int(i)}) for i in range(n)]


class NbtTest(unittest.TestCase):
    def test_round_trip_keeps_types(self):
        root = {
            'b': nbt.Byte(-3), 's': nbt.Short(300), 'i': nbt.Int(70000), 'l': nbt.Long(1 << 40), 'f': nbt.Float(1.5), 'd': nbt.Double(2.25),
            'str': 'héllo', 'ba': nbt.ByteArray([1, -2]), 'ia': nbt.IntArray([5, 6]), 'la': nbt.LongArray([7]),
            'empty': nbt.TList([], nbt.TAG_COMPOUND), 'nums': nbt.TList([nbt.Short(1), nbt.Short(2)]), 'nested': {'c': tlist([{'x': nbt.Byte(1)}])},
        }
        back = nbt.loads(nbt.dumps(root))
        self.assertEqual(nbt.to_plain(root), nbt.to_plain(back))
        self.assertIsInstance(back['b'], nbt.Byte)
        self.assertIsInstance(back['s'], nbt.Short)
        self.assertIsInstance(back['l'], nbt.Long)
        self.assertIsInstance(back['f'], nbt.Float)
        self.assertEqual(back['empty'].et, nbt.TAG_COMPOUND)
        self.assertEqual(nbt.dumps(root), nbt.dumps(back))   # byte exact

    def test_gzip_and_raw(self):
        root = {'a': nbt.Int(1)}
        self.assertEqual(gzip.decompress(nbt.dumps(root))[:1], b'\x0a')
        self.assertEqual(nbt.loads(nbt.dumps(root, compress=False)), root)


class ConversionTest(unittest.TestCase):
    def test_sparse_backpack_is_compacted_in_slot_order(self):
        bp = backpack('dragon', [(153, item('minecraft:diamond', 3)), (0, item('minecraft:stone', 64)), (40, item('minecraft:dirt', 2))])
        p = plan(player(bp))
        self.assertEqual(['minecraft:stone', 'minecraft:dirt', 'minecraft:diamond'], [i['id'] for i in p.items])
        self.assertEqual('dragon', p.type)
        self.assertTrue(balance_ok(p))

    def test_item_with_components_is_untouched(self):
        p = plan(player(backpack(contents=[(5, SWORD)])))
        self.assertEqual(1, len(p.items))
        self.assertEqual(nbt.dumps(SWORD), nbt.dumps(p.items[0]))
        self.assertTrue(balance_ok(p))

    def test_tools_are_kept_as_normal_items(self):
        pick = item('minecraft:netherite_pickaxe', 1, **{'minecraft:damage': nbt.Int(3)})
        p = plan(player(backpack(contents=[(0, item('minecraft:stone', 1))], tools=[(0, pick), (1, SWORD)])))
        self.assertEqual(['minecraft:netherite_pickaxe', 'minecraft:diamond_sword', 'minecraft:stone'], [i['id'] for i in p.items])
        self.assertTrue(balance_ok(p))

    def test_upgrades_and_own_items_are_dropped_and_counted(self):
        junk = item(P + 'hose', 1)
        p = plan(player(backpack('fox', contents=[(0, junk), (1, item('minecraft:apple', 4))], upgrades=[MAGNET, TANKS])))
        self.assertEqual(['minecraft:apple'], [i['id'] for i in p.items])
        self.assertEqual(1, p.dropped[P + 'fox'])
        self.assertEqual(1, p.dropped[P + 'hose'])
        self.assertEqual(1, p.dropped[P + 'magnet_upgrade'])
        self.assertNotIn('minecraft:poppy', p.dropped)               # a filter copy, not an item: neither migrated nor "lost"
        self.assertEqual(1, p.filters['minecraft:poppy'])
        self.assertEqual(162000, p.dropped['fluid:minecraft:water'])
        self.assertNotIn('fluid:minecraft:empty', p.dropped)
        self.assertTrue(balance_ok(p))
        self.assertEqual([], [r for r in tm.leftover_refs(p.items)])

    def test_shulker_with_travelers_item_is_cleaned_rest_intact(self):
        upg = item(P + 'blank_upgrade', 5)
        tier = item(P + 'diamond_tier_upgrade', 1)
        s = shulker(SWORD, upg, item('minecraft:stone', 64), tier, slots=[0, 1, 2, 3])
        s['components']['minecraft:custom_name'] = 'Fake Box'
        p = plan(player(backpack(contents=[(7, s)])))
        out = p.items[0]
        inner = out['components']['minecraft:container']
        self.assertEqual(['minecraft:diamond_sword', 'minecraft:stone'], [e['item']['id'] for e in inner])
        self.assertEqual([0, 2], [int(e['slot']) for e in inner])
        self.assertEqual(nbt.dumps(SWORD), nbt.dumps(inner[0]['item']))
        self.assertEqual('Fake Box', out['components']['minecraft:custom_name'])
        self.assertEqual(5, p.dropped[P + 'blank_upgrade'])
        self.assertEqual(1, p.dropped[P + 'diamond_tier_upgrade'])
        self.assertTrue(balance_ok(p))
        # the original must not have been mutated
        self.assertEqual(4, len(s['components']['minecraft:container']))

    def test_bundle_is_cleaned(self):
        b = item('minecraft:bundle', 1, **{'minecraft:bundle_contents': tlist([item('minecraft:apple', 3), item(P + 'hose', 1), SWORD])})
        p = plan(player(backpack(contents=[(0, b)])))
        self.assertEqual(['minecraft:apple', 'minecraft:diamond_sword'], [i['id'] for i in p.items[0]['components']['minecraft:bundle_contents']])
        self.assertEqual(1, p.dropped[P + 'hose'])
        self.assertTrue(balance_ok(p))

    def test_second_backpack_in_inventory_and_enderchest_go_into_one_claim(self):
        main = backpack('dragon', [(0, item('minecraft:stone', 10))])
        spider = backpack('spider', [(3, item('minecraft:coal', 5))])
        fox = backpack('fox', [(9, item('minecraft:iron_ingot', 2))])
        loose = item(P + 'iron_tier_upgrade', 1)
        p = plan(player(main, inventory=[(16, spider), (4, loose), (5, item('minecraft:bread', 2))], ender=[(2, fox)]))
        self.assertEqual('dragon', p.type)
        self.assertEqual(['minecraft:stone', 'minecraft:coal', 'minecraft:iron_ingot'], [i['id'] for i in p.items])
        self.assertEqual(3, len(p.sources))
        self.assertEqual(1, len(p.loose))
        self.assertEqual(1, p.dropped[P + 'spider'])
        self.assertEqual(1, p.dropped[P + 'iron_tier_upgrade'])
        self.assertTrue(balance_ok(p))

    def test_player_without_backpack_has_no_claim(self):
        p = plan(player(None, inventory=[(0, item('minecraft:bread', 2))]))
        self.assertFalse(p.has_claim)

    def test_nested_backpack_with_contents_is_refused(self):
        inner = backpack('bat', [(0, item('minecraft:stone', 1))])
        with self.assertRaises(tm.MigrationError):
            plan(player(backpack(contents=[(0, shulker(inner))])))

    def test_balance_detects_a_lost_item(self):
        p = plan(player(backpack(contents=[(0, item('minecraft:stone', 64)), (1, item('minecraft:dirt', 3))])))
        self.assertTrue(balance_ok(p))
        p.items.pop()
        self.assertFalse(balance_ok(p))

    def test_claim_file_matches_the_mods_format(self):
        p = plan(player(backpack('enderman', [(0, SWORD), (1, item('minecraft:stone', 64))])))
        raw = tm.claim_bytes(p.items, p.type)
        self.assertEqual(b'\x1f\x8b', raw[:2])                      # NbtIo.readCompressed needs gzip
        root = nbt.loads(raw)
        self.assertEqual(1, root['version'])
        self.assertIsInstance(root['version'], nbt.Int)
        self.assertIsInstance(root['source'], str)
        self.assertEqual('enderman', root['type'])
        self.assertIs(type(root['claimed']), nbt.Byte)
        self.assertEqual(0, root['claimed'])
        self.assertEqual(nbt.TAG_COMPOUND, root['items'].et)
        self.assertEqual(['minecraft:diamond_sword', 'minecraft:stone'], [i['id'] for i in root['items']])
        self.assertTrue(all('slot' not in i for i in root['items']))  # flat list, no slots

    def test_claim_refuses_leftover_ids(self):
        with self.assertRaises(tm.MigrationError):
            tm.claim_bytes([item('minecraft:stone', 1, **{P + 'x': nbt.Int(1)})], 'standard')


def upgrade(name, *stacks):
    return item(P + name + '_upgrade', 1, **{P + 'backpack_container': tlist([entry(i * 2, st) for i, st in enumerate(stacks)])})


class UpgradeContentsTest(unittest.TestCase):
    """No item is ever lost: only Traveler's own items and fluids are dropped."""
    def check(self, p, **expected):
        got = collections.Counter()
        for i in p.items:
            got[i['id'].split(':')[1]] += tm.count_of(i)
        self.assertEqual(expected, dict(got))
        self.assertTrue(balance_ok(p))
        self.assertEqual([], [k for k in p.dropped if not k.startswith((P, 'fluid:'))])
        self.assertEqual([], p.hidden)
        self.assertEqual([], tm.leftover_refs(p.items))

    def installed(self, u):
        return plan(player(backpack(upgrades=[u])))

    def test_jukebox_disc(self):
        self.check(self.installed(upgrade('jukebox', item('minecraft:music_disc_pigstep', 1))), music_disc_pigstep=1)

    def test_crafting_grid(self):
        self.check(self.installed(upgrade('crafting', item('minecraft:stick', 3), item('minecraft:coal', 2))), stick=3, coal=2)

    def test_furnace_smoker_and_blast_furnace(self):
        for name in ('furnace', 'smoker', 'blast_furnace'):
            u = upgrade(name, item('minecraft:raw_iron', 8), item('minecraft:coal', 4), item('minecraft:iron_ingot', 5))
            self.check(self.installed(u), raw_iron=8, coal=4, iron_ingot=5)

    def test_stonecutter_and_anvil(self):
        self.check(self.installed(upgrade('stonecutter', item('minecraft:stone', 7))), stone=7)
        p = self.installed(upgrade('anvil', SWORD, item('minecraft:diamond', 1)))
        self.check(p, diamond_sword=1, diamond=1)
        self.assertEqual(nbt.dumps(SWORD), nbt.dumps(p.items[0]))

    def test_filter_upgrades_are_not_duplicated(self):
        ups = [upgrade(n, item('minecraft:apple', 1)) for n in ('magnet', 'pickup', 'void', 'refill', 'feeding')]
        p = plan(player(backpack(upgrades=ups)))
        self.check(p)
        self.assertEqual(5, p.filters['minecraft:apple'])

    def test_loose_upgrade_without_any_backpack_still_makes_a_claim(self):
        p = plan(player(inventory=[(3, upgrade('furnace', item('minecraft:coal', 9)))], ender=[(0, upgrade('magnet', item('minecraft:coal', 1)))]))
        self.assertTrue(p.has_claim)
        self.check(p, coal=9)

    def test_loose_upgrades_without_items_make_no_claim(self):
        p = plan(player(ender=[(0, item(P + 'blank_upgrade', 3)), (1, upgrade('magnet', item('minecraft:coal', 1)))]))
        self.assertFalse(p.has_claim)

    def test_upgrade_inside_a_shulker_in_the_backpack(self):
        box = shulker(item('minecraft:stone', 5), upgrade('jukebox', item('minecraft:music_disc_cat', 1)))
        p = plan(player(backpack(contents=[(0, box)])))
        self.check(p, shulker_box=1, music_disc_cat=1)
        self.assertEqual(1, len(p.items[0]['components']['minecraft:container']))

    def test_upgrade_inside_a_carried_shulker_leaves_the_shulker_alone(self):
        box = shulker(item('minecraft:stone', 5), upgrade('furnace', item('minecraft:coal', 2)))
        p = plan(player(inventory=[(0, box)]))
        self.check(p, coal=2)                                          # the shulker and the stone stay in the inventory
        self.assertEqual(2, len(box['components']['minecraft:container']))

    def test_upgrade_in_a_ridden_vehicle_fails_loudly(self):
        data = player()
        data['RootVehicle'] = {'Entity': {'id': 'minecraft:oak_chest_boat', 'Items': tlist([upgrade('furnace', item('minecraft:coal', 2))])}}
        self.assertEqual(1, len(plan(data).hidden))

    def test_upgrades_in_world_containers_and_entities_become_orphans(self):
        chest = {'id': 'minecraft:chest', 'x': nbt.Int(1), 'y': nbt.Int(2), 'z': nbt.Int(3),
                 'Items': tlist([upgrade('furnace', item('minecraft:coal', 2)), upgrade('furnace', item('minecraft:coal', 3)), item(P + 'blank_upgrade', 1)])}
        drop = {'id': 'minecraft:item', 'Pos': nbt.TList([nbt.Double(5), nbt.Double(6), nbt.Double(7)]), 'Item': upgrade('jukebox', item('minecraft:music_disc_cat', 1))}
        with tempfile.TemporaryDirectory() as d:
            make_mca(os.path.join(d, 'r.0.0.mca'), {0: {'block_entities': tlist([chest])}, 1: {'Entities': tlist([drop])}})
            orphans, _ = tm.region_scan([(d, 'minecraft:overworld')], workers=1)
        self.assertEqual(3, len(orphans))
        self.assertEqual(3, len({o.uid for o in orphans}))
        got = collections.Counter()
        for o in orphans:
            self.assertTrue(balance_ok(o))
            for i in o.items:
                got[i['id']] += tm.count_of(i)
        self.assertEqual({'minecraft:coal': 5, 'minecraft:music_disc_cat': 1}, dict(got))

    def test_fluids_drawn_on_the_backpack_are_not_counted_twice(self):
        bag = backpack(upgrades=[TANKS])
        bag['components'][P + 'render_info'] = {'tag': dict(TANKS['components'][P + 'fluids'])}
        p = plan(player(bag))
        self.assertEqual(162000, p.dropped['fluid:minecraft:water'])
        self.assertEqual(162000, p.input['fluid:minecraft:water'])

    def test_balance_refuses_a_dropped_vanilla_item(self):
        c = collections.Counter({'minecraft:coal': 1})
        self.assertFalse(tm.balance_rows(c, collections.Counter(), c)[0][4])


class MissedPlacesTest(unittest.TestCase):
    def test_backpack_in_offhand_or_armor_slot_is_migrated(self):
        data = player()
        data['equipment'] = {'offhand': backpack('bee', contents=[(0, item('minecraft:diamond', 3))]), 'chest': item(P + 'hose', 1)}
        p = plan(data)
        self.assertEqual([s.kind for s in p.sources], ['equipment'])
        self.assertEqual([i['id'] for i in p.items], ['minecraft:diamond'])
        self.assertEqual(p.dropped[P + 'hose'], 1)
        self.assertTrue(balance_ok(p))
        cleaned, _ = tm.clean_player_data(data)
        self.assertEqual(cleaned['equipment'], {})

    def test_backpack_with_contents_in_a_carried_shulker_fails_the_run(self):
        full = backpack('bee', contents=[(0, item('minecraft:diamond', 3))])
        with tempfile.TemporaryDirectory() as d:
            pd = os.path.join(d, 'pd')
            os.makedirs(pd)
            write_dat(pd, U1, player(att=backpack(), inventory=[(0, shulker(full))]))
            out = os.path.join(d, 'out')
            code, text = run_cli('convert', pd, '--out', out, '--apply')[:2]
            self.assertEqual(code, 1)
            self.assertIn('nothing migrates', text)
            self.assertFalse(os.path.exists(os.path.join(out, 'lumenbackpacks')))

    def test_region_scan_reports_backpacks_in_containers_and_entities(self):
        full = backpack('bee', contents=[(0, item('minecraft:diamond', 3))])
        chest = {'id': 'minecraft:chest', 'x': nbt.Int(1), 'y': nbt.Int(2), 'z': nbt.Int(3), 'Items': tlist([dict(full, Slot=nbt.Byte(0))])}
        drop = {'id': 'minecraft:item', 'Item': full}
        empty = {'id': 'minecraft:item', 'Item': backpack('bee')}
        with tempfile.TemporaryDirectory() as d:
            path = os.path.join(d, 'r.0.0.mca')
            make_mca(path, {0: {'block_entities': tlist([chest])}, 1: {'Entities': tlist([drop, empty])}})
            self.assertEqual(len(tm.scan_region_file(path)['hidden']), 2)


def run_cli(*argv):
    out, err = io.StringIO(), io.StringIO()
    with contextlib.redirect_stdout(out), contextlib.redirect_stderr(err):
        rc = tm.main(list(argv))
    return rc, out.getvalue(), err.getvalue()


def rb(path):
    with open(path, 'rb') as f:
        return f.read()


def write_dat(dirpath, uuid, data):
    nbt.save(os.path.join(dirpath, uuid + '.dat'), data)


class CliTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.pd = os.path.join(self.tmp.name, 'players', 'data')
        os.makedirs(self.pd)
        self.out = os.path.join(self.tmp.name, 'out')
        write_dat(self.pd, U1, player(backpack('dragon', [(0, item('minecraft:stone', 64)), (1, shulker(item(P + 'blank_upgrade', 2), SWORD))], [(0, SWORD)], [MAGNET]),
                                      inventory=[(3, backpack('spider', [(0, item('minecraft:coal', 7))]))], ender=[(0, item(P + 'gold_tier_upgrade', 1))]))
        write_dat(self.pd, U2, player(None, inventory=[(0, item('minecraft:bread', 1))]))
        # a stale .dat_old and a non-uuid file must be ignored
        with open(os.path.join(self.pd, U1 + '.dat_old'), 'wb') as f:
            f.write(b'garbage')

    def tearDown(self):
        self.tmp.cleanup()

    def test_scan_writes_nothing(self):
        rc, out, _ = run_cli('scan', self.pd)
        self.assertEqual(0, rc)
        self.assertIn(U1, out)
        self.assertNotIn(U2, out)
        self.assertFalse(os.path.exists(self.out))

    def test_dry_run_is_default_and_writes_nothing(self):
        rc, out, _ = run_cli('convert', self.pd, '--out', self.out)
        self.assertEqual(0, rc)
        self.assertIn('all balances closed', out)
        self.assertFalse(os.path.exists(self.out))

    def test_apply_writes_claims_and_report(self):
        before = {f: rb(os.path.join(self.pd, f)) for f in os.listdir(self.pd)}
        rc, _out, _ = run_cli('convert', self.pd, '--out', self.out, '--apply')
        self.assertEqual(0, rc)
        mig = os.path.join(self.out, 'lumenbackpacks', 'migration')
        self.assertEqual([U1 + '.nbt'], os.listdir(mig))
        root = nbt.load(os.path.join(mig, U1 + '.nbt'))
        self.assertEqual('dragon', root['type'])
        # tools first, loose stacks, then the player's own shulker
        self.assertEqual(['minecraft:diamond_sword', 'minecraft:stone', 'minecraft:coal', 'minecraft:shulker_box'], [i['id'] for i in root['items']])
        report = rb(os.path.join(self.out, 'report.md')).decode()
        self.assertIn('CLOSED', report)
        self.assertIn(P + 'blank_upgrade', report)
        self.assertFalse(os.path.exists(os.path.join(self.out, 'playerdata-cleaned')))
        after = {f: rb(os.path.join(self.pd, f)) for f in os.listdir(self.pd)}
        self.assertEqual(before, after)   # inputs untouched

    def test_failing_balance_exits_1_and_writes_no_claim(self):
        real = tm.Source.convert

        def lossy(self):
            items, dropped = real(self)
            if items:
                items.pop()
            return items, dropped
        tm.Source.convert = lossy
        try:
            rc, out, _ = run_cli('convert', self.pd, '--out', self.out, '--apply')
        finally:
            tm.Source.convert = real
        self.assertEqual(1, rc)
        self.assertIn('FAILED', out)
        self.assertFalse(os.path.exists(os.path.join(self.out, 'lumenbackpacks')))
        self.assertTrue(os.path.exists(os.path.join(self.out, 'report.md')))

    def test_clean_playerdata_never_touches_originals(self):
        original = rb(os.path.join(self.pd, U1 + '.dat'))
        rc, _o, _e = run_cli('convert', self.pd, '--out', self.out, '--apply', '--clean-playerdata')
        self.assertEqual(0, rc)
        self.assertEqual(original, rb(os.path.join(self.pd, U1 + '.dat')))
        cleaned = nbt.load(os.path.join(self.out, 'playerdata-cleaned', U1 + '.dat'))
        self.assertNotIn(tm.ATTACHMENT, cleaned['fabric:attachments'])
        self.assertIn('other:thing', cleaned['fabric:attachments'])
        self.assertEqual([], cleaned['Inventory'])
        self.assertEqual([], cleaned['EnderItems'])
        self.assertEqual([], tm.leftover_refs(cleaned))
        # a player with nothing from Travelers is not rewritten
        self.assertFalse(os.path.exists(os.path.join(self.out, 'playerdata-cleaned', U2 + '.dat')))

    def test_out_inside_playerdata_is_refused(self):
        with self.assertRaises(SystemExit):
            run_cli('convert', self.pd, '--out', os.path.join(self.pd, 'x'))


def make_mca(path, chunks):
    """Writes a tiny synthetic Anvil file: chunks = {index: root compound}, zlib compressed."""
    header = bytearray(8192)
    body = bytearray()
    sector = 2
    for idx, root in chunks.items():
        data = zlib.compress(nbt.dumps(root, compress=False))
        rec = struct.pack('>IB', len(data) + 1, 2) + data
        rec += b'\x00' * (-len(rec) % 4096)
        n = len(rec) // 4096
        header[idx * 4:idx * 4 + 4] = struct.pack('>I', (sector << 8) | n)
        body += rec
        sector += n
    with open(path, 'wb') as f:
        f.write(bytes(header) + bytes(body))


class RegionTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.pd = os.path.join(self.tmp.name, 'players', 'data')
        os.makedirs(self.pd)
        self.region = os.path.join(self.tmp.name, 'region')
        os.makedirs(self.region)
        self.out = os.path.join(self.tmp.name, 'out')
        write_dat(self.pd, U1, player(backpack('fox', [(0, item('minecraft:apple', 2))])))
        write_dat(self.pd, U3, player(None))
        full = backpack('enderman', [(2, item('minecraft:stone', 64)), (9, shulker(item('minecraft:dirt', 5)))], upgrades=[MAGNET])
        empty = backpack('bat')
        be_full = {'id': tm.BLOCK_ENTITY, 'x': nbt.Int(-100), 'y': nbt.Int(64), 'z': nbt.Int(900), 'Backpack': full}
        be_empty = {'id': tm.BLOCK_ENTITY, 'x': nbt.Int(-100), 'y': nbt.Int(64), 'z': nbt.Int(901), 'Backpack': empty}
        chest = {'id': 'minecraft:chest', 'x': nbt.Int(1), 'y': nbt.Int(2), 'z': nbt.Int(3), 'Items': tlist([dict(item(P + 'blank_upgrade', 1), Slot=nbt.Byte(0))])}
        make_mca(os.path.join(self.region, 'r.0.0.mca'), {5: {'block_entities': tlist([be_full, be_empty, chest])}, 6: {'block_entities': tlist([])}})

    def tearDown(self):
        self.tmp.cleanup()

    def test_scan_finds_placed_blocks_read_only(self):
        path = os.path.join(self.region, 'r.0.0.mca')
        before = rb(path)
        orphans, stats = tm.region_scan([(self.region, 'minecraft:overworld')], workers=1)
        self.assertEqual(2, len(orphans))
        self.assertEqual(2, stats['chunks'])
        self.assertEqual(0, stats['errors'])
        full = [o for o in orphans if o.items][0]
        self.assertEqual(['minecraft:stone', 'minecraft:shulker_box'], [i['id'] for i in full.items])
        self.assertEqual(1, len(full.dropped) and full.dropped[P + 'enderman'])
        self.assertTrue(all(r[4] for r in tm.balance_rows(full.input, full.output(), full.dropped)))
        self.assertEqual(before, rb(path))
        self.assertEqual(1, stats['other'][P + 'blank_upgrade'])   # the loose upgrade in a chest is only reported

    def test_orphan_without_owner_goes_to_orphans_folder(self):
        rc, out, _ = run_cli('convert', self.pd, '--out', self.out, '--region-scan', '--region-dir', self.region, '--apply')
        self.assertEqual(0, rc)
        files = os.listdir(os.path.join(self.out, 'orphans'))
        self.assertEqual(1, len(files))
        self.assertTrue(files[0].startswith('orphan-') and files[0].endswith('.nbt'))
        self.assertEqual(['%s.nbt' % U1], os.listdir(os.path.join(self.out, 'lumenbackpacks', 'migration')))
        self.assertIn('content dump', rb(os.path.join(self.out, 'report.md')).decode())
        self.assertEqual(['minecraft:apple'], [i['id'] for i in nbt.load(os.path.join(self.out, 'lumenbackpacks', 'migration', U1 + '.nbt'))['items']])

    def test_orphan_owner_merges_into_that_players_claim(self):
        rc, _o, _e = run_cli('convert', self.pd, '--out', self.out, '--region-scan', '--region-dir', self.region, '--orphan-owner', U1, '--apply')
        self.assertEqual(0, rc)
        self.assertFalse(os.path.exists(os.path.join(self.out, 'orphans')))
        root = nbt.load(os.path.join(self.out, 'lumenbackpacks', 'migration', U1 + '.nbt'))
        self.assertEqual(['minecraft:apple', 'minecraft:stone', 'minecraft:shulker_box'], [i['id'] for i in root['items']])
        self.assertEqual('fox', root['type'])

    def test_orphan_owner_without_claim_creates_one(self):
        rc, _o, _e = run_cli('convert', self.pd, '--out', self.out, '--region-scan', '--region-dir', self.region, '--orphan-owner', U3, '--apply')
        self.assertEqual(0, rc)
        root = nbt.load(os.path.join(self.out, 'lumenbackpacks', 'migration', U3 + '.nbt'))
        self.assertEqual('enderman', root['type'])
        self.assertEqual(2, len(root['items']))


class LayoutTest(unittest.TestCase):
    def check_no_nesting(self, stored):
        for s in stored:
            if tm.is_shulker(s):
                self.assertFalse(any(tm.is_shulker(e['item']) for e in s['components']['minecraft:container']))
                self.assertLessEqual(len(s['components']['minecraft:container']), 27)

    def test_156_stacks_fit_one_backpack_with_gift_shulkers(self):
        p = plan(player(backpack(contents=[(i, s) for i, s in enumerate(swords(156))])))
        lay = p.layout()
        self.assertEqual((54, 4, []), (len(lay.stored), lay.gifts, lay.waiting))
        self.assertEqual(sorted(range(156)), sorted(int(s['components']['minecraft:damage']) for s in leaves(lay.items)))
        self.assertTrue(balance_ok(p))
        self.check_no_nesting(lay.stored)

    def test_own_shulkers_keep_their_slot(self):
        boxes = [shulker(item('minecraft:apple', i + 1)) for i in range(10)]
        lay = tm.Layout(boxes + swords(100))
        self.assertEqual([], lay.waiting)
        self.assertLessEqual(len(lay.stored), 54)
        for b in boxes:
            self.assertIn(nbt.dumps(b), [nbt.dumps(s) for s in lay.stored])
        self.check_no_nesting(lay.stored)

    def test_what_does_not_fit_stays_in_the_claim(self):
        lay = tm.Layout(swords(54 * 27 + 5))
        self.assertEqual((54, 54, 5), (len(lay.stored), lay.gifts, len(lay.waiting)))
        self.assertEqual(54 * 27 + 5, len(list(leaves(lay.items))))
        many = tm.Layout([shulker(item('minecraft:apple', 1)) for _ in range(60)])
        self.assertEqual((54, 0, 6), (len(many.stored), many.gifts, len(many.waiting)))

    def test_heavy_items_respect_the_size_cap(self):
        heavy = [item('minecraft:paper', 1, **{'minecraft:custom_data': {'x': 'a' * 30000, 'n': nbt.Int(i)}}) for i in range(60)]
        lay = tm.Layout(heavy)
        self.assertLessEqual(sum(len(nbt.dumps(s, compress=False)) for s in lay.stored), tm.MAX_BACKPACK_BYTES)
        self.assertTrue(lay.waiting)
        self.assertEqual(60, len(list(leaves(lay.items))))
        huge = item('minecraft:paper', 1, **{'minecraft:custom_data': {'a%d' % i: 'a' * 60000 for i in range(20)}})
        lay = tm.Layout([huge] + swords(3))
        self.assertEqual((3, 1), (len(lay.stored), len(lay.waiting)))

    def test_a_layout_that_loses_an_item_aborts(self):
        real = tm._load
        tm._load = lambda stacks: (real(stacks)[0][:-1], 0)
        try:
            with self.assertRaises(tm.MigrationError):
                tm.Layout(swords(10))
        finally:
            tm._load = real

    def test_report_lists_what_waits_and_orphan_goes_into_the_same_claim(self):
        with tempfile.TemporaryDirectory() as tmp:
            pd, region, out = (os.path.join(tmp, n) for n in ('players/data', 'region', 'out'))
            os.makedirs(pd)
            os.makedirs(region)
            write_dat(pd, U1, player(backpack('netherite', [(i, s) for i, s in enumerate(swords(100))])))
            placed = {'id': tm.BLOCK_ENTITY, 'x': nbt.Int(1), 'y': nbt.Int(2), 'z': nbt.Int(3),
                      'Backpack': backpack('bat', [(i, item('minecraft:coal', 1, **{'minecraft:damage': nbt.Int(i)})) for i in range(56)])}
            make_mca(os.path.join(region, 'r.0.0.mca'), {0: {'block_entities': tlist([placed])}})
            rc, text, _ = run_cli('convert', pd, '--out', out, '--region-scan', '--region-dir', region, '--orphan-owner', U1, '--apply')
            self.assertEqual(0, rc)
            self.assertEqual([U1 + '.nbt'], os.listdir(os.path.join(out, 'lumenbackpacks', 'migration')))
            root = nbt.load(os.path.join(out, 'lumenbackpacks', 'migration', U1 + '.nbt'))
            self.assertEqual('netherite', root['type'])
            self.assertEqual(156, len(list(leaves(root['items']))))
            self.assertLessEqual(len(root['items']), 54)
            self.assertIn('| 156 | 156 | 54 | 4 | 0 | CLOSED |', text)


class ExampleClaimTest(unittest.TestCase):
    """The synthetic claim the Java test reads (src/test/resources) must stay what the tool produces."""
    def test_example_claim_matches_generator(self):
        path = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'src', 'test', 'resources', 'migration', 'example-claim.nbt')
        if not os.path.isfile(path):
            self.skipTest('no example claim yet')
        self.assertEqual(nbt.to_plain(nbt.load(path)), nbt.to_plain(nbt.loads(make_example_claim())))


def make_example_claim():
    """Deterministic synthetic claim (also used to (re)generate the Java test resource: see tools/TRAVELERS_MIGRATION.md)."""
    sw = item('minecraft:diamond_sword', 1, **{'minecraft:enchantments': {'minecraft:sharpness': nbt.Int(5)}, 'minecraft:custom_name': 'Example Blade'})
    box = shulker(item('minecraft:dirt', 64), item('minecraft:diamond_pickaxe', 1), item(P + 'blank_upgrade', 5), slots=[0, 1, 2])
    bundle = item('minecraft:bundle', 1, **{'minecraft:bundle_contents': tlist([item('minecraft:apple', 3), item(P + 'hose', 1)])})
    bp = backpack('enderman', [(153, item('minecraft:diamond', 3)), (0, item('minecraft:stone', 64)), (12, sw), (40, box), (41, bundle)],
                  tools=[(0, item('minecraft:netherite_pickaxe', 1))], upgrades=[MAGNET])
    spider = backpack('spider', [(2, item('minecraft:coal', 20))])
    p = tm.PlayerPlan('00000000-0000-4000-8000-0000000000aa', 'Example', player(bp, inventory=[(16, spider)]))
    return tm.claim_bytes(p.layout().items, p.type)


if __name__ == '__main__':
    if len(sys.argv) == 3 and sys.argv[1] == '--write-example':
        with open(sys.argv[2], 'wb') as f:
            f.write(make_example_claim())
    else:
        unittest.main()
