Stone is built with open source software. Thanks to its authors.

## Stone
Code published under the Apache License 2.0.
github.com/SiriusMagic/Stone

## Third-party components (Apache License 2.0)
- AndroidX: Activity, Core, Lifecycle and ViewModel — The Android Open Source Project.
- Jetpack Compose (UI, Foundation, Material 3) — The Android Open Source Project.
- Material Icons — Google.
- Kotlin and its standard library — JetBrains and contributors.
- kotlinx.coroutines — JetBrains and contributors.
- From the Rust engine: ndk, ndk-sys, jni, jni-sys, log, bitflags, cfg-if, libc, cesu8, thiserror, num_enum, serde, serde_json, itoa — their authors, as stated in each package (MIT or Apache 2.0, at your choice).

## Third-party components (MIT)
- combine, bytes, memchr (MIT or Unlicense), zmij — their authors, as stated in each crates.io package.

## Third-party components (LGPL 2.1)
- jaudiotagger 3.0.1 — Paul Taylor and contributors. Reads and writes the tags of MP3, M4A, FLAC and OGG files; it does not decode audio. Included unmodified and unobfuscated. GNU Lesser General Public License, version 2.1 or later: www.gnu.org/licenses/old-licenses/lgpl-2.1.html. Source code: bitbucket.org/ijabz/jaudiotagger and the net.jthink:jaudiotagger:3.0.1 package on Maven Central.

## Audio and video formats
Stone decodes with its own code only its own formats, .mmpt2 and .mmpt5. The others (MP3, AAC, FLAC, OGG, H.264…) are decoded by Android with what each phone brings: Stone includes no decoders for those formats.

## Data services
- LRCLIB (lrclib.net) — public lyrics database used by "Search automatically". Its data belongs to its contributors and rights holders.

## Apache License 2.0
You may use, copy, modify and distribute the software, with or without changes, provided the copyright and license notices are kept. The software is distributed "AS IS", WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
Full text: www.apache.org/licenses/LICENSE-2.0
