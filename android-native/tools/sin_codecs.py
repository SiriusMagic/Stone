#!/usr/bin/env python3
"""Comprueba que un APK (o un .so) de Stone no lleva códecs ajenos.

    python3 tools/sin_codecs.py Stone-2.0.0-optimized.apk

Mira qué bibliotecas nativas hay, busca en ellas nombres de decodificadores conocidos y, en el código (dex), los
reproductores que traen los suyos. Sale con error si encuentra algo. No puede demostrar que falte un códec que nadie ha
nombrado: la lista cerrada de dependencias está en `motor/tests/sin_codecs_ajenos.rs`.
"""
import re, sys, zipfile

NATIVAS = {"libstone_motor.so", "libandroidx.graphics.path.so"}
AJENOS = [b"symphonia", b"convertidor", b"libmp3lame", b"LAME3", b"minimp3", b"mpg123", b"libmad", b"fdk-aac", b"FDK AAC",
          b"faad", b"libFLAC", b"reference libFLAC", b"claxon", b"lewton", b"libvorbis", b"Xiph.Org libVorbis", b"libopus",
          b"opus_decode", b"avcodec", b"avformat", b"ffmpeg", b"openh264", b"libvpx", b"dav1d", b"libaom", b"x264"]
REPRODUCTORES = [b"Landroidx/media3/", b"Lcom/google/android/exoplayer", b"Lorg/videolan/", b"Ljavazoom/"]


def main(path: str) -> int:
    problems = []
    if zipfile.is_zipfile(path):
        with zipfile.ZipFile(path) as z:
            parts = {n: z.read(n) for n in z.namelist() if n.endswith((".so", ".dex"))}
        problems += [f"biblioteca nativa desconocida: {n}" for n in parts
                     if n.endswith(".so") and n.rsplit("/", 1)[-1] not in NATIVAS]
    else:
        parts = {path: open(path, "rb").read()}
    for name, data in parts.items():
        for needle in (REPRODUCTORES if name.endswith(".dex") else AJENOS):
            if re.search(re.escape(needle), data, re.IGNORECASE):
                problems.append(f"{name}: contiene «{needle.decode()}»")
    print("\n".join(problems) if problems else
          f"Sin códecs ajenos en {path}: {sum(n.endswith('.so') for n in parts)} bibliotecas nativas, "
          f"{sum(n.endswith('.dex') for n in parts)} dex.")
    return 1 if problems else 0


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    sys.exit(main(sys.argv[1]))
