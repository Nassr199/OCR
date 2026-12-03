# OCR bench — commit 06ffaea2176f83747065e66c93ca592925c67ec7 — 2026-12-03T03:10:12.949885895Z

Vision: no VISION_API_KEY secret — Lens only
AI: not run (needs the secrets and [bench-ai] in the commit message) — versions of the reading: 2.8.0 · 2.9.0 one reading · 2.9.0 cross-check (each 3 times)

## 01_habibi_credits_bg0.jpg — credits both sides, background variant 0
truth: «حبيبي، هل أنت بخير؟»

- Lens one look ✓ shape ✓ «حبيبي، هل أنت بخير؟» strays 0
    full «Saç Tasarım ⏎ Mustafa Gümüş ⏎ حبيبي، هل أنت بخير؟ ⏎ Makyaj Tasarım ⏎ Beste Bayoğlu»
    lines Saç Tasarım[0.187,0.410,0.085,0.085 p0] Mustafa Gümüş[0.187,0.654,0.245,0.259 p1] حبيبي، هل أنت بخير؟[0.500,0.665,0.335,0.259 p2] Makyaj Tasarım[0.821,0.413,0.115,0.100 p3] Beste Bayoğlu[0.822,0.597,0.219,0.169 p4]
    words (Lens's own lines, word by word with its box)
    p0 dir=null lang=null
      line: «Saç»+sep« »@0.158,0.408,0.026,0.100 «Tasarım»+sep« »@0.201,0.408,0.059,0.100
    p1 dir=1 lang=null
      line: «Mustafa»+sep« »@0.129,0.656,0.128,0.254 «Gümüş»+sep« »@0.256,0.655,0.107,0.254
    p2 dir=1 lang=null
      line: «حبيبي»@0.623,0.665,0.089,0.254 «،»+sep« »@0.568,0.664,0.006,0.254 «هل»+sep« »@0.524,0.660,0.050,0.254 «أنت»+sep« »@0.458,0.660,0.055,0.254 «بخير»@0.380,0.660,0.068,0.254 «؟»+sep« »@0.338,0.659,0.011,0.254
    p3 dir=null lang=null
      line: «Makyaj»+sep« »@0.791,0.413,0.054,0.100 «Tasarım»+sep« »@0.850,0.413,0.056,0.100
    p4 dir=null lang=null
      line: «Beste»+sep« »@0.754,0.597,0.083,0.169 «Bayoğlu»@0.871,0.597,0.121,0.169
- Lens format: png ✓ 188KB 472ms; jpeg95 ✓ 48KB 382ms; jpeg85 ✓ 26KB 653ms; jpeg70 ✓ 19KB 348ms; jpeg40 ✓ 14KB 426ms;
- Lens letters alone ✓ «حبيبي، هل أنت بخير؟» 2460×402
- Lens app ✓ shape ✓ «حبيبي، هل أنت بخير؟»
    looks: الصورة «Saç Tasarım ⏎ Makyaj Tasarım ⏎ Beste Bayoğlu ⏎ حبيبي، هل أنت بخير؟ ⏎ Mustafa Güm» | الحروف وحدها «aç ⏎ aj Tasarım ⏎ oğ ⏎ حبيبي، هل أنت بخير؟ ⏎ Mustafa» → متطابقتان

## 01_habibi_credits_bg1.jpg — credits both sides, background variant 1
truth: «حبيبي، هل أنت بخير؟»

- Lens one look ✓ shape ✓ «حبيبي، هل أنت بخير؟» strays 0
    full «Saç Tasarım ⏎ Mustafa Gümüş ⏎ حبيبي، هل أنت بخير؟ ⏎ Makyaj Tasarım ⏎ Beste Bayoğlu»
    lines Saç Tasarım[0.187,0.413,0.087,0.090 p0] Mustafa Gümüş[0.189,0.652,0.243,0.254 p1] حبيبي، هل أنت بخير؟[0.499,0.663,0.337,0.254 p2] Makyaj Tasarım[0.820,0.413,0.115,0.100 p3] Beste Bayoğlu[0.822,0.602,0.219,0.169 p4]
    words (Lens's own lines, word by word with its box)
    p0 dir=null lang=null
      line: «Saç»+sep« »@0.157,0.410,0.027,0.095 «Tasarım»+sep« »@0.201,0.410,0.060,0.095
    p1 dir=1 lang=null
      line: «Mustafa»+sep« »@0.130,0.653,0.124,0.249 «Gümüş»+sep« »@0.256,0.653,0.108,0.249
    p2 dir=1 lang=null
      line: «حبيبي»@0.623,0.663,0.089,0.249 «،»+sep« »@0.568,0.662,0.006,0.249 «هل»+sep« »@0.524,0.657,0.051,0.249 «أنت»+sep« »@0.458,0.657,0.054,0.249 «بخير»@0.380,0.657,0.067,0.249 «؟»+sep« »@0.339,0.657,0.015,0.249
    p3 dir=null lang=null
      line: «Makyaj»+sep« »@0.790,0.413,0.054,0.100 «Tasarım»+sep« »@0.850,0.413,0.057,0.100
    p4 dir=null lang=null
      line: «Beste»+sep« »@0.755,0.595,0.084,0.184 «Bayoğlu»@0.871,0.595,0.122,0.184
- Lens format: png ✓ 174KB 373ms; jpeg95 ✓ 46KB 314ms; jpeg85 ✓ 24KB 336ms; jpeg70 ✓ 18KB 362ms; jpeg40 ✓ 13KB 314ms;
- Lens letters alone ✓ «حبيبي، هل أنت بخير؟» 2460×402
- Lens app ✓ shape ✓ «حبيبي، هل أنت بخير؟»
    looks: الصورة «Saç Tasarım ⏎ Makyaj Tasarım ⏎ Beste Bayoğlu ⏎ حبيبي، هل أنت بخير؟ ⏎ Mustafa Güm» | الحروف وحدها «Makyaj Tasarım ⏎ Beste Bayoğlu ⏎ حبيبي، هل أنت بخير؟» → متطابقتان

## 01_habibi_credits_bg2.jpg — credits both sides, background variant 2
truth: «حبيبي، هل أنت بخير؟»

- Lens one look ✓ shape ✓ «حبيبي، هل أنت بخير؟» strays 0
    full «Saç Tasarım ⏎ Mustafa Gümüş ⏎ حبيبي، هل أنت بخير؟ ⏎ Makyaj Tasarım ⏎ Beste Bayoğlu»
    lines Saç Tasarım[0.187,0.408,0.086,0.090 p0] Mustafa Gümüş[0.187,0.650,0.245,0.259 p1] حبيبي، هل أنت بخير؟[0.500,0.661,0.334,0.259 p2] Makyaj Tasarım[0.820,0.413,0.115,0.100 p3] Beste Bayoğlu[0.822,0.602,0.220,0.169 p4]
    words (Lens's own lines, word by word with its box)
    p0 dir=null lang=null
      line: «Saç»+sep« »@0.158,0.413,0.028,0.100 «Tasarım»+sep« »@0.201,0.413,0.059,0.100
    p1 dir=1 lang=null
      line: «Mustafa»+sep« »@0.129,0.648,0.128,0.259 «Gümüş»+sep« »@0.255,0.653,0.109,0.259
    p2 dir=1 lang=null
      line: «حبيبي»@0.623,0.660,0.089,0.254 «،»+sep« »@0.568,0.659,0.006,0.254 «هل»+sep« »@0.523,0.660,0.052,0.254 «أنت»+sep« »@0.458,0.657,0.053,0.259 «بخير»@0.380,0.655,0.068,0.254 «؟»+sep« »@0.339,0.654,0.011,0.254
    p3 dir=null lang=null
      line: «Makyaj»+sep« »@0.789,0.413,0.054,0.100 «Tasarım»+sep« »@0.850,0.413,0.055,0.100
    p4 dir=null lang=null
      line: «Beste»+sep« »@0.754,0.595,0.085,0.174 «Bayoğlu»@0.871,0.595,0.123,0.174
- Lens format: png ✓ 190KB 359ms; jpeg95 ✓ 48KB 325ms; jpeg85 ✓ 26KB 361ms; jpeg70 ✓ 19KB 341ms; jpeg40 ✓ 14KB 331ms;
- Lens letters alone ✓ «حبيبي، هل أنت بخير؟» 2460×402
- Lens app ✓ shape ✓ «حبيبي، هل أنت بخير؟»
    looks: الصورة «Saç Tasarım ⏎ Makyaj Tasarım ⏎ Beste Bayoğlu ⏎ حبيبي، هل أنت بخير؟ ⏎ Mustafa Güm» | الحروف وحدها «Saç Tasarım ⏎ Makyaj T ⏎ Beste ⏎ حبيبي، هل أنت بخير؟ ⏎ Mustafa Gü» → متطابقتان

## 02_habibi_alone.jpg — no credits
truth: «حبيبي، هل أنت بخير؟»

- Lens one look ✓ shape ✓ «حبيبي، هل أنت بخير؟» strays 0
    full «حبيبي، هل أنت بخير؟»
    lines حبيبي، هل أنت بخير؟[0.500,0.667,0.336,0.239 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «حبيبي»@0.622,0.667,0.092,0.239 «،»+sep« »@0.567,0.667,0.007,0.239 «هل»+sep« »@0.523,0.667,0.051,0.239 «أنت»+sep« »@0.458,0.667,0.055,0.239 «بخير»@0.380,0.667,0.069,0.239 «؟»@0.339,0.667,0.015,0.239
- Lens format: png ✓ 155KB 358ms; jpeg95 ✓ 34KB 310ms; jpeg85 ✓ 17KB 320ms; jpeg70 ✓ 12KB 351ms; jpeg40 ✓ 9KB 295ms;
- Lens letters alone ✓ «حبيبي، هل أنت بخير؟» 2460×402
- Lens app ✓ shape ✓ «حبيبي، هل أنت بخير؟»
    looks: الصورة «حبيبي، هل أنت بخير؟» | الحروف وحدها «حبيبي، هل أنت بخير؟» → متطابقتان

## 03_abi_over_credit_a255.jpg — box covers the middle of a credit name, credit alpha 255
truth: «أبي»

- Lens one look ✗ (3) shape ✗ «» «» strays 0
    full «Yardımcı Yönetmen ⏎ Gökhan Yılmaz ⏎ Yapım Koordinatörü ⏎ 2. Ekip Görüntü Yönetmeni ⏎ Tuğberk Süel»
    lines Yardımcı Yönetmen[0.190,0.399,0.139,0.070 p0] Gökhan Yılmaz[0.192,0.584,0.231,0.149 p1] Yapım Koordinatörü[0.499,0.410,0.141,0.095 p2] 2. Ekip Görüntü Yönetmeni[0.809,0.408,0.188,0.100 p3] Tuğberk Süel[0.810,0.596,0.203,0.179 p4]
    words (Lens's own lines, word by word with its box)
    p0 dir=null lang=null
      line: «Yardımcı»+sep« »@0.154,0.403,0.067,0.090 «Yönetmen»+sep« »@0.224,0.403,0.071,0.090
    p1 dir=null lang=null
      line: «Gökhan»+sep« »@0.135,0.591,0.117,0.194 «Yılmaz»+sep« »@0.256,0.590,0.102,0.194
    p2 dir=null lang=null
      line: «Yapım»+sep« »@0.452,0.410,0.046,0.095 «Koordinatörü»+sep« »@0.523,0.410,0.092,0.095
    p3 dir=null lang=null
      line: «2.»+sep« »@0.720,0.403,0.011,0.100 «Ekip»+sep« »@0.747,0.400,0.032,0.095 «Görüntü»+sep« »@0.796,0.400,0.058,0.095 «Yönetmeni»+sep« »@0.865,0.400,0.074,0.095
    p4 dir=null lang=null
      line: «Tuğberk»+sep« »@0.771,0.589,0.127,0.184 «Süel»@0.878,0.587,0.066,0.179
- Lens format: png ✗ (3) 214KB 390ms; jpeg95 ✗ (3) 49KB 474ms; jpeg85 ✗ (3) 25KB 382ms; jpeg70 ✗ (3) 18KB 354ms; jpeg40 ✗ (3) 13KB 326ms;
- Lens letters alone ✓ «أبي» 2460×402
- Lens app ✓ shape ✓ «أبي»
    looks: الصورة «Yardımcı Yönetmen ⏎ Yapım Koordinatörü ⏎ 2. Ekip Görüntü Yönetmeni ⏎ Gökhan Yılm» | ×2 «Yardımcı Yönetmen ⏎ Yapım Koordinatörü ⏎ 2. Ekip Görüntü Yönetmeni ⏎ Gökhan Yılm» | الوسط «en ⏎ Yapım Koordinatörü ⏎ 2. Ek ⏎ maz Dan أبي ines ⏎ Tu» | الوسط ×2 «en ⏎ Yapım Koordinatörü ⏎ 2. Ek ⏎ maz Dan أبى ineş Tu» → ×2
    looks: الصورة «Yardımcı Yönetmen ⏎ Yapım Koordinatörü ⏎ 2. Ekip Görüntü Yönetmeni ⏎ Gökhan Yılm» | الحروف وحدها «Yardımcı Yönetmen ⏎ Koordinatörü ⏎ Y ⏎ Gökhan Yılmaz ⏎ ineş أبي ⏎ Süel» → متطابقتان

## 03_abi_over_credit_a150.jpg — box covers the middle of a credit name, credit alpha 150
truth: «أبي»

- Lens one look ✗ (1) shape ✗ «بي» «بي» strays 0
    full «Yardımcı Yönetmen ⏎ Gökhan Yılmaz ⏎ Yapım Koordinatörü ⏎ بي ⏎ 2. Ekip Görüntü Yönetmeni ⏎ Tuğberk Süel»
    lines Yardımcı Yönetmen[0.190,0.401,0.139,0.075 p0] Gökhan Yılmaz[0.191,0.584,0.233,0.139 p1] Yapım Koordinatörü[0.498,0.411,0.142,0.095 p2] بي[0.492,0.732,0.037,0.114 p3] 2. Ekip Görüntü Yönetmeni[0.810,0.410,0.189,0.095 p4] Tuğberk Süel[0.809,0.591,0.202,0.169 p5]
    words (Lens's own lines, word by word with its box)
    p0 dir=null lang=null
      line: «Yardımcı»+sep« »@0.153,0.403,0.066,0.090 «Yönetmen»+sep« »@0.224,0.403,0.072,0.090
    p1 dir=null lang=null
      line: «Gökhan»+sep« »@0.134,0.588,0.120,0.189 «Yılmaz»+sep« »@0.256,0.588,0.103,0.189
    p2 dir=null lang=null
      line: «Yapım»+sep« »@0.451,0.411,0.048,0.095 «Koordinatörü»+sep« »@0.522,0.411,0.093,0.095
    p3 dir=1 lang=null
      line: «بي»+sep« »@0.492,0.732,0.037,0.114
    p4 dir=null lang=null
      line: «2.»+sep« »@0.720,0.408,0.011,0.100 «Ekip»+sep« »@0.746,0.405,0.033,0.095 «Görüntü»+sep« »@0.795,0.405,0.057,0.095 «Yönetmeni»+sep« »@0.866,0.405,0.075,0.095
    p5 dir=null lang=null
      line: «Tuğberk»+sep« »@0.770,0.587,0.125,0.169 «Süel»@0.877,0.584,0.066,0.164
- Lens format: png ✗ (1) 218KB 536ms; jpeg95 ✗ (1) 42KB 376ms; jpeg85 ✗ (1) 20KB 310ms; jpeg70 ✗ (1) 14KB 379ms; jpeg40 ✗ (1) 10KB 339ms;
- Lens letters alone ✓ «أبي» 2460×402
- Lens app ✓ shape ✓ «أبي»
    looks: الصورة «Yardımcı Yönetmen ⏎ Yapım Koordinatörü ⏎ 2. Ekip Görüntü Yönetmeni ⏎ Gökhan Yılm» | ×2 «Yardımcı Yönetmen ⏎ Yapım Koordinatörü ⏎ 2. Ekip Görüntü Yönetmeni ⏎ Gökhan Yılm» | حول الترجمة «Yapım Koordinat ⏎ أبي ⏎ n» | شريط الترجمة «3:» → حول الترجمة
    looks: الصورة «Yapım Koordinat ⏎ أبي ⏎ n» | الحروف وحدها «Y dımcı Y ne ⏎ Ekip Güntü Yönetmeni ⏎ Gökh ⏎ أبي ⏎ erk Süel» → متطابقتان

## 04_two_lines.jpg — two lines
truth: «أجل، أنا بخير. ⏎ لا تقلق عليّ.»

- Lens one look ✓ shape ✗ «أجل، أنا بخير. ⏎ لا تقلق علي.» «أجل، أنا بخير. لا تقلق علي.» strays 0
    full «أجل، أنا بخير. ⏎ لا تقلق علي.»
    lines أجل، أنا بخير.[0.499,0.431,0.179,0.219 p0] لا تقلق علي.[0.500,0.743,0.173,0.179 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «أجل»@0.564,0.426,0.050,0.219 «،»+sep« »@0.532,0.430,0.006,0.214 «أنا»+sep« »@0.502,0.429,0.027,0.214 «بخير»@0.445,0.433,0.058,0.214 «.»+sep« »@0.412,0.440,0.005,0.214
      line: «لا»+sep« »@0.577,0.738,0.020,0.174 «تقلق»+sep« »@0.520,0.743,0.070,0.174 «علي»@0.448,0.743,0.062,0.174 «.»@0.418,0.749,0.007,0.174
- Lens format: png ✓ 144KB 462ms; jpeg95 ✓ 34KB 349ms; jpeg85 ✓ 16KB 334ms; jpeg70 ✓ 12KB 281ms; jpeg40 ✓ 9KB 267ms;
- Lens letters alone ✗ (1) «أجل، أنا بخبر. لا تقلق علي.» 2460×402
- Lens app ✓ shape ✗ «أجل، أنا بخير. ⏎ لا تقلق علي.» «أجل، أنا بخير. لا تقلق علي.»
    looks: الصورة «أجل، أنا بخير. ⏎ لا تقلق علي.» | الحروف وحدها «أجل، أنا بخبر. ⏎ لا تقلق عليّ.» → الصورة (الفرق في النقاط فقط)

## 05_long_line_credits.jpg — long line, short credits at the edges
truth: «لا أعرف ماذا سأفعل الآن، كل شيء تغيّر»

- Lens one look ✓ shape ✓ «لا أعرف ماذا سأفعل الآن، كل شيء تغير» strays 0
    full «Kurgu ⏎ Ali Kaya ⏎ لا أعرف ماذا سأفعل الآن، كل شيء تغيّر ⏎ Müzik ⏎ Can Ercan»
    lines Kurgu[0.119,0.412,0.048,0.095 p0] Ali Kaya[0.121,0.645,0.129,0.244 p1] لا أعرف ماذا سأفعل الآن، كل شيء تغيّر[0.498,0.654,0.541,0.254 p2] Müzik[0.876,0.403,0.049,0.070 p3] Can Ercan[0.878,0.656,0.160,0.244 p4]
    words (Lens's own lines, word by word with its box)
    p0 dir=null lang=null
      line: «Kurgu»+sep« »@0.119,0.403,0.048,0.114
    p1 dir=1 lang=null
      line: «Ali»+sep« »@0.077,0.645,0.041,0.244 «Kaya»+sep« »@0.147,0.645,0.076,0.244
    p2 dir=1 lang=null
      line: «لا»+sep« »@0.761,0.654,0.015,0.244 «أعرف»+sep« »@0.701,0.655,0.071,0.244 «ماذا»+sep« »@0.627,0.650,0.046,0.244 «سأفعل»+sep« »@0.542,0.650,0.091,0.244 «الآن»@0.459,0.650,0.050,0.244 «،»+sep« »@0.427,0.649,0.004,0.244 «كل»+sep« »@0.393,0.650,0.039,0.244 «شيء»+sep« »@0.327,0.645,0.066,0.244 «تغيّر»+sep« »@0.254,0.645,0.055,0.244
    p3 dir=null lang=null
      line: «Müzik»+sep« »@0.876,0.403,0.049,0.090
    p4 dir=1 lang=null
      line: «Can»+sep« »@0.828,0.655,0.060,0.244 «Ercan»@0.912,0.655,0.091,0.244
- Lens format: png ✓ 176KB 505ms; jpeg95 ✓ 44KB 346ms; jpeg85 ✓ 24KB 309ms; jpeg70 ✓ 18KB 316ms; jpeg40 ✓ 13KB 333ms;
- Lens letters alone ✗ (2) «لا أعرف ماذا سأفعل الآن، كل شيء نغبر» 2460×402
- Lens app ✓ shape ✓ «لا أعرف ماذا سأفعل الآن، كل شيء تغير»
    looks: الصورة «Kurgu ⏎ Müzik ⏎ Can Ercan ⏎ لا أعرف ماذا سأفعل الآن، كل شيء تغيّر ⏎ Ali Kaya» | الحروف وحدها «لا أعرف ماذا سأفعل الآن، كل شيء نغبّر ⏎ Al» → الصورة (عدد الأسطر مختلف)

## 06_short_words.jpg — short words, one credit
truth: «لا، لم يحدث شيء»

- Lens one look ✓ shape ✓ «لا، لم يحدث شيء» strays 0
    full «Styling ⏎ Aslı Çolak ⏎ لا، لم يحدث شيء»
    lines Styling[0.187,0.416,0.051,0.104 p0] Aslı Çolak[0.188,0.595,0.156,0.154 p1] لا، لم يحدث شيء[0.501,0.656,0.273,0.209 p2]
    words (Lens's own lines, word by word with its box)
    p0 dir=null lang=null
      line: «Styling»+sep« »@0.187,0.413,0.051,0.109
    p1 dir=null lang=null
      line: «Aslı»+sep« »@0.138,0.607,0.057,0.229 «Çolak»+sep« »@0.223,0.607,0.085,0.229
    p2 dir=1 lang=null
      line: «لا»@0.628,0.654,0.020,0.204 «،»+sep« »@0.607,0.654,0.007,0.204 «لم»+sep« »@0.571,0.654,0.035,0.204 «يحدث»+sep« »@0.497,0.654,0.082,0.204 «شيء»@0.402,0.657,0.076,0.209
- Lens format: png ✓ 164KB 466ms; jpeg95 ✓ 35KB 338ms; jpeg85 ✓ 16KB 327ms; jpeg70 ✓ 12KB 274ms; jpeg40 ✓ 9KB 294ms;
- Lens letters alone ✓ «لا، لم يحدث شيء» 2460×402
- Lens app ✓ shape ✓ «لا، لم يحدث شيء»
    looks: الصورة «Styling ⏎ لا، لم يحدث شيء ⏎ Aslı Çolak» | الحروف وحدها «Styling ⏎ لا، لم يحدث شيء ⏎ Aslı Çolak» → متطابقتان

## 07_short_0_a255.jpg — short word in a small box over a credit name, alpha 255
truth: «نعم»

- Lens one look ✓ shape ✓ «نعم» strays 0
    full «Sanat Yönetmeni ⏎ İsmail Durmaz ⏎ Görüntü Yönetmeni ⏎ Sel ⏎ نعم ⏎ dın ⏎ Kostüm Sorumlusu ⏎ Hilcen Can»
    lines Sanat Yönetmeni[0.191,0.401,0.115,0.075 p0] İsmail Durmaz[0.192,0.572,0.226,0.154 p1] Görüntü Yönetmeni[0.498,0.401,0.137,0.075 p2] Sel[0.437,0.582,0.051,0.119 p3] نعم[0.501,0.656,0.054,0.129 p4] dın[0.564,0.577,0.046,0.149 p5] Kostüm Sorumlusu[0.809,0.399,0.131,0.070 p6] Hilcen Can[0.811,0.580,0.170,0.139 p7]
    words (Lens's own lines, word by word with its box)
    p0 dir=null lang=null
      line: «Sanat»+sep« »@0.153,0.401,0.037,0.075 «Yönetmeni»+sep« »@0.212,0.401,0.074,0.075
    p1 dir=null lang=null
      line: «İsmail»+sep« »@0.126,0.576,0.095,0.154 «Durmaz»+sep« »@0.245,0.576,0.119,0.154
    p2 dir=null lang=null
      line: «Görüntü»+sep« »@0.459,0.393,0.059,0.080 «Yönetmeni»+sep« »@0.529,0.393,0.074,0.080
    p3 dir=null lang=null
      line: «Sel»+sep« »@0.437,0.580,0.051,0.124
    p4 dir=1 lang=null
      line: «نعم»+sep« »@0.501,0.656,0.054,0.129
    p5 dir=null lang=null
      line: «dın»+sep« »@0.564,0.577,0.046,0.149
    p6 dir=null lang=null
      line: «Kostüm»+sep« »@0.772,0.396,0.055,0.075 «Sorumlusu»+sep« »@0.839,0.396,0.072,0.075
    p7 dir=null lang=null
      line: «Hilcen»+sep« »@0.776,0.579,0.100,0.149 «Can»@0.867,0.581,0.057,0.144
- Lens format: png ✓ 194KB 497ms; jpeg95 ✓ 44KB 370ms; jpeg85 ✓ 22KB 344ms; jpeg70 ✓ 15KB 326ms; jpeg40 ✓ 11KB 356ms;
- Lens letters alone ✓ «نعم» 2460×402
- Lens app ✓ shape ✓ «نعم»
    looks: الصورة «Sanat Yönetmeni ⏎ Görüntü Yönetmeni ⏎ Kostüm Sorumlusu ⏎ İsmail Durmaz ⏎ Sel ⏎ d» | ×2 «Sanat Yönetmeni ⏎ Görüntü Yönetmeni ⏎ Kostüm Sorumlusu ⏎ İsmail Durmaz ⏎ Sel ⏎ d» | حول الترجمة «Görüntü Yönetmeni ⏎ نعم ⏎ el» | شريط الترجمة «Ismall urmaz ⏎ icen Can» → الصورة
    looks: الصورة «Sanat Yönetmeni ⏎ Görüntü Yönetmeni ⏎ Kostüm Sorumlusu ⏎ İsmail Durmaz ⏎ Sel ⏎ d» | الحروف وحدها «osttim Sorumlusu ⏎ In ⏎ Hilcen Can ⏎ نعم» → متطابقتان

## 07_short_0_a170.jpg — short word in a small box over a credit name, alpha 170
truth: «نعم»

- Lens one look ✓ shape ✓ «نعم» strays 0
    full «Sanat Yönetmeni ⏎ İsmail Durmaz ⏎ Fortintü Yönetmeni ⏎ Sel ⏎ نعم ⏎ dın ⏎ Kostüm Sorumlusu ⏎ Hilcen Can»
    lines Sanat Yönetmeni[0.191,0.401,0.115,0.075 p0] İsmail Durmaz[0.192,0.573,0.226,0.154 p1] Fortintü Yönetmeni[0.503,0.403,0.125,0.080 p2] Sel[0.438,0.582,0.054,0.119 p3] نعم[0.501,0.653,0.054,0.134 p4] dın[0.564,0.577,0.050,0.149 p5] Kostüm Sorumlusu[0.809,0.401,0.130,0.075 p6] Hilcen Can[0.810,0.580,0.170,0.139 p7]
    words (Lens's own lines, word by word with its box)
    p0 dir=null lang=null
      line: «Sanat»+sep« »@0.152,0.401,0.036,0.075 «Yönetmeni»+sep« »@0.211,0.401,0.076,0.075
    p1 dir=null lang=null
      line: «İsmail»+sep« »@0.126,0.576,0.095,0.154 «Durmaz»+sep« »@0.245,0.579,0.119,0.159
    p2 dir=null lang=null
      line: «Fortintü»+sep« »@0.463,0.398,0.046,0.080 «Yönetmeni»+sep« »@0.528,0.395,0.073,0.075
    p3 dir=null lang=null
      line: «Sel»+sep« »@0.438,0.577,0.054,0.119
    p4 dir=1 lang=null
      line: «نعم»+sep« »@0.501,0.653,0.054,0.134
    p5 dir=null lang=null
      line: «dın»+sep« »@0.564,0.577,0.050,0.149
    p6 dir=null lang=null
      line: «Kostüm»+sep« »@0.772,0.401,0.055,0.075 «Sorumlusu»+sep« »@0.839,0.401,0.071,0.075
    p7 dir=null lang=null
      line: «Hilcen»+sep« »@0.775,0.576,0.100,0.144 «Can»@0.867,0.581,0.057,0.144
- Lens format: png ✓ 194KB 470ms; jpeg95 ✓ 39KB 404ms; jpeg85 ✓ 18KB 361ms; jpeg70 ✓ 13KB 366ms; jpeg40 ✓ 9KB 326ms;
- Lens letters alone ✓ «نعم» 2460×402
- Lens app ✓ shape ✓ «نعم»
    looks: الصورة «Sanat Yönetmeni ⏎ runtü Yönetmeni ⏎ Kostüm Sorumlusu ⏎ İsmail Durmaz ⏎ Sel ⏎ dın» | ×2 «Sanat Yönetmeni ⏎ Görtintü Yönetmeni ⏎ Kostüm Sorumlusu ⏎ İsmail Durmaz ⏎ Hilcen» | حول الترجمة «tintu Yönetmeni ⏎ din ⏎ نعم ⏎ sel» | شريط الترجمة «Ismall Durmaz ⏎ Se ⏎ hin نعم ⏎ Hlicen Can» → الصورة
    looks: الصورة «Sanat Yönetmeni ⏎ runtü Yönetmeni ⏎ Kostüm Sorumlusu ⏎ İsmail Durmaz ⏎ Sel ⏎ dın» | الحروف وحدها «ostüm Sorumlusu ⏎ in ⏎ Hilcen Can ⏎ نعم» → متطابقتان

## 07_short_1_a255.jpg — short word in a small box over a credit name, alpha 255
truth: «أمي»

- Lens one look ✓ shape ✓ «أمي» strays 0
    full «Sanat Yönetmeni ⏎ İsmail Durmaz ⏎ Sanat Yönetmeni ⏎ İsma أمي maz ⏎ Kostüm Sorumlusu ⏎ Hilcen Can»
    lines Sanat Yönetmeni[0.191,0.401,0.114,0.075 p0] İsmail Durmaz[0.192,0.577,0.225,0.154 p1] Sanat Yönetmeni[0.499,0.401,0.115,0.075 p2] İsma أمي maz[0.500,0.646,0.225,0.284 p3] Kostüm Sorumlusu[0.809,0.398,0.131,0.070 p4] Hilcen Can[0.810,0.579,0.170,0.139 p5]
    words (Lens's own lines, word by word with its box)
    p0 dir=null lang=null
      line: «Sanat»+sep« »@0.152,0.396,0.036,0.075 «Yönetmeni»+sep« »@0.211,0.396,0.074,0.075
    p1 dir=null lang=null
      line: «İsmail»+sep« »@0.126,0.573,0.093,0.149 «Durmaz»+sep« »@0.246,0.573,0.118,0.149
    p2 dir=null lang=null
      line: «Sanat»+sep« »@0.460,0.396,0.037,0.075 «Yönetmeni»+sep« »@0.519,0.396,0.075,0.075
    p3 dir=null lang=null
      line: «İsma»+sep« »@0.423,0.637,0.072,0.289 «أمي»+sep« »@0.502,0.637,0.055,0.289 «maz»+sep« »@0.582,0.637,0.059,0.289
    p4 dir=null lang=null
      line: «Kostüm»+sep« »@0.772,0.396,0.055,0.075 «Sorumlusu»+sep« »@0.839,0.396,0.072,0.075
    p5 dir=null lang=null
      line: «Hilcen»+sep« »@0.775,0.581,0.100,0.144 «Can»@0.867,0.580,0.057,0.144
- Lens format: png ✓ 217KB 468ms; jpeg95 ✓ 46KB 395ms; jpeg85 ✓ 23KB 303ms; jpeg70 ✓ 16KB 326ms; jpeg40 ✓ 12KB 303ms;
- Lens letters alone ✓ «أمي» 2460×402
- Lens app ✓ shape ✓ «أمي»
    looks: الصورة «Sanat Yönetmeni ⏎ Sanat Yönetmeni ⏎ Kostüm Sorumlusu ⏎ İsmail Durmaz İsma أمي ma» | ×2 «Sanat Yönetmeni ⏎ Sanat Yönetmeni ⏎ Kostüm Sorumlusu ⏎ İsmail Durmaz İsmaأمى maz» | حول الترجمة «Sanat Yönetmeni ⏎ Z İsma ⏎ أمي ⏎ maz» | شريط الترجمة «İsmail Durmaz ⏎ maz ⏎ Hilcen Can» → الصورة
    looks: الصورة «Sanat Yönetmeni ⏎ Sanat Yönetmeni ⏎ Kostüm Sorumlusu ⏎ İsmail Durmaz İsma أمي ma» | الحروف وحدها «İs ⏎ Durmaz ⏎ أمي» → متطابقتان

## 07_short_1_a170.jpg — short word in a small box over a credit name, alpha 170
truth: «أمي»

- Lens one look ✗ (2) shape ✗ «ي» «ي» strays 0
    full «Sanat Yönetmeni ⏎ İsmail Durmaz ⏎ Sanat Yönetmeni ⏎ ـي ⏎ maz ⏎ Kostüm Sorumlusu ⏎ Hilcen Can»
    lines Sanat Yönetmeni[0.191,0.398,0.114,0.070 p0] İsmail Durmaz[0.192,0.572,0.227,0.164 p1] Sanat Yönetmeni[0.499,0.407,0.114,0.085 p2] ـي[0.490,0.731,0.029,0.104 p3] maz[0.581,0.597,0.064,0.100 p4] Kostüm Sorumlusu[0.808,0.399,0.132,0.070 p5] Hilcen Can[0.810,0.580,0.171,0.129 p6]
    words (Lens's own lines, word by word with its box)
    p0 dir=null lang=null
      line: «Sanat»+sep« »@0.152,0.401,0.037,0.075 «Yönetmeni»+sep« »@0.211,0.401,0.073,0.075
    p1 dir=null lang=null
      line: «İsmail»+sep« »@0.126,0.581,0.094,0.194 «Durmaz»+sep« »@0.246,0.581,0.120,0.194
    p2 dir=null lang=null
      line: «Sanat»+sep« »@0.461,0.401,0.037,0.085 «Yönetmeni»+sep« »@0.519,0.402,0.073,0.085
    p3 dir=1 lang=null
      line: «ـي»+sep« »@0.490,0.731,0.029,0.104
    p4 dir=null lang=null
      line: «maz»+sep« »@0.580,0.582,0.064,0.189
    p5 dir=null lang=null
      line: «Kostüm»+sep« »@0.771,0.401,0.058,0.095 «Sorumlusu»+sep« »@0.838,0.401,0.072,0.095
    p6 dir=null lang=null
      line: «Hilcen»+sep« »@0.775,0.584,0.102,0.179 «Can»@0.867,0.585,0.057,0.174
- Lens format: png ✗ (2) 217KB 453ms; jpeg95 ✗ (2) 41KB 354ms; jpeg85 ✗ (1) 19KB 354ms; jpeg70 ✗ (1) 14KB 322ms; jpeg40 ✗ (1) 10KB 280ms;
- Lens letters alone ✓ «أمي» 2460×402
- Lens app ✗ (1) shape ✗ «امي» «امي»
    looks: الصورة «Sanat Yönetmeni ⏎ Sanat Yönetmeni ⏎ Kostüm Sorumlusu ⏎ İsmail Durmaz ⏎ maz ⏎ Hil» | ×2 «Sanat Yönetmeni ⏎ Sanat Yönetmeni ⏎ Kostüm Sorumlusu ⏎ İsmail Durmaz ⏎ Hilcen Ca» | الوسط «Sanat Yönetmeni ⏎ maz ⏎ H ⏎ امي» | الوسط ×2 «Sanat Yönetmeni ⏎ maz ⏎ مي» → الوسط
    looks: الصورة «Sanat Yönetmeni ⏎ maz ⏎ H ⏎ امي» | الحروف وحدها «İs ⏎ Durmaz ⏎ أمي» → الصورة (عدد الأسطر مختلف)

## 07_short_2_a255.jpg — short word in a small box over a credit name, alpha 255
truth: «ماذا؟»

- Lens one look ✓ shape ✓ «ماذا؟» strays 0
    full «Sanat Yönetmeni ⏎ İsmail Durmaz ⏎ Kostüm ⏎ an ماذا؟ Hi ⏎ Kostüm Sorumlusu ⏎ Hilcen Can»
    lines Sanat Yönetmeni[0.191,0.401,0.115,0.075 p0] İsmail Durmaz[0.192,0.572,0.226,0.154 p1] Kostüm[0.498,0.398,0.056,0.070 p2] an ماذا؟ Hi[0.500,0.607,0.173,0.169 p3] Kostüm Sorumlusu[0.809,0.401,0.131,0.075 p4] Hilcen Can[0.811,0.579,0.169,0.139 p5]
    words (Lens's own lines, word by word with its box)
    p0 dir=null lang=null
      line: «Sanat»+sep« »@0.152,0.396,0.037,0.075 «Yönetmeni»+sep« »@0.211,0.396,0.073,0.075
    p1 dir=null lang=null
      line: «İsmail»+sep« »@0.126,0.573,0.095,0.159 «Durmaz»+sep« »@0.245,0.573,0.119,0.159
    p2 dir=null lang=null
      line: «Kostüm»+sep« »@0.498,0.398,0.056,0.070
    p3 dir=1 lang=null
      line: «an»+sep« »@0.567,0.607,0.037,0.169 «ماذا»@0.512,0.607,0.058,0.169 «؟»+sep« »@0.472,0.607,0.018,0.169 «Hi»+sep« »@0.431,0.607,0.037,0.169
    p4 dir=null lang=null
      line: «Kostüm»+sep« »@0.772,0.396,0.055,0.075 «Sorumlusu»+sep« »@0.839,0.396,0.072,0.075
    p5 dir=null lang=null
      line: «Hilcen»+sep« »@0.776,0.581,0.099,0.144 «Can»@0.867,0.580,0.056,0.144
- Lens format: png ✓ 195KB 471ms; jpeg95 ✓ 43KB 319ms; jpeg85 ✓ 22KB 336ms; jpeg70 ✓ 15KB 328ms; jpeg40 ✓ 11KB 307ms;
- Lens letters alone ✓ «ماذا؟» 2460×402
- Lens app ✓ shape ✓ «ماذا؟»
    looks: الصورة «Sanat Yönetmeni ⏎ Kostüm ⏎ Kostüm Sorumlusu ⏎ İsmail Durmaz ⏎ an ماذا؟ Hi ⏎ Hilc» | ×2 «Sanat Yönetmeni ⏎ Kostüm ⏎ Kostüm Sorumlusu ⏎ İsmail Durmaz ⏎ an ماذا؟ Hi ⏎ Hilc» | حول الترجمة «Kostüm ⏎ an ماذا؟ Hi» | شريط الترجمة «İsmail Durmaz ⏎ Hi ⏎ an ماذا؟ ⏎ Hilcen Can» → الصورة
    looks: الصورة «Sanat Yönetmeni ⏎ Kostüm ⏎ Kostüm Sorumlusu ⏎ İsmail Durmaz ⏎ an ماذا؟ Hi ⏎ Hilc» | الحروف وحدها «Sanat ⏎ osttim ⏎ Kosttim Sorumlusu ⏎ ilcen Can ⏎ in ماذا؟» → متطابقتان

## 07_short_2_a170.jpg — short word in a small box over a credit name, alpha 170
truth: «ماذا؟»

- Lens one look ✓ shape ✓ «ماذا؟» strays 0
    full «Sanat Yönetmeni ⏎ İsmail Durmaz ⏎ Kostüm ⏎ an ماذا؟ Hi ⏎ Kostüm Sorumlusu ⏎ Hilcen Can»
    lines Sanat Yönetmeni[0.191,0.401,0.115,0.075 p0] İsmail Durmaz[0.192,0.570,0.226,0.159 p1] Kostüm[0.499,0.401,0.058,0.065 p2] an ماذا؟ Hi[0.500,0.605,0.173,0.164 p3] Kostüm Sorumlusu[0.809,0.399,0.131,0.070 p4] Hilcen Can[0.811,0.580,0.168,0.139 p5]
    words (Lens's own lines, word by word with its box)
    p0 dir=null lang=null
      line: «Sanat»+sep« »@0.152,0.396,0.037,0.075 «Yönetmeni»+sep« »@0.211,0.396,0.073,0.075
    p1 dir=null lang=null
      line: «İsmail»+sep« »@0.126,0.568,0.095,0.149 «Durmaz»+sep« »@0.245,0.571,0.119,0.154
    p2 dir=null lang=null
      line: «Kostüm»+sep« »@0.499,0.401,0.058,0.065
    p3 dir=1 lang=null
      line: «an»+sep« »@0.568,0.605,0.036,0.164 «ماذا»@0.511,0.605,0.060,0.164 «؟»+sep« »@0.472,0.604,0.017,0.164 «Hi»+sep« »@0.433,0.605,0.039,0.164
    p4 dir=null lang=null
      line: «Kostüm»+sep« »@0.772,0.396,0.055,0.075 «Sorumlusu»+sep« »@0.839,0.396,0.072,0.075
    p5 dir=null lang=null
      line: «Hilcen»+sep« »@0.776,0.574,0.099,0.149 «Can»@0.867,0.573,0.056,0.149
- Lens format: png ✓ 193KB 425ms; jpeg95 ✓ 40KB 323ms; jpeg85 ✓ 19KB 320ms; jpeg70 ✓ 13KB 340ms; jpeg40 ✓ 10KB 274ms;
- Lens letters alone ✓ «ماذا؟» 2460×402
- Lens app ✓ shape ✓ «ماذا؟»
    looks: الصورة «Sanat Yönetmeni ⏎ Kostüm ⏎ Kostüm Sorumlusu ⏎ İsmail Durmaz ⏎ an ماذا؟ Hi ⏎ Hilc» | ×2 «Sanat Yönetmeni ⏎ Kostüm ⏎ Kostüm Sorumlusu ⏎ İsmail Durmaz ⏎ an ماذا؟ Hi ⏎ Hilc» | حول الترجمة «Kostüm ⏎ an ماذا؟ Hi» | شريط الترجمة «İsmail Durmaz ⏎ Hi ⏎ an ماذا؟ ⏎ Hilcen Can» → الصورة
    looks: الصورة «Sanat Yönetmeni ⏎ Kostüm ⏎ Kostüm Sorumlusu ⏎ İsmail Durmaz ⏎ an ماذا؟ Hi ⏎ Hilc» | الحروف وحدها «Sanat ⏎ osttim ⏎ Kostüm Sorumlusu ⏎ ilcen Can ⏎ ماذا؟» → متطابقتان

## 07_short_3_a255.jpg — short word in a small box over a credit name, alpha 255
truth: «حسنًا»

- Lens one look ✗ (4) shape ✗ «» «» strays 0
    full «Sanat Yönetmeni ⏎ İsmail Durmaz ⏎ Yapımcı ⏎ Ketay ⏎ Kostüm Sorumlusu ⏎ Hilcen Can»
    lines Sanat Yönetmeni[0.191,0.398,0.115,0.070 p0] İsmail Durmaz[0.192,0.570,0.226,0.159 p1] Yapımcı[0.497,0.410,0.061,0.095 p2] Ketay[0.502,0.604,0.198,0.159 p3] Kostüm Sorumlusu[0.809,0.399,0.130,0.070 p4] Hilcen Can[0.811,0.580,0.170,0.139 p5]
    words (Lens's own lines, word by word with its box)
    p0 dir=null lang=null
      line: «Sanat»+sep« »@0.152,0.403,0.037,0.090 «Yönetmeni»+sep« »@0.211,0.403,0.074,0.090
    p1 dir=null lang=null
      line: «İsmail»+sep« »@0.126,0.581,0.095,0.204 «Durmaz»+sep« »@0.246,0.584,0.118,0.209
    p2 dir=null lang=null
      line: «Yapımcı»+sep« »@0.497,0.401,0.061,0.104
    p3 dir=null lang=null
      line: «Ketay»+sep« »@0.502,0.584,0.198,0.209
    p4 dir=null lang=null
      line: «Kostüm»+sep« »@0.772,0.398,0.055,0.090 «Sorumlusu»+sep« »@0.839,0.398,0.071,0.090
    p5 dir=null lang=null
      line: «Hilcen»+sep« »@0.776,0.581,0.099,0.204 «Can»@0.867,0.580,0.057,0.204
- Lens format: png ✗ (4) 189KB 564ms; jpeg95 ✗ (4) 42KB 286ms; jpeg85 ✗ (4) 20KB 300ms; jpeg70 ✗ (4) 14KB 295ms; jpeg40 ✗ (4) 10KB 355ms;
- Lens letters alone ✗ (4) «» 2460×402
- Lens app ✓ shape ✓ «حسنا»
    looks: الصورة «Sanat Yönetmeni ⏎ Yapımcı ⏎ Kostüm Sorumlusu ⏎ İsmail Durmaz ⏎ Ketay ⏎ Hilcen Ca» | ×2 «Sanat Yönetmeni ⏎ Yapımcı ⏎ Kostüm Sorumlusu ⏎ İsmail Durmaz ⏎ Ker ⏎ tay حسنًا ⏎» | الوسط «Yapımcı ⏎ maz ⏎ Kei ⏎ tay ⏎ H» | الوسط ×2 «Yapımcı ⏎ tay ⏎ حسنًا ⏎ Ker ⏎ maz» → ×2
    looks: الصورة «Sanat Yönetmeni ⏎ Yapımcı ⏎ Kostüm Sorumlusu ⏎ İsmail Durmaz ⏎ Ker ⏎ tay حسنًا ⏎» | الحروف وحدها «Yapımcı ⏎ Ketay» → الصورة (لا عربية في الحروف وحدها)

## 07_short_3_a170.jpg — short word in a small box over a credit name, alpha 170
truth: «حسنًا»

- Lens one look ✗ (4) shape ✗ «» «» strays 0
    full «Sanat Yönetmeni ⏎ İsmail Durmaz ⏎ Yapımcı ⏎ Ketay ⏎ Hilcen Can»
    lines Sanat Yönetmeni[0.191,0.403,0.115,0.070 p0] İsmail Durmaz[0.192,0.568,0.225,0.154 p1] Yapımcı[0.498,0.408,0.062,0.090 p2] Ketay[0.501,0.604,0.199,0.159 p3] Hilcen Can[0.809,0.583,0.174,0.109 p4]
    words (Lens's own lines, word by word with its box)
    p0 dir=null lang=null
      line: «Sanat»+sep« »@0.152,0.403,0.037,0.090 «Yönetmeni»+sep« »@0.211,0.403,0.074,0.090
    p1 dir=null lang=null
      line: «İsmail»+sep« »@0.126,0.579,0.093,0.199 «Durmaz»+sep« »@0.245,0.584,0.119,0.199
    p2 dir=null lang=null
      line: «Yapımcı»+sep« »@0.498,0.401,0.062,0.104
    p3 dir=null lang=null
      line: «Ketay»+sep« »@0.501,0.584,0.199,0.209
    p4 dir=null lang=null
      line: «Hilcen»+sep« »@0.774,0.587,0.105,0.149 «Can»@0.867,0.587,0.059,0.149
- Lens format: png ✗ (4) 186KB 369ms; jpeg95 ✗ (4) 37KB 305ms; jpeg85 ✗ (4) 16KB 304ms; jpeg70 ✗ (4) 12KB 287ms; jpeg40 ✗ (4) 8KB 266ms;
- Lens letters alone ✗ (4) «» 2460×402
- Lens app ✗ (4) shape ✗ «» «»
    looks: الصورة «Sanat Yönetmeni ⏎ Yapımcı ⏎ İsmail Durmaz ⏎ Ketay ⏎ Hilcen Can» | ×2 «Sanat Yönetmeni ⏎ Yapımcı ⏎ İsmail Durmaz ⏎ Ketay ⏎ Hilcen Can» | الوسط «Yapımcı ⏎ maz ⏎ Ketay ⏎ H» | الوسط ×2 «Yapımcı ⏎ maz ⏎ H» → لا ترجمة
    looks: الصورة «» | الحروف وحدها «Yapıncı ⏎ Ketay» → الصورة (لا عربية في الحروف وحدها)

## 07_short_4_a255.jpg — short word in a small box over a credit name, alpha 255
truth: «لماذا؟»

- Lens one look ✓ shape ✓ «لماذا؟» strays 0
    full «Sanat Yönetmeni ⏎ İsmail Durmaz ⏎ Senaryo ⏎ E ⏎ لماذا؟ ⏎ Kostüm Sorumlusu ⏎ Hilcen Can»
    lines Sanat Yönetmeni[0.191,0.401,0.115,0.075 p0] İsmail Durmaz[0.192,0.577,0.225,0.154 p1] Senaryo[0.499,0.409,0.056,0.080 p2] E[0.425,0.610,0.023,0.164 p3] لماذا؟[0.502,0.610,0.093,0.164 p4] Kostüm Sorumlusu[0.809,0.401,0.130,0.075 p5] Hilcen Can[0.811,0.579,0.168,0.139 p6]
    words (Lens's own lines, word by word with its box)
    p0 dir=null lang=null
      line: «Sanat»+sep« »@0.152,0.401,0.037,0.075 «Yönetmeni»+sep« »@0.211,0.401,0.075,0.075
    p1 dir=null lang=null
      line: «İsmail»+sep« »@0.127,0.576,0.094,0.154 «Durmaz»+sep« »@0.246,0.576,0.118,0.154
    p2 dir=null lang=null
      line: «Senaryo»+sep« »@0.499,0.404,0.056,0.080
    p3 dir=1 lang=null
      line: «E»+sep« »@0.425,0.610,0.023,0.164
    p4 dir=1 lang=null
      line: «لماذا»@0.511,0.610,0.075,0.164 «؟»+sep« »@0.465,0.610,0.019,0.164
    p5 dir=null lang=null
      line: «Kostüm»+sep« »@0.772,0.401,0.055,0.075 «Sorumlusu»+sep« »@0.839,0.401,0.071,0.075
    p6 dir=null lang=null
      line: «Hilcen»+sep« »@0.776,0.578,0.098,0.139 «Can»@0.867,0.578,0.056,0.139
- Lens format: png ✓ 186KB 432ms; jpeg95 ✓ 42KB 342ms; jpeg85 ✓ 21KB 332ms; jpeg70 ✓ 15KB 314ms; jpeg40 ✓ 11KB 283ms;
- Lens letters alone ✓ «لماذا؟» 2460×402
- Lens app ✓ shape ✓ «لماذا؟»
    looks: الصورة «Sanat Yönetmeni ⏎ Senaryo ⏎ Kostüm Sorumlusu ⏎ İsmail Durmaz ⏎ E ⏎ لماذا؟ ⏎ Hilc» | الحروف وحدها «Kostüm Sorumlusu ⏎ İsmail Durmaz ⏎ لماذا؟ ⏎ ilcen Can» → متطابقتان

## 07_short_4_a170.jpg — short word in a small box over a credit name, alpha 170
truth: «لماذا؟»

- Lens one look ✓ shape ✓ «لماذا؟» strays 2
    full «Sanat Yönetmeni ⏎ İsmail Durmaz ⏎ - ⏎ لماذا ؟ ⏎ و ⏎ Kostüm Sorumlusu ⏎ Hilcen Can»
    lines Sanat Yönetmeni[0.191,0.398,0.115,0.070 p0] İsmail Durmaz[0.192,0.573,0.227,0.164 p1] -[0.426,0.609,0.035,0.154 p2] لماذا ؟[0.502,0.609,0.094,0.154 p3] و[0.573,0.609,0.024,0.154 p4] Kostüm Sorumlusu[0.809,0.401,0.131,0.075 p5] Hilcen Can[0.811,0.580,0.168,0.139 p6]
    words (Lens's own lines, word by word with its box)
    p0 dir=null lang=null
      line: «Sanat»+sep« »@0.152,0.398,0.038,0.070 «Yönetmeni»+sep« »@0.211,0.398,0.074,0.070
    p1 dir=null lang=null
      line: «İsmail»+sep« »@0.126,0.573,0.094,0.169 «Durmaz»+sep« »@0.246,0.576,0.120,0.174
    p2 dir=1 lang=null
      line: «-»@0.426,0.609,0.035,0.154
    p3 dir=1 lang=null
      line: «لماذا»+sep« »@0.512,0.609,0.076,0.154 «؟»+sep« »@0.465,0.609,0.019,0.154
    p4 dir=1 lang=null
      line: «و»+sep« »@0.573,0.609,0.024,0.154
    p5 dir=null lang=null
      line: «Kostüm»+sep« »@0.772,0.393,0.055,0.080 «Sorumlusu»+sep« »@0.839,0.393,0.072,0.080
    p6 dir=null lang=null
      line: «Hilcen»+sep« »@0.776,0.569,0.098,0.159 «Can»@0.867,0.568,0.056,0.159
- Lens format: png ✓ 187KB 398ms; jpeg95 ✓ 39KB 323ms; jpeg85 ✓ 18KB 370ms; jpeg70 ✓ 13KB 344ms; jpeg40 ✓ 10KB 359ms;
- Lens letters alone ✓ «لماذا؟» 2460×402
- Lens app ✓ shape ✓ «لماذا؟»
    looks: الصورة «Sanat Yönetmeni ⏎ Kostüm Sorumlusu ⏎ İsmail Durmaz ⏎ لماذا ؟ ⏎ Hilcen Can» | ×2 «Sanat Yönetmeni ⏎ Kostüm Sorumlusu ⏎ İsmail Durmaz ⏎ لماذا ؟ ⏎ Hilcen Can» | حول الترجمة «لماذا ؟» | شريط الترجمة «İsmail Durmaz ⏎ لماذا ؟ ⏎ Hilcen Can» → الصورة
    looks: الصورة «Sanat Yönetmeni ⏎ Kostüm Sorumlusu ⏎ İsmail Durmaz ⏎ لماذا ؟ ⏎ Hilcen Can» | الحروف وحدها «Kostum Sorumlusu ⏎ İsmail Durmaz ⏎ لماذا؟ ⏎ ilcen Can» → متطابقتان

## 08_dialogue_dashes.jpg — outlined white text, the shape (lines, dashes, punctuation) must be kept
truth: «- هوليا ⏎ - ابتعدي يا جوليزار»

- Lens one look ✓ shape ✓ «هوليا ابتعدي يا جوليزار» strays 0
    full «- هوليا ⏎ - ابتعدي يا جوليزار»
    lines - هوليا[0.501,0.420,0.116,0.196 p0] - ابتعدي يا جوليزار[0.500,0.702,0.332,0.213 p1]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «-»+sep« »@0.551,0.420,0.017,0.196 «هوليا»+sep« »@0.488,0.420,0.089,0.196
    p1 dir=1 lang=null
      line: «-»+sep« »@0.657,0.702,0.019,0.213 «ابتعدي»+sep« »@0.577,0.702,0.110,0.213 «يا»+sep« »@0.496,0.702,0.024,0.213 «جوليزار»@0.400,0.702,0.133,0.213
- Lens format: png ✓ 181KB 444ms; jpeg95 ✓ 35KB 354ms; jpeg85 ✓ 21KB 313ms; jpeg70 ✓ 15KB 302ms; jpeg40 ✓ 12KB 273ms;
- Lens letters alone ✓ «هوليا ابتعدي يا جوليزار» 2460×460
- Lens app ✓ shape ✓ «هوليا ابتعدي يا جوليزار»
    looks: الصورة «- هوليا ⏎ - ابتعدي يا جوليزار» | الحروف وحدها «- هوليا ⏎ - ابتعدي يا جوليزار» → متطابقتان

## 09_two_lines_period.jpg — outlined white text, the shape (lines, dashes, punctuation) must be kept
truth: «هوليا. ساعدوني ⏎ ماذا حدث؟»

- Lens one look ✓ shape ✓ «هوليا. ساعدوني ماذا حدث؟» strays 0
    full «هوليا. ساعدوني ⏎ ماذا حدث؟»
    lines هوليا. ساعدوني[0.499,0.406,0.282,0.213 p0] ماذا حدث؟[0.500,0.671,0.180,0.170 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «هوليا»@0.596,0.403,0.087,0.209 «.»+sep« »@0.545,0.406,0.010,0.204 «ساعدوني»+sep« »@0.440,0.408,0.163,0.213
      line: «ماذا»+sep« »@0.556,0.669,0.067,0.165 «حدث»@0.467,0.669,0.085,0.165 «؟»@0.420,0.674,0.020,0.165
- Lens format: png ✓ 215KB 434ms; jpeg95 ✓ 39KB 337ms; jpeg85 ✓ 23KB 304ms; jpeg70 ✓ 17KB 319ms; jpeg40 ✓ 12KB 307ms;
- Lens letters alone ✓ «هوليا. ساعدوني ماذا حدث؟» 2460×460
- Lens app ✓ shape ✓ «هوليا. ساعدوني ماذا حدث؟»
    looks: الصورة «هوليا. ساعدوني ⏎ ماذا حدث؟» | الحروف وحدها «هوليا. ساعدوني ⏎ ماذا حدث؟» → متطابقتان

## 10_dash_one_line.jpg — outlined white text, the shape (lines, dashes, punctuation) must be kept
truth: «- لا أعرف»

- Lens one look ✓ shape ✓ «لا أعرف» strays 0
    full «- لا أعرف»
    lines - لا أعرف[0.499,0.535,0.169,0.243 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «-»+sep« »@0.575,0.534,0.015,0.235 «لا»+sep« »@0.543,0.534,0.025,0.235 «أعرف»@0.465,0.537,0.102,0.243
- Lens format: png ✓ 214KB 404ms; jpeg95 ✓ 31KB 290ms; jpeg85 ✓ 18KB 393ms; jpeg70 ✓ 13KB 343ms; jpeg40 ✓ 10KB 316ms;
- Lens letters alone ✓ «لا أعرف» 2460×460
- Lens app ✓ shape ✓ «لا أعرف»
    looks: الصورة «- لا أعرف» | الحروف وحدها «- لا أعرف» → متطابقتان

## 11_ellipsis.jpg — outlined white text, the shape (lines, dashes, punctuation) must be kept
truth: «انتظر... لا تذهب!»

- Lens one look ✓ shape ✓ «انتظر... لا تذهب!» strays 0
    full «انتظر... لا تذهب!»
    lines انتظر... لا تذهب![0.501,0.558,0.294,0.222 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «انتظر»@0.595,0.556,0.107,0.217 «...»+sep« »@0.539,0.556,0.050,0.217 «لا»+sep« »@0.487,0.556,0.024,0.217 «تذهب»@0.411,0.556,0.100,0.217 «!»@0.359,0.561,0.010,0.217
- Lens format: png ✓ 166KB 430ms; jpeg95 ✓ 31KB 341ms; jpeg85 ✓ 18KB 502ms; jpeg70 ✓ 14KB 343ms; jpeg40 ✓ 10KB 316ms;
- Lens letters alone ✓ «انتظر... لا تذهب!» 2460×460
- Lens app ✓ shape ✓ «انتظر... لا تذهب!»
    looks: الصورة «انتظر... لا تذهب!» | الحروف وحدها «انتظر... لا تذهب!» → متطابقتان

## 12_dialogue_question.jpg — outlined white text, the shape (lines, dashes, punctuation) must be kept
truth: «- هل أنت بخير؟ ⏎ - نعم، أنا بخير»

- Lens one look ✓ shape ✓ «هل أنت بخير؟ نعم، أنا بخير» strays 0
    full «- هل أنت بخير؟ ⏎ - نعم، أنا بخير»
    lines - هل أنت بخير؟[0.500,0.396,0.268,0.239 p0] - نعم، أنا بخير[0.497,0.679,0.248,0.257 p1]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «-»+sep« »@0.627,0.396,0.014,0.235 «هل»+sep« »@0.576,0.395,0.059,0.235 «أنت»+sep« »@0.504,0.395,0.063,0.235 «بخير»@0.420,0.395,0.078,0.235 «؟»+sep« »@0.375,0.400,0.019,0.235
    p1 dir=1 lang=null
      line: «-»+sep« »@0.613,0.678,0.015,0.252 «نعم»@0.561,0.678,0.059,0.252 «،»+sep« »@0.525,0.678,0.009,0.252 «أنا»+sep« »@0.487,0.678,0.035,0.252 «بخير»@0.413,0.680,0.079,0.257
- Lens format: png ✓ 196KB 455ms; jpeg95 ✓ 36KB 350ms; jpeg85 ✓ 21KB 316ms; jpeg70 ✓ 16KB 329ms; jpeg40 ✓ 12KB 355ms;
- Lens letters alone ✓ «هل أنت بخير؟ نعم، أنا بخير» 2460×460
- Lens app ✓ shape ✓ «هل أنت بخير؟ نعم، أنا بخير»
    looks: الصورة «- هل أنت بخير؟ ⏎ - نعم، أنا بخير» | الحروف وحدها «- هل أنت بخير؟ ⏎ - نعم، أنا بخير» → متطابقتان

## 13_dialogue_box.jpg — two-line subtitle in the box, second line wider
truth: «- هوليا ⏎ - ابتعدي يا جوليزار»

- Lens one look ✓ shape ✗ «هوليا ⏎ - ابتعدي يا جوليزار» «هوليا ابتعدي يا جوليزار» strays 0
    full «هوليا ⏎ - ابتعدي يا جوليزار»
    lines هوليا[0.491,0.530,0.069,0.154 p0] - ابتعدي يا جوليزار[0.497,0.775,0.251,0.179 p1]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «هوليا»+sep« »@0.491,0.530,0.069,0.154
    p1 dir=1 lang=null
      line: «-»+sep« »@0.619,0.774,0.008,0.174 «ابتعدي»+sep« »@0.560,0.773,0.081,0.174 «يا»+sep« »@0.496,0.774,0.015,0.174 «جوليزار»@0.422,0.776,0.102,0.179
- Lens format: png ✓ 144KB 360ms; jpeg95 ✓ 33KB 328ms; jpeg85 ✓ 16KB 375ms; jpeg70 ✓ 11KB 276ms; jpeg40 ✓ 9KB 254ms;
- Lens letters alone ✗ (3) «هولبا ابتعدي با جولبزار» 2460×402
- Lens app ✓ shape ✓ «هوليا ابتعدي يا جوليزار»
    looks: الصورة «هوليا ⏎ - ابتعدي يا جوليزار» | ×2 «- هوليا ⏎ - ابتعدي يا جوليزار» | حول الترجمة «- هوليا ⏎ - ابتعدي يا جوليزار» | شريط الترجمة «- هوليا ⏎ - ابتعدي يا جوليزار» → الصورة + شرطة حوار من قراءة أخرى «- هوليا ⏎ - ابتعدي يا جوليزار»
    looks: الصورة «- هوليا ⏎ - ابتعدي يا جوليزار» | الحروف وحدها «- هولبا ⏎ - ابتعدي با جولبزار» → الصورة (الفرق في النقاط فقط)

## 14_dialogue_box_credits.jpg — two-line subtitle in the box, second line wider, credits on its rows
truth: «- هوليا ⏎ - ابتعدي يا جوليزار»

- Lens one look ✓ shape ✗ «هوليا ⏎ - ابتعدي يا جوليزار» «هوليا ابتعدي يا جوليزار» strays 0
    full «Görüntü Yönetmeni ⏎ Selin Aydın ⏎ هوليا ⏎ - ابتعدي يا جوليزار ⏎ Kurgu ⏎ Ali Kaya»
    lines Görüntü Yönetmeni[0.140,0.402,0.136,0.075 p0] Selin Aydın[0.142,0.599,0.171,0.169 p1] هوليا[0.491,0.530,0.069,0.154 p2] - ابتعدي يا جوليزار[0.498,0.770,0.250,0.179 p3] Kurgu[0.860,0.412,0.048,0.095 p4] Ali Kaya[0.859,0.594,0.128,0.154 p5]
    words (Lens's own lines, word by word with its box)
    p0 dir=null lang=null
      line: «Görüntü»+sep« »@0.102,0.399,0.059,0.090 «Yönetmeni»+sep« »@0.171,0.399,0.074,0.090
    p1 dir=null lang=null
      line: «Selin»+sep« »@0.095,0.593,0.076,0.169 «Aydın»+sep« »@0.186,0.593,0.084,0.169
    p2 dir=1 lang=null
      line: «هوليا»+sep« »@0.491,0.530,0.069,0.154
    p3 dir=1 lang=null
      line: «-»+sep« »@0.618,0.769,0.009,0.174 «ابتعدي»+sep« »@0.560,0.768,0.083,0.174 «يا»+sep« »@0.496,0.769,0.017,0.174 «جوليزار»+sep« »@0.424,0.771,0.102,0.179
    p4 dir=null lang=null
      line: «Kurgu»+sep« »@0.860,0.407,0.048,0.095
    p5 dir=null lang=null
      line: «Ali»+sep« »@0.817,0.594,0.043,0.159 «Kaya»@0.887,0.600,0.073,0.159
- Lens format: png ✓ 186KB 459ms; jpeg95 ✓ 44KB 348ms; jpeg85 ✓ 23KB 349ms; jpeg70 ✓ 17KB 356ms; jpeg40 ✓ 12KB 330ms;
- Lens letters alone ✗ (3) «هولبا ابتعدي با جولبزار» 2460×402
- Lens app ✓ shape ✓ «هوليا ابتعدي يا جوليزار»
    looks: الصورة «Görüntü Yönetmeni ⏎ Kurgu ⏎ Selin Aydın ⏎ هوليا ⏎ Ali Kaya ⏎ - ابتعدي يا جوليزار» | ×2 «Görüntü Yönetmeni ⏎ Kurgu ⏎ Selin Aydın ⏎ - هوليا ⏎ Ali Kaya ⏎ - ابتعدي يا جوليز» | حول الترجمة «- هوليا ⏎ - ابتعدي يا جوليزار» | شريط الترجمة «Görüntü Yönetmeni ⏎ Kurgu ⏎ Selin Aydın ⏎ - هوليا ⏎ Ali Kaya ⏎ - ابتعدي يا جوليز» → الصورة + شرطة حوار من قراءة أخرى «Görüntü Yönetmeni ⏎ Kurgu ⏎ Selin Aydın ⏎ - هوليا ⏎ Ali Kaya ⏎ - ابتعدي يا جوليز»
    looks: الصورة «Görüntü Yönetmeni ⏎ Kurgu ⏎ Selin Aydın ⏎ - هوليا ⏎ Ali Kaya ⏎ - ابتعدي يا جوليز» | الحروف وحدها «Ali ⏎ - هولبا ⏎ - ابتعدي با جولبزار» → الصورة (عدد الأسطر مختلف)

## 15_dialogue_box_thin_credits.jpg — two-line subtitle in the box, second line wider, credits on its rows
truth: «- هوليا ⏎ - ابتعدي يا جوليزار»

- Lens one look ✓ shape ✗ «هوليا ⏎ - ابتعدي يا جوليزار» «هوليا ابتعدي يا جوليزار» strays 0
    full «Görüntü Yönetmeni ⏎ Selin Aydın ⏎ هوليا ⏎ - ابتعدي يا جوليزار ⏎ Kurgu ⏎ Ali Kaya»
    lines Görüntü Yönetmeni[0.140,0.401,0.136,0.075 p0] Selin Aydın[0.143,0.596,0.172,0.164 p1] هوليا[0.492,0.550,0.050,0.144 p2] - ابتعدي يا جوليزار[0.498,0.785,0.193,0.169 p3] Kurgu[0.859,0.419,0.047,0.090 p4] Ali Kaya[0.860,0.594,0.127,0.154 p5]
    words (Lens's own lines, word by word with its box)
    p0 dir=null lang=null
      line: «Görüntü»+sep« »@0.102,0.403,0.059,0.090 «Yönetmeni»+sep« »@0.171,0.403,0.074,0.090
    p1 dir=null lang=null
      line: «Selin»+sep« »@0.095,0.595,0.076,0.164 «Aydın»+sep« »@0.186,0.595,0.085,0.164
    p2 dir=1 lang=null
      line: «هوليا»+sep« »@0.492,0.550,0.050,0.144
    p3 dir=1 lang=null
      line: «-»+sep« »@0.589,0.784,0.010,0.164 «ابتعدي»+sep« »@0.544,0.783,0.066,0.164 «يا»+sep« »@0.497,0.784,0.011,0.164 «جوليزار»+sep« »@0.441,0.786,0.080,0.169
    p4 dir=null lang=null
      line: «Kurgu»+sep« »@0.859,0.412,0.047,0.095
    p5 dir=null lang=null
      line: «Ali»+sep« »@0.818,0.591,0.042,0.164 «Kaya»@0.887,0.592,0.072,0.164
- Lens format: png ✓ 184KB 429ms; jpeg95 ✓ 42KB 326ms; jpeg85 ✓ 21KB 321ms; jpeg70 ✓ 15KB 306ms; jpeg40 ✓ 11KB 351ms;
- Lens letters alone ✗ (7) «هولنا استبعدی با جولبزاز» 2460×402
- Lens app ✓ shape ✓ «هوليا ابتعدي يا جوليزار»
    looks: الصورة «Görüntü Yönetmeni ⏎ Kurgu ⏎ Selin Aydın ⏎ هوليا ⏎ Ali Kaya ⏎ - ابتعدي يا جوليزار» | ×2 «Görüntü Yönetmeni ⏎ Kurgu ⏎ Selin Aydın ⏎ - هوليا ⏎ Ali Kaya ⏎ - ابتعدي يا جوليز» | حول الترجمة «- هوليا ⏎ - ابتعدي يا جوليزار» | شريط الترجمة «Goruntu Yonetmeni ⏎ Kurgu ⏎ Selin Aydın ⏎ - هوليا ⏎ Ali Kaya ⏎ - ابتعدي يا جوليز» → الصورة + شرطة حوار من قراءة أخرى «Görüntü Yönetmeni ⏎ Kurgu ⏎ Selin Aydın ⏎ - هوليا ⏎ Ali Kaya ⏎ - ابتعدي يا جوليز»
    looks: الصورة «Görüntü Yönetmeni ⏎ Kurgu ⏎ Selin Aydın ⏎ - هوليا ⏎ Ali Kaya ⏎ - ابتعدي يا جوليز» | الحروف وحدها «Görüntü Yönetmeni ⏎ - هولنا ⏎ Selin Aydın ⏎ - استبعدي با جولبزاز» → الصورة (عدد الأسطر مختلف)

## 16_dialogue_box_long2_credits.jpg — two-line subtitle in the box, second line wider, credits on its rows
truth: «- ماذا؟ ⏎ - لا شيء، عودي إلى البيت الآن»

- Lens one look ✓ shape ✓ «ماذا؟ لا شيء، عودي إلى البيت الآن» strays 0
    full «Görüntü Yönetmeni ⏎ Selin Aydın ⏎ - ماذا؟ ⏎ - لا شيء، عودي إلى البيت الآن ⏎ Kurgu ⏎ Ali Kaya»
    lines Görüntü Yönetmeni[0.140,0.402,0.136,0.075 p0] Selin Aydın[0.143,0.597,0.172,0.164 p1] - ماذا؟[0.500,0.475,0.089,0.134 p2] - لا شيء، عودي إلى البيت الآن[0.500,0.752,0.415,0.194 p3] Kurgu[0.860,0.414,0.048,0.090 p4] Ali Kaya[0.860,0.600,0.127,0.164 p5]
    words (Lens's own lines, word by word with its box)
    p0 dir=null lang=null
      line: «Görüntü»+sep« »@0.102,0.404,0.059,0.090 «Yönetmeni»+sep« »@0.171,0.404,0.074,0.090
    p1 dir=null lang=null
      line: «Selin»+sep« »@0.095,0.596,0.076,0.164 «Aydın»+sep« »@0.186,0.596,0.085,0.164
    p2 dir=1 lang=null
      line: «-»+sep« »@0.539,0.475,0.011,0.134 «ماذا»@0.498,0.475,0.050,0.134 «؟»+sep« »@0.463,0.475,0.015,0.134
    p3 dir=1 lang=null
      line: «-»+sep« »@0.704,0.751,0.007,0.189 «لا»+sep« »@0.678,0.751,0.015,0.189 «شيء»@0.622,0.751,0.066,0.189 «،»+sep« »@0.583,0.751,0.006,0.189 «عودي»+sep« »@0.530,0.751,0.070,0.189 «إلى»+sep« »@0.458,0.751,0.047,0.189 «البيت»+sep« »@0.389,0.751,0.067,0.189 «الآن»+sep« »@0.317,0.753,0.048,0.194
    p4 dir=null lang=null
      line: «Kurgu»+sep« »@0.860,0.406,0.048,0.095
    p5 dir=null lang=null
      line: «Ali»+sep« »@0.817,0.595,0.041,0.164 «Kaya»@0.887,0.595,0.072,0.164
- Lens format: png ✓ 166KB 416ms; jpeg95 ✓ 44KB 346ms; jpeg85 ✓ 24KB 337ms; jpeg70 ✓ 18KB 350ms; jpeg40 ✓ 13KB 330ms;
- Lens letters alone ✓ «ماذا؟ لا شيء، عودي إلى البيت الآن» 2460×402
- Lens app ✓ shape ✓ «ماذا؟ لا شيء، عودي إلى البيت الآن»
    looks: الصورة «Görüntü Yönetmeni ⏎ - ماذا؟ ⏎ Kurgu ⏎ Selin Aydın ⏎ Ali Kaya ⏎ - لا شيء، عودي إل» | الحروف وحدها «Görüntü Yönetmeni ⏎ - ماذا؟ ⏎ Selin Aydın ⏎ - لا شيء، عودي إلى البيت الآن» → متطابقتان

## 17_dialogue_box_nospace_credits.jpg — two-line subtitle in the box, second line wider, credits on its rows
truth: «- هوليا ⏎ - ابتعدي يا جوليزار»

- Lens one look ✓ shape ✓ «هوليا ابتعدي يا جوليزار» strays 0
    full «Görüntü Yönetmeni ⏎ Selin Aydın ⏎ -هوليا ⏎ -ابتعدي يا جوليزار ⏎ Kurgu ⏎ Ali Kaya»
    lines Görüntü Yönetmeni[0.140,0.402,0.136,0.075 p0] Selin Aydın[0.142,0.601,0.172,0.164 p1] -هوليا[0.501,0.522,0.080,0.179 p2] -ابتعدي يا جوليزار[0.498,0.770,0.242,0.179 p2] Kurgu[0.860,0.414,0.048,0.090 p3] Ali Kaya[0.860,0.598,0.127,0.164 p4]
    words (Lens's own lines, word by word with its box)
    p0 dir=null lang=null
      line: «Görüntü»+sep« »@0.102,0.403,0.059,0.090 «Yönetmeni»+sep« »@0.171,0.404,0.074,0.090
    p1 dir=null lang=null
      line: «Selin»+sep« »@0.094,0.600,0.076,0.164 «Aydın»+sep« »@0.186,0.600,0.085,0.164
    p2 dir=1 lang=null
      line: «-هوليا»+sep« »@0.501,0.522,0.080,0.179
      line: «-ابتعدي»+sep« »@0.571,0.768,0.095,0.174 «يا»+sep« »@0.501,0.769,0.016,0.174 «جوليزار»+sep« »@0.428,0.771,0.102,0.179
    p3 dir=null lang=null
      line: «Kurgu»+sep« »@0.860,0.407,0.048,0.095
    p4 dir=null lang=null
      line: «Ali»+sep« »@0.817,0.591,0.041,0.164 «Kaya»@0.888,0.594,0.072,0.169
- Lens format: png ✓ 163KB 359ms; jpeg95 ✓ 43KB 354ms; jpeg85 ✓ 22KB 344ms; jpeg70 ✓ 16KB 352ms; jpeg40 ✓ 12KB 326ms;
- Lens letters alone ✗ (4) «هولبا ابتعدی با جولبزار» 2460×402
- Lens app ✓ shape ✓ «هوليا ابتعدي يا جوليزار»
    looks: الصورة «Görüntü Yönetmeni ⏎ Kurgu ⏎ Selin Aydın ⏎ -هوليا ⏎ Ali Kaya ⏎ -ابتعدي يا جوليزار» | الحروف وحدها «Görüntü Y ⏎ Kurgu ⏎ Ali Ka ⏎ - هولبا ⏎ Seli ⏎ -ابتعدي با جولبزار» → الصورة (الفرق في النقاط فقط)

## 18_one_speaker_wrap_credits.jpg — two-line subtitle in the box, second line wider, credits on its rows
truth: «- لا أعرف ماذا سأفعل ⏎ بعد كل ما حدث»

- Lens one look ✓ shape ✓ «لا أعرف ماذا سأفعل بعد كل ما حدث» strays 0
    full «Görüntü Yönetmeni ⏎ Selin Aydın ⏎ - لا أعرف ماذا سأفعل ⏎ بعد كل ما حدث ⏎ Kurgu ⏎ Ali Kaya»
    lines Görüntü Yönetmeni[0.140,0.401,0.136,0.075 p0] Selin Aydın[0.142,0.598,0.171,0.169 p1] - لا أعرف ماذا سأفعل[0.498,0.443,0.293,0.209 p2] بعد كل ما حدث[0.500,0.746,0.200,0.159 p2] Kurgu[0.860,0.416,0.048,0.095 p3] Ali Kaya[0.860,0.595,0.128,0.159 p4]
    words (Lens's own lines, word by word with its box)
    p0 dir=null lang=null
      line: «Görüntü»+sep« »@0.102,0.398,0.059,0.090 «Yönetmeni»+sep« »@0.171,0.398,0.074,0.090
    p1 dir=null lang=null
      line: «Selin»+sep« »@0.095,0.593,0.076,0.169 «Aydın»+sep« »@0.186,0.593,0.084,0.169
    p2 dir=1 lang=null
      line: «-»+sep« »@0.641,0.443,0.007,0.209 «لا»+sep« »@0.616,0.443,0.016,0.209 «أعرف»+sep« »@0.558,0.443,0.070,0.209 «ماذا»+sep« »@0.483,0.443,0.048,0.209 «سأفعل»+sep« »@0.399,0.443,0.093,0.209
      line: «بعد»+sep« »@0.580,0.746,0.041,0.159 «كل»+sep« »@0.528,0.746,0.044,0.159 «ما»+sep« »@0.486,0.746,0.024,0.159 «حدث»+sep« »@0.430,0.746,0.061,0.159
    p3 dir=null lang=null
      line: «Kurgu»+sep« »@0.860,0.409,0.048,0.100
    p4 dir=null lang=null
      line: «Ali»+sep« »@0.817,0.596,0.041,0.164 «Kaya»@0.888,0.596,0.072,0.164
- Lens format: png ✓ 184KB 406ms; jpeg95 ✓ 45KB 307ms; jpeg85 ✓ 24KB 325ms; jpeg70 ✓ 17KB 302ms; jpeg40 ✓ 13KB 334ms;
- Lens letters alone ✓ «لا أعرف ماذا سأفعل بعد كل ما حدث» 2460×402
- Lens app ✓ shape ✓ «لا أعرف ماذا سأفعل بعد كل ما حدث»
    looks: الصورة «Kurgu ⏎ - لا أعرف ماذا سأفعل ⏎ Görüntü Yönetmeni ⏎ Selin Aydın ⏎ Ali Kaya ⏎ بعد » | ×2 «Kurgu ⏎ - لا أعرف ماذا سأفعل ⏎ Görüntü Yönetmeni ⏎ Selin Aydın ⏎ Ali Kaya ⏎ بعد » | حول الترجمة «- لا أعرف ماذا سأفعل ⏎ eni ⏎ Lin ⏎ بعد كل ما حدث» | شريط الترجمة «Kurgu ⏎ - لا أعرف ماذا سأفعل ⏎ Görüntü Yönetmeni ⏎ Selin Aydın ⏎ Ali Kaya ⏎ بعد » → الصورة
    looks: الصورة «Kurgu ⏎ - لا أعرف ماذا سأفعل ⏎ Görüntü Yönetmeni ⏎ Selin Aydın ⏎ Ali Kaya ⏎ بعد » | الحروف وحدها «Kurgu ⏎ - لا أعرف ماذا سأفعل ⏎ Görüntü Yönetmeni ⏎ Selin Aydın ⏎ Ali Kaya ⏎ بعد » → متطابقتان

## 19_shadow_hear_me.jpg — white text, thin outline, soft drop shadow, no box (bright scene, dark suit)
truth: «هل تسمعينني؟ هل تسمعينني؟ انظري إلي»

- Lens one look ✓ shape ✓ «هل تسمعينني؟ هل تسمعينني؟ انظري إلي» strays 0
    full «هل تسمعينني؟ هل تسمعينني؟ انظري إلي»
    lines هل تسمعينني؟ هل تسمعينني؟ انظري إلي[0.498,0.519,0.746,0.217 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «هل»+sep« »@0.841,0.517,0.059,0.217 «تسمعينني»@0.715,0.518,0.172,0.217 «؟»+sep« »@0.619,0.517,0.016,0.217 «هل»+sep« »@0.563,0.517,0.057,0.217 «تسمعينني»@0.439,0.518,0.170,0.217 «؟»+sep« »@0.341,0.517,0.018,0.217 «انظري»+sep« »@0.259,0.518,0.115,0.217 «إلي»@0.158,0.517,0.066,0.217
- Lens format: png ✓ 198KB 377ms; jpeg95 ✓ 41KB 299ms; jpeg85 ✓ 25KB 308ms; jpeg70 ✓ 19KB 319ms; jpeg40 ✓ 14KB 304ms;
- Lens letters alone ✓ «هل تسمعينني؟ هل تسمعينني؟ انظري إلي» 2460×460
- Lens app ✓ shape ✓ «هل تسمعينني؟ هل تسمعينني؟ انظري إلي»
    looks: الصورة «هل تسمعينني؟ هل تسمعينني؟ انظري إلي» | الحروف وحدها «هل تسمعينني؟ هل تسمعينني؟ انظري إلي» → متطابقتان

## 20_shadow_hear_me_serif.jpg — white text, thin outline, soft drop shadow, no box (bright scene, dark suit)
truth: «هل تسمعينني؟ هل تسمعينني؟ انظري إلي»

- Lens one look ✓ shape ✓ «هل تسمعينني؟ هل تسمعينني؟ انظري إلي» strays 0
    full «هل تسمعينني ؟ هل تسمعينني؟ انظري إلي»
    lines هل تسمعينني ؟ هل تسمعينني؟ انظري إلي[0.500,0.520,0.630,0.248 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «هل»+sep« »@0.792,0.520,0.047,0.248 «تسمعينني»+sep« »@0.688,0.520,0.146,0.248 «؟»+sep« »@0.600,0.520,0.015,0.248 «هل»+sep« »@0.555,0.520,0.044,0.248 «تسمعينني»@0.450,0.520,0.142,0.248 «؟»+sep« »@0.364,0.520,0.016,0.248 «انظري»+sep« »@0.295,0.520,0.090,0.248 «إلي»@0.210,0.520,0.049,0.248
- Lens format: png ✓ 236KB 413ms; jpeg95 ✓ 45KB 259ms; jpeg85 ✓ 27KB 303ms; jpeg70 ✓ 20KB 324ms; jpeg40 ✓ 14KB 314ms;
- Lens letters alone ✓ «هل تسمعينني؟ هل تسمعينني؟ انظري إلي» 2460×460
- Lens app ✓ shape ✓ «هل تسمعينني؟ هل تسمعينني؟ انظري إلي»
    looks: الصورة «هل تسمعينني ؟ هل تسمعينني؟ انظري إلي» | الحروف وحدها «هل تسمعينني؟ هل تسمعينني؟ انظري إلي» → متطابقتان

## 21_shadow_wound.jpg — white text, thin outline, soft drop shadow, no box (bright scene, dark suit)
truth: «قمت بالضغط المباشر على الجرح»

- Lens one look ✓ shape ✓ «قمت بالضغط المباشر على الجرح» strays 0
    full «قمت بالضغط المباشر على الجرح»
    lines قمت بالضغط المباشر على الجرح[0.500,0.510,0.576,0.217 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «قمت»+sep« »@0.744,0.508,0.089,0.209 «بالضغط»+sep« »@0.623,0.510,0.128,0.213 «المباشر»+sep« »@0.472,0.512,0.138,0.209 «على»+sep« »@0.356,0.513,0.076,0.209 «الجرح»@0.259,0.515,0.093,0.213
- Lens format: png ✓ 198KB 379ms; jpeg95 ✓ 37KB 312ms; jpeg85 ✓ 23KB 306ms; jpeg70 ✓ 17KB 296ms; jpeg40 ✓ 13KB 344ms;
- Lens letters alone ✓ «قمت بالضغط المباشر على الجرح» 2460×460
- Lens app ✓ shape ✓ «قمت بالضغط المباشر على الجرح»
    looks: الصورة «قمت بالضغط المباشر على الجرح» | الحروف وحدها «قمت بالضغط المباشر على الجرح» → متطابقتان

## 22_shadow_wound_serif.jpg — white text, thin outline, soft drop shadow, no box (bright scene, dark suit)
truth: «قمت بالضغط المباشر على الجرح»

- Lens one look ✓ shape ✓ «قمت بالضغط المباشر على الجرح» strays 0
    full «قمت بالضغط المباشر على الجرح»
    lines قمت بالضغط المباشر على الجرح[0.499,0.513,0.491,0.235 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «قمت»+sep« »@0.707,0.512,0.076,0.226 «بالضغط»+sep« »@0.604,0.512,0.115,0.226 «المباشر»+sep« »@0.481,0.514,0.111,0.230 «على»+sep« »@0.384,0.517,0.064,0.226 «الجرح»@0.299,0.519,0.090,0.230
- Lens format: png ✓ 227KB 369ms; jpeg95 ✓ 39KB 299ms; jpeg85 ✓ 24KB 420ms; jpeg70 ✓ 18KB 374ms; jpeg40 ✓ 13KB 341ms;
- Lens letters alone ✓ «قمت بالضغط المباشر على الجرح» 2460×460
- Lens app ✓ shape ✓ «قمت بالضغط المباشر على الجرح»
    looks: الصورة «قمت بالضغط المباشر على الجرح» | الحروف وحدها «قمت بالضغط المباشر على الجرح» → متطابقتان

## 23_frame_hear_me.jpg — whole frame 1500×844, shadowed subtitle at the bottom
truth: «هل تسمعينني؟ هل تسمعينني؟ انظري إلي»

- Lens one look ✓ shape ✓ «هل تسمعينني؟ هل تسمعينني؟ انظري إلي» strays 0
    full «هل تسمعينني؟ هل تسمعينني؟ انظري إلي»
    lines هل تسمعينني؟ هل تسمعينني؟ انظري إلي[0.500,0.887,0.517,0.072 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «هل»+sep« »@0.738,0.887,0.039,0.070 «تسمعينني»@0.653,0.887,0.119,0.071 «؟»+sep« »@0.582,0.888,0.013,0.070 «هل»+sep« »@0.545,0.888,0.034,0.070 «تسمعينني»@0.458,0.888,0.119,0.070 «؟»+sep« »@0.388,0.888,0.015,0.070 «انظري»+sep« »@0.332,0.888,0.080,0.070 «إلي»@0.262,0.889,0.041,0.071
- Lens format: png ✓ 587KB 557ms; jpeg95 ✓ 100KB 311ms; jpeg85 ✓ 62KB 332ms; jpeg70 ✓ 48KB 371ms; jpeg40 ✓ 36KB 311ms;
- Lens letters alone ✓ «هل تسمعينني؟ هل تسمعينني؟ انظري إلي» 1500×844
- Lens app ✓ shape ✓ «هل تسمعينني؟ هل تسمعينني؟ انظري إلي»
    looks: الصورة «هل تسمعينني؟ هل تسمعينني؟ انظري إلي» | الحروف وحدها «هل تسمعينني؟ هل تسمعينني؟ انظري إلي» → متطابقتان

## 24_frame_wound.jpg — whole frame 1500×844, shadowed subtitle at the bottom
truth: «قمت بالضغط المباشر على الجرح»

- Lens one look ✓ shape ✓ «قمت بالضغط المباشر على الجرح» strays 0
    full «قمت بالضغط المباشر على الجرح»
    lines قمت بالضغط المباشر على الجرح[0.499,0.887,0.401,0.062 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «قمت»+sep« »@0.669,0.886,0.062,0.059 «بالضغط»+sep« »@0.585,0.887,0.095,0.060 «المباشر»+sep« »@0.483,0.887,0.093,0.059 «على»+sep« »@0.404,0.887,0.055,0.059 «الجرح»@0.336,0.888,0.074,0.060
- Lens format: png ✓ 497KB 488ms; jpeg95 ✓ 86KB 291ms; jpeg85 ✓ 54KB 383ms; jpeg70 ✓ 42KB 582ms; jpeg40 ✓ 33KB 376ms;
- Lens letters alone ✓ «قمت بالضغط المباشر على الجرح» 1500×844
- Lens app ✓ shape ✓ «قمت بالضغط المباشر على الجرح»
    looks: الصورة «قمت بالضغط المباشر على الجرح» | الحروف وحدها «قمت بالضغط المباشر على الجرح» → متطابقتان

## 25_frame_dialogue.jpg — whole frame 1500×844, shadowed subtitle at the bottom
truth: «- هوليا ⏎ - ابتعدي يا جوليزار»

- Lens one look ✓ shape ✓ «هوليا ابتعدي يا جوليزار» strays 0
    full «- هوليا ⏎ - ابتعدي يا جوليزار»
    lines - هوليا[0.499,0.802,0.076,0.059 p0] - ابتعدي يا جوليزار[0.499,0.890,0.231,0.062 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «-»+sep« »@0.532,0.802,0.011,0.058 «هوليا»+sep« »@0.489,0.802,0.055,0.059
      line: «-»+sep« »@0.608,0.890,0.013,0.060 «ابتعدي»+sep« »@0.555,0.890,0.093,0.060 «يا»+sep« »@0.492,0.890,0.019,0.060 «جوليزار»@0.428,0.891,0.089,0.062
- Lens format: png ✓ 472KB 462ms; jpeg95 ✓ 83KB 341ms; jpeg85 ✓ 52KB 340ms; jpeg70 ✓ 41KB 401ms; jpeg40 ✓ 32KB 336ms;
- Lens letters alone ✓ «هوليا ابتعدي يا جوليزار» 1500×844
- Lens app ✓ shape ✓ «هوليا ابتعدي يا جوليزار»
    looks: الصورة «- هوليا ⏎ - ابتعدي يا جوليزار» | الحروف وحدها «- هوليا ⏎ - ابتعدي يا جوليزار» → متطابقتان

## 26_roi_wake_tiles.jpg — video mode area 1920×432, outlined white subtitle on a bright scene (tiles)
truth: «هوليا. استيقظي»

- Lens one look ✓ shape ✓ «هوليا. استيقظي» strays 0
    full «هوليا. استيقظي»
    lines هوليا. استيقظي[0.498,0.836,0.230,0.134 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «هوليا»@0.579,0.834,0.068,0.132 «.»+sep« »@0.538,0.834,0.007,0.132 «استيقظي»@0.452,0.836,0.138,0.134
- Lens format: png ✓ 169KB 419ms; jpeg95 ✓ 59KB 322ms; jpeg85 ✓ 39KB 344ms; jpeg70 ✓ 31KB 314ms; jpeg40 ✓ 24KB 320ms;
- Lens letters alone ✓ «هوليا. استيقظي» 1920×432
- Lens app ✓ shape ✓ «هوليا. استيقظي»
    looks: الصورة «هوليا. استيقظي» | الحروف وحدها «هوليا. استيقظي» → متطابقتان

## 27_roi_last_worry_lace.jpg — video mode area 1920×432, outlined white subtitle on a bright scene (lace)
truth: «هوليا هي آخر همي الآن»

- Lens one look ✓ shape ✓ «هوليا هي آخر همي الآن» strays 0
    full «هوليا هي آخر همي الآن»
    lines هوليا هي آخر همي الآن[0.500,0.820,0.324,0.171 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «هوليا»+sep« »@0.628,0.820,0.069,0.171 «هي»+sep« »@0.558,0.819,0.046,0.171 «آخر»+sep« »@0.501,0.819,0.051,0.171 «همي»+sep« »@0.433,0.820,0.064,0.171 «الآن»@0.364,0.819,0.052,0.171
- Lens format: png ✓ 132KB 371ms; jpeg95 ✓ 48KB 320ms; jpeg85 ✓ 34KB 374ms; jpeg70 ✓ 27KB 335ms; jpeg40 ✓ 22KB 325ms;
- Lens letters alone ✓ «هوليا هي آخر همي الآن» 1920×432
- Lens app ✓ shape ✓ «هوليا هي آخر همي الآن»
    looks: الصورة «هوليا هي آخر همي الآن» | الحروف وحدها «هوليا هي آخر همي الآن» → متطابقتان

## 28_roi_dialogue_red.jpg — video mode area 1920×432, outlined white subtitle on a bright scene (red_skin)
truth: «- هوليا ⏎ - ابتعدي يا جوليزار»

- Lens one look ✓ shape ✓ «هوليا ابتعدي يا جوليزار» strays 0
    full «- هوليا ⏎ - ابتعدي يا جوليزار»
    lines - هوليا[0.500,0.661,0.089,0.118 p0] - ابتعدي يا جوليزار[0.498,0.834,0.256,0.132 p1]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «-»+sep« »@0.540,0.661,0.009,0.118 «هوليا»+sep« »@0.490,0.661,0.068,0.118
    p1 dir=1 lang=null
      line: «-»+sep« »@0.621,0.833,0.010,0.130 «ابتعدي»+sep« »@0.561,0.833,0.083,0.130 «يا»+sep« »@0.496,0.833,0.017,0.130 «جوليزار»@0.422,0.834,0.104,0.132
- Lens format: png ✓ 238KB 457ms; jpeg95 ✓ 51KB 300ms; jpeg85 ✓ 34KB 385ms; jpeg70 ✓ 28KB 338ms; jpeg40 ✓ 22KB 333ms;
- Lens letters alone ✓ «هوليا ابتعدي يا جوليزار» 1920×432
- Lens app ✓ shape ✓ «هوليا ابتعدي يا جوليزار»
    looks: الصورة «- هوليا ⏎ - ابتعدي يا جوليزار» | الحروف وحدها «- هوليا ⏎ - ابتعدي يا جوليزار» → متطابقتان

## 29_roi_help_garden.jpg — video mode area 1920×432, outlined white subtitle on a bright scene (garden)
truth: «هوليا. ساعدوني ⏎ ماذا حدث؟»

- Lens one look ✓ shape ✓ «هوليا. ساعدوني ماذا حدث؟» strays 0
    full «هوليا. ساعدوني ⏎ ماذا حدث؟»
    lines هوليا. ساعدوني[0.500,0.663,0.221,0.125 p0] ماذا حدث؟[0.500,0.819,0.141,0.106 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «هوليا»@0.577,0.662,0.068,0.125 «.»+sep« »@0.534,0.663,0.005,0.123 «ساعدوني»+sep« »@0.453,0.663,0.127,0.125
      line: «ماذا»+sep« »@0.545,0.818,0.050,0.104 «حدث»@0.475,0.818,0.066,0.104 «؟»@0.437,0.821,0.016,0.104
- Lens format: png ✓ 396KB 439ms; jpeg95 ✓ 78KB 286ms; jpeg85 ✓ 50KB 337ms; jpeg70 ✓ 38KB 308ms; jpeg40 ✓ 29KB 353ms;
- Lens letters alone ✓ «هوليا. ساعدوني ماذا حدث؟» 1920×432
- Lens app ✓ shape ✓ «هوليا. ساعدوني ماذا حدث؟»
    looks: الصورة «هوليا. ساعدوني ⏎ ماذا حدث؟» | الحروف وحدها «هوليا. ساعدوني ⏎ ماذا حدث؟» → متطابقتان

## 30_roi_fine_tiles.jpg — video mode area 1920×432, outlined white subtitle on a bright scene (tiles)
truth: «بخير بخير أجل أنا بخير»

- Lens one look ✗ (1) shape ✗ «بخير بخير أجل أنا بخير.» «بخير بخير أجل أنا بخير.» strays 0
    full «بخير بخير أجل أنا بخير .»
    lines بخير بخير أجل أنا بخير .[0.481,0.839,0.339,0.204 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «بخير»+sep« »@0.621,0.836,0.059,0.201 «بخير»+sep« »@0.550,0.837,0.062,0.204 «أجل»+sep« »@0.484,0.839,0.053,0.201 «أنا»+sep« »@0.433,0.840,0.029,0.204 «بخير»+sep« »@0.375,0.841,0.061,0.201 «.»@0.321,0.844,0.020,0.201
- Lens format: png ✗ (1) 163KB 389ms; jpeg95 ✗ (1) 61KB 349ms; jpeg85 ✗ (1) 41KB 329ms; jpeg70 ✗ (1) 32KB 361ms; jpeg40 ✗ (1) 25KB 308ms;
- Lens letters alone ✗ (1) «بخیر بخير أجل أنا بخير» 1920×432
- Lens app ✗ (1) shape ✗ «بخير بخير أجل أنا بخير.» «بخير بخير أجل أنا بخير.»
    looks: الصورة «بخير بخير أجل أنا بخير .» | الحروف وحدها «بخير بخير أجل أنا بخير» → متطابقتان

## 31_roi_mom_lace.jpg — video mode area 1920×432, outlined white subtitle on a bright scene (lace)
truth: «أريد أمي»

- Lens one look ✓ shape ✓ «أريد أمي» strays 0
    full «أريد أمي»
    lines أريد أمي[0.501,0.815,0.122,0.176 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «أريد»+sep« »@0.534,0.814,0.056,0.174 «أمي»@0.467,0.815,0.055,0.176
- Lens format: png ✓ 99KB 403ms; jpeg95 ✓ 35KB 365ms; jpeg85 ✓ 25KB 310ms; jpeg70 ✓ 22KB 321ms; jpeg40 ✓ 18KB 318ms;
- Lens letters alone ✓ «أريد أمي» 1920×432
- Lens app ✓ shape ✓ «أريد أمي»
    looks: الصورة «أريد أمي» | الحروف وحدها «أريد أمي» → متطابقتان

## 32_anime_found_hand.jpg — anime style 1230×216, a short white line on a light hand (Lens missed it)
truth: «وجدته»

- Lens one look ✓ shape ✓ «وجدته» strays 0
    full «وجدته»
    lines وجدته[0.499,0.818,0.111,0.157 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «وجدته»@0.499,0.818,0.111,0.157
- Lens format: png ✓ 71KB 321ms; jpeg95 ✓ 28KB 281ms; jpeg85 ✓ 19KB 298ms; jpeg70 ✓ 14KB 262ms; jpeg40 ✓ 11KB 251ms;
- Lens letters alone ✓ «وجدته» 2460×432
- Lens app ✓ shape ✓ «وجدته»
    looks: الصورة «وجدته» | الحروف وحدها «وجدته» → متطابقتان

## 33_anime_really_hand.jpg — anime style 1230×216, a three-letter white line on a light hand (Lens missed it)
truth: «حقا»

- Lens one look ✓ shape ✓ «حقا» strays 0
    full «حقا»
    lines حقا[0.498,0.743,0.072,0.190 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «حقا»@0.498,0.743,0.072,0.190
- Lens format: png ✓ 68KB 349ms; jpeg95 ✗ (3) 26KB 297ms; jpeg85 ✓ 18KB 364ms; jpeg70 ✓ 14KB 289ms; jpeg40 ✓ 10KB 295ms;
- Lens letters alone ✓ «حقا» 2460×432
- Lens app ✓ shape ✓ «حقا»
    looks: الصورة «» | ×2 «حقا» | الوسط «حقا» | الوسط ×2 «حقا» → ×2
    looks: الصورة «حقا» | الحروف وحدها «حقا» → متطابقتان

## 34_anime_really_q_green.jpg — anime style 1230×216, a short pink question on a flat green wall
truth: «حقًا؟»

- Lens one look ✗ (4) shape ✗ «» «» strays 0
    full «»
    lines 
    words (Lens's own lines, word by word with its box)
(no layout)- Lens format: png ✗ (4) 107KB 369ms; jpeg95 ✗ (4) 28KB 281ms; jpeg85 ✗ (4) 18KB 315ms; jpeg70 ✗ (4) 14KB 352ms; jpeg40 ✗ (4) 10KB 328ms;
- Lens letters alone ✓ «حقا؟» 2460×432
- Lens app ✓ shape ✗ «حقا؟» «حقا؟»
    looks: الصورة «» | ×2 «» | الوسط «» | الوسط ×2 «» → لا ترجمة
    looks: الصورة «» | الحروف وحدها «حقا ؟» → الحروف وحدها (لم تقرأها الصورة)

## 35_anime_excl_glued_bento.jpg — anime style 1230×216, pink, «!» glued to the next word (read as «ا»?)
truth: «اه !عود السنجاب ذلك إنه لطيف»

- Lens one look ✗ (1) shape ✗ «اه عود السنجاب ذلك إنه لطيف» «اه عود السنجاب ذلك إنه لطيف» strays 0
    full «اه عود السنجاب ذلك إنه لطيف»
    lines اه عود السنجاب ذلك إنه لطيف[0.497,0.777,0.573,0.241 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «اه»+sep« »@0.767,0.775,0.033,0.236 «عود»+sep« »@0.687,0.775,0.063,0.236 «السنجاب»+sep« »@0.557,0.775,0.159,0.236 «ذلك»+sep« »@0.431,0.775,0.069,0.236 «إنه»+sep« »@0.363,0.775,0.050,0.236 «لطيف»@0.265,0.778,0.109,0.241
- Lens format: png ✗ (1) 179KB 546ms; jpeg95 ✗ (1) 46KB 281ms; jpeg85 ✗ (1) 29KB 337ms; jpeg70 ✗ (1) 21KB 315ms; jpeg40 ✗ (1) 16KB 319ms;
- Lens letters alone ✓ «اه!عود السنجاب ذلك إنه لطيف» 2460×432
- Lens app ✓ shape ✓ «اه!عود السنجاب ذلك إنه لطيف»
    looks: الصورة «اه عود السنجاب ذلك إنه لطيف» | الحروف وحدها «اه !عود السنجاب ذلك إنه لطيف» → الحروف وحدها

## 36_anime_q_apart_green.jpg — anime style 1230×216, pink, «؟» set apart from its word
truth: «ايه ؟ أهاذا ؟»

- Lens one look ✗ (1) shape ✗ «ايه؟ أماذا؟» «ايه؟ أماذا؟» strays 0
    full «ايه ؟ أماذا ؟»
    lines ايه ؟ أماذا ؟[0.501,0.752,0.215,0.282 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «ايه»+sep« »@0.584,0.752,0.050,0.282 «؟»+sep« »@0.535,0.752,0.028,0.282 «أماذا»+sep« »@0.468,0.752,0.081,0.282 «؟»@0.404,0.752,0.022,0.282
- Lens format: png ✗ (1) 120KB 317ms; jpeg95 ✗ (1) 32KB 265ms; jpeg85 ✗ (1) 20KB 383ms; jpeg70 ✗ (1) 16KB 349ms; jpeg40 ✗ (2) 12KB 308ms;
- Lens letters alone ✓ «ايه؟ أهاذا؟» 2460×432
- Lens app ✓ shape ✓ «ايه؟ أهاذا؟»
    looks: الصورة «ايه ؟ أماذا ؟» | الحروف وحدها «ايه ؟ أهاذا ؟» → الحروف وحدها

## 37_anime_typo_classroom.jpg — anime style 1230×216, pink, the translator's typo «بجب» (kept as written?)
truth: «بصراحه ، بجب عليكي أن تكوني أكثر حذرا»

- Lens one look ✗ (1) shape ✗ «بصراحه، يجب عليكي أن تكوني أكثر حذرا» «بصراحه، يجب عليكي أن تكوني أكثر حذرا» strays 0
    full «بصراحه ، يجب عليكي أن تكوني أكثر حذرا»
    lines بصراحه ، يجب عليكي أن تكوني أكثر حذرا[0.500,0.764,0.747,0.287 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «بصراحه»+sep« »@0.805,0.763,0.139,0.278 «،»+sep« »@0.718,0.764,0.014,0.278 «يجب»+sep« »@0.655,0.763,0.085,0.278 «عليكي»+sep« »@0.546,0.766,0.118,0.282 «أن»+sep« »@0.455,0.768,0.041,0.278 «تكوني»+sep« »@0.361,0.768,0.114,0.278 «أكثر»+sep« »@0.253,0.768,0.078,0.278 «حذرا»@0.167,0.770,0.080,0.282
- Lens format: png ✗ (1) 130KB 403ms; jpeg95 ✗ (1) 44KB 315ms; jpeg85 ✗ (1) 29KB 389ms; jpeg70 ✗ (1) 22KB 348ms; jpeg40 ✗ (1) 16KB 309ms;
- Lens letters alone ✗ (1) «بصراحه، يجب عليكي أن تكوني أكثر حذرا» 2460×432
- Lens app ✗ (1) shape ✗ «بصراحه، يجب عليكي أن تكوني أكثر حذرا» «بصراحه، يجب عليكي أن تكوني أكثر حذرا»
    looks: الصورة «بصراحه ، يجب عليكي أن تكوني أكثر حذرا» | الحروف وحدها «بصراحه ، يجب عليكي أن تكوني أكثر حذرا» → متطابقتان

## 38_anime_name_classroom.jpg — anime style 1230×216, a short pink name — no common word: the closer look decides
truth: «سامي!»

- Lens one look ✓ shape ✓ «سامي!» strays 0
    full «سامي!»
    lines سامي![0.501,0.789,0.129,0.245 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «سامي»@0.507,0.787,0.117,0.241 «!»@0.445,0.792,0.016,0.241
- Lens format: png ✓ 71KB 330ms; jpeg95 ✓ 23KB 398ms; jpeg85 ✓ 15KB 287ms; jpeg70 ✓ 12KB 279ms; jpeg40 ✓ 9KB 265ms;
- Lens letters alone ✓ «سامي!» 2460×432
- Lens app ✓ shape ✓ «سامي!»
    looks: الصورة «سامي!» | ×2 «سامي!» | حول الترجمة «سامي!» | شريط الترجمة «سامي!» → الصورة
    looks: الصورة «سامي!» | الحروف وحدها «سامي!» → متطابقتان

## 39_anime_none_bento.jpg — anime style 1230×216, no subtitle at all (flowers, food): no letters may come out
truth: «»

- Lens one look ✓ shape ✓ «» strays 0
    full «»
    lines 
    words (Lens's own lines, word by word with its box)
(no layout)- Lens format: png ✓ 115KB 371ms; jpeg95 ✓ 27KB 327ms; jpeg85 ✓ 17KB 349ms; jpeg70 ✓ 13KB 349ms; jpeg40 ✓ 10KB 309ms;
- Lens letters alone: no outlined letters
- Lens app ✓ shape ✓ «»
    looks: الصورة «» | ×2 «:» | الوسط «» | الوسط ×2 «» → لا ترجمة

## 40_anime_none_hand.jpg — anime style 1230×216, no subtitle at all (hand, cutter, paper): no letters may come out
truth: «»

- Lens one look ✓ shape ✓ «» strays 0
    full «»
    lines 
    words (Lens's own lines, word by word with its box)
(no layout)- Lens format: png ✓ 64KB 343ms; jpeg95 ✓ 24KB 320ms; jpeg85 ✓ 17KB 287ms; jpeg70 ✓ 13KB 308ms; jpeg40 ✓ 10KB 274ms;
- Lens letters alone: no outlined letters
- Lens app ✓ shape ✓ «»
    looks: الصورة «» | ×2 «» | الوسط «» | الوسط ×2 «» → لا ترجمة

## 41_anime_teal_name_city.jpg — anime style 1230×216, two lines, a teal name in a cream line on a busy town, quotes and «٨» (Lens: «صحاب»? quotes moved?)
truth: «وقع سكاب بورست في ⏎ ”فينيكس-أريزونا“ قبل ٨ ساعات.»

- Lens one look ✗ (4) shape ✗ «وقع سكاب بورست في ⏎ "فينيكس أريزونا" قبل ٨ ساعات» «وقع سكاب بورست في "فينيكس أريزونا" قبل ٨ ساعات» strays 0
    full «وقع سكاب بورست في ⏎ "فينيكس أريزونا" قبل ٨ ساعات»
    lines وقع سكاب بورست في[0.498,0.572,0.315,0.190 p0] "فينيكس أريزونا" قبل ٨ ساعات[0.500,0.815,0.446,0.222 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «وقع»+sep« »@0.627,0.572,0.057,0.190 «سكاب»+sep« »@0.550,0.572,0.080,0.190 «بورست»+sep« »@0.448,0.572,0.104,0.190 «في»+sep« »@0.365,0.572,0.048,0.190
      line: «"»@0.714,0.812,0.017,0.218 «فينيكس»+sep« »@0.648,0.812,0.110,0.218 «أريزونا»@0.545,0.812,0.085,0.218 «"»+sep« »@0.487,0.812,0.015,0.218 «قبل»+sep« »@0.441,0.812,0.049,0.218 «٨»+sep« »@0.399,0.812,0.016,0.218 «ساعات»@0.327,0.815,0.099,0.222
- Lens format: png ✗ (4) 475KB 387ms; jpeg95 ✗ (5) 92KB 311ms; jpeg85 ✗ (4) 55KB 335ms; jpeg70 ✗ (5) 39KB 322ms; jpeg40 ✗ (4) 26KB 295ms;
- Lens letters alone ✗ (27) «”فينيكس-أريزونا“ قبل ۸ ساعات. في واقع» 2460×432
- Lens app ✗ (4) shape ✗ «وقع سكاب بورست في ⏎ "فينيكس أريزونا" قبل ٨ ساعات» «وقع سكاب بورست في "فينيكس أريزونا" قبل ٨ ساعات»
    looks: الصورة «وقع سكاب بورست في ⏎ "فينيكس أريزونا" قبل ٨ ساعات» | الحروف وحدها «”فينيكس-أريزونا“ قبل ٨ ساعات. في واقع» → الصورة (عدد الأسطر مختلف)

## 42_anime_found_shaded_hand.jpg — anime style 1230×216, the report's «وجدته» style: calligraphic, shaded fill, drop shadow
truth: «وجدته»

- Lens one look ✓ shape ✓ «وجدته» strays 0
    full «وجدته»
    lines وجدته[0.500,0.796,0.107,0.236 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «وجدته»@0.500,0.796,0.107,0.236
- Lens format: png ✓ 77KB 343ms; jpeg95 ✓ 28KB 315ms; jpeg85 ✓ 19KB 447ms; jpeg70 ✓ 14KB 315ms; jpeg40 ✓ 11KB 266ms;
- Lens letters alone ✓ «وجدته» 2460×432
- Lens app ✓ shape ✓ «وجدته»
    looks: الصورة «وجدته» | الحروف وحدها «وجدته» → متطابقتان

## 43_anime_really_shaded_hand.jpg — anime style 1230×216, three letters in the shaded calligraphic style
truth: «حقا»

- Lens one look ✗ (3) shape ✗ «» «» strays 0
    full «»
    lines 
    words (Lens's own lines, word by word with its box)
(no layout)- Lens format: png ✗ (3) 71KB 390ms; jpeg95 ✗ (3) 26KB 348ms; jpeg85 ✗ (3) 18KB 365ms; jpeg70 ✗ (3) 14KB 307ms; jpeg40 ✗ (3) 10KB 329ms;
- Lens letters alone ✓ «حقا» 2460×432
- Lens app ✓ shape ✓ «حقا»
    looks: الصورة «» | ×2 «حقا» | الوسط «حقا» | الوسط ×2 «» → ×2
    looks: الصورة «حقا» | الحروف وحدها «حقا» → متطابقتان

## 44_anime_roon_hair_bag.jpg — anime style 1230×216, pink shaded, dark hair strokes by the first word (Lens: «ارون»?)
truth: «رون لديها الكثير من الأصدقاء الذكون»

- Lens one look ✓ shape ✓ «رون لديها الكثير من الأصدقاء الذكون» strays 0
    full «رون لديها الكثير من الأصدقاء الذكون»
    lines رون لديها الكثير من الأصدقاء الذكون[0.501,0.759,0.508,0.273 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «رون»+sep« »@0.728,0.765,0.055,0.269 «لديها»+sep« »@0.660,0.765,0.059,0.269 «الكثير»+sep« »@0.573,0.763,0.093,0.273 «من»+sep« »@0.496,0.760,0.039,0.269 «الأصدقاء»+sep« »@0.409,0.758,0.115,0.273 «الذكون»@0.293,0.756,0.091,0.269
- Lens format: png ✓ 124KB 470ms; jpeg95 ✓ 51KB 353ms; jpeg85 ✓ 34KB 303ms; jpeg70 ✓ 26KB 365ms; jpeg40 ✓ 19KB 309ms;
- Lens letters alone ✓ «رون لديها الكثير من الأصدقاء الذكون» 2460×432
- Lens app ✓ shape ✓ «رون لديها الكثير من الأصدقاء الذكون»
    looks: الصورة «رون لديها الكثير من الأصدقاء الذكون» | الحروف وحدها «رون لديها الكثير من الأصدقاء الذكون» → متطابقتان

## 45_anime_double_hamza_classroom.jpg — anime style 1230×216, pink shaded over desks, «أأيقظك» (Lens: «ا أيقظك»?)
truth: «أأيقظك سقوطك القريب من خلال النافذه ؟»

- Lens one look ✓ shape ✓ «أأيقظك سقوطك القريب من خلال النافذه؟» strays 0
    full «أأيقظك سقوطك القريب من خلال النافذه ؟»
    lines أأيقظك سقوطك القريب من خلال النافذه ؟[0.504,0.759,0.624,0.310 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «أأيقظك»+sep« »@0.755,0.759,0.120,0.306 «سقوطك»+sep« »@0.631,0.759,0.111,0.306 «القريب»+sep« »@0.519,0.759,0.118,0.306 «من»+sep« »@0.432,0.759,0.047,0.306 «خلال»+sep« »@0.362,0.759,0.076,0.306 «النافذه»+sep« »@0.273,0.759,0.094,0.306 «؟»@0.205,0.764,0.027,0.306
- Lens format: png ✓ 140KB 408ms; jpeg95 ✓ 45KB 333ms; jpeg85 ✓ 29KB 312ms; jpeg70 ✓ 22KB 300ms; jpeg40 ✓ 16KB 335ms;
- Lens letters alone ✓ «أأيقظك سقوطك القريب من خلال النافذه؟» 2460×432
- Lens app ✓ shape ✓ «أأيقظك سقوطك القريب من خلال النافذه؟»
    looks: الصورة «أأيقظك سقوطك القريب من خلال النافذه ؟» | الحروف وحدها «أأيقظك سقوطك القريب من خلال النافذه ؟» → متطابقتان

## 46_anime_excl_shaded_bento.jpg — anime style 1230×216, pink shaded, «!» glued to the next word (Lens: «اعود»?)
truth: «اه !عود السنجاب ذلك إنه لطيف»

- Lens one look ✗ (1) shape ✗ «اه عود السنجاب ذلك إنه لطيف» «اه عود السنجاب ذلك إنه لطيف» strays 0
    full «اه عود السنجاب ذلك إنه لطيف»
    lines اه عود السنجاب ذلك إنه لطيف[0.502,0.771,0.463,0.245 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «اه»+sep« »@0.719,0.771,0.031,0.245 «عود»+sep« »@0.650,0.771,0.049,0.245 «السنجاب»+sep« »@0.552,0.771,0.133,0.245 «ذلك»+sep« »@0.445,0.771,0.061,0.245 «إنه»+sep« »@0.391,0.771,0.042,0.245 «لطيف»@0.314,0.771,0.087,0.245
- Lens format: png ✗ (1) 179KB 510ms; jpeg95 ✗ (1) 46KB 477ms; jpeg85 ✗ (1) 28KB 312ms; jpeg70 ✗ (1) 21KB 417ms; jpeg40 ✗ (1) 15KB 351ms;
- Lens letters alone ✗ (1) «اه عود السنجاب ذلك إنه لطيف» 2460×432
- Lens app ✗ (1) shape ✗ «اه عود السنجاب ذلك إنه لطيف» «اه عود السنجاب ذلك إنه لطيف»
    looks: الصورة «اه عود السنجاب ذلك إنه لطيف» | الحروف وحدها «اه عود السنجاب ذلك إنه لطيف» → متطابقتان

## 47_anime_ahatha_shaded_green.jpg — anime style 1230×216, pink shaded, «أهاذا» (Lens: «ألماذا»?)
truth: «ايه ؟ أهاذا ؟»

- Lens one look ✗ (11) shape ✗ «» «» strays 0
    full «»
    lines 
    words (Lens's own lines, word by word with its box)
(no layout)- Lens format: png ✗ (11) 127KB 383ms; jpeg95 ✗ (11) 33KB 368ms; jpeg85 ✗ (11) 21KB 354ms; jpeg70 ✗ (11) 16KB 335ms; jpeg40 ✗ (11) 12KB 258ms;
- Lens letters alone ✗ (1) «ايه؟ أماذا؟» 2460×432
- Lens app ✗ (1) shape ✗ «ايه؟ أماذا؟» «ايه؟ أماذا؟»
    looks: الصورة «» | ×2 «» | الوسط «» | الوسط ×2 «» → لا ترجمة
    looks: الصورة «» | الحروف وحدها «ايه ؟ أماذا ؟» → الحروف وحدها (لم تقرأها الصورة)

## Lens upload format (same picture, same size; one look each)

| format | avg size | median ms | p90 ms | failed |
|---|---|---|---|---|
| png | 192 KB | 413 | 505 | 0 |
| jpeg95 | 44 KB | 326 | 382 | 0 |
| jpeg85 | 25 KB | 336 | 389 | 0 |
| jpeg70 | 19 KB | 328 | 371 | 0 |
| jpeg40 | 14 KB | 316 | 355 | 0 |

## Summary (after the app's classic cleaning; errors = edit distance to the truth)

| engine | exact | char errors | CER |
|---|---|---|---|
| lens one look | 45/59 | 41 | 4.0% |
| lens format png | 45/59 | 41 | 4.0% |
| lens format jpeg95 | 44/59 | 45 | 4.3% |
| lens format jpeg85 | 45/59 | 40 | 3.9% |
| lens format jpeg70 | 45/59 | 41 | 4.0% |
| lens format jpeg40 | 45/59 | 41 | 4.0% |
| lens letters alone (diagnostic) | 44/57 | 59 | 5.7% |
| lens app (multi-view) | 52/59 | 13 | 1.3% |

## Shape kept (lines, dialogue dashes, punctuation — after the app's Lens/Vision cleaning)

| engine | exact shape |
|---|---|
| lens one look | 41/59 |
| lens format png | 41/59 |
| lens format jpeg95 | 40/59 |
| lens format jpeg85 | 41/59 |
| lens format jpeg70 | 41/59 |
| lens format jpeg40 | 41/59 |
| lens app (multi-view) | 50/59 |
