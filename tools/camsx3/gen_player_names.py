"""Build cAmSX3's card-name recipes (app assets/arcade/player_names.json) from our CHANGE_PLAYER_NAME tools.

For every possible name byte length L, set_player_name.py is run with a placeholder name of that length (--out: the
installed game file is not touched). All builds are diffed against the installed build; the union of differing
offsets V is the variable region. A recipe = per L: the bytes at V (as runs), where the name copies go, and the
CRC-32C fixups (DBZ lobby frame). Check value: MD5 of the installed file with V zeroed. Every recipe is checked
byte for byte against real tool builds with real names before the JSON is written.

    python -I gen_player_names.py <out.json> [<dev_hdd0\\game folder>] [<work folder for builds>] [<game ID>]

Works for both cAm romsets: 2.0 (set_player_name.py) and 3.0 no-dongle (change_name.py, whose build() also puts in
the no-dongle patch and the controls; run through build_name_v3.py, which only reads the game folder).
The output holds game bytes: never commit it. tools/arcade/make_card_name_recipes.py makes the app's recipe from it.

Rerun whenever the card build of either game changes (the app refuses files whose masked MD5 differs).
"""
import sys, os, json, hashlib, struct, subprocess, tempfile, unicodedata
from concurrent.futures import ThreadPoolExecutor

ROOT = sys.argv[2] if len(sys.argv) > 2 else r'E:\!RECOMPS\Rpcs3 Final\rpcs3-namco 357-369\dev_hdd0\game'
WORK = sys.argv[3] if len(sys.argv) > 3 else os.path.join(tempfile.gettempdir(), 'camsx3_name_builds')
os.makedirs(WORK, exist_ok=True)

KANA = 'ゐゑゔゕゖゞゟヷヸヹ'
ASCII = '#~@^`|#~@^`|#~@^`|'
SWAP = str.maketrans('ゐゑゔゕゖゞゟヷヸヹ#~@^`|', 'ァィゥェォャュョッヮ$%&*+=')


