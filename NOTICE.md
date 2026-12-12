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
| Backdrop / AndroidLiquidGlass (Kyant), vendored in `app/src/main/java/com/kyant/backdrop` (commit e09a0cb, adapted) | Apache-2.0 |

The liquid glass of the app — the bar, the rail, the main button, the lens of every choice and the thumb
of every switch — is Kyant's Backdrop library
(github.com/Kyant0/AndroidLiquidGlass, Apache License 2.0, © Kyant): its source is included and adapted
(Android only, Compose 1.7 and Kotlin 2.1 APIs); each file says so at its top.

The right-to-left tools, the multiple replace, the find & replace, the Advanced Sub Station Alpha and
WebVTT formats, the synchronization tools and the text encodings (detection, manually chosen encoding,
saving in an encoding) are ports of Subtitle Edit (Nikolaj Olsson): its 4.x line is GPL-3.0, its 5.x line MIT.

## Not covered by the GPL / خارج ترخيص GPL

The Thmanyah Sans font (© Thmanyah) is used under its own licence and is not part of the GPL-licensed
work; it is shipped only encrypted (`fonts/thmanyah.enc`) and is not to be redistributed.

خط «ثمانية سانس» (© ثمانية) مستخدم وفق ترخيصه الخاص، وليس جزءًا من العمل المرخّص بـ GPL، ويُضمَّن مشفّرًا فقط ولا يجوز إعادة توزيعه.
