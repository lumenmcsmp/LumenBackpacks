"""Minimal NBT reader/writer (stdlib only), big-endian, with the tag types preserved so a read -> write round trip is exact.

Value model
  compound   -> dict (insertion order kept)
  list       -> TList (a list that remembers its element tag id, needed for empty lists)
  string     -> str
  byte/short/int/long/float/double -> Byte/Short/Int/Long/Float/Double (int/float subclasses); a plain python int is written as int,
                                      a plain float as double
  arrays     -> ByteArray / IntArray / LongArray (list subclasses)
"""
import gzip
import struct

TAG_END, TAG_BYTE, TAG_SHORT, TAG_INT, TAG_LONG, TAG_FLOAT, TAG_DOUBLE = 0, 1, 2, 3, 4, 5, 6
TAG_BYTE_ARRAY, TAG_STRING, TAG_LIST, TAG_COMPOUND, TAG_INT_ARRAY, TAG_LONG_ARRAY = 7, 8, 9, 10, 11, 12


class Byte(int): pass
class Short(int): pass
class Int(int): pass
class Long(int): pass
class Float(float): pass
class Double(float): pass
class ByteArray(list): pass
class IntArray(list): pass
class LongArray(list): pass


class TList(list):
    """NBT list. `et` is the element tag id (0 when unknown/empty; inferred on write)."""
    def __init__(self, items=(), et=0):
        super().__init__(items)
        self.et = et


def tag_id(v):
    if isinstance(v, bool): return TAG_BYTE
    if isinstance(v, Byte): return TAG_BYTE
    if isinstance(v, Short): return TAG_SHORT
    if isinstance(v, Long): return TAG_LONG
    if isinstance(v, Int): return TAG_INT
    if isinstance(v, int): return TAG_INT
    if isinstance(v, Float): return TAG_FLOAT
    if isinstance(v, (Double, float)): return TAG_DOUBLE
    if isinstance(v, str): return TAG_STRING
    if isinstance(v, ByteArray): return TAG_BYTE_ARRAY
    if isinstance(v, IntArray): return TAG_INT_ARRAY
    if isinstance(v, LongArray): return TAG_LONG_ARRAY
    if isinstance(v, list): return TAG_LIST
    if isinstance(v, dict): return TAG_COMPOUND
    raise TypeError('not an NBT value: %r' % type(v))


# ---------------------------------------------------------------- reading
def parse(buf):
    """Parse an uncompressed NBT document -> (root_name, root_value)."""
    pos = 0

    def u(fmt, n):
        nonlocal pos
        v = struct.unpack_from('>' + fmt, buf, pos)[0]
        pos += n
        return v

    def string():
        nonlocal pos
        n = u('H', 2)
        s = bytes(buf[pos:pos + n]).decode('utf-8', 'surrogatepass')
        pos += n
        return s

    def payload(t):
        nonlocal pos
        if t == TAG_BYTE: return Byte(u('b', 1))
        if t == TAG_SHORT: return Short(u('h', 2))
        if t == TAG_INT: return Int(u('i', 4))
        if t == TAG_LONG: return Long(u('q', 8))
        if t == TAG_FLOAT: return Float(u('f', 4))
        if t == TAG_DOUBLE: return Double(u('d', 8))
        if t == TAG_BYTE_ARRAY:
            n = u('i', 4)
            v = ByteArray(struct.unpack_from('>%db' % n, buf, pos)); pos += n
            return v
        if t == TAG_STRING: return string()
        if t == TAG_LIST:
            et = u('B', 1); n = u('i', 4)
            return TList([payload(et) for _ in range(n)], et)
        if t == TAG_COMPOUND:
            d = {}
            while True:
                tt = u('B', 1)
                if tt == TAG_END: return d
                k = string()
                d[k] = payload(tt)
        if t == TAG_INT_ARRAY:
            n = u('i', 4)
            return IntArray(u('i', 4) for _ in range(n))
        if t == TAG_LONG_ARRAY:
            n = u('i', 4)
            return LongArray(u('q', 8) for _ in range(n))
        raise ValueError('bad tag %d at %d' % (t, pos))

    t = u('B', 1)
    name = string()
    return name, payload(t)


def loads(raw):
    """Bytes (gzip, zlib or raw) -> root compound."""
    if raw[:2] == b'\x1f\x8b':
        raw = gzip.decompress(raw)
    elif raw[:1] == b'\x78':
        import zlib
        raw = zlib.decompress(raw)
    return parse(raw)[1]


def load(path):
    with open(path, 'rb') as f:
        return loads(f.read())


# ---------------------------------------------------------------- writing
def _w(out, v, t):
    if t == TAG_BYTE: out += struct.pack('>b', int(v))
    elif t == TAG_SHORT: out += struct.pack('>h', int(v))
    elif t == TAG_INT: out += struct.pack('>i', int(v))
    elif t == TAG_LONG: out += struct.pack('>q', int(v))
    elif t == TAG_FLOAT: out += struct.pack('>f', float(v))
    elif t == TAG_DOUBLE: out += struct.pack('>d', float(v))
    elif t == TAG_BYTE_ARRAY: out += struct.pack('>i', len(v)) + struct.pack('>%db' % len(v), *v)
    elif t == TAG_STRING: _ws(out, v)
    elif t == TAG_LIST:
        et = getattr(v, 'et', 0)
        if v:
            et = tag_id(v[0])
        elif et == 0:
            et = TAG_END
        out += struct.pack('>Bi', et, len(v))
        for x in v:
            if tag_id(x) != et:
                raise ValueError('mixed list element types')
            _w(out, x, et)
    elif t == TAG_COMPOUND:
        for k, x in v.items():
            xt = tag_id(x)
            out += struct.pack('>B', xt)
            _ws(out, k)
            _w(out, x, xt)
        out += b'\x00'
    elif t == TAG_INT_ARRAY:
        out += struct.pack('>i', len(v))
        for x in v: out += struct.pack('>i', x)
    elif t == TAG_LONG_ARRAY:
        out += struct.pack('>i', len(v))
        for x in v: out += struct.pack('>q', x)
    else:
        raise ValueError('bad tag %d' % t)


def _ws(out, s):
    b = s.encode('utf-8', 'surrogatepass')
    out += struct.pack('>H', len(b)) + b


def dumps(root, name='', compress=True):
    """Root compound -> bytes (gzip by default, like NbtIo.writeCompressed)."""
    out = bytearray()
    out += struct.pack('>B', tag_id(root))
    _ws(out, name)
    _w(out, root, tag_id(root))
    raw = bytes(out)
    return gzip.compress(raw, mtime=0) if compress else raw


def save(path, root, compress=True):
    with open(path, 'wb') as f:
        f.write(dumps(root, compress=compress))


# ---------------------------------------------------------------- helpers
def to_plain(v):
    """Typed value -> plain python (for tests and JSON-ish comparisons)."""
    if isinstance(v, dict): return {k: to_plain(x) for k, x in v.items()}
    if isinstance(v, list): return [to_plain(x) for x in v]
    if isinstance(v, Float) or isinstance(v, Double): return float(v)
    if isinstance(v, int): return int(v)
    return v