def dbz_placeholder(L):
    assert L % 3 == 0
    return KANA[:L // 3]


def gex_placeholder(L):
    k = max(0, L - 16)
    a = L - 3 * k
    return KANA[:k] + ASCII[:a]


GAMES = {
    'DBZBR0000': dict(tool=os.path.join(ROOT, 'DBZBR0000', 'CHANGE_PLAYER_NAME', 'set_player_name.py'),
                      game=os.path.join(ROOT, 'DBZBR0000', 'USRDIR', '26.01', 'game.self'),
                      rel='USRDIR/26.01/game.self',
                      lengths=[3 * k for k in range(1, 9)], ph=dbz_placeholder,
                      fullwidth=True, minCopies=3),
    'EXVSFB000': dict(tool=os.path.join(ROOT, 'EXVSFB000', 'CHANGE_PLAYER_NAME', 'set_player_name.py'),
                      game=os.path.join(ROOT, 'EXVSFB000', 'USRDIR', 'GEF', 'patch_21_02', 'GAME.SELF'),
                      rel='USRDIR/GEF/patch_21_02/GAME.SELF',
                      lengths=list(range(1, 25)), ph=gex_placeholder,
                      fullwidth=False, minCopies=1),
}


def crc32c(data):
    # table version for speed
    global _T
    try:
        _T
    except NameError:
        _T = []
        for i in range(256):
            c = i
            for _ in range(8):
                c = (c >> 1) ^ (0x82F63B78 if c & 1 else 0)
            _T.append(c)
    crc = 0xffffffff
    for b in data:
        crc = _T[(crc ^ b) & 0xff] ^ (crc >> 8)
    return crc ^ 0xffffffff


def crc_update(crc, data):
    for b in data:
        crc = _T[(crc ^ b) & 0xff] ^ (crc >> 8)
    return crc


def crc_zeros(crc, n):
    for _ in range(n):
        crc = _T[crc & 0xff] ^ (crc >> 8)
    return crc


def stored_len(d, st, ln, want):
    """The frames are stored with their trailing zeros cut (dbz_server.py _lobby_tab): find the stored length k
    so that CRC-32C(d[st:st+k] + zeros(ln-k)) == want."""
    crc32c(b'')
    pre = [0xffffffff]
    c = 0xffffffff
    for b in d[st:st + ln]:
        c = _T[(c ^ b) & 0xff] ^ (c >> 8)
        pre.append(c)
    for k in range(ln, 0, -1):
        if d[st + k - 1] == 0:
            continue
        if crc_zeros(pre[k], ln - k) ^ 0xffffffff == want:
            return k
    return None


def build(gid, g, name, tag):
    out = os.path.join(WORK, '%s_%s.self' % (gid, tag))
    if not os.path.exists(out):
        cmd = [g['tool'], name, '--out', out]
        if not os.path.exists(g['tool']):               # the 3.0 set
            here = os.path.dirname(os.path.abspath(__file__))
            cmd = [os.path.join(here, 'build_name_v3.py'), os.path.join(os.path.dirname(g['tool']), 'change_name.py'), name, out]
        r = subprocess.run([sys.executable, '-I'] + cmd, capture_output=True, text=True,
                           encoding='utf-8', errors='replace')
        if r.returncode != 0 or not os.path.exists(out):
            raise SystemExit('build failed %s %r:\n%s%s' % (gid, name, r.stdout, r.stderr))
    return open(out, 'rb').read()


def to_name_bytes(g, name):
    if g['fullwidth']:
        s = ''.join('　' if c == ' ' else chr(ord(c) + 0xfee0) if 0x21 <= ord(c) <= 0x7e else c
                    for c in unicodedata.normalize('NFC', name.strip()))
    else:
        s = unicodedata.normalize('NFC', name.strip())
    return s.encode('utf-8')


def runs_of(offsets, gap=4):
    offs = sorted(offsets)
    out = []
    for o in offs:
        if out and o - out[-1][1] <= gap:
            out[-1][1] = o + 1
        else:
            out.append([o, o + 1])
    return out


def find_all(hay, needle):
    i = 0; res = []
    while True:
        j = hay.find(needle, i)
        if j < 0:
            return res
        res.append(j); i = j + 1


def make(gid, g):
    base = open(g['game'], 'rb').read()
    builds = {}
    todo = [(g['ph'](L), 'L%02d' % L) for L in g['lengths']] + [(g['ph'](L).translate(SWAP), 'M%02d' % L) for L in g['lengths']]
    with ThreadPoolExecutor(6) as pool:                 # each build is its own process; the loops below reuse the files
        list(pool.map(lambda x: build(gid, g, *x), todo))
    for L in g['lengths']:
        ph = g['ph'](L)
        nb = to_name_bytes(g, ph)
        assert len(nb) == L, (gid, L, ph, len(nb))
        builds[L] = (nb, build(gid, g, ph, 'L%02d' % L))
        print(gid, 'built L', L, flush=True)
    n = len(base)
    V = set()
    for L, (nb, d) in builds.items():
        assert len(d) == n
        # fast diff via chunks
        CH = 4096
        for s in range(0, n, CH):
            if d[s:s + CH] != base[s:s + CH]:
                for i in range(s, min(n, s + CH)):
                    if d[i] != base[i]:
                        V.add(i)
    runs = runs_of(V)
    print(gid, 'variable bytes', len(V), 'runs', len(runs), 'span', sum(e - s for s, e in runs))
    masked = bytearray(base)
    for s, e in runs:
        masked[s:e] = bytes(e - s)
    check = hashlib.md5(masked).hexdigest()

    layouts = {}
    for L, (nb, d) in builds.items():
        rdata = []
        names = []
        crcs = []
        for s, e in runs:
            chunk = d[s:e]
            rdata.append(chunk.hex())
        # name positions: occurrences of nb inside the runs that a second build of the same length (other
        # placeholder characters) changes
        nb2 = to_name_bytes(g, g['ph'](L).translate(SWAP))
        assert len(nb2) == L and nb2 != nb
        d2 = build(gid, g, g['ph'](L).translate(SWAP), 'M%02d' % L)
        diff2 = {i for s, e in runs for i in range(s, e) if d[i] != d2[i]}
        occ = sorted({s + o for s, e in runs for o in find_all(d[s:e], nb)
                      if any((s + p) in diff2 for p in range(o, o + L))})
        if any(d2[o:o + L] != nb2 for o in occ):
            raise SystemExit('%s L%d: name copies do not move together' % (gid, L))
        if len(occ) < g['minCopies']:
            raise SystemExit('%s L%d: only %d name copies' % (gid, L, len(occ)))
        names = occ
        # CRC-32C fixups: frame header [type][0][u16 len][u32 crc] with crc over the data after it. A checksum
        # over the name changes when only the name's characters change, so only those bytes are candidates.
        namepos = {p for o in occ for p in range(o, o + L)}
        cand = sorted(p for p in diff2 if p not in namepos)
        for o in cand:
            if o + 4 > n or not all((o + j) in diff2 or d[o + j] == d2[o + j] for j in range(4)):
                continue
            ln = struct.unpack_from('>H', d, o - 2)[0]
            if ln < 8 or o + 4 + ln > n or d[o - 3] != 0 or not (1 <= d[o - 4] <= 15):
                continue
            # only frames whose data covers a name copy
            if not any(o + 4 <= p < o + 4 + ln for p in occ):
                continue
            k = stored_len(d, o + 4, ln, struct.unpack_from('>I', d, o)[0])
            if k is not None:
                crcs.append([o, o + 4, k, ln])
        crcpos = {c[0] + j for c in crcs for j in range(4)}
        left = set(cand) - crcpos
        if left:
            raise SystemExit('%s L%d: bytes change with the name but are neither name nor CRC: %s'
                             % (gid, L, [hex(x) for x in sorted(left)[:10]]))
        layouts[str(L)] = dict(runs=rdata, names=names, crc32c=crcs)
        print(gid, 'L', L, 'names', ['%x' % x for x in names], 'crcs', crcs)

    # current layout of the installed file
    return dict(id=gid, file=g['rel'], size=n, maskedMd5=check, fullwidth=g['fullwidth'],
                runs=[[s, e] for s, e in runs], layouts=layouts, **exec_info(base))


def exec_info(d):
    """How the core loads this file: the LOAD segments ([file offset, size, vaddr]) and RPCS3's PPU executable hash
    (ppu_load_exec: SHA-1 over p_type, p_flags and, for LOAD, p_vaddr, p_memsz and the data). The app turns a name
    into a patch keyed by that hash, so the game file itself is never written."""
    if d[:4] == b'\x7fELF':
        sinfo = None
        phbase = struct.unpack_from('>Q', d, 0x20)[0]
    else:
        assert d[:4] == b'SCE\0'
        _, elf, phbase, _, sinfo = struct.unpack_from('>5Q', d, 0x28)
        assert d[elf:elf + 4] == b'\x7fELF'
    phnum = struct.unpack_from('>H', d, (0 if sinfo is None else elf) + 0x38)[0]
    h = hashlib.sha1()
    segs = []
    for i in range(phnum):
        p_type, p_flags, p_off, p_vaddr, _, p_filesz, p_memsz, _ = struct.unpack_from('>IIQQQQQQ', d, phbase + i * 56)
        off, size = p_off, p_filesz
        if sinfo is not None:
            off, size, comp, _, _, enc = struct.unpack_from('>QQIIII', d, sinfo + i * 32)
            if p_type == 1 and p_memsz:
                assert comp == 1 and enc == 2 and size == p_filesz, 'compressed or encrypted segment'
        h.update(struct.pack('>II', p_type, p_flags))
        if p_type == 1 and p_memsz:
            h.update(struct.pack('>QQ', p_vaddr, p_memsz))
            h.update(d[off:off + size])
            segs.append([off, size, p_vaddr])
    return dict(md5=hashlib.md5(d).hexdigest(), ppuHash='PPU-' + h.hexdigest(), segs=segs)


def to_vaddr(segs, o):
    """A file offset as an address in memory. A segment's memory reaches to the next 64 KiB (ppu_module::get_ptr),
    so bytes just past its file data (DBZ's longest names grow the text segment by 4) still have a home."""
    for off, size, va in segs:
        if off <= o < off + size:
            return va + o - off
    for off, size, va in segs:
        if off + size <= o < off + size + 0x10 and o - off < ((va + size + 0xffff) & ~0xffff) - va:
            return va + o - off
    return None


def apply(recipe, data, name_bytes):
    d = bytearray(data)
    lay = recipe['layouts'][str(len(name_bytes))]
    for (s, e), hx in zip(recipe['runs'], lay['runs']):
        d[s:e] = bytes.fromhex(hx)
    for o in lay['names']:
        d[o:o + len(name_bytes)] = name_bytes
    for c, st, k, ln in lay['crc32c']:
        struct.pack_into('>I', d, c, crc32c(bytes(d[st:st + k]) + bytes(ln - k)))
    return bytes(d)


def main():
    out = {'version': 1, 'games': {}}
    for gid, g in GAMES.items():
        if len(sys.argv) > 4 and gid != sys.argv[4]:
            continue
        r = make(gid, g)
        out['games'][gid] = r
        # verify against real tool builds with real names
        base = open(g['game'], 'rb').read()
        tests = ['GOKU99', 'Ａ', 'ABCDEFGH', 'カカロット'] if g['fullwidth'] else ['AMURO', 'A', 'ABCDEFGHIJKLMNOP', 'シャア Z', 'ガンダムガンダム']
        for t in tests:
            ref = build(gid, g, t, 'T_' + hashlib.md5(t.encode()).hexdigest()[:8])
            got = apply(r, base, to_name_bytes(g, t))
            print(gid, 'verify', t, 'OK' if got == ref else 'MISMATCH')
            if got != ref:
                bad = [i for i in range(len(ref)) if ref[i] != got[i]][:10]
                raise SystemExit('mismatch at %s' % [hex(b) for b in bad])
            # As a patch: every changed byte must have an address in memory, except the SELF/ELF header's
            # segment sizes (the core keeps the original sizes; the bytes past them are still mapped).
            first = min(s[0] for s in r['segs'])
            nomap = [o for s, e in r['runs'] for o in range(s, e) if got[o] != base[o] and to_vaddr(r['segs'], o) is None]
            if any(o >= first for o in nomap):
                raise SystemExit('%s %r: bytes with no address: %s' % (gid, t, [hex(o) for o in nomap if o >= first][:10]))
            # and apply over a non-base layout (rename twice)
            got2 = apply(r, got, to_name_bytes(g, 'PLAYER'))
            assert got2 == base or g['fullwidth'], 'roundtrip'
        if g['fullwidth']:
            assert apply(r, base, to_name_bytes(g, 'PLAYER')) == base
    json.dump(out, open(sys.argv[1], 'w'), separators=(',', ':'))
    print('wrote', sys.argv[1], os.path.getsize(sys.argv[1]))


if __name__ == '__main__':
    sys.stdout.reconfigure(encoding='utf-8')
    main()
