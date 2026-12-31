# Licence / الترخيص

HardSub OCR (Android) is distributed under the **GNU General Public License v3.0** (see `LICENSE`),
because, from 3.0.28, it ships the libmpv-android binaries (dev.jdtech.mpv:libmpv), whose effective
licence is GPL-3.0-or-later.

يُوزَّع التطبيق بترخيص **GNU GPL-3.0** (ملف `LICENSE`) منذ 3.0.28، لأنه يضم ملفات libmpv-android المبنية،
وترخيصها الفعلي GPL-3.0 أو أحدث.

## Third-party components / مكونات من أطراف أخرى

| Component | Licence |
| --- | --- |
| libmpv-android 1.0.0 (MPVLib JNI) | MIT (binaries: GPL-3.0-or-later as a whole) |
| mpv 0.41.0 | GPL-2.0-or-later |
| FFmpeg 8.1 | GPL-3.0-or-later (as built there) |
| libplacebo | LGPL-2.1-or-later |
| libass | ISC |
| HarfBuzz | Old MIT |
| FriBidi | LGPL-2.1-or-later |
| FreeType | FTL or GPL-2.0-or-later |
| fontconfig | fontconfig licence (permissive) |
| dav1d | BSD-2-Clause |
| libxml2 | MIT |
| mbedTLS | Apache-2.0 |
| lua 5.2 | MIT |
| libunibreak | Zlib |
| liquid-glass (Bilal Abdullah Gürşen), its shader and numbers ported to Android in `GlassEngine.kt` (commit ce60ac1), and from its version 4.0.5 (commit 2107a38) the surfaces that grow out of their button, in `GlassPopup.kt` | MIT |
| liquid-glass (unzoid / Glass HQ), the frame of light round an opened surface, by way of the former's version 4 | MIT |
| llama.cpp / ggml (The ggml authors; commit 60b2c97), the local models' runtime (`native/llm`, built in CI) | MIT |
| KleidiAI (Arm Limited), ggml's ARM kernels, built into its CPU backend | Apache-2.0 |
| Silero VAD 6.3 (Silero Team), the network that finds speech in a sound (`app/src/main/assets/nets/speech.bin`) | MIT |
| HYDRA 6.1 (unanimated), the functions of the editor's page of that name, see below | The Unlicense (public domain) |
| Aegisub (Rodrigo Braz Monteiro and the Aegisub Project), the ways of its styles and tags, see below | BSD-3-Clause |
| FFmpeg 8.1 public headers (`native/film/ffmpeg`), to call the player's own libraries | LGPL-2.1-or-later |

The liquid glass of the app — the bar, the rail, the main button, the lens of every choice and the knob
of every switch — is a port of Bilal Abdullah Gürşen's liquid-glass kit
(github.com/bilalgursen/liquid-glass, liquidglass.onemorethink.dev; MIT License, © 2026 Bilal Abdullah
Gürşen): its WebGL2 shader rewritten in AGSL for Android's renderer, with the kit's design units, optics,
lighting, springs and press light (app/src/main/java/com/abdulrahman/hardsubocr/ui/GlassEngine.kt,
GlassBar.kt, Liquid.kt). 3.0.57: from version 4.0.5 of the kit, written anew for Compose: the menu that grows out of its
button and goes back into it, with the times and springs measured there (GlassPopup.kt), and the frame of light and the fine
line round what is open (GlassEngine.kt), which the kit has from github.com/unzoid/liquid-glass (MIT License, © 2026 Glass
HQ, © 2026 unzoid, © 2026 ktiays (UiUi), © 2025-2026 ktiays (IPR), © 2024-Present ktiays (Respring)). The MIT notice of
both: Permission is hereby granted, free of charge, to any person
obtaining a copy of this software and associated documentation files (the "Software"), to deal in the
Software without restriction, including without limitation the rights to use, copy, modify, merge,
publish, distribute, sublicense, and/or sell copies of the Software, and to permit persons to whom the
Software is furnished to do so, subject to the following conditions: The above copyright notice and this
permission notice shall be included in all copies or substantial portions of the Software. THE SOFTWARE
IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE
WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF
CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER
DEALINGS IN THE SOFTWARE.

The right-to-left tools, the multiple replace, the find & replace, the Advanced Sub Station Alpha and
WebVTT formats, the synchronization tools and the text encodings (detection, manually chosen encoding,
saving in an encoding) are ports of Subtitle Edit (Nikolaj Olsson): its 4.x line is GPL-3.0, its 5.x line MIT.

