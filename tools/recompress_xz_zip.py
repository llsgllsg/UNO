"""Re-pack a zip whose entries use the XZ compression method (95) into a
Minecraft / Java compatible zip (stored + deflate only).

Usage: python tools/recompress_xz_zip.py <in.zip> <out.zip>
"""
import lzma
import os
import struct
import sys
import zipfile
import zlib


def read_raw_entry(zf, info):
    """Return the uncompressed bytes of an entry, supporting methods 0, 8 and 95."""
    method = info.compress_type
    if method in (zipfile.ZIP_STORED, zipfile.ZIP_DEFLATED):
        return zf.read(info)
    if method != 95:
        raise ValueError("unsupported compression method %d for %s" % (method, info.filename))
    with open(zf.filename, "rb") as f:
        f.seek(info.header_offset)
        local = f.read(30)
        # local file header: sig(4) ver(2) flag(2) method(2) time(2) date(2) crc(4) csize(4) usize(4) fnlen(2) exlen(2)
        sig, ver, flag, m, mt, md, crc, csize, usize, fnlen, exlen = struct.unpack("<IHHHHHIIIHH", local)
        if sig != 0x04034B50:
            raise ValueError("bad local header for %s" % info.filename)
        f.seek(info.header_offset + 30 + fnlen + exlen)
        payload = f.read(info.compress_size)
    data = lzma.decompress(payload, format=lzma.FORMAT_XZ)
    if len(data) != info.file_size:
        raise ValueError("size mismatch for %s: %d != %d" % (info.filename, len(data), info.file_size))
    if (zlib.crc32(data) & 0xFFFFFFFF) != info.CRC:
        raise ValueError("crc mismatch for %s" % info.filename)
    return data


def convert(src, dst):
    with zipfile.ZipFile(src) as zin:
        infos = zin.infolist()
        methods = {}
        for i in infos:
            methods[i.compress_type] = methods.get(i.compress_type, 0) + 1
        print("source entries:", len(infos), "methods:", methods)
        tmp = dst + ".tmp"
        with zipfile.ZipFile(tmp, "w", zipfile.ZIP_DEFLATED, compresslevel=6, allowZip64=True) as zout:
            for idx, info in enumerate(infos):
                data = read_raw_entry(zin, info)
                zi = zipfile.ZipInfo(info.filename, date_time=info.date_time)
                zi.external_attr = info.external_attr
                zi.create_system = info.create_system
                is_dir = info.filename.endswith("/")
                if is_dir:
                    zi.compress_type = zipfile.ZIP_STORED
                    zout.writestr(zi, b"")
                else:
                    zi.compress_type = zipfile.ZIP_DEFLATED
                    zout.writestr(zi, data, compress_type=zipfile.ZIP_DEFLATED, compresslevel=6)
                if (idx + 1) % 1000 == 0:
                    print("  packed", idx + 1, "/", len(infos))
        os.replace(tmp, dst)
    # verify the result thoroughly
    with zipfile.ZipFile(dst) as z:
        bad = z.testzip()
        mt = {}
        for i in z.infolist():
            mt[i.compress_type] = mt.get(i.compress_type, 0) + 1
        print("result entries:", len(z.infolist()), "methods:", mt, "testzip:", bad)
        print("result size:", os.path.getsize(dst))
        if bad is not None:
            raise SystemExit("verify failed: " + bad)
        if set(mt) - {0, 8}:
            raise SystemExit("verify failed: non-deflate entries remain")
        with zipfile.ZipFile(src) as zi:
            if set(zi.namelist()) != set(z.namelist()):
                raise SystemExit("verify failed: entry names differ")
            # content equality by crc + size
            for a, b in zip(zi.infolist(), z.infolist()):
                if a.filename != b.filename or a.file_size != b.file_size or a.CRC != b.CRC:
                    raise SystemExit("verify failed: metadata differs for " + a.filename)
        print("verify ok: all entries, sizes and CRCs preserved")


if __name__ == "__main__":
    if len(sys.argv) != 3:
        raise SystemExit(__doc__)
    convert(sys.argv[1], sys.argv[2])
