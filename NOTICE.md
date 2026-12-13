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
| liquid-glass (Bilal Abdullah Gürşen), its shader and numbers ported to Android in `GlassEngine.kt` (commit ce60ac1) | MIT |

The liquid glass of the app — the bar, the rail, the main button, the lens of every choice and the knob
of every switch — is a port of Bilal Abdullah Gürşen's liquid-glass kit
(github.com/bilalgursen/liquid-glass, liquidglass.onemorethink.dev; MIT License, © 2026 Bilal Abdullah
Gürşen): its WebGL2 shader rewritten in AGSL for Android's renderer, with the kit's design units, optics,
lighting, springs and press light (app/src/main/java/com/abdulrahman/hardsubocr/ui/GlassEngine.kt,
GlassBar.kt, Liquid.kt). The kit's MIT notice: Permission is hereby granted, free of charge, to any person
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

## Not covered by the GPL / خارج ترخيص GPL

The Thmanyah Sans font (© Thmanyah) is used under its own licence and is not part of the GPL-licensed
work; it is shipped only encrypted (`fonts/thmanyah.enc`) and is not to be redistributed.

خط «ثمانية سانس» (© ثمانية) مستخدم وفق ترخيصه الخاص، وليس جزءًا من العمل المرخّص بـ GPL، ويُضمَّن مشفّرًا فقط ولا يجوز إعادة توزيعه.