3.0.54: the automatic synchronization of a subtitle («مزامنة تلقائية») is an engine of the app's own, written in Rust
(`native/rust/src/sync.rs`, `sound.rs`, `speech.rs`), after the source of the open projects that do this work was read:
alass (Kaegi; GPL-3.0), whose way it takes of splitting a subtitle into parts, each with its own offset and a price for
every change of it; ffsubsync (Stephen Macke; MIT), whose way it takes of trying the usual frame rates and of matching a
subtitle with the speech of a film; AutoSubSync (Deniz Şafak; GPL-3.0), whose way it takes of using the subtitle inside
the film as the reference and of telling results that are not certain; autosubsync (Otto Seiskari; MIT) and LAPSE (GPL-3.0)
were read as well. Speech is found by Silero VAD (github.com/snakers4/silero-vad; MIT License, © 2020-present Silero Team):
its published weights, converted by `bench/speech/export.py`, run by the app's own Rust code. A film's sound and the
subtitles inside it are read by `native/film/film.c` through the FFmpeg libraries the player already carries. MIT notice of
the works under that licence: Permission is hereby granted, free of charge, to any person obtaining a copy of this software
and associated documentation files (the "Software"), to deal in the Software without restriction, including without
limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and
to permit persons to whom the Software is furnished to do so, subject to the following conditions: The above copyright
notice and this permission notice shall be included in all copies or substantial portions of the Software. THE SOFTWARE IS
PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND.

3.0.63: the functions of the page «HYDRA» of the editor's tags (`core/Hydra.kt`) are those of HYDRA 6.1 by unanimated, a script of
Aegisub's automation (`ua.HYDRA.lua`, github.com/unanimated/luaegisub, commit ade40a2), brought over to Kotlin function by function
with its own patterns (`core/LuaPattern.kt` matches them as Lua's string library does). The script is free and unencumbered software
released into the public domain (the Unlicense, unlicense.org). What the original itself makes of 560 lines and settings is kept with
the tests (`app/src/test/resources/hydra`).

3.0.62: the subtitles inside a film are opened in the editor as Subtitle Edit opens them (its Matroska reader: the lines by the
file's index where its own statistics bear it out, else one pass over the whole file; the looks of MP4's timed text) and as
Aegisub's «Open Subtitles from Video» does (the lines in the order they were written in). Both sources were read; the reader is
the app's own, written after Matroska's specification (`core/Matroska.kt`, `core/Film.kt`).

3.0.59: the styles and the override tags of Advanced Sub Station Alpha follow Aegisub (github.com/TypesettingTools/Aegisub):
what its style editor and manager, its toolbar, its visual tools, its karaoke and its transforms do and how they write a line
was learnt from its source and its manual, and the Arabic names are those of its own Arabic translation wherever it has one.
The code here is the app's own, written in Kotlin for a phone (`core/AssStyle.kt`, `core/AssTags.kt`, `core/AssKaraoke.kt`,
`core/AssCut.kt`, `ui/TagPanel.kt`, `ui/StylesPage.kt`). Its licence:

> Copyright (c) 2004-2012, Aegisub Project. All rights reserved.
> Redistribution and use in source and binary forms, with or without modification, are permitted provided that the following
> conditions are met: Redistributions of source code must retain the above copyright notice, this list of conditions and the
> following disclaimer. Redistributions in binary form must reproduce the above copyright notice, this list of conditions and
> the following disclaimer in the documentation and/or other materials provided with the distribution. Neither the name of the
> Aegisub Group nor the names of its contributors may be used to endorse or promote products derived from this software without
> specific prior written permission.
> THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING,
> BUT NOT LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT
> SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL
> DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
> INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING
> NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.

What a script looks like is drawn by libass (ISC licence, © the libass contributors), the very library the player carries,
called by the app's own bridge (`native/ass/ass.c`).

