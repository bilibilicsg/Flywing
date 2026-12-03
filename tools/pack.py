"""把 aapt2 产物 + libs + classes.dex 打成 APK，所有存储条目 4 字节对齐（等价 zipalign）。"""
import zipfile, struct, zlib, sys, os

def pack(src_apk, libdir, dex, out, align=4):
    z = zipfile.ZipFile(src_apk)
    entries = [(i.filename, z.read(i.filename), i.compress_type) for i in z.infolist()]
    for f in sorted(os.listdir(libdir)):
        entries.append(("lib/arm64-v8a/" + f, open(os.path.join(libdir, f), "rb").read(), zipfile.ZIP_DEFLATED))
    entries.append(("classes.dex", open(dex, "rb").read(), zipfile.ZIP_DEFLATED))

    buf = bytearray(); central = []
    for name, data, method in entries:
        nb = name.encode()
        if method == zipfile.ZIP_STORED:
            comp, m = data, 0
        else:
            co = zlib.compressobj(9, zlib.DEFLATED, -15)
            comp, m = co.compress(data) + co.flush(), 8
        crc = zlib.crc32(data) & 0xffffffff
        base = len(buf) + 30 + len(nb)
        pad = (align - (base % align)) % align
        if pad < 4: pad += align
        extra = struct.pack("<HH", 0, pad - 4) + b"\0" * (pad - 4)
        off = len(buf)
        buf += struct.pack("<IHHHHHIIIHH", 0x04034b50, 20, 0, m, 0x6000, 0x5A21, crc,
                           len(comp), len(data), len(nb), len(extra)) + nb + extra + comp
        central.append(struct.pack("<IHHHHHHIIIHHHHHII", 0x02014b50, 0x0014, 20, 0, m,
                                   0x6000, 0x5A21, crc, len(comp), len(data),
                                   len(nb), len(extra), 0, 0, 0, 0, off) + nb + extra)
    cd = len(buf)
    for c in central: buf += c
    buf += struct.pack("<IHHHHIIH", 0x06054b50, 0, 0, len(central), len(central),
                       len(buf) - cd, cd, 0)
    open(out, "wb").write(buf)

if __name__ == "__main__":
    pack(sys.argv[1], sys.argv[2], sys.argv[3], sys.argv[4])
    print("packed:", sys.argv[4])