3.0.46: the «محلي» engine runs local models with llama.cpp (github.com/ggml-org/llama.cpp; MIT License,
© 2023-2026 The ggml authors), built from source at a pinned commit by `native/llm/build_android.sh`; the
app's reading engine around it (`native/llm/llm_engine.cpp`, `llm_jni.cpp`) is the app's own. llama.cpp's
MIT notice: Permission is hereby granted, free of charge, to any person obtaining a copy of this software and
associated documentation files (the "Software"), to deal in the Software without restriction, including
without limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies
of the Software, and to permit persons to whom the Software is furnished to do so, subject to the following
conditions: The above copyright notice and this permission notice shall be included in all copies or
substantial portions of the Software. THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND.

3.0.47: llama.cpp's own GPU (OpenCL, for Adreno) and NPU (Hexagon) backends are built from the same MIT
sources, in Qualcomm's public Snapdragon toolchain image (ghcr.io/snapdragon-toolchain/arm64-android), as
llama.cpp's own releases build them, with the app's three small patches to llama.cpp (`native/llm/patches`: the
stop button inside the vision encoder, Qwen-VL pictures kept in proportion, a NEON path for BF16 dot products); the NPU's code (`libggml-htp-v*.so`) runs on the phone's Hexagon DSP
through the phone's own FastRPC library (`libcdsprpc.so`), and the GPU's through the phone's own OpenCL
driver (`libOpenCL.so`); neither of the phone's libraries is shipped in the APK. llama.cpp's chat templates
(`common/`, MIT, with its own Jinja engine and the vendored nlohmann/json, MIT) render each model's own prompt format.

No model is shipped in the APK. The known models offered for download keep their authors' licences and are
downloaded by the user from their own pages: Nuqta-Arabic-OCR 0.8B (Salah AlHaismawi, Mohamed Saleh Tulib,
Ahmed ElSayed Mohamed Ibrahim; huggingface.co/SalahALHaismawi), Apache-2.0, whose instructions (two
sentences) are used as its authors publish them; and PaddleOCR-VL 1.8 (PaddlePaddle / Baidu;
huggingface.co/PaddlePaddle), Apache-2.0, given its published task prompt «OCR:». Any other model a user
brings in keeps its own licence.

3.0.52, 3.0.53: the four small networks that tell a subtitle's letters from the scene, read them and know which letters follow
which in subtitles (`app/src/main/assets/nets`) are the app's own: they were trained from nothing with `tools/letters`, on
lines of Arabic text drawn by a program over open pictures. No subtitle, frame or picture of a user's was used. None of the
material below is itself shipped; it was:

- the typefaces the lines were drawn in: the Arabic families of Google Fonts (SIL Open Font License 1.1); Samim, Shabnam,
  Gandom, Parastoo and Sahel (SIL OFL 1.1), Tanha and Nahid (public domain), by Saber Rastikerdar and others
  (github.com/rastikerdar); Mikhak by Amin Abedi (SIL OFL 1.1); and the KACST, Arabeyes, FarsiWeb, PakType, Nafees, Thabit
  and DejaVu fonts packaged by Debian; and fonts made of these, for teaching alone, by moving parts of their letters
  (`lamheh.py`, `near.py`);
- the pictures behind them: GPT_Storybook_Anime_Style_Images and GPT_Watercolor_Anime_Style_Images (neonforestmist, on
  Hugging Face; Apache-2.0); Pepper&Carrot by David Revoy (www.peppercarrot.com; CC BY 4.0); and frames of the Blender
  Foundation's open films Elephants Dream, Sintel, Tears of Steel and Caminandes (CC BY);
- the sentences: the Arabic part of the OpenSubtitles v2018 corpus of OPUS (P. Lison and J. Tiedemann, 2016,
  «OpenSubtitles2016: Extracting Large Parallel Corpora from Movie and TV Subtitles»; opus.nlpl.eu, made from
  www.opensubtitles.org), and the Arabic word list of FrequencyWords (Hermit Dave, github.com/hermitdave/FrequencyWords;
  CC BY-SA 4.0), made from the same corpus, together with words made up at random. No sentence can be read out of the networks'
  files: they hold weights alone.

## Not covered by the GPL / خارج ترخيص GPL

The Thmanyah Sans font (© Thmanyah) is used under its own licence and is not part of the GPL-licensed
work; it is shipped only encrypted (`fonts/thmanyah.enc`) and is not to be redistributed.

خط «ثمانية سانس» (© ثمانية) مستخدم وفق ترخيصه الخاص، وليس جزءًا من العمل المرخّص بـ GPL، ويُضمَّن مشفّرًا فقط ولا يجوز إعادة توزيعه.
