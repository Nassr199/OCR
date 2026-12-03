# OCR bench — commit 9342056d5fdb9abcdecb4cbe4ece561c55421cc9 — 2026-12-03T05:59:03.356036563Z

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
- Lens format: png ✓ 188KB 320ms; jpeg95 ✓ 48KB 266ms; jpeg85 ✓ 26KB 251ms; jpeg70 ✓ 19KB 261ms; jpeg40 ✓ 14KB 254ms;
- letters alone trusted (the app reads them instead of the picture)
- Lens letters alone ✓ «حبيبي، هل أنت بخير؟» 2460×402
- Lens two views (one request 127KB 401ms): letters ✓ «حبيبي، هل أنت بخير؟» picture ✓ «حبيبي، هل أنت بخير؟» fused ✓ «حبيبي، هل أنت بخير؟»
    letters words: «aç»@381-420,145-192 «Mustafa»@162-470,206-273 «حبيبي»@1425-1640,219-314 «،»@1390-1404,219-314 «هل»@1229-1351,219-314 «أنت»@1059-1193,219-314 «بخير»@851-1021,219-314 «؟»@820-851,219-314 «aj»@1984-2011,147-187 «Tasarım»@2021-2160,147-186 «oğ»@2124-2220,206-270
    picture words: «Saç»@361-419,148-183 «Tasarım»@429-566,148-183 «Mustafa»@162-473,214-316 «Gümüş»@497-762,214-316 «حبيبي»@1421-1643,215-317 «،»@1390-1403,215-317 «هل»@1226-1350,215-317 «أنت»@1061-1195,215-317 «بخير»@850-1020,214-317 «؟»@821-851,214-316 «Makyaj»@1888-2010,146-186 «Tasarım»@2024-2161,146-186 «Beste»@1754-1961,207-275 «Bayoğlu»@1992-2294,207-275
- Lens app ✓ shape ✓ «حبيبي، هل أنت بخير؟»
    looks: الحروف «aç ⏎ aj Tasarım ⏎ oğ ⏎ حبيبي، هل أنت بخير؟ ⏎ Mustafa» | الصورة «Saç Tasarım ⏎ Makyaj Tasarım ⏎ Beste Bayoğlu ⏎ حبيبي، هل أنت بخير؟ ⏎ Mustafa Güm» → «aç ⏎ aj Tasarım ⏎ oğ ⏎ حبيبي، هل أنت بخير؟ ⏎ Mustafa»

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
- Lens format: png ✓ 174KB 313ms; jpeg95 ✓ 46KB 290ms; jpeg85 ✓ 24KB 266ms; jpeg70 ✓ 18KB 279ms; jpeg40 ✓ 13KB 481ms;
- letters alone trusted (the app reads them instead of the picture)
- Lens letters alone ✓ «حبيبي، هل أنت بخير؟» 2460×402
- Lens two views (one request 126KB 502ms): letters ✓ «حبيبي، هل أنت بخير؟» picture ✓ «حبيبي، هل أنت بخير؟» fused ✓ «حبيبي، هل أنت بخير؟»
    letters words: «حبيبي»@1425-1640,219-314 «،»@1390-1404,219-314 «هل»@1229-1351,219-314 «أنت»@1059-1193,219-314 «بخير»@851-1021,219-314 «؟»@820-851,219-314 «Makyaj»@1881-2012,145-187 «Tasarım»@2023-2162,145-187 «Beste»@1754-1962,203-277 «Bayoğlu»@1990-2293,203-277
    picture words: «Saç»@361-420,149-182 «Tasarım»@429-566,149-182 «Mustafa»@164-472,213-316 «Gümüş»@498-761,213-316 «حبيبي»@1421-1643,214-318 «،»@1390-1403,214-317 «هل»@1226-1348,214-317 «أنت»@1060-1195,214-317 «بخير»@851-1018,213-317 «؟»@820-851,213-316 «Makyaj»@1885-2010,145-185 «Tasarım»@2024-2161,145-185 «Beste»@1755-1961,206-275 «Bayoğlu»@1992-2295,206-275
- Lens app ✓ shape ✓ «حبيبي، هل أنت بخير؟»
    looks: الحروف «Makyaj Tasarım ⏎ Beste Bayoğlu ⏎ حبيبي، هل أنت بخير؟» | الصورة «Saç Tasarım ⏎ Makyaj Tasarım ⏎ Beste Bayoğlu ⏎ حبيبي، هل أنت بخير؟ ⏎ Mustafa Güm» → «Makyaj Tasarım ⏎ Beste Bayoğlu ⏎ حبيبي، هل أنت بخير؟»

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
- Lens format: png ✓ 190KB 474ms; jpeg95 ✓ 48KB 405ms; jpeg85 ✓ 26KB 405ms; jpeg70 ✓ 19KB 390ms; jpeg40 ✓ 14KB 373ms;
- letters alone not trusted (box or another colour: the app reads the picture)
- Lens letters alone ✓ «حبيبي، هل أنت بخير؟» 2460×402
- Lens two views (one request 133KB 508ms): letters ✓ «حبيبي، هل أنت بخير؟» picture ✓ «حبيبي، هل أنت بخير؟» fused ✓ «حبيبي، هل أنت بخير؟»
    letters words: «Saç»@359-423,145-186 «Tasarım»@429-568,145-186 «Mustafa»@165-471,204-274 «Gü»@496-604,204-273 «حبيبي»@1425-1641,219-314 «،»@1390-1404,219-314 «هل»@1229-1351,219-314 «أنت»@1059-1193,219-314 «بخير»@851-1021,219-314 «؟»@821-852,219-314 «Makyaj»@1878-2013,145-186 «T»@2022-2053,145-186 «Beste»@1745-1960,208-270
    picture words: «Saç»@361-419,147-182 «Tasarım»@428-567,147-182 «Mustafa»@160-474,215-315 «Gümüş»@498-763,215-315 «حبيبي»@1423-1642,216-317 «،»@1390-1403,216-316 «هل»@1226-1351,216-316 «أنت»@1062-1193,216-316 «بخير»@852-1019,216-316 «؟»@819-851,215-315 «Makyaj»@1884-2010,145-185 «Tasarım»@2025-2162,145-185 «Beste»@1755-1961,206-274 «Bayoğlu»@1991-2294,206-274
- Lens app ✓ shape ✓ «حبيبي، هل أنت بخير؟»

## 02_habibi_alone.jpg — no credits
truth: «حبيبي، هل أنت بخير؟»

- Lens one look ✓ shape ✓ «حبيبي، هل أنت بخير؟» strays 0
    full «حبيبي، هل أنت بخير؟»
    lines حبيبي، هل أنت بخير؟[0.500,0.667,0.336,0.239 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «حبيبي»@0.622,0.667,0.092,0.239 «،»+sep« »@0.567,0.667,0.007,0.239 «هل»+sep« »@0.523,0.667,0.051,0.239 «أنت»+sep« »@0.458,0.667,0.055,0.239 «بخير»@0.380,0.667,0.069,0.239 «؟»@0.339,0.667,0.015,0.239
- Lens format: png ✓ 155KB 396ms; jpeg95 ✓ 34KB 327ms; jpeg85 ✓ 17KB 388ms; jpeg70 ✓ 12KB 322ms; jpeg40 ✓ 9KB 289ms;
- letters alone trusted (the app reads them instead of the picture)
- Lens letters alone ✓ «حبيبي، هل أنت بخير؟» 2460×402
- Lens two views (one request 95KB 474ms): letters ✓ «حبيبي، هل أنت بخير؟» picture ✓ «حبيبي، هل أنت بخير؟» fused ✓ «حبيبي، هل أنت بخير؟»
    letters words: «حبيبي»@1425-1640,219-314 «،»@1390-1404,219-314 «هل»@1229-1351,219-314 «أنت»@1059-1193,219-314 «بخير»@851-1021,219-314 «؟»@820-851,219-314
    picture words: «حبيبي»@1424-1641,221-313 «،»@1395-1404,221-313 «هل»@1231-1351,221-313 «أنت»@1062-1194,221-313 «بخير»@853-1019,221-313 «؟»@819-851,221-313
- Lens app ✓ shape ✓ «حبيبي، هل أنت بخير؟»
    looks: الحروف «حبيبي، هل أنت بخير؟» | الصورة «حبيبي، هل أنت بخير؟» → «حبيبي، هل أنت بخير؟»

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
- Lens format: png ✗ (3) 214KB 495ms; jpeg95 ✗ (3) 49KB 381ms; jpeg85 ✗ (3) 25KB 422ms; jpeg70 ✗ (3) 18KB 391ms; jpeg40 ✗ (3) 13KB 365ms;
- letters alone trusted (the app reads them instead of the picture)
- Lens letters alone ✓ «أبي» 2460×402
- Lens two views (one request 135KB 492ms): letters ✓ «أبي» picture ✓ «أبي» fused ✓ «أبي»
    letters words: «Yardımcı»@303-458,141-185 «Yönetmen»@469-639,141-185 «Gökhan»@181-476,200-275 «Yılmaz»@501-756,200-274 «Koordinatörü»@1175-1397,142-183 «ineş»@1318-1478,213-314 «أبي»@1161-1285,213-315 «Süel»@2074-2249,206-271 «Y»@2038-2075,146-175
    picture words: «Yardımcı»@300-458,140-184 «Yönetmen»@467-638,141-185 «Gökhan»@189-477,198-275 «Yılmaz»@505-756,198-275 «Yapım»@1054-1167,142-183 «Koordinatörü»@1176-1397,142-182 «Dan»@978-1121,199-314 «أبي»@1158-1281,199-314 «ineş»@1326-1474,196-311 «2.»@1761-1790,142-186 «Ekip»@1802-1880,142-185 «Görüntü»@1893-2030,142-185 «Yönetmeni»@2041-2223,142-185 «Tuğberk»@1741-2055,199-278 «Süel»@2079-2240,199-277
- Lens app ✓ shape ✓ «أبي»
    looks: الحروف «Yardımcı Yönetmen ⏎ Koordinatörü ⏎ Y ⏎ Gökhan Yılmaz ⏎ ineş أبي ⏎ Süel» | الصورة «Yardımcı Yönetmen ⏎ Yapım Koordinatörü ⏎ 2. Ekip Görüntü Yönetmeni ⏎ Gökhan Yılm» → «Yardımcı Yönetmen ⏎ Koordinatörü ⏎ Y ⏎ Gökhan Yılmaz ⏎ ineş أبي ⏎ Süel»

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
- Lens format: png ✗ (1) 218KB 479ms; jpeg95 ✗ (1) 42KB 310ms; jpeg85 ✗ (1) 20KB 282ms; jpeg70 ✗ (1) 14KB 260ms; jpeg40 ✗ (1) 10KB 271ms;
- letters alone not trusted (box or another colour: the app reads the picture)
- Lens letters alone ✓ «أبي» 2460×402
- Lens two views (one request 117KB 349ms): letters ✓ «أبي» picture ✗ (1) «بي» fused ✓ «أبي»
    letters words: «Y»@301-336,142-183 «dımcı»@363-459,142-183 «Y»@470-501,142-183 «ne»@516-556,142-183 «Gökh»@182-382,205-259 «أبي»@1160-1285,219-316 «Ekip»@1803-1882,144-185 «Güntü»@1891-2030,144-185 «Yönetmeni»@2042-2226,144-185 «erk»@1929-2054,202-270 «Süel»@2081-2243,202-270
    picture words: «Yardımcı»@299-459,143-182 «Yönetmen»@467-638,144-183 «Gökhan»@190-477,200-274 «Yılmaz»@505-757,200-274 «Yapım»@1055-1167,148-183 «Koordinatörü»@1177-1399,148-183 «Dan»@969-1127,215-279 «بي»@1171-1256,272-314 «ines»@1327-1474,215-278 «2.»@1761-1789,143-184 «Ekip»@1801-1879,143-183 «Görüntü»@1892-2030,143-183 «Yönetmeni»@2041-2224,143-183 «Tuğberk»@1741-2055,201-275 «Süel»@2079-2241,201-274
- Lens app ✓ shape ✓ «أبي»
    looks: الصورة «Yardımcı Yönetmen ⏎ Yapım Koordinatörü ⏎ 2. Ekip Görüntü Yönetmeni ⏎ Gökhan Yılm» | ×2 «Yardımcı Yönetmen ⏎ Yapım Koordinatörü ⏎ 2. Ekip Görüntü Yönetmeni ⏎ Gökhan Yılm» | حول الترجمة «Yapım Koordinat ⏎ أبي ⏎ n» | شريط الترجمة «3:» → حول الترجمة

## 04_two_lines.jpg — two lines
truth: «أجل، أنا بخير. ⏎ لا تقلق عليّ.»

- Lens one look ✓ shape ✗ «أجل، أنا بخير. ⏎ لا تقلق علي.» «أجل، أنا بخير. لا تقلق علي.» strays 0
    full «أجل، أنا بخير. ⏎ لا تقلق علي.»
    lines أجل، أنا بخير.[0.499,0.431,0.179,0.219 p0] لا تقلق علي.[0.500,0.743,0.173,0.179 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «أجل»@0.564,0.426,0.050,0.219 «،»+sep« »@0.532,0.430,0.006,0.214 «أنا»+sep« »@0.502,0.429,0.027,0.214 «بخير»@0.445,0.433,0.058,0.214 «.»+sep« »@0.412,0.440,0.005,0.214
      line: «لا»+sep« »@0.577,0.738,0.020,0.174 «تقلق»+sep« »@0.520,0.743,0.070,0.174 «علي»@0.448,0.743,0.062,0.174 «.»@0.418,0.749,0.007,0.174
- Lens format: png ✓ 144KB 386ms; jpeg95 ✓ 34KB 307ms; jpeg85 ✓ 16KB 355ms; jpeg70 ✓ 12KB 345ms; jpeg40 ✓ 9KB 363ms;
- letters alone not trusted (box or another colour: the app reads the picture)
- Lens letters alone ✗ (1) «أجل، أنا بخبر. لا تقلق علي.» 2460×402
- Lens two views (one request 94KB 471ms): letters ✓ «أجل، أنا بخير. لا تقلق علي.» picture ✓ «أجل، أنا بخير. لا تقلق علي.» fused ✓ «أجل، أنا بخير. لا تقلق علي.»
    letters words: «أجل»@1320-1450,136-217 «،»@1302-1313,137-218 «أنا»@1204-1268,137-219 «بخير»@1022-1165,137-219 «.»@1009-1027,140-221 «لا»@1397-1441,265-331 «تقلق»@1197-1364,267-333 «عليّ»@1032-1178,269-335 «.»@1020-1036,270-336
    picture words: «أجل»@1326-1448,134-215 «،»@1302-1314,134-215 «أنا»@1205-1268,135-216 «بخير»@1027-1166,136-217 «.»@1011-1022,137-218 «لا»@1398-1437,262-331 «تقلق»@1206-1365,264-333 «عليّ»@1042-1177,266-335 «.»@1020-1032,267-336
- Lens app ✓ shape ✗ «أجل، أنا بخير. ⏎ لا تقلق علي.» «أجل، أنا بخير. لا تقلق علي.»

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
- Lens format: png ✓ 176KB 499ms; jpeg95 ✓ 44KB 393ms; jpeg85 ✓ 24KB 377ms; jpeg70 ✓ 18KB 372ms; jpeg40 ✓ 13KB 365ms;
- letters alone not trusted (box or another colour: the app reads the picture)
- Lens letters alone ✗ (2) «لا أعرف ماذا سأفعل الآن، كل شيء نغبر» 2460×402
- Lens two views (one request 117KB 460ms): letters ✗ (2) «لا أعرف ماذا سأفعل الآن، كل شيء نغبر» picture ✓ «لا أعرف ماذا سأفعل الآن، كل شيء تغير» fused ✗ (2) «لا أعرف ماذا سأفعل الآن، كل شيء نغبر»
    letters words: «لا»@1849-1888,213-301 «أعرف»@1636-1815,214-302 «ماذا»@1484-1597,214-302 «سأفعل»@1214-1447,214-302 «الآن»@1065-1188,215-303 «،»@1048-1062,215-303 «كل»@908-1016,215-303 «شيء»@722-886,215-303 «نغبّر»@553-690,215-304 «Al»@131-216,208-261
    picture words: «Kurgu»@239-352,147-184 «Ali»@141-244,203-276 «Kaya»@275-454,205-278 «لا»@1849-1889,212-301 «أعرف»@1636-1812,212-301 «ماذا»@1485-1599,213-302 «سأفعل»@1222-1447,213-302 «الآن»@1065-1189,213-303 «،»@1045-1058,214-303 «كل»@913-1013,214-303 «شيء»@722-884,214-303 «تغيّر»@559-692,214-304 «Müzik»@2098-2213,148-180 «Can»@1963-2105,212-301 «Ercan»@2133-2355,211-301
- Lens app ✓ shape ✓ «لا أعرف ماذا سأفعل الآن، كل شيء تغير»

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
- Lens format: png ✓ 164KB 310ms; jpeg95 ✓ 35KB 244ms; jpeg85 ✓ 16KB 392ms; jpeg70 ✓ 12KB 264ms; jpeg40 ✓ 9KB 231ms;
- letters alone not trusted (box or another colour: the app reads the picture)
- Lens letters alone ✓ «لا، لم يحدث شيء» 2460×402
- Lens two views (one request 102KB 342ms): letters ✓ «لا، لم يحدث شيء» picture ✓ «لا، لم يحدث شيء» fused ✓ «لا، لم يحدث شيء»
    letters words: «Styling»@399-525,144-186 «Aslı»@269-408,204-280 «Çolak»@441-653,204-279 «لا»@1521-1566,228-304 «،»@1484-1507,228-304 «لم»@1361-1448,228-304 «يحدث»@1125-1325,228-304 «شيء»@896-1081,228-305
    picture words: «Styling»@401-524,146-184 «Aslı»@271-412,203-279 «Çolak»@444-656,203-279 «لا»@1520-1563,224-302 «،»@1488-1503,224-302 «لم»@1359-1447,224-302 «يحدث»@1123-1326,224-302 «شيء»@895-1081,224-303
- Lens app ✓ shape ✓ «لا، لم يحدث شيء»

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
- Lens format: png ✓ 194KB 347ms; jpeg95 ✓ 44KB 301ms; jpeg85 ✓ 22KB 437ms; jpeg70 ✓ 15KB 402ms; jpeg40 ✓ 11KB 390ms;
- letters alone trusted (the app reads them instead of the picture)
- Lens letters alone ✓ «نعم» 2460×402
- Lens two views (one request 112KB 448ms): letters ✓ «نعم» picture ✓ «نعم» fused ✓ «نعم»
    letters words: «نعم»@1172-1300,238-289 «in»@1368-1441,203-265 «osttim»@1865-1967,145-178 «Sorumlusu»@1975-2152,145-177 «Hilcen»@1782-2031,206-264 «Can»@2061-2202,206-263
    picture words: «Sanat»@332-418,146-178 «Yönetmeni»@431-612,146-178 «İsmail»@193-426,197-262 «Durmaz»@457-750,198-263 «Görüntü»@1062-1201,143-178 «Yönetmeni»@1214-1395,143-178 «Sel»@1019-1133,205-262 «نعم»@1173-1297,199-291 «din»@1336-1440,199-290 «Kostüm»@1834-1966,145-179 «Sorumlusu»@1977-2151,145-179 «Hilcen»@1789-2032,202-266 «Can»@2062-2203,202-266
- Lens app ✓ shape ✓ «نعم»
    looks: الحروف «osttim Sorumlusu ⏎ in ⏎ Hilcen Can ⏎ نعم» | الصورة «Sanat Yönetmeni ⏎ Görüntü Yönetmeni ⏎ Kostüm Sorumlusu ⏎ İsmail Durmaz ⏎ Sel ⏎ ن» → «osttim Sorumlusu ⏎ in ⏎ Hilcen Can ⏎ نعم»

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
- Lens format: png ✓ 194KB 488ms; jpeg95 ✓ 39KB 388ms; jpeg85 ✓ 18KB 409ms; jpeg70 ✓ 13KB 408ms; jpeg40 ✓ 9KB 384ms;
- letters alone trusted (the app reads them instead of the picture)
- Lens letters alone ✓ «نعم» 2460×402
- Lens two views (one request 105KB 487ms): letters ✓ «نعم» picture ✓ «نعم» fused ✓ «نعم»
    letters words: «نعم»@1172-1300,238-289 «in»@1369-1442,200-265 «ostüm»@1864-1965,143-177 «Sorumlusu»@1974-2149,143-176 «Hilcen»@1781-2030,202-262 «Can»@2059-2201,202-261
    picture words: «Sanat»@331-421,146-177 «Yönetmeni»@430-612,146-177 «İsmail»@192-427,196-260 «Durmaz»@457-751,198-262 «Görtintü»@1058-1200,142-176 «Yönetmeni»@1211-1392,142-175 «Sel»@1015-1137,207-258 «lin»@1332-1445,204-292 «نعم»@1163-1297,205-294 «Kostüm»@1834-1966,145-178 «Sorumlusu»@1977-2150,145-178 «Hilcen»@1788-2031,199-262 «Can»@2062-2203,199-262
- Lens app ✓ shape ✓ «نعم»
    looks: الحروف «ostüm Sorumlusu ⏎ in ⏎ Hilcen Can ⏎ نعم» | الصورة «Sanat Yönetmeni ⏎ Görtintü Yönetmeni ⏎ Kostüm Sorumlusu ⏎ İsmail Durmaz ⏎ Sel ⏎ » → «ostüm Sorumlusu ⏎ in ⏎ Hilcen Can ⏎ نعم»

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
- Lens format: png ✓ 217KB 436ms; jpeg95 ✓ 46KB 318ms; jpeg85 ✓ 23KB 367ms; jpeg70 ✓ 16KB 323ms; jpeg40 ✓ 12KB 304ms;
- letters alone trusted (the app reads them instead of the picture)
- Lens letters alone ✓ «أمي» 2460×402
- Lens two views (one request 113KB 465ms): letters ✓ «أمي» picture ✓ «أمي» fused ✓ «أمي»
    letters words: «İs»@190-260,178-309 «Durmaz»@435-753,175-319 «أمي»@1164-1310,220-315
    picture words: «Sanat»@331-419,135-202 «Yönetmeni»@430-612,135-202 «İsmail»@193-427,187-304 «Durmaz»@458-751,188-305 «Sanat»@1088-1178,133-203 «Yönetmeni»@1189-1370,133-203 «İsma»@950-1127,180-331 «أمي»@1158-1304,179-329 «maz»@1351-1505,178-329 «Kostüm»@1832-1967,136-199 «Sorumlusu»@1976-2151,136-199 «Hilcen»@1788-2031,183-310 «Can»@2062-2203,183-310
- Lens app ✓ shape ✓ «أمي»
    looks: الحروف «İs ⏎ Durmaz ⏎ أمي» | الصورة «Sanat Yönetmeni ⏎ Sanat Yönetmeni ⏎ Kostüm Sorumlusu ⏎ İsmail Durmaz İsma أمي ma» → «İs ⏎ Durmaz ⏎ أمي»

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
- Lens format: png ✗ (2) 217KB 483ms; jpeg95 ✗ (2) 41KB 408ms; jpeg85 ✗ (1) 19KB 278ms; jpeg70 ✗ (1) 14KB 327ms; jpeg40 ✗ (1) 10KB 278ms;
- letters alone trusted (the app reads them instead of the picture)
- Lens letters alone ✓ «أمي» 2460×402
- Lens two views (one request 105KB 361ms): letters ✓ «أمي» picture ✗ (2) «می» fused ✓ «أمي»
    letters words: «İs»@192-260,194-261 «Durmaz»@444-759,182-267 «أمي»@1164-1310,220-315
    picture words: «Sanat»@331-420,144-176 «Yönetmeni»@431-612,144-176 «İsmail»@192-426,197-262 «Durmaz»@457-750,198-263 «Sanat»@1087-1178,145-176 «Yönetmeni»@1187-1370,145-176 «می»@1224-1255,246-330 «Kostüm»@1830-1966,146-176 «Sorumlusu»@1976-2151,146-176 «Hilcen»@1783-2031,200-262 «Can»@2061-2203,200-262
- Lens app ✓ shape ✓ «أمي»
    looks: الحروف «İs ⏎ Durmaz ⏎ أمي» | الصورة «Sanat Yönetmeni ⏎ Sanat Yönetmeni ⏎ Kostüm Sorumlusu ⏎ İsmail Durmaz ⏎ Hilcen Ca» → «İs ⏎ Durmaz ⏎ أمي»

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
- Lens format: png ✓ 195KB 309ms; jpeg95 ✓ 43KB 254ms; jpeg85 ✓ 22KB 282ms; jpeg70 ✓ 15KB 272ms; jpeg40 ✓ 11KB 271ms;
- letters alone not trusted (box or another colour: the app reads the picture)
- Lens letters alone ✓ «ماذا؟» 2460×402
- Lens two views (one request 116KB 344ms): letters ✓ «ماذا؟» picture ✓ «ماذا؟» fused ✓ «ماذا؟»
    letters words: «Sanat»@331-420,145-175 «ostim»@1194-1295,144-176 «ماذا»@1188-1328,214-280 «؟»@1139-1182,214-280 «Kosttim»@1835-1967,145-177 «Sorumlusu»@1975-2151,145-176 «ilcen»@1848-2033,203-261 «Can»@2059-2201,203-260
    picture words: «Sanat»@331-420,145-177 «Yönetmeni»@430-612,145-177 «İsmail»@193-428,197-261 «Durmaz»@457-750,198-262 «Kostüm»@1162-1296,147-176 «an»@1355-1440,211-277 «ماذا»@1191-1329,210-277 «؟»@1144-1182,210-276 «Hi»@1025-1109,210-276 «Kostüm»@1832-1966,145-177 «Sorumlusu»@1977-2151,145-177 «Hilcen»@1789-2031,201-262 «Can»@2063-2203,201-262
- Lens app ✓ shape ✓ «ماذا؟»
    looks: الصورة «Sanat Yönetmeni ⏎ Kostüm ⏎ Kostüm Sorumlusu ⏎ İsmail Durmaz ⏎ an ماذا؟ Hi ⏎ Hilc» | ×2 «Sanat Yönetmeni ⏎ Kostüm ⏎ Kostüm Sorumlusu ⏎ İsmail Durmaz ⏎ an ماذا؟ Hi ⏎ Hilc» | حول الترجمة «Kostüm ⏎ an ماذا؟ Hi» | شريط الترجمة «İsmail Durmaz ⏎ Hi ⏎ an ماذا؟ ⏎ Hilcen Can» → الصورة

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
- Lens format: png ✓ 193KB 493ms; jpeg95 ✓ 40KB 398ms; jpeg85 ✓ 19KB 383ms; jpeg70 ✓ 13KB 384ms; jpeg40 ✓ 10KB 385ms;
- letters alone trusted (the app reads them instead of the picture)
- Lens letters alone ✓ «ماذا؟» 2460×402
- Lens two views (one request 110KB 518ms): letters ✓ «ماذا؟» picture ✓ «ماذا؟» fused ✓ «ماذا؟»
    letters words: «Sanat»@329-420,146-177 «osttim»@1191-1293,144-176 «ماذا»@1188-1328,214-280 «؟»@1139-1182,214-280 «Kostüm»@1836-1967,145-176 «Sorumlusu»@1975-2151,145-175 «ilcen»@1846-2033,201-262 «Can»@2060-2202,201-261
    picture words: «Sanat»@329-420,146-176 «Yönetmeni»@429-613,146-176 «İsmail»@192-427,196-261 «Durmaz»@457-750,197-262 «Kostüm»@1163-1297,147-176 «an»@1351-1441,209-277 «ماذا»@1186-1328,209-277 «؟»@1140-1182,209-277 «Hi»@1017-1108,209-277 «Kostüm»@1833-1966,146-177 «Sorumlusu»@1977-2150,146-177 «Hilcen»@1789-2031,202-263 «Can»@2062-2203,202-263
- Lens app ✓ shape ✓ «ماذا؟»
    looks: الحروف «Sanat ⏎ osttim ⏎ Kostüm Sorumlusu ⏎ ilcen Can ⏎ ماذا؟» | الصورة «Sanat Yönetmeni ⏎ Kostüm ⏎ Kostüm Sorumlusu ⏎ İsmail Durmaz ⏎ an ماذا؟ Hi ⏎ Hilc» → «Sanat ⏎ osttim ⏎ Kostüm Sorumlusu ⏎ ilcen Can ⏎ ماذا؟»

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
- Lens format: png ✗ (4) 189KB 430ms; jpeg95 ✗ (4) 42KB 343ms; jpeg85 ✗ (4) 20KB 341ms; jpeg70 ✗ (4) 14KB 333ms; jpeg40 ✗ (4) 10KB 331ms;
- letters alone not trusted (box or another colour: the app reads the picture)
- Lens letters alone ✗ (4) «» 2460×402
- Lens two views (one request 105KB 375ms): letters ✗ (4) «» picture ✓ «حسنا» fused ✗ (4) «»
    letters words: «Yapımcı»@1152-1303,143-187 «Ketay»@988-1478,200-281
    picture words: «Sanat»@330-420,144-183 «Yönetmeni»@430-612,144-183 «İsmail»@193-426,197-276 «Durmaz»@457-750,199-278 «Yapımcı»@1154-1299,147-183 «Kei»@991-1106,200-280 «حسنًا»@1145-1333,200-281 «tay»@1366-1477,201-282 «Kostüm»@1832-1966,145-184 «Sorumlusu»@1977-2151,145-184 «Hilcen»@1788-2031,201-277 «Can»@2062-2204,201-277
- Lens app ✓ shape ✓ «حسنا»
    looks: الصورة «Sanat Yönetmeni ⏎ Yapımcı ⏎ Kostüm Sorumlusu ⏎ İsmail Durmaz ⏎ Ketay ⏎ Hilcen Ca» | ×2 «Sanat Yönetmeni ⏎ Yapımcı ⏎ Kostüm Sorumlusu ⏎ İsmail Durmaz ⏎ Ker ⏎ tay حسنًا ⏎» | الوسط «Yapımcı ⏎ maz ⏎ Kei ⏎ tay ⏎ H» | الوسط ×2 «Yapımcı ⏎ tay ⏎ حسنًا ⏎ Ker ⏎ maz» → ×2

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
- Lens format: png ✗ (4) 186KB 261ms; jpeg95 ✗ (4) 37KB 233ms; jpeg85 ✗ (4) 16KB 341ms; jpeg70 ✗ (4) 12KB 224ms; jpeg40 ✗ (4) 8KB 222ms;
- letters alone not trusted (box or another colour: the app reads the picture)
- Lens letters alone ✗ (4) «» 2460×402
- Lens two views (one request 97KB 334ms): letters ✗ (4) «» picture ✗ (4) «» fused ✗ (4) «»
    letters words: «Yapıncı»@1151-1300,140-185 «Ketay»@988-1480,190-280
    picture words: «Sanat»@329-421,142-182 «Yönetmeni»@430-612,142-182 «İsmail»@192-427,191-276 «Durmaz»@457-751,193-278 «Yapımcı»@1153-1298,139-184 «Hilcen»@1777-2033,202-271 «Can»@2061-2203,203-272
- Lens app ✗ (4) shape ✗ «» «»
    looks: الصورة «Sanat Yönetmeni ⏎ Yapımcı ⏎ İsmail Durmaz ⏎ Ketay ⏎ Hilcen Can» | ×2 «Sanat Yönetmeni ⏎ Yapımcı ⏎ İsmail Durmaz ⏎ Ketay ⏎ Hilcen Can» | الوسط «Yapımcı ⏎ maz ⏎ Ketay ⏎ H» | الوسط ×2 «Yapımcı ⏎ maz ⏎ H» | الحروف وحدها «Yapıncı ⏎ Ketay» → لا ترجمة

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
- Lens format: png ✓ 186KB 288ms; jpeg95 ✓ 42KB 236ms; jpeg85 ✓ 21KB 267ms; jpeg70 ✓ 15KB 272ms; jpeg40 ✓ 11KB 278ms;
- letters alone trusted (the app reads them instead of the picture)
- Lens letters alone ✓ «لماذا؟» 2460×402
- Lens two views (one request 124KB 339ms): letters ✓ «لماذا؟» picture ✓ «لماذا؟» fused ✓ «لماذا؟»
    letters words: «İsmail»@194-433,190-269 «Durmaz»@450-753,190-269 «لماذا»@1164-1346,214-277 «؟»@1122-1166,214-277 «Kostüm»@1836-1966,142-181 «Sorumlusu»@1977-2151,142-181 «ilcen»@1848-2032,198-269 «Can»@2059-2201,198-268
    picture words: «Sanat»@330-420,143-180 «Yönetmeni»@430-613,143-180 «İsmail»@193-428,197-268 «Durmaz»@457-751,198-269 «E»@1021-1071,211-278 «Senaryo»@1160-1296,144-179 «لماذا»@1177-1343,211-279 «؟»@1128-1164,211-278 «Kostüm»@1834-1967,142-181 «Sorumlusu»@1977-2151,142-181 «Hilcen»@1789-2031,196-271 «Can»@2062-2204,196-271
- Lens app ✓ shape ✓ «لماذا؟»
    looks: الحروف «Kostüm Sorumlusu ⏎ İsmail Durmaz ⏎ لماذا؟ ⏎ ilcen Can» | الصورة «Sanat Yönetmeni ⏎ Senaryo ⏎ Kostüm Sorumlusu ⏎ İsmail Durmaz ⏎ E ⏎ لماذا؟ ⏎ Hilc» → «Kostüm Sorumlusu ⏎ İsmail Durmaz ⏎ لماذا؟ ⏎ ilcen Can»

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
- Lens format: png ✓ 187KB 301ms; jpeg95 ✓ 39KB 264ms; jpeg85 ✓ 18KB 266ms; jpeg70 ✓ 13KB 304ms; jpeg40 ✓ 10KB 244ms;
- letters alone trusted (the app reads them instead of the picture)
- Lens letters alone ✓ «لماذا؟» 2460×402
- Lens two views (one request 121KB 340ms): letters ✓ «لماذا؟» picture ✓ «لماذا؟» fused ✓ «لماذا؟»
    letters words: «İsmail»@187-432,179-261 «Durmaz»@440-755,179-261 «لماذا»@1164-1346,214-277 «؟»@1122-1166,214-277 «Kostum»@1834-1966,144-177 «Sorumlusu»@1977-2152,144-177 «ilcen»@1849-2033,203-262 «Can»@2060-2203,203-261
    picture words: «Sanat»@329-420,146-177 «Yönetmeni»@431-612,146-177 «İsmail»@193-426,197-261 «Durmaz»@458-751,198-262 «-»@1013-1097,213-276 «لماذا»@1171-1352,213-276 «؟»@1122-1166,213-276 «و»@1378-1438,213-276 «Kostüm»@1834-1967,145-178 «Sorumlusu»@1977-2150,145-178 «Hilcen»@1789-2031,203-262 «Can»@2062-2203,203-262
- Lens app ✓ shape ✓ «لماذا؟»
    looks: الحروف «Kostum Sorumlusu ⏎ İsmail Durmaz ⏎ لماذا؟ ⏎ ilcen Can» | الصورة «Sanat Yönetmeni ⏎ Kostüm Sorumlusu ⏎ İsmail Durmaz ⏎ لماذا ؟ ⏎ Hilcen Can» → «Kostum Sorumlusu ⏎ İsmail Durmaz ⏎ لماذا؟ ⏎ ilcen Can»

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
- Lens format: png ✓ 181KB 328ms; jpeg95 ✓ 35KB 247ms; jpeg85 ✓ 21KB 256ms; jpeg70 ✓ 15KB 246ms; jpeg40 ✓ 12KB 363ms;
- letters alone trusted (the app reads them instead of the picture)
- Lens letters alone ✓ «هوليا ابتعدي يا جوليزار» 2460×460
- Lens two views (one request 105KB 320ms): letters ✓ «هوليا ابتعدي يا جوليزار» picture ✓ «هوليا ابتعدي يا جوليزار» fused ✓ «هوليا ابتعدي يا جوليزار»
    letters words: «-»@1337-1365,148-236 «هوليا»@1095-1306,148-236 «-»@1597-1623,273-371 «ابتعدي»@1288-1552,273-371 «يا»@1196-1246,273-371 «جوليزار»@818-1152,273-372
    picture words: «-»@1339-1371,152-239 «هوليا»@1094-1304,152-240 «-»@1591-1632,273-370 «ابتعدي»@1286-1554,273-370 «يا»@1190-1248,273-370 «جوليزار»@824-1147,273-371
- Lens app ✓ shape ✓ «هوليا ابتعدي يا جوليزار»
    looks: الحروف «- هوليا ⏎ - ابتعدي يا جوليزار» | الصورة «- هوليا ⏎ - ابتعدي يا جوليزار» → «- هوليا ⏎ - ابتعدي يا جوليزار»

## 09_two_lines_period.jpg — outlined white text, the shape (lines, dashes, punctuation) must be kept
truth: «هوليا. ساعدوني ⏎ ماذا حدث؟»

- Lens one look ✓ shape ✓ «هوليا. ساعدوني ماذا حدث؟» strays 0
    full «هوليا. ساعدوني ⏎ ماذا حدث؟»
    lines هوليا. ساعدوني[0.499,0.406,0.282,0.213 p0] ماذا حدث؟[0.500,0.671,0.180,0.170 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «هوليا»@0.596,0.403,0.087,0.209 «.»+sep« »@0.545,0.406,0.010,0.204 «ساعدوني»+sep« »@0.440,0.408,0.163,0.213
      line: «ماذا»+sep« »@0.556,0.669,0.067,0.165 «حدث»@0.467,0.669,0.085,0.165 «؟»@0.420,0.674,0.020,0.165
- Lens format: png ✓ 215KB 336ms; jpeg95 ✓ 39KB 249ms; jpeg85 ✓ 23KB 236ms; jpeg70 ✓ 17KB 232ms; jpeg40 ✓ 12KB 232ms;
- letters alone trusted (the app reads them instead of the picture)
- Lens letters alone ✓ «هوليا. ساعدوني ماذا حدث؟» 2460×460
- Lens two views (one request 113KB 359ms): letters ✓ «هوليا. ساعدوني ماذا حدث؟» picture ✓ «هوليا. ساعدوني ماذا حدث؟» fused ✓ «هوليا. ساعدوني ماذا حدث؟»
    letters words: «هوليا»@1365-1575,144-235 «.»@1329-1346,144-235 «ساعدوني»@894-1285,144-237 «ماذا»@1289-1447,273-344 «حدث»@1062-1253,273-344 «؟»@1013-1052,274-345
    picture words: «هوليا»@1363-1578,143-239 «.»@1330-1351,143-239 «ساعدوني»@883-1284,143-240 «ماذا»@1289-1451,270-348 «حدث»@1050-1253,270-348 «؟»@1012-1057,271-349
- Lens app ✓ shape ✓ «هوليا. ساعدوني ماذا حدث؟»
    looks: الحروف «هوليا. ساعدوني ⏎ ماذا حدث؟» | الصورة «هوليا. ساعدوني ⏎ ماذا حدث؟» → «هوليا. ساعدوني ⏎ ماذا حدث؟»

## 10_dash_one_line.jpg — outlined white text, the shape (lines, dashes, punctuation) must be kept
truth: «- لا أعرف»

- Lens one look ✓ shape ✓ «لا أعرف» strays 0
    full «- لا أعرف»
    lines - لا أعرف[0.499,0.535,0.169,0.243 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «-»+sep« »@0.575,0.534,0.015,0.235 «لا»+sep« »@0.543,0.534,0.025,0.235 «أعرف»@0.465,0.537,0.102,0.243
- Lens format: png ✓ 214KB 347ms; jpeg95 ✓ 31KB 218ms; jpeg85 ✓ 18KB 245ms; jpeg70 ✓ 13KB 235ms; jpeg40 ✓ 10KB 221ms;
- letters alone trusted (the app reads them instead of the picture)
- Lens letters alone ✓ «لا أعرف» 2460×460
- Lens two views (one request 91KB 346ms): letters ✓ «لا أعرف» picture ✓ «لا أعرف» fused ✓ «لا أعرف»
    letters words: «-»@1403-1428,192-296 «لا»@1307-1364,194-298 «أعرف»@1034-1267,195-300
    picture words: «-»@1401-1431,193-302 «لا»@1306-1366,194-303 «أعرف»@1028-1269,195-305
- Lens app ✓ shape ✓ «لا أعرف»
    looks: الحروف «- لا أعرف» | الصورة «- لا أعرف» → «- لا أعرف»

## 11_ellipsis.jpg — outlined white text, the shape (lines, dashes, punctuation) must be kept
truth: «انتظر... لا تذهب!»

- Lens one look ✓ shape ✓ «انتظر... لا تذهب!» strays 0
    full «انتظر... لا تذهب!»
    lines انتظر... لا تذهب![0.501,0.558,0.294,0.222 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «انتظر»@0.595,0.556,0.107,0.217 «...»+sep« »@0.539,0.556,0.050,0.217 «لا»+sep« »@0.487,0.556,0.024,0.217 «تذهب»@0.411,0.556,0.100,0.217 «!»@0.359,0.561,0.010,0.217
- Lens format: png ✓ 166KB 292ms; jpeg95 ✓ 31KB 309ms; jpeg85 ✓ 18KB 277ms; jpeg70 ✓ 14KB 270ms; jpeg40 ✓ 10KB 226ms;
- letters alone trusted (the app reads them instead of the picture)
- Lens letters alone ✓ «انتظر... لا تذهب!» 2460×460
- Lens two views (one request 96KB 301ms): letters ✓ «انتظر... لا تذهب!» picture ✓ «انتظر... لا تذهب!» fused ✓ «انتظر... لا تذهب!»
    letters words: «انتظر»@1350-1590,209-305 «...»@1269-1360,209-305 «لا»@1175-1227,209-305 «تذهب»@902-1132,209-305 «!»@874-887,209-305
    picture words: «انتظر»@1335-1595,209-305 «...»@1264-1397,209-305 «لا»@1172-1227,209-305 «تذهب»@898-1131,209-305 «!»@872-893,210-306
- Lens app ✓ shape ✓ «انتظر... لا تذهب!»
    looks: الحروف «انتظر... لا تذهب!» | الصورة «انتظر ... لا تذهب!» → «انتظر... لا تذهب!»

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
- Lens format: png ✓ 196KB 294ms; jpeg95 ✓ 36KB 532ms; jpeg85 ✓ 21KB 254ms; jpeg70 ✓ 16KB 546ms; jpeg40 ✓ 12KB 259ms;
- letters alone trusted (the app reads them instead of the picture)
- Lens letters alone ✓ «هل أنت بخير؟ نعم، أنا بخير» 2460×460
- Lens two views (one request 107KB 309ms): letters ✓ «هل أنت بخير؟ نعم، أنا بخير» picture ✓ «هل أنت بخير؟ نعم، أنا بخير» fused ✓ «هل أنت بخير؟ نعم، أنا بخير»
    letters words: «-»@1529-1551,130-234 «هل»@1352-1487,130-234 «أنت»@1174-1315,130-234 «بخير»@942-1126,130-234 «؟»@907-940,131-235 «نعم»@1312-1450,257-364 «،»@1283-1298,258-364 «أنا»@1153-1242,258-364 «بخير»@930-1111,258-365 «-»@1492-1526,312-323
    picture words: «-»@1528-1557,131-234 «هل»@1349-1490,131-234 «أنت»@1167-1319,131-234 «بخير»@942-1128,131-234 «؟»@909-941,131-234 «نعم»@1312-1453,256-371 «،»@1281-1301,256-371 «أنا»@1155-1242,257-372 «بخير»@921-1110,257-373
- Lens app ✓ shape ✓ «هل أنت بخير؟ نعم، أنا بخير»
    looks: الحروف «- هل أنت بخير؟ ⏎ - نعم، أنا بخير» | الصورة «- هل أنت بخير؟ ⏎ نعم، أنا بخير» → «- هل أنت بخير؟ ⏎ - نعم، أنا بخير»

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
- Lens format: png ✓ 144KB 286ms; jpeg95 ✓ 33KB 262ms; jpeg85 ✓ 16KB 229ms; jpeg70 ✓ 11KB 255ms; jpeg40 ✓ 9KB 244ms;
- letters alone not trusted (box or another colour: the app reads the picture)
- Lens letters alone ✗ (3) «هولبا ابتعدي با جولبزار» 2460×402
- Lens two views (one request 90KB 379ms): letters ✗ (3) «هولبا ابتعدي با جولبزار» picture ✓ «هوليا ابتعدي يا جوليزار» fused ✗ (3) «هولبا ابتعدي با جولبزار»
    letters words: «-»@1313-1335,179-245 «هولبا»@1125-1289,179-246 «-»@1512-1530,276-346 «ابتعدي»@1279-1481,276-346 «با»@1204-1239,276-346 «جولبزار»@917-1167,276-347
    picture words: «-»@1315-1334,178-247 «هوليا»@1127-1287,178-247 «-»@1511-1530,274-345 «ابتعدي»@1276-1481,274-345 «يا»@1201-1241,274-345 «جوليزار»@917-1165,274-346
- Lens app ✓ shape ✓ «هوليا ابتعدي يا جوليزار»
    looks: الصورة «هوليا ⏎ - ابتعدي يا جوليزار» | ×2 «- هوليا ⏎ - ابتعدي يا جوليزار» | حول الترجمة «- هوليا ⏎ - ابتعدي يا جوليزار» | شريط الترجمة «- هوليا ⏎ - ابتعدي يا جوليزار» → الصورة + شرطة حوار من قراءة أخرى «- هوليا ⏎ - ابتعدي يا جوليزار»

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
- Lens format: png ✓ 186KB 599ms; jpeg95 ✓ 44KB 541ms; jpeg85 ✓ 23KB 239ms; jpeg70 ✓ 17KB 246ms; jpeg40 ✓ 12KB 252ms;
- letters alone not trusted (box or another colour: the app reads the picture)
- Lens letters alone ✗ (3) «هولبا ابتعدي با جولبزار» 2460×402
- Lens two views (one request 110KB 358ms): letters ✗ (3) «هولبا ابتعدي با جولبزار» picture ✓ «هوليا ابتعدي يا جوليزار» fused ✗ (3) «هولبا ابتعدي با جولبزار»
    letters words: «-»@1313-1335,179-245 «هولبا»@1125-1289,179-246 «-»@1512-1530,276-346 «ابتعدي»@1279-1481,276-346 «با»@1204-1239,276-346 «جولبزار»@917-1167,276-347 «Ali»@1950-2067,207-260
    picture words: «Görüntü»@182-322,146-180 «Yönetmeni»@333-514,146-180 «Selin»@141-328,207-272 «Aydın»@354-561,207-272 «-»@1315-1334,178-247 «هوليا»@1127-1287,178-247 «-»@1511-1530,274-345 «ابتعدي»@1276-1481,274-345 «يا»@1201-1241,274-345 «جوليزار»@917-1165,274-346 «Kurgu»@2059-2173,147-183 «Ali»@1961-2064,204-272 «Kaya»@2095-2274,207-274
- Lens app ✓ shape ✓ «هوليا ابتعدي يا جوليزار»
    looks: الصورة «Görüntü Yönetmeni ⏎ Kurgu ⏎ Selin Aydın ⏎ هوليا ⏎ Ali Kaya ⏎ - ابتعدي يا جوليزار» | ×2 «Görüntü Yönetmeni ⏎ Kurgu ⏎ Selin Aydın ⏎ - هوليا ⏎ Ali Kaya ⏎ - ابتعدي يا جوليز» | حول الترجمة «- هوليا ⏎ - ابتعدي يا جوليزار» | شريط الترجمة «Görüntü Yönetmeni ⏎ Kurgu ⏎ Selin Aydın ⏎ - هوليا ⏎ Ali Kaya ⏎ - ابتعدي يا جوليز» → الصورة + شرطة حوار من قراءة أخرى «Görüntü Yönetmeni ⏎ Kurgu ⏎ Selin Aydın ⏎ - هوليا ⏎ Ali Kaya ⏎ - ابتعدي يا جوليز»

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
- Lens format: png ✓ 184KB 346ms; jpeg95 ✓ 42KB 254ms; jpeg85 ✓ 21KB 260ms; jpeg70 ✓ 15KB 250ms; jpeg40 ✓ 11KB 252ms;
- letters alone not trusted (box or another colour: the app reads the picture)
- Lens letters alone ✗ (7) «هولنا استبعدی با جولبزاز» 2460×402
- Lens two views (one request 115KB 360ms): letters ✗ (5) «هولنا استبعدي با جولبزار» picture ✓ «هوليا ابتعدي يا جوليزار» fused ✗ (7) «هولنا اس- تبعدي با جولبزار»
    letters words: «Görüntü»@180-323,143-182 «Yönetmeni»@333-515,143-182 «Selin»@138-328,207-273 «Aydın»@350-561,207-273 «-»@1288-1309,193-251 «هولنا»@1152-1269,193-252 «-»@1442-1460,281-346 «استبعدی»@1260-1414,281-346 «با»@1210-1235,281-346 «جولبزار»@990-1181,281-347
    picture words: «Görüntü»@183-321,143-182 «Yönetmeni»@334-514,143-182 «Selin»@141-329,206-272 «Aydın»@354-563,206-272 «-»@1290-1305,193-253 «هوليا»@1154-1268,193-253 «-»@1444-1459,282-345 «ابتعدي»@1261-1416,282-345 «يا»@1209-1237,282-345 «جوليزار»@990-1180,282-346 «Kurgu»@2059-2173,149-184 «Ali»@1962-2064,202-273 «Kaya»@2095-2274,204-275
- Lens app ✓ shape ✓ «هوليا ابتعدي يا جوليزار»
    looks: الصورة «Görüntü Yönetmeni ⏎ Kurgu ⏎ Selin Aydın ⏎ هوليا ⏎ Ali Kaya ⏎ - ابتعدي يا جوليزار» | ×2 «Görüntü Yönetmeni ⏎ Kurgu ⏎ Selin Aydın ⏎ - هوليا ⏎ Ali Kaya ⏎ - ابتعدي يا جوليز» | حول الترجمة «- هوليا ⏎ - ابتعدي يا جوليزار» | شريط الترجمة «Goruntu Yonetmeni ⏎ Kurgu ⏎ Selin Aydın ⏎ - هوليا ⏎ Ali Kaya ⏎ - ابتعدي يا جوليز» → الصورة + شرطة حوار من قراءة أخرى «Görüntü Yönetmeni ⏎ Kurgu ⏎ Selin Aydın ⏎ - هوليا ⏎ Ali Kaya ⏎ - ابتعدي يا جوليز»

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
- Lens format: png ✓ 166KB 290ms; jpeg95 ✓ 44KB 259ms; jpeg85 ✓ 24KB 291ms; jpeg70 ✓ 18KB 256ms; jpeg40 ✓ 13KB 243ms;
- letters alone trusted (the app reads them instead of the picture)
- Lens letters alone ✓ «ماذا؟ لا شيء، عودي إلى البيت الآن» 2460×402
- Lens two views (one request 129KB 356ms): letters ✓ «ماذا؟ لا شيء، عودي إلى البيت الآن» picture ✓ «ماذا؟ لا شيء، عودي إلى البيت الآن» fused ✓ «ماذا؟ لا شيء، عودي إلى البيت الآن»
    letters words: «Görüntü»@182-321,144-182 «Yönetmeni»@332-516,144-182 «Selin»@138-328,208-273 «Aydın»@352-562,208-273 «-»@1313-1335,163-218 «ماذا»@1163-1286,163-218 «؟»@1125-1160,163-218 «لا»@1646-1688,261-340 «شيء»@1447-1612,261-341 «،»@1429-1444,262-341 «عودي»@1218-1394,262-341 «إلى»@1072-1186,262-342 «البيت»@876-1038,263-342 «الآن»@719-837,263-343 «-»@1718-1744,298-308
    picture words: «Görüntü»@182-321,144-182 «Yönetmeni»@334-514,144-182 «Selin»@141-327,207-273 «Aydın»@354-562,207-273 «ماذا»@1165-1286,164-217 «؟»@1127-1159,164-217 «-»@1309-1337,192-201 «لا»@1647-1687,264-339 «شيء»@1450-1610,265-340 «،»@1431-1441,265-340 «عودي»@1221-1392,265-340 «إلى»@1075-1184,265-341 «البيت»@878-1040,266-341 «الآن»@720-841,266-342 «-»@1717-1746,298-307 «Kurgu»@2059-2173,148-183 «Ali»@1962-2063,204-272 «Kaya»@2095-2274,206-274
- Lens app ✓ shape ✓ «ماذا؟ لا شيء، عودي إلى البيت الآن»
    looks: الحروف «Görüntü Yönetmeni ⏎ - ماذا؟ ⏎ Selin Aydın ⏎ - لا شيء، عودي إلى البيت الآن» | الصورة «Görüntü Yönetmeni ⏎ - ماذا؟ ⏎ Kurgu ⏎ Selin Aydın ⏎ Ali Kaya ⏎ - لا شيء، عودي إل» → «Görüntü Yönetmeni ⏎ - ماذا؟ ⏎ Selin Aydın ⏎ - لا شيء، عودي إلى البيت الآن»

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
- Lens format: png ✓ 163KB 307ms; jpeg95 ✓ 43KB 260ms; jpeg85 ✓ 22KB 261ms; jpeg70 ✓ 16KB 275ms; jpeg40 ✓ 12KB 250ms;
- letters alone not trusted (box or another colour: the app reads the picture)
- Lens letters alone ✗ (4) «هولبا ابتعدی با جولبزار» 2460×402
- Lens two views (one request 118KB 381ms): letters ✗ (3) «هولبا ابتعدي با جولبزار» picture ✓ «هوليا ابتعدي يا جوليزار» fused ✗ (3) «هولبا ابتعدي با جولبزار»
    letters words: «Görüntü»@181-317,143-185 «Y»@332-363,143-184 «Seli»@138-281,199-278 «-»@1294-1329,179-245 «هولبا»@1137-1305,179-245 «-ابتعدی»@1289-1520,277-346 «با»@1213-1253,277-346 «جولبزار»@929-1180,277-347 «Kurgu»@2060-2172,144-185 «Ali»@1952-2063,207-274 «Ka»@2092-2191,207-274
    picture words: «Görüntü»@183-321,142-186 «Yönetmeni»@334-514,142-186 «Selin»@141-328,202-281 «Aydın»@353-561,202-281 «-هوليا»@1138-1322,176-247 «-ابتعدي»@1293-1521,279-345 «يا»@1214-1255,279-345 «جوليزار»@931-1181,279-345 «Kurgu»@2059-2173,146-184 «Ali»@1961-2065,199-282 «Kaya»@2095-2274,201-284
- Lens app ✓ shape ✓ «هوليا ابتعدي يا جوليزار»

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
- Lens format: png ✓ 184KB 315ms; jpeg95 ✓ 45KB 246ms; jpeg85 ✓ 24KB 268ms; jpeg70 ✓ 17KB 275ms; jpeg40 ✓ 13KB 262ms;
- letters alone not trusted (box or another colour: the app reads the picture)
- Lens letters alone ✓ «لا أعرف ماذا سأفعل بعد كل ما حدث» 2460×402
- Lens two views (one request 134KB 445ms): letters ✓ «لا أعرف ماذا سأفعل بعد كل ما حدث» picture ✓ «لا أعرف ماذا سأفعل بعد كل ما حدث» fused ✓ «لا أعرف ماذا سأفعل بعد كل ما حدث»
    letters words: «Görüntü»@183-321,144-182 «Yönetmeni»@332-516,144-182 «Selin»@139-329,207-273 «Aydın»@351-562,207-273 «لا»@1491-1535,136-218 «أعرف»@1282-1461,136-218 «ماذا»@1131-1246,136-218 «سأفعل»@864-1095,136-219 «بعد»@1380-1473,268-332 «كل»@1251-1354,268-332 «ما»@1166-1224,268-332 «حدث»@986-1134,268-332 «-»@1564-1593,178-187 «Kurgu»@2060-2172,147-185 «Ali»@1959-2065,207-272 «Kaya»@2094-2275,207-272
    picture words: «Görüntü»@183-321,144-182 «Yönetmeni»@334-514,144-182 «Selin»@141-329,207-273 «Aydın»@354-562,207-273 «لا»@1493-1533,136-218 «أعرف»@1291-1459,136-218 «ماذا»@1131-1246,136-218 «سأفعل»@871-1094,136-219 «بعد»@1380-1473,269-332 «كل»@1254-1353,269-332 «ما»@1166-1226,269-332 «حدث»@988-1132,269-332 «-»@1563-1591,178-187 «Kurgu»@2059-2173,148-183 «Ali»@1961-2065,203-273 «Kaya»@2095-2274,205-275
- Lens app ✓ shape ✓ «لا أعرف ماذا سأفعل بعد كل ما حدث»
    looks: الصورة «Kurgu ⏎ - لا أعرف ماذا سأفعل ⏎ Görüntü Yönetmeni ⏎ Selin Aydın ⏎ Ali Kaya ⏎ بعد » | ×2 «Kurgu ⏎ - لا أعرف ماذا سأفعل ⏎ Görüntü Yönetmeni ⏎ Selin Aydın ⏎ Ali Kaya ⏎ بعد » | حول الترجمة «- لا أعرف ماذا سأفعل ⏎ eni ⏎ Lin ⏎ بعد كل ما حدث» | شريط الترجمة «Kurgu ⏎ - لا أعرف ماذا سأفعل ⏎ Görüntü Yönetmeni ⏎ Selin Aydın ⏎ Ali Kaya ⏎ بعد » → الصورة

## 19_shadow_hear_me.jpg — white text, thin outline, soft drop shadow, no box (bright scene, dark suit)
truth: «هل تسمعينني؟ هل تسمعينني؟ انظري إلي»

- Lens one look ✓ shape ✓ «هل تسمعينني؟ هل تسمعينني؟ انظري إلي» strays 0
    full «هل تسمعينني؟ هل تسمعينني؟ انظري إلي»
    lines هل تسمعينني؟ هل تسمعينني؟ انظري إلي[0.498,0.519,0.746,0.217 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «هل»+sep« »@0.841,0.517,0.059,0.217 «تسمعينني»@0.715,0.518,0.172,0.217 «؟»+sep« »@0.619,0.517,0.016,0.217 «هل»+sep« »@0.563,0.517,0.057,0.217 «تسمعينني»@0.439,0.518,0.170,0.217 «؟»+sep« »@0.341,0.517,0.018,0.217 «انظري»+sep« »@0.259,0.518,0.115,0.217 «إلي»@0.158,0.517,0.066,0.217
- Lens format: png ✓ 198KB 262ms; jpeg95 ✓ 41KB 227ms; jpeg85 ✓ 25KB 232ms; jpeg70 ✓ 19KB 221ms; jpeg40 ✓ 14KB 260ms;
- letters alone trusted (the app reads them instead of the picture)
- Lens letters alone ✓ «هل تسمعينني؟ هل تسمعينني؟ انظري إلي» 2460×460
- Lens two views (one request 123KB 360ms): letters ✓ «هل تسمعينني؟ هل تسمعينني؟ انظري إلي» picture ✓ «هل تسمعينني؟ هل تسمعينني؟ انظري إلي» fused ✓ «هل تسمعينني؟ هل تسمعينني؟ انظري إلي»
    letters words: «هل»@2007-2141,190-284 «تسمعينني»@1553-1970,189-284 «؟»@1498-1540,189-283 «هل»@1315-1459,189-283 «تسمعينني»@875-1289,189-283 «؟»@818-859,189-283 «انظري»@507-770,189-283 «إلي»@321-469,189-283
    picture words: «هل»@2001-2141,191-288 «تسمعينني»@1551-1969,191-288 «؟»@1500-1543,190-287 «هل»@1315-1458,190-287 «تسمعينني»@871-1289,190-287 «؟»@816-861,190-287 «انظري»@499-775,190-287 «إلي»@310-469,190-287
- Lens app ✓ shape ✓ «هل تسمعينني؟ هل تسمعينني؟ انظري إلي»
    looks: الحروف «هل تسمعينني؟ هل تسمعينني؟ انظري إلي» | الصورة «هل تسمعينني؟ هل تسمعينني؟ انظري إلي» → «هل تسمعينني؟ هل تسمعينني؟ انظري إلي»

## 20_shadow_hear_me_serif.jpg — white text, thin outline, soft drop shadow, no box (bright scene, dark suit)
truth: «هل تسمعينني؟ هل تسمعينني؟ انظري إلي»

- Lens one look ✓ shape ✓ «هل تسمعينني؟ هل تسمعينني؟ انظري إلي» strays 0
    full «هل تسمعينني ؟ هل تسمعينني؟ انظري إلي»
    lines هل تسمعينني ؟ هل تسمعينني؟ انظري إلي[0.500,0.520,0.630,0.248 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «هل»+sep« »@0.792,0.520,0.047,0.248 «تسمعينني»+sep« »@0.688,0.520,0.146,0.248 «؟»+sep« »@0.600,0.520,0.015,0.248 «هل»+sep« »@0.555,0.520,0.044,0.248 «تسمعينني»@0.450,0.520,0.142,0.248 «؟»+sep« »@0.364,0.520,0.016,0.248 «انظري»+sep« »@0.295,0.520,0.090,0.248 «إلي»@0.210,0.520,0.049,0.248
- Lens format: png ✓ 236KB 348ms; jpeg95 ✓ 45KB 254ms; jpeg85 ✓ 27KB 222ms; jpeg70 ✓ 20KB 222ms; jpeg40 ✓ 14KB 213ms;
- letters alone trusted (the app reads them instead of the picture)
- Lens letters alone ✓ «هل تسمعينني؟ هل تسمعينني؟ انظري إلي» 2460×460
- Lens two views (one request 134KB 390ms): letters ✓ «هل تسمعينني؟ هل تسمعينني؟ انظري إلي» picture ✓ «هل تسمعينني؟ هل تسمعينني؟ انظري إلي» fused ✓ «هل تسمعينني؟ هل تسمعينني؟ انظري إلي»
    letters words: «هل»@1900-2004,185-293 «تسمعينني»@1512-1869,185-293 «؟»@1455-1498,185-293 «هل»@1313-1418,185-293 «تسمعينني»@930-1284,185-293 «؟»@874-912,185-293 «انظري»@617-836,185-293 «إلي»@457-571,185-294
    picture words: «هل»@1897-2005,180-293 «تسمعينني»@1515-1868,181-294 «؟»@1457-1499,181-294 «هل»@1311-1417,182-295 «تسمعينني»@928-1282,182-295 «؟»@875-913,183-296 «انظري»@615-841,183-296 «إلي»@456-571,183-297
- Lens app ✓ shape ✓ «هل تسمعينني؟ هل تسمعينني؟ انظري إلي»
    looks: الحروف «هل تسمعينني؟ هل تسمعينني؟ انظري إلي» | الصورة «هل تسمعينني؟ هل تسمعينني؟ انظري إلي» → «هل تسمعينني؟ هل تسمعينني؟ انظري إلي»

## 21_shadow_wound.jpg — white text, thin outline, soft drop shadow, no box (bright scene, dark suit)
truth: «قمت بالضغط المباشر على الجرح»

- Lens one look ✓ shape ✓ «قمت بالضغط المباشر على الجرح» strays 0
    full «قمت بالضغط المباشر على الجرح»
    lines قمت بالضغط المباشر على الجرح[0.500,0.510,0.576,0.217 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «قمت»+sep« »@0.744,0.508,0.089,0.209 «بالضغط»+sep« »@0.623,0.510,0.128,0.213 «المباشر»+sep« »@0.472,0.512,0.138,0.209 «على»+sep« »@0.356,0.513,0.076,0.209 «الجرح»@0.259,0.515,0.093,0.213
- Lens format: png ✓ 198KB 306ms; jpeg95 ✓ 37KB 237ms; jpeg85 ✓ 23KB 244ms; jpeg70 ✓ 17KB 250ms; jpeg40 ✓ 13KB 239ms;
- letters alone trusted (the app reads them instead of the picture)
- Lens letters alone ✓ «قمت بالضغط المباشر على الجرح» 2460×460
- Lens two views (one request 111KB 327ms): letters ✓ «قمت بالضغط المباشر على الجرح» picture ✓ «قمت بالضغط المباشر على الجرح» fused ✓ «قمت بالضغط المباشر على الجرح»
    letters words: «قمت»@1736-1933,187-281 «بالضغط»@1374-1692,187-281 «المباشر»@1003-1331,188-282 «على»@796-967,188-282 «الجرح»@523-754,188-283
    picture words: «قمت»@1721-1934,189-281 «بالضغط»@1375-1694,190-282 «المباشر»@996-1333,190-282 «على»@792-968,192-284 «الجرح»@523-754,193-285
- Lens app ✓ shape ✓ «قمت بالضغط المباشر على الجرح»
    looks: الحروف «قمت بالضغط المباشر على الجرح» | الصورة «قمت بالضغط المباشر على الجرح» → «قمت بالضغط المباشر على الجرح»

## 22_shadow_wound_serif.jpg — white text, thin outline, soft drop shadow, no box (bright scene, dark suit)
truth: «قمت بالضغط المباشر على الجرح»

- Lens one look ✓ shape ✓ «قمت بالضغط المباشر على الجرح» strays 0
    full «قمت بالضغط المباشر على الجرح»
    lines قمت بالضغط المباشر على الجرح[0.499,0.513,0.491,0.235 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «قمت»+sep« »@0.707,0.512,0.076,0.226 «بالضغط»+sep« »@0.604,0.512,0.115,0.226 «المباشر»+sep« »@0.481,0.514,0.111,0.230 «على»+sep« »@0.384,0.517,0.064,0.226 «الجرح»@0.299,0.519,0.090,0.230
- Lens format: png ✓ 227KB 294ms; jpeg95 ✓ 39KB 245ms; jpeg85 ✓ 24KB 249ms; jpeg70 ✓ 18KB 221ms; jpeg40 ✓ 13KB 225ms;
- letters alone trusted (the app reads them instead of the picture)
- Lens letters alone ✓ «قمت بالضغط المباشر على الجرح» 2460×460
- Lens two views (one request 119KB 350ms): letters ✓ «قمت بالضغط المباشر على الجرح» picture ✓ «قمت بالضغط المباشر على الجرح» fused ✓ «قمت بالضغط المباشر على الجرح»
    letters words: «قمت»@1659-1833,189-287 «بالضغط»@1351-1629,189-287 «المباشر»@1047-1321,189-287 «على»@876-1024,189-287 «الجرح»@632-843,189-288
    picture words: «قمت»@1657-1831,187-286 «بالضغط»@1350-1629,187-287 «المباشر»@1048-1318,188-287 «على»@871-1025,188-287 «الجرح»@628-843,188-288
- Lens app ✓ shape ✓ «قمت بالضغط المباشر على الجرح»
    looks: الحروف «قمت بالضغط المباشر على الجرح» | الصورة «قمت بالضغط المباشر على الجرح» → «قمت بالضغط المباشر على الجرح»

## 23_frame_hear_me.jpg — whole frame 1500×844, shadowed subtitle at the bottom
truth: «هل تسمعينني؟ هل تسمعينني؟ انظري إلي»

- Lens one look ✓ shape ✓ «هل تسمعينني؟ هل تسمعينني؟ انظري إلي» strays 0
    full «هل تسمعينني؟ هل تسمعينني؟ انظري إلي»
    lines هل تسمعينني؟ هل تسمعينني؟ انظري إلي[0.500,0.887,0.517,0.072 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «هل»+sep« »@0.738,0.887,0.039,0.070 «تسمعينني»@0.653,0.887,0.119,0.071 «؟»+sep« »@0.582,0.888,0.013,0.070 «هل»+sep« »@0.545,0.888,0.034,0.070 «تسمعينني»@0.458,0.888,0.119,0.070 «؟»+sep« »@0.388,0.888,0.015,0.070 «انظري»+sep« »@0.332,0.888,0.080,0.070 «إلي»@0.262,0.889,0.041,0.071
- Lens format: png ✓ 587KB 530ms; jpeg95 ✓ 100KB 296ms; jpeg85 ✓ 62KB 266ms; jpeg70 ✓ 48KB 256ms; jpeg40 ✓ 36KB 308ms;
- letters alone trusted (the app reads them instead of the picture)
- Lens letters alone ✓ «هل تسمعينني؟ هل تسمعينني؟ انظري إلي» 1500×844
- Lens two views (one request 118KB 383ms): letters ✓ «هل تسمعينني؟ هل تسمعينني؟ انظري إلي» picture ✓ «هل تسمعينني؟ هل تسمعينني؟ انظري إلي» fused ✓ «هل تسمعينني؟ هل تسمعينني؟ انظري إلي»
    letters words: «هل»@1082-1139,722-778 «تسمعينني»@891-1070,722-778 «؟»@861-884,722-778 «هل»@789-844,722-778 «تسمعينني»@597-777,722-778 «؟»@574-592,722-778 «انظري»@439-552,722-778 «إلي»@362-423,722-779
    picture words: «هل»@1079-1138,719-778 «تسمعينني»@891-1069,720-779 «؟»@862-884,720-779 «هل»@790-844,720-779 «تسمعينني»@598-777,720-779 «؟»@571-591,720-779 «انظري»@441-553,720-779 «إلي»@363-424,720-780
- Lens app ✓ shape ✓ «هل تسمعينني؟ هل تسمعينني؟ انظري إلي»
    looks: الحروف «هل تسمعينني؟ هل تسمعينني؟ انظري إلي» | الصورة «هل تسمعينني؟ هل تسمعينني؟ انظري إلي» → «هل تسمعينني؟ هل تسمعينني؟ انظري إلي»

## 24_frame_wound.jpg — whole frame 1500×844, shadowed subtitle at the bottom
truth: «قمت بالضغط المباشر على الجرح»

- Lens one look ✓ shape ✓ «قمت بالضغط المباشر على الجرح» strays 0
    full «قمت بالضغط المباشر على الجرح»
    lines قمت بالضغط المباشر على الجرح[0.499,0.887,0.401,0.062 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «قمت»+sep« »@0.669,0.886,0.062,0.059 «بالضغط»+sep« »@0.585,0.887,0.095,0.060 «المباشر»+sep« »@0.483,0.887,0.093,0.059 «على»+sep« »@0.404,0.887,0.055,0.059 «الجرح»@0.336,0.888,0.074,0.060
- Lens format: png ✓ 497KB 408ms; jpeg95 ✓ 86KB 240ms; jpeg85 ✓ 54KB 284ms; jpeg70 ✓ 42KB 252ms; jpeg40 ✓ 33KB 266ms;
- letters alone trusted (the app reads them instead of the picture)
- Lens letters alone ✓ «قمت بالضغط المباشر على الجرح» 1500×844
- Lens two views (one request 103KB 380ms): letters ✓ «قمت بالضغط المباشر على الجرح» picture ✓ «قمت بالضغط المباشر على الجرح» fused ✓ «قمت بالضغط المباشر على الجرح»
    letters words: «قمت»@963-1051,724-774 «بالضغط»@808-950,724-774 «المباشر»@657-795,724-774 «على»@568-649,724-774 «الجرح»@451-557,724-775
    picture words: «قمت»@956-1050,721-775 «بالضغط»@807-949,721-775 «المباشر»@654-795,721-776 «على»@565-648,722-776 «الجرح»@448-557,722-777
- Lens app ✓ shape ✓ «قمت بالضغط المباشر على الجرح»
    looks: الحروف «قمت بالضغط المباشر على الجرح» | الصورة «قمت بالضغط المباشر على الجرح» → «قمت بالضغط المباشر على الجرح»

## 25_frame_dialogue.jpg — whole frame 1500×844, shadowed subtitle at the bottom
truth: «- هوليا ⏎ - ابتعدي يا جوليزار»

- Lens one look ✓ shape ✓ «هوليا ابتعدي يا جوليزار» strays 0
    full «- هوليا ⏎ - ابتعدي يا جوليزار»
    lines - هوليا[0.499,0.802,0.076,0.059 p0] - ابتعدي يا جوليزار[0.499,0.890,0.231,0.062 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «-»+sep« »@0.532,0.802,0.011,0.058 «هوليا»+sep« »@0.489,0.802,0.055,0.059
      line: «-»+sep« »@0.608,0.890,0.013,0.060 «ابتعدي»+sep« »@0.555,0.890,0.093,0.060 «يا»+sep« »@0.492,0.890,0.019,0.060 «جوليزار»@0.428,0.891,0.089,0.062
- Lens format: png ✓ 472KB 374ms; jpeg95 ✓ 83KB 469ms; jpeg85 ✓ 52KB 259ms; jpeg70 ✓ 41KB 287ms; jpeg40 ✓ 32KB 285ms;
- letters alone not trusted (box or another colour: the app reads the picture)
- Lens letters alone ✓ «هوليا ابتعدي يا جوليزار» 1500×844
- Lens two views (one request 99KB 320ms): letters ✓ «هوليا ابتعدي يا جوليزار» picture ✓ «هوليا ابتعدي يا جوليزار» fused ✓ «هوليا ابتعدي يا جوليزار»
    letters words: «-»@790-806,655-701 «هوليا»@693-779,655-702 «-»@905-923,726-778 «ابتعدي»@763-902,726-778 «يا»@724-752,726-778 «جوليزار»@570-710,726-779
    picture words: «-»@789-806,652-701 «هوليا»@692-775,652-702 «-»@903-921,724-777 «ابتعدي»@763-896,724-778 «يا»@723-752,725-778 «جوليزار»@575-707,725-779
- Lens app ✓ shape ✓ «هوليا ابتعدي يا جوليزار»

## 26_roi_wake_tiles.jpg — video mode area 1920×432, outlined white subtitle on a bright scene (tiles)
truth: «هوليا. استيقظي»

- Lens one look ✓ shape ✓ «هوليا. استيقظي» strays 0
    full «هوليا. استيقظي»
    lines هوليا. استيقظي[0.498,0.836,0.230,0.134 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «هوليا»@0.579,0.834,0.068,0.132 «.»+sep« »@0.538,0.834,0.007,0.132 «استيقظي»@0.452,0.836,0.138,0.134
- Lens format: png ✓ 169KB 486ms; jpeg95 ✓ 59KB 402ms; jpeg85 ✓ 39KB 345ms; jpeg70 ✓ 31KB 377ms; jpeg40 ✓ 24KB 387ms;
- letters alone trusted (the app reads them instead of the picture)
- Lens letters alone ✓ «هوليا. استيقظي» 1920×432
- Lens two views (one request 73KB 422ms): letters ✓ «هوليا. استيقظي» picture ✓ «هوليا. استيقظي» fused ✓ «هوليا. استيقظي»
    letters words: «هوليا»@1046-1177,334-388 «.»@1029-1039,334-388 «استيقظي»@736-998,334-388
    picture words: «هوليا»@1049-1179,332-389 «.»@1027-1040,332-389 «استيقظي»@734-998,332-389
- Lens app ✓ shape ✓ «هوليا. استيقظي»
    looks: الحروف «هوليا. استيقظي» | الصورة «هوليا. استيقظي» → «هوليا. استيقظي»

## 27_roi_last_worry_lace.jpg — video mode area 1920×432, outlined white subtitle on a bright scene (lace)
truth: «هوليا هي آخر همي الآن»

- Lens one look ✓ shape ✓ «هوليا هي آخر همي الآن» strays 0
    full «هوليا هي آخر همي الآن»
    lines هوليا هي آخر همي الآن[0.500,0.820,0.324,0.171 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «هوليا»+sep« »@0.628,0.820,0.069,0.171 «هي»+sep« »@0.558,0.819,0.046,0.171 «آخر»+sep« »@0.501,0.819,0.051,0.171 «همي»+sep« »@0.433,0.820,0.064,0.171 «الآن»@0.364,0.819,0.052,0.171
- Lens format: png ✓ 132KB 407ms; jpeg95 ✓ 48KB 380ms; jpeg85 ✓ 34KB 389ms; jpeg70 ✓ 27KB 335ms; jpeg40 ✓ 22KB 407ms;
- letters alone trusted (the app reads them instead of the picture)
- Lens letters alone ✓ «هوليا هي آخر همي الآن» 1920×432
- Lens two views (one request 69KB 426ms): letters ✓ «هوليا هي آخر همي الآن» picture ✓ «هوليا هي آخر همي الآن» fused ✓ «هوليا هي آخر همي الآن»
    letters words: «هوليا»@1141-1273,321-387 «هي»@1032-1118,321-387 «آخر»@916-1009,321-387 «همي»@782-895,321-387 «الآن»@651-746,321-387
    picture words: «هوليا»@1139-1269,319-390 «هي»@1025-1115,319-390 «آخر»@910-1008,319-390 «همي»@771-893,319-390 «الآن»@648-746,319-391 «:»@1270-1297,264-282 «C»@1320-1347,257-289
- Lens app ✓ shape ✓ «هوليا هي آخر همي الآن»
    looks: الحروف «هوليا هي آخر همي الآن» | الصورة «: C ⏎ هوليا هي آخر همي الآن» → «هوليا هي آخر همي الآن»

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
- Lens format: png ✓ 238KB 401ms; jpeg95 ✓ 51KB 269ms; jpeg85 ✓ 34KB 255ms; jpeg70 ✓ 28KB 263ms; jpeg40 ✓ 22KB 283ms;
- letters alone trusted (the app reads them instead of the picture)
- Lens letters alone ✓ «هوليا ابتعدي يا جوليزار» 1920×432
- Lens two views (one request 70KB 298ms): letters ✓ «هوليا ابتعدي يا جوليزار» picture ✓ «هوليا ابتعدي يا جوليزار» fused ✓ «هوليا ابتعدي يا جوليزار»
    letters words: «-»@1026-1045,259-310 «هوليا»@874-1005,259-311 «-»@1183-1204,334-388 «ابتعدي»@996-1156,334-388 «يا»@936-970,334-388 «جوليزار»@710-911,334-388
    picture words: «-»@1027-1045,259-310 «هوليا»@875-1005,259-311 «-»@1183-1201,332-387 «ابتعدي»@997-1157,332-387 «يا»@936-968,332-387 «جوليزار»@710-909,332-388
- Lens app ✓ shape ✓ «هوليا ابتعدي يا جوليزار»
    looks: الحروف «- هوليا ⏎ - ابتعدي يا جوليزار» | الصورة «- هوليا ⏎ - ابتعدي يا جوليزار» → «- هوليا ⏎ - ابتعدي يا جوليزار»

## 29_roi_help_garden.jpg — video mode area 1920×432, outlined white subtitle on a bright scene (garden)
truth: «هوليا. ساعدوني ⏎ ماذا حدث؟»

- Lens one look ✓ shape ✓ «هوليا. ساعدوني ماذا حدث؟» strays 0
    full «هوليا. ساعدوني ⏎ ماذا حدث؟»
    lines هوليا. ساعدوني[0.500,0.663,0.221,0.125 p0] ماذا حدث؟[0.500,0.819,0.141,0.106 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «هوليا»@0.577,0.662,0.068,0.125 «.»+sep« »@0.534,0.663,0.005,0.123 «ساعدوني»+sep« »@0.453,0.663,0.127,0.125
      line: «ماذا»+sep« »@0.545,0.818,0.050,0.104 «حدث»@0.475,0.818,0.066,0.104 «؟»@0.437,0.821,0.016,0.104
- Lens format: png ✓ 396KB 361ms; jpeg95 ✓ 78KB 292ms; jpeg85 ✓ 50KB 274ms; jpeg70 ✓ 38KB 269ms; jpeg40 ✓ 29KB 253ms;
- letters alone not trusted (box or another colour: the app reads the picture)
- Lens letters alone ✓ «هوليا. ساعدوني ماذا حدث؟» 1920×432
- Lens two views (one request 90KB 365ms): letters ✓ «هوليا. ساعدوني ماذا حدث؟» picture ✓ «هوليا. ساعدوني ماذا حدث؟» fused ✓ «هوليا. ساعدوني ماذا حدث؟»
    letters words: «هوليا»@1040-1171,258-311 «.»@1020-1031,259-312 «ساعدوني»@749-993,258-313 «ماذا»@996-1095,331-374 «حدث»@850-975,331-374 «؟»@824-854,332-375
    picture words: «هوليا»@1041-1172,256-312 «.»@1021-1031,257-312 «ساعدوني»@751-992,256-313 «ماذا»@997-1095,331-375 «حدث»@850-974,331-375 «؟»@825-853,332-376
- Lens app ✓ shape ✓ «هوليا. ساعدوني ماذا حدث؟»

## 30_roi_fine_tiles.jpg — video mode area 1920×432, outlined white subtitle on a bright scene (tiles)
truth: «بخير بخير أجل أنا بخير»

- Lens one look ✗ (1) shape ✗ «بخير بخير أجل أنا بخير.» «بخير بخير أجل أنا بخير.» strays 0
    full «بخير بخير أجل أنا بخير .»
    lines بخير بخير أجل أنا بخير .[0.481,0.839,0.339,0.204 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «بخير»+sep« »@0.621,0.836,0.059,0.201 «بخير»+sep« »@0.550,0.837,0.062,0.204 «أجل»+sep« »@0.484,0.839,0.053,0.201 «أنا»+sep« »@0.433,0.840,0.029,0.204 «بخير»+sep« »@0.375,0.841,0.061,0.201 «.»@0.321,0.844,0.020,0.201
- Lens format: png ✗ (1) 163KB 346ms; jpeg95 ✗ (1) 61KB 259ms; jpeg85 ✗ (1) 41KB 279ms; jpeg70 ✗ (1) 32KB 257ms; jpeg40 ✗ (1) 25KB 282ms;
- letters alone trusted (the app reads them instead of the picture)
- Lens letters alone ✗ (1) «بخیر بخير أجل أنا بخير» 1920×432
- Lens two views (one request 75KB 304ms): letters ✓ «بخير بخير أجل أنا بخير» picture ✓ «بخير بخير أجل أنا بخير» fused ✓ «بخير بخير أجل أنا بخير»
    letters words: «بخیر»@1134-1246,320-385 «بخير»@999-1114,320-385 «أجل»@879-979,320-385 «أنا»@806-854,320-385 «بخير»@665-776,320-386
    picture words: «بخير»@1130-1250,314-405 «بخير»@1000-1118,315-405 «أجل»@878-982,315-405 «أنا»@804-857,316-406 «بخير»@661-780,316-406 «.»@592-632,317-407
- Lens app ✓ shape ✓ «بخير بخير أجل أنا بخير»
    looks: الحروف «بخير بخير أجل أنا بخير» | الصورة «بخير بخير أجل أنا بخير» → «بخير بخير أجل أنا بخير»

## 31_roi_mom_lace.jpg — video mode area 1920×432, outlined white subtitle on a bright scene (lace)
truth: «أريد أمي»

- Lens one look ✓ shape ✓ «أريد أمي» strays 0
    full «أريد أمي»
    lines أريد أمي[0.501,0.815,0.122,0.176 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «أريد»+sep« »@0.534,0.814,0.056,0.174 «أمي»@0.467,0.815,0.055,0.176
- Lens format: png ✓ 99KB 300ms; jpeg95 ✓ 35KB 254ms; jpeg85 ✓ 25KB 267ms; jpeg70 ✓ 22KB 262ms; jpeg40 ✓ 18KB 255ms;
- letters alone trusted (the app reads them instead of the picture)
- Lens letters alone ✓ «أريد أمي» 1920×432
- Lens two views (one request 52KB 323ms): letters ✓ «أريد أمي» picture ✓ «أريد أمي» fused ✓ «أريد أمي»
    letters words: «أريد»@973-1066,322-387 «أمي»@854-950,322-388
    picture words: «C»@606-646,96-125 «أريد»@970-1066,317-397 «أمي»@850-950,317-398
- Lens app ✓ shape ✓ «أريد أمي»
    looks: الحروف «أريد أمي» | الصورة «C ⏎ أريد أمي» → «أريد أمي»

## 32_anime_found_hand.jpg — anime style 1230×216, a short white line on a light hand (Lens missed it)
truth: «وجدته»

- Lens one look ✓ shape ✓ «وجدته» strays 0
    full «وجدته»
    lines وجدته[0.499,0.818,0.111,0.157 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «وجدته»@0.499,0.818,0.111,0.157
- Lens format: png ✓ 71KB 281ms; jpeg95 ✓ 28KB 254ms; jpeg85 ✓ 19KB 233ms; jpeg70 ✓ 14KB 247ms; jpeg40 ✓ 11KB 252ms;
- letters alone trusted (the app reads them instead of the picture)
- Lens letters alone ✓ «وجدته» 2460×432
- Lens two views (one request 82KB 313ms): letters ✓ «وجدته» picture ✓ «وجدته» fused ✓ «وجدته»
    letters words: «وجدته»@1099-1361,321-387
    picture words: «وجدته»@1094-1364,320-390
- Lens app ✓ shape ✓ «وجدته»
    looks: الحروف «وجدته» | الصورة «وجدته» → «وجدته»

## 33_anime_really_hand.jpg — anime style 1230×216, a three-letter white line on a light hand (Lens missed it)
truth: «حقا»

- Lens one look ✓ shape ✓ «حقا» strays 0
    full «حقا»
    lines حقا[0.498,0.743,0.072,0.190 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «حقا»@0.498,0.743,0.072,0.190
- Lens format: png ✓ 68KB 252ms; jpeg95 ✗ (3) 26KB 224ms; jpeg85 ✓ 18KB 239ms; jpeg70 ✓ 14KB 217ms; jpeg40 ✓ 10KB 207ms;
- letters alone trusted (the app reads them instead of the picture)
- Lens letters alone ✓ «حقا» 2460×432
- Lens two views (one request 78KB 291ms): letters ✓ «حقا» picture ✓ «حقا» fused ✓ «حقا»
    letters words: «حقا»@1149-1310,291-365
    picture words: «حقا»@1146-1312,287-368
- Lens app ✓ shape ✓ «حقا»
    looks: الحروف «حقا» | الصورة «حقا» → «حقا»

## 34_anime_really_q_green.jpg — anime style 1230×216, a short pink question on a flat green wall
truth: «حقًا؟»

- Lens one look ✗ (4) shape ✗ «» «» strays 0
    full «»
    lines 
    words (Lens's own lines, word by word with its box)
(no layout)- Lens format: png ✗ (4) 107KB 258ms; jpeg95 ✗ (4) 28KB 249ms; jpeg85 ✗ (4) 18KB 229ms; jpeg70 ✗ (4) 14KB 208ms; jpeg40 ✗ (4) 10KB 324ms;
- letters alone trusted (the app reads them instead of the picture)
- Lens letters alone ✓ «حقا؟» 2460×432
- Lens two views (one request 80KB 399ms): letters ✓ «حقا؟» picture ✗ (4) «» fused ✓ «حقا؟»
    letters words: «حقا»@1169-1328,284-360 «؟»@1112-1177,285-361
    picture words:
- Lens app ✓ shape ✗ «حقا؟» «حقا؟»
    looks: الحروف «حقا ؟» | الصورة «» → «حقا ؟»

## 35_anime_excl_glued_bento.jpg — anime style 1230×216, pink, «!» glued to the next word (read as «ا»?)
truth: «اه !عود السنجاب ذلك إنه لطيف»

- Lens one look ✗ (1) shape ✗ «اه عود السنجاب ذلك إنه لطيف» «اه عود السنجاب ذلك إنه لطيف» strays 0
    full «اه عود السنجاب ذلك إنه لطيف»
    lines اه عود السنجاب ذلك إنه لطيف[0.497,0.777,0.573,0.241 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «اه»+sep« »@0.767,0.775,0.033,0.236 «عود»+sep« »@0.687,0.775,0.063,0.236 «السنجاب»+sep« »@0.557,0.775,0.159,0.236 «ذلك»+sep« »@0.431,0.775,0.069,0.236 «إنه»+sep« »@0.363,0.775,0.050,0.236 «لطيف»@0.265,0.778,0.109,0.241
- Lens format: png ✗ (1) 179KB 409ms; jpeg95 ✗ (1) 46KB 306ms; jpeg85 ✗ (1) 29KB 360ms; jpeg70 ✗ (1) 21KB 366ms; jpeg40 ✗ (1) 16KB 347ms;
- letters alone trusted (the app reads them instead of the picture)
- Lens letters alone ✓ «اه!عود السنجاب ذلك إنه لطيف» 2460×432
    marks by the ink: «!»@1784-1802
- Lens two views (one request 118KB 483ms): letters ✗ (1) «اه عود السنجاب ذلك إنه لطيف» picture ✗ (1) «اه عود السنجاب ذلك إنه لطيف» fused ✗ (1) «اه! عود السنجاب ذلك إنه لطيف»
    letters words: «اه»@1850-1922,291-385 «عود»@1611-1765,291-385 «السنجاب»@1181-1562,291-385 «ذلك»@978-1139,291-385 «إنه»@839-947,291-385 «لطيف»@531-789,291-386
    picture words: «اه»@1848-1926,285-388 «عود»@1611-1766,285-388 «السنجاب»@1176-1567,285-388 «ذلك»@985-1145,285-388 «إنه»@835-949,285-388 «لطيف»@527-787,285-389
- Lens app ✗ (1) shape ✗ «اه! عود السنجاب ذلك إنه لطيف» «اه! عود السنجاب ذلك إنه لطيف»
    looks: الحروف «اه عود السنجاب ذلك إنه لطيف» | الصورة «اه عود السنجاب ذلك إنه لطيف» → «اه ! عود السنجاب ذلك إنه لطيف»

## 36_anime_q_apart_green.jpg — anime style 1230×216, pink, «؟» set apart from its word
truth: «ايه ؟ أهاذا ؟»

- Lens one look ✗ (1) shape ✗ «ايه؟ أماذا؟» «ايه؟ أماذا؟» strays 0
    full «ايه ؟ أماذا ؟»
    lines ايه ؟ أماذا ؟[0.501,0.752,0.215,0.282 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «ايه»+sep« »@0.584,0.752,0.050,0.282 «؟»+sep« »@0.535,0.752,0.028,0.282 «أماذا»+sep« »@0.468,0.752,0.081,0.282 «؟»@0.404,0.752,0.022,0.282
- Lens format: png ✗ (1) 120KB 351ms; jpeg95 ✗ (1) 32KB 349ms; jpeg85 ✗ (1) 20KB 381ms; jpeg70 ✗ (1) 16KB 263ms; jpeg40 ✗ (2) 12KB 333ms;
- letters alone trusted (the app reads them instead of the picture)
- Lens letters alone ✓ «ايه؟ أهاذا؟» 2460×432
- Lens two views (one request 89KB 281ms): letters ✗ (11) «» picture ✓ «ايه؟ أهاذا؟» fused ✓ «ايه؟ أهاذا؟»
    letters words:
    picture words: «ايه»@1375-1497,266-386 «؟»@1288-1350,266-386 «أهاذا»@1049-1254,266-386 «؟»@969-1023,266-386
- Lens app ✓ shape ✓ «ايه؟ أهاذا؟»
    looks: الحروف «» | الصورة «ايه ؟ أهاذا ؟» → الصورة

## 37_anime_typo_classroom.jpg — anime style 1230×216, pink, the translator's typo «بجب» (kept as written?)
truth: «بصراحه ، بجب عليكي أن تكوني أكثر حذرا»

- Lens one look ✗ (1) shape ✗ «بصراحه، يجب عليكي أن تكوني أكثر حذرا» «بصراحه، يجب عليكي أن تكوني أكثر حذرا» strays 0
    full «بصراحه ، يجب عليكي أن تكوني أكثر حذرا»
    lines بصراحه ، يجب عليكي أن تكوني أكثر حذرا[0.500,0.764,0.747,0.287 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «بصراحه»+sep« »@0.805,0.763,0.139,0.278 «،»+sep« »@0.718,0.764,0.014,0.278 «يجب»+sep« »@0.655,0.763,0.085,0.278 «عليكي»+sep« »@0.546,0.766,0.118,0.282 «أن»+sep« »@0.455,0.768,0.041,0.278 «تكوني»+sep« »@0.361,0.768,0.114,0.278 «أكثر»+sep« »@0.253,0.768,0.078,0.278 «حذرا»@0.167,0.770,0.080,0.282
- Lens format: png ✗ (1) 130KB 260ms; jpeg95 ✗ (1) 44KB 247ms; jpeg85 ✗ (1) 29KB 231ms; jpeg70 ✗ (1) 22KB 250ms; jpeg40 ✗ (1) 16KB 281ms;
- letters alone trusted (the app reads them instead of the picture)
- Lens letters alone ✗ (1) «بصراحه، يجب عليكي أن تكوني أكثر حذرا» 2460×432
    marks by the ink: «،»@1750-1783
- Lens two views (one request 124KB 314ms): letters ✗ (1) «بصراحه، يجب عليكي أن تكوني أكثر حذرا» picture ✗ (2) «بصراحه يجب عليكي أن تكوني أكثر حذرا» fused ✗ (1) «بصراحه، يجب عليكي أن تكوني أكثر حذرا»
    letters words: «بصراحه»@1819-2141,271-386 «،»@1759-1775,271-386 «يجب»@1521-1708,271-387 «عليكي»@1209-1481,272-387 «أن»@1066-1167,272-387 «تكوني»@763-1024,272-387 «أكثر»@533-718,272-387 «حذرا»@316-500,272-388
    picture words: «بصراحه»@1815-2148,270-392 «،»@1750-1783,271-393 «يجب»@1507-1715,271-393 «عليكي»@1195-1486,271-393 «أن»@1064-1168,271-393 «تكوني»@755-1028,271-393 «أكثر»@531-718,271-393 «حذرا»@320-507,271-394
- Lens app ✗ (1) shape ✗ «بصراحه، يجب عليكي أن تكوني أكثر حذرا» «بصراحه، يجب عليكي أن تكوني أكثر حذرا»
    looks: الحروف «بصراحه ، يجب عليكي أن تكوني أكثر حذرا» | الصورة «بصراحه يجب عليكي أن تكوني أكثر حذرا» → «بصراحه ، يجب عليكي أن تكوني أكثر حذرا»

## 38_anime_name_classroom.jpg — anime style 1230×216, a short pink name — no common word: the closer look decides
truth: «سامي!»

- Lens one look ✓ shape ✓ «سامي!» strays 0
    full «سامي!»
    lines سامي![0.501,0.789,0.129,0.245 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «سامي»@0.507,0.787,0.117,0.241 «!»@0.445,0.792,0.016,0.241
- Lens format: png ✓ 71KB 248ms; jpeg95 ✓ 23KB 230ms; jpeg85 ✓ 15KB 342ms; jpeg70 ✓ 12KB 227ms; jpeg40 ✓ 9KB 222ms;
- letters alone trusted (the app reads them instead of the picture)
- Lens letters alone ✓ «سامي!» 2460×432
- Lens two views (one request 73KB 296ms): letters ✓ «سامي!» picture ✓ «سامي!» fused ✓ «سامي!»
    letters words: «سامي»@1127-1378,293-386 «!»@1083-1106,294-387
    picture words: «سامي»@1116-1385,283-393 «!»@1079-1111,284-394
- Lens app ✓ shape ✓ «سامي!»
    looks: الحروف «سامي!» | الصورة «سامي!» → الصورة
    looks: الصورة «سامي!» | ×2 «سامي!» | حول الترجمة «سامي!» | شريط الترجمة «سامي!» → الصورة

## 39_anime_none_bento.jpg — anime style 1230×216, no subtitle at all (flowers, food): no letters may come out
truth: «»

- Lens one look ✓ shape ✓ «» strays 0
    full «»
    lines 
    words (Lens's own lines, word by word with its box)
(no layout)- Lens format: png ✓ 115KB 371ms; jpeg95 ✓ 27KB 389ms; jpeg85 ✓ 17KB 325ms; jpeg70 ✓ 13KB 287ms; jpeg40 ✓ 10KB 301ms;
- Lens letters alone: no outlined letters
- Lens app ✓ shape ✓ «»
    looks: الصورة «» | ×2 «:» | الوسط «» | الوسط ×2 «» → لا ترجمة

## 40_anime_none_hand.jpg — anime style 1230×216, no subtitle at all (hand, cutter, paper): no letters may come out
truth: «»

- Lens one look ✓ shape ✓ «» strays 0
    full «»
    lines 
    words (Lens's own lines, word by word with its box)
(no layout)- Lens format: png ✓ 64KB 395ms; jpeg95 ✓ 24KB 307ms; jpeg85 ✓ 17KB 287ms; jpeg70 ✓ 13KB 327ms; jpeg40 ✓ 10KB 328ms;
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
- Lens format: png ✗ (4) 475KB 732ms; jpeg95 ✗ (5) 92KB 409ms; jpeg85 ✗ (4) 55KB 368ms; jpeg70 ✗ (5) 39KB 340ms; jpeg40 ✗ (4) 26KB 367ms;
- letters alone not trusted (box or another colour: the app reads the picture)
- Lens letters alone ✗ (27) «”فينيكس-أريزونا“ قبل ۸ ساعات. في واقع» 2460×432
- Lens two views (one request 196KB 588ms): letters ✗ (27) «”فينيكس-أريزونا“ قبل ٨ ساعات. فين واقع» picture ✗ (7) «وقع سكاب بورست في " فينيكس - أريزونا " قبل 8 ساعات.» fused ✗ (27) «”فينيكس-أريزونا“ قبل ٨ ساعات. فين واقع»
    letters words: «في»@845-955,220-281 «”»@1743-1773,294-380 «فينيكس»@1467-1732,294-380 «-»@1452-1470,294-380 «أريزونا»@1230-1443,294-380 «“»@1184-1219,294-380 «قبل»@1028-1148,294-380 «۸»@960-1003,294-380 «ساعات»@702-925,294-380 «.»@682-695,295-381 «فين»@1629-1733,241-357 «واقع»@1478-1629,241-358
    picture words: «وقع»@1473-1610,208-283 «سكاب»@1254-1451,208-283 «بورست»@985-1229,208-283 «في»@846-955,208-284 «"»@1737-1782,289-382 «فينيكس»@1455-1731,289-382 «-»@1453-1474,289-382 «أريزونا»@1229-1445,289-382 «"»@1178-1221,289-382 «قبل»@1021-1149,289-382 «8»@952-1004,289-382 «ساعات»@701-926,289-382 «.»@678-695,289-382 «-»@622-651,290-383
- Lens app ✗ (4) shape ✗ «وقع سكاب بورست في ⏎ "فينيكس أريزونا" قبل ٨ ساعات» «وقع سكاب بورست في "فينيكس أريزونا" قبل ٨ ساعات»

## 42_anime_found_shaded_hand.jpg — anime style 1230×216, the report's «وجدته» style: calligraphic, shaded fill, drop shadow
truth: «وجدته»

- Lens one look ✓ shape ✓ «وجدته» strays 0
    full «وجدته»
    lines وجدته[0.500,0.796,0.107,0.236 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «وجدته»@0.500,0.796,0.107,0.236
- Lens format: png ✓ 77KB 250ms; jpeg95 ✓ 28KB 280ms; jpeg85 ✓ 19KB 268ms; jpeg70 ✓ 14KB 256ms; jpeg40 ✓ 11KB 239ms;
- letters alone trusted (the app reads them instead of the picture)
- Lens letters alone ✓ «وجدته» 2460×432
- Lens two views (one request 84KB 315ms): letters ✓ «وجدته» picture ✓ «وجدته» fused ✓ «وجدته»
    letters words: «وجدته»@1109-1355,297-391
    picture words: «وجدته»@1105-1357,296-396
- Lens app ✓ shape ✓ «وجدته»
    looks: الحروف «وجدته» | الصورة «وجدته» → «وجدته»

## 43_anime_really_shaded_hand.jpg — anime style 1230×216, three letters in the shaded calligraphic style
truth: «حقا»

- Lens one look ✗ (3) shape ✗ «» «» strays 0
    full «»
    lines 
    words (Lens's own lines, word by word with its box)
(no layout)- Lens format: png ✗ (3) 71KB 255ms; jpeg95 ✗ (3) 26KB 234ms; jpeg85 ✗ (3) 18KB 249ms; jpeg70 ✗ (3) 14KB 228ms; jpeg40 ✗ (3) 10KB 266ms;
- letters alone trusted (the app reads them instead of the picture)
- Lens letters alone ✓ «حقا» 2460×432
- Lens two views (one request 79KB 318ms): letters ✓ «حقا» picture ✗ (3) «» fused ✓ «حقا»
    letters words: «حقا»@1158-1307,278-362
    picture words:
- Lens app ✓ shape ✓ «حقا»
    looks: الحروف «حقا» | الصورة «» → «حقا»

## 44_anime_roon_hair_bag.jpg — anime style 1230×216, pink shaded, dark hair strokes by the first word (Lens: «ارون»?)
truth: «رون لديها الكثير من الأصدقاء الذكون»

- Lens one look ✓ shape ✓ «رون لديها الكثير من الأصدقاء الذكون» strays 0
    full «رون لديها الكثير من الأصدقاء الذكون»
    lines رون لديها الكثير من الأصدقاء الذكون[0.501,0.759,0.508,0.273 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «رون»+sep« »@0.728,0.765,0.055,0.269 «لديها»+sep« »@0.660,0.765,0.059,0.269 «الكثير»+sep« »@0.573,0.763,0.093,0.273 «من»+sep« »@0.496,0.760,0.039,0.269 «الأصدقاء»+sep« »@0.409,0.758,0.115,0.273 «الذكون»@0.293,0.756,0.091,0.269
- Lens format: png ✓ 124KB 243ms; jpeg95 ✓ 51KB 255ms; jpeg85 ✓ 34KB 271ms; jpeg70 ✓ 26KB 353ms; jpeg40 ✓ 19KB 240ms;
- letters alone trusted (the app reads them instead of the picture)
- Lens letters alone ✓ «رون لديها الكثير من الأصدقاء الذكون» 2460×432
- Lens two views (one request 141KB 328ms): letters ✓ «رون لديها الكثير من الأصدقاء الذكون» picture ✓ «رون لديها الكثير من الأصدقاء الذكون» fused ✓ «رون لديها الكثير من الأصدقاء الذكون»
    letters words: «رون»@1722-1854,282-383 «لديها»@1548-1701,282-383 «الكثير»@1297-1509,282-383 «من»@1175-1273,282-383 «الأصدقاء»@862-1134,282-383 «الذكون»@605-830,282-384
    picture words: «رون»@1726-1860,280-385 «لديها»@1541-1696,280-385 «الكثير»@1297-1518,280-385 «من»@1174-1268,280-385 «الأصدقاء»@868-1144,280-385 «الذكون»@611-837,280-385
- Lens app ✓ shape ✓ «رون لديها الكثير من الأصدقاء الذكون»
    looks: الحروف «رون لديها الكثير من الأصدقاء الذكون» | الصورة «رون لديها الكثير من الأصدقاء الذكون» → «رون لديها الكثير من الأصدقاء الذكون»

## 45_anime_double_hamza_classroom.jpg — anime style 1230×216, pink shaded over desks, «أأيقظك» (Lens: «ا أيقظك»?)
truth: «أأيقظك سقوطك القريب من خلال النافذه ؟»

- Lens one look ✓ shape ✓ «أأيقظك سقوطك القريب من خلال النافذه؟» strays 0
    full «أأيقظك سقوطك القريب من خلال النافذه ؟»
    lines أأيقظك سقوطك القريب من خلال النافذه ؟[0.504,0.759,0.624,0.310 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «أأيقظك»+sep« »@0.755,0.759,0.120,0.306 «سقوطك»+sep« »@0.631,0.759,0.111,0.306 «القريب»+sep« »@0.519,0.759,0.118,0.306 «من»+sep« »@0.432,0.759,0.047,0.306 «خلال»+sep« »@0.362,0.759,0.076,0.306 «النافذه»+sep« »@0.273,0.759,0.094,0.306 «؟»@0.205,0.764,0.027,0.306
- Lens format: png ✓ 140KB 284ms; jpeg95 ✓ 45KB 236ms; jpeg85 ✓ 29KB 258ms; jpeg70 ✓ 22KB 235ms; jpeg40 ✓ 16KB 218ms;
- letters alone trusted (the app reads them instead of the picture)
- Lens letters alone ✓ «أأيقظك سقوطك القريب من خلال النافذه؟» 2460×432
- Lens two views (one request 128KB 333ms): letters ✓ «أأيقظك سقوطك القريب من خلال النافذه؟» picture ✓ «أأيقظك سقوطك القريب من خلال النافذه؟» fused ✓ «أأيقظك سقوطك القريب من خلال النافذه؟»
    letters words: «أأيقظك»@1714-1972,264-377 «سقوطك»@1419-1688,264-377 «القريب»@1142-1388,264-377 «من»@1011-1111,264-377 «خلال»@800-984,264-377 «النافذه»@557-773,264-377 «؟»@483-531,265-378
    picture words: «أأيقظك»@1710-1990,263-379 «سقوطك»@1408-1690,263-379 «القريب»@1125-1411,263-379 «من»@1009-1118,263-379 «خلال»@797-982,263-379 «النافذه»@558-791,263-379 «؟»@475-536,264-380
- Lens app ✓ shape ✓ «أأيقظك سقوطك القريب من خلال النافذه؟»
    looks: الحروف «أأيقظك سقوطك القريب من خلال النافذه ؟» | الصورة «أأيقظك سقوطك القريب من خلال النافذه ؟» → «أأيقظك سقوطك القريب من خلال النافذه ؟»

## 46_anime_excl_shaded_bento.jpg — anime style 1230×216, pink shaded, «!» glued to the next word (Lens: «اعود»?)
truth: «اه !عود السنجاب ذلك إنه لطيف»

- Lens one look ✗ (1) shape ✗ «اه عود السنجاب ذلك إنه لطيف» «اه عود السنجاب ذلك إنه لطيف» strays 0
    full «اه عود السنجاب ذلك إنه لطيف»
    lines اه عود السنجاب ذلك إنه لطيف[0.502,0.771,0.463,0.245 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «اه»+sep« »@0.719,0.771,0.031,0.245 «عود»+sep« »@0.650,0.771,0.049,0.245 «السنجاب»+sep« »@0.552,0.771,0.133,0.245 «ذلك»+sep« »@0.445,0.771,0.061,0.245 «إنه»+sep« »@0.391,0.771,0.042,0.245 «لطيف»@0.314,0.771,0.087,0.245
- Lens format: png ✗ (1) 179KB 291ms; jpeg95 ✗ (1) 46KB 222ms; jpeg85 ✗ (1) 28KB 260ms; jpeg70 ✗ (1) 21KB 240ms; jpeg40 ✗ (1) 15KB 274ms;
- letters alone trusted (the app reads them instead of the picture)
- Lens letters alone ✗ (1) «اه عود السنجاب ذلك إنه لطيف» 2460×432
    marks by the ink: «!»@1668-1701
- Lens two views (one request 119KB 310ms): letters ✗ (1) «اه عود السنجاب ذلك إنه لطيف» picture ✗ (1) «اه عود السنجاب ذلك إنه لطيف» fused ✓ «اه!عود السنجاب ذلك إنه لطيف»
    letters words: «اه»@1728-1784,285-383 «عود»@1542-1661,285-383 «السنجاب»@1200-1507,285-383 «ذلك»@1037-1170,285-383 «إنه»@909-1003,285-383 «لطيف»@681-881,285-383
    picture words: «اه»@1728-1809,280-387 «!»@1668-1701,280-387 «عود»@1540-1660,280-387 «السنجاب»@1193-1522,280-387 «ذلك»@1028-1172,280-387 «إنه»@908-1012,280-387 «لطيف»@669-881,280-387
- Lens app ✓ shape ✓ «اه!عود السنجاب ذلك إنه لطيف»
    looks: الحروف «اه عود السنجاب ذلك إنه لطيف» | الصورة «اه عود السنجاب ذلك إنه لطيف» → «اه !عود السنجاب ذلك إنه لطيف»

## 47_anime_ahatha_shaded_green.jpg — anime style 1230×216, pink shaded, «أهاذا» (Lens: «ألماذا»?)
truth: «ايه ؟ أهاذا ؟»

- Lens one look ✗ (11) shape ✗ «» «» strays 0
    full «»
    lines 
    words (Lens's own lines, word by word with its box)
(no layout)- Lens format: png ✗ (11) 127KB 253ms; jpeg95 ✗ (11) 33KB 238ms; jpeg85 ✗ (11) 21KB 230ms; jpeg70 ✗ (11) 16KB 232ms; jpeg40 ✗ (11) 12KB 232ms;
- letters alone trusted (the app reads them instead of the picture)
- Lens letters alone ✗ (1) «ايه؟ أماذا؟» 2460×432
- Lens two views (one request 91KB 311ms): letters ✗ (1) «ايه؟ أماذا؟» picture ✗ (11) «» fused ✗ (1) «ايه؟ أماذا؟»
    letters words: «ايه»@1348-1438,274-382 «؟»@1276-1322,274-382 «أماذا»@1093-1253,274-382 «؟»@1017-1064,274-382
    picture words:
- Lens app ✗ (1) shape ✗ «ايه؟ أماذا؟» «ايه؟ أماذا؟»
    looks: الحروف «ايه ؟ أماذا ؟» | الصورة «» → «ايه ؟ أماذا ؟»

## 48_anime_matha_short_green.jpg — anime style 1230×216, pink shaded, a short «ماذا ؟» low over uniforms (Lens ignored it?)
truth: «ماذا ؟»

- Lens one look ✗ (5) shape ✗ «» «» strays 0
    full «পর ১»
    lines পর ১[0.503,0.764,0.095,0.222 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=null lang=null
      line: «পর»+sep« »@0.518,0.764,0.064,0.222 «১»@0.467,0.764,0.024,0.222
- Lens format: png ✗ (5) 110KB 333ms; jpeg95 ✗ (5) 29KB 244ms; jpeg85 ✓ 18KB 273ms; jpeg70 ✓ 14KB 244ms; jpeg40 ✗ (5) 10KB 239ms;
- letters alone trusted (the app reads them instead of the picture)
- Lens letters alone ✓ «ماذا؟» 2460×432
- Lens two views (one request 81KB 285ms): letters ✓ «ماذا؟» picture ✓ «ماذا؟» fused ✓ «ماذا؟»
    letters words: «ماذا»@1201-1334,285-356 «؟»@1120-1175,285-356
    picture words: «ماذا»@1197-1340,280-365 «؟»@1116-1181,280-365
- Lens app ✓ shape ✓ «ماذا؟»
    looks: الحروف «ماذا ؟» | الصورة «ماذا ؟» → «ماذا ؟»

## 49_anime_dots2_stripes.jpg — anime style 1230×216, pink shaded, two dots at the end (the letters alone dropped them?)
truth: «معلمتنا لهذه السنه مهمله جدا ..»

- Lens one look ✓ shape ✓ «معلمتنا لهذه السنه مهمله جدا..» strays 0
    full «معلمتنا لهذه السنه مهمله جدا ..»
    lines معلمتنا لهذه السنه مهمله جدا ..[0.498,0.757,0.441,0.236 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «معلمتنا»+sep« »@0.668,0.755,0.102,0.231 «لهذه»+sep« »@0.577,0.755,0.059,0.231 «السنه»+sep« »@0.501,0.755,0.077,0.231 «مهمله»+sep« »@0.411,0.755,0.080,0.231 «جدا»+sep« »@0.336,0.755,0.050,0.231 «..»@0.289,0.757,0.024,0.236
- Lens format: png ✓ 77KB 273ms; jpeg95 ✓ 58KB 243ms; jpeg85 ✓ 38KB 257ms; jpeg70 ✓ 29KB 323ms; jpeg40 ✓ 20KB 251ms;
- letters alone trusted (the app reads them instead of the picture)
- Lens letters alone ✓ «معلمتنا لهذه السنه مهمله جدا..» 2460×432
- Lens two views (one request 142KB 342ms): letters ✓ «معلمتنا لهذه السنه مهمله جدا..» picture ✓ «معلمتنا لهذه السنه مهمله جدا..» fused ✓ «معلمتنا لهذه السنه مهمله جدا..»
    letters words: «معلمتنا»@1519-1763,285-377 «لهذه»@1355-1487,285-377 «السنه»@1142-1319,285-377 «مهمله»@918-1108,285-377 «جدا»@771-888,285-377 «..»@686-739,285-378
    picture words: «معلمتنا»@1514-1770,277-384 «لهذه»@1352-1501,277-384 «السنه»@1144-1328,277-384 «مهمله»@920-1111,277-384 «جدا»@766-888,277-384 «..»@682-741,277-384
- Lens app ✓ shape ✓ «معلمتنا لهذه السنه مهمله جدا..»
    looks: الحروف «معلمتنا لهذه السنه مهمله جدا ..» | الصورة «معلمتنا لهذه السنه مهمله جدا ..» → «معلمتنا لهذه السنه مهمله جدا ..»

## 50_anime_dots3_classroom.jpg — anime style 1230×216, pink shaded, three dots at the end (the letters alone dropped them?)
truth: «هل من الممكن أن تكون رون قد ضايقتها ...»

- Lens one look ✗ (1) shape ✗ «هل من الممكن أن تكون رون قد ضايقتها....» «هل من الممكن أن تكون رون قد ضايقتها....» strays 0
    full «هل من الممكن أن تكون رون قد ضايقتها ....»
    lines هل من الممكن أن تكون رون قد ضايقتها ....[0.495,0.759,0.622,0.273 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «هل»+sep« »@0.782,0.757,0.047,0.273 «من»+sep« »@0.731,0.757,0.045,0.273 «الممكن»+sep« »@0.650,0.757,0.118,0.273 «أن»+sep« »@0.565,0.757,0.040,0.273 «تكون»+sep« »@0.498,0.757,0.076,0.273 «رون»+sep« »@0.426,0.757,0.056,0.273 «قد»+sep« »@0.372,0.757,0.029,0.273 «ضايقتها»+sep« »@0.292,0.757,0.107,0.273 «....»@0.210,0.757,0.053,0.273
- Lens format: png ✗ (1) 140KB 267ms; jpeg95 ✗ (1) 45KB 249ms; jpeg85 ✗ (1) 29KB 225ms; jpeg70 ✗ (1) 22KB 253ms; jpeg40 ✗ (1) 15KB 321ms;
- letters alone trusted (the app reads them instead of the picture)
- Lens letters alone ✓ «هل من الممكن أن تكون رون قد ضايقتها...» 2460×432
- Lens two views (one request 128KB 324ms): letters ✓ «هل من الممكن أن تكون رون قد ضايقتها...» picture ✓ «هل من الممكن أن تكون رون قد ضايقتها...» fused ✓ «هل من الممكن أن تكون رون قد ضايقتها...»
    letters words: «هل»@1865-1976,276-386 «من»@1744-1850,276-386 «الممكن»@1456-1711,276-386 «أن»@1342-1429,276-386 «تكون»@1136-1315,276-386 «رون»@975-1108,276-386 «قد»@873-946,276-386 «ضايقتها»@580-845,276-386 «...»@479-548,343-360
    picture words: «هل»@1864-1984,274-386 «من»@1747-1850,274-386 «الممكن»@1457-1721,273-386 «أن»@1336-1435,273-385 «تكون»@1140-1317,272-384 «رون»@973-1116,272-384 «قد»@875-947,272-384 «ضايقتها»@579-852,271-383 «...»@469-561,271-383
- Lens app ✓ shape ✓ «هل من الممكن أن تكون رون قد ضايقتها...»
    looks: الحروف «هل من الممكن أن تكون رون قد ضايقتها ...» | الصورة «هل من الممكن أن تكون رون قد ضايقتها ...» → «هل من الممكن أن تكون رون قد ضايقتها ...»

## 51_anime_shine_q_shoes.jpg — anime style 1230×216, pink shaded, a shoe's white shine above «جدا؟» (Lens: «جدان»?)
truth: «لماذا ملابسك وسخه جدا؟»

- Lens one look ✓ shape ✓ «لماذا ملابسك وسخه جدا؟» strays 0
    full «لماذا ملابسك وسخه جدا ؟»
    lines لماذا ملابسك وسخه جدا ؟[0.504,0.746,0.363,0.264 p0]
    words (Lens's own lines, word by word with its box)
    p0 dir=1 lang=null
      line: «لماذا»+sep« »@0.650,0.745,0.072,0.259 «ملابسك»+sep« »@0.544,0.745,0.114,0.259 «وسخه»+sep« »@0.442,0.745,0.078,0.259 «جدا»+sep« »@0.366,0.745,0.049,0.259 «؟»@0.330,0.750,0.016,0.259
- Lens format: png ✓ 96KB 275ms; jpeg95 ✓ 33KB 267ms; jpeg85 ✓ 21KB 260ms; jpeg70 ✓ 16KB 281ms; jpeg40 ✓ 12KB 292ms;
- letters alone trusted (the app reads them instead of the picture)
- Lens letters alone ✓ «لماذا ملابسك وسخه جدا؟» 2460×432
- Lens two views (one request 99KB 311ms): letters ✓ «لماذا ملابسك وسخه جدا؟» picture ✓ «لماذا ملابسك وسخه جدا؟» fused ✓ «لماذا ملابسك وسخه جدا؟»
    letters words: «لماذا»@1511-1673,277-376 «ملابسك»@1203-1482,277-376 «وسخه»@993-1183,277-376 «جدا»@840-961,277-376 «؟»@796-832,277-376
    picture words: «لماذا»@1513-1685,275-382 «ملابسك»@1194-1477,275-382 «وسخه»@997-1184,275-382 «جدا»@841-963,275-382 «؟»@795-834,275-382
- Lens app ✓ shape ✓ «لماذا ملابسك وسخه جدا؟»
    looks: الحروف «لماذا ملابسك وسخه جدا ؟» | الصورة «لماذا ملابسك وسخه جدا ؟» → «لماذا ملابسك وسخه جدا ؟»

## Lens upload format (same picture, same size; one look each)

| format | avg size | median ms | p90 ms | failed |
|---|---|---|---|---|
| png | 186 KB | 328 | 488 | 0 |
| jpeg95 | 43 KB | 262 | 402 | 0 |
| jpeg85 | 25 KB | 268 | 388 | 0 |
| jpeg70 | 19 KB | 263 | 377 | 0 |
| jpeg40 | 14 KB | 271 | 373 | 0 |

## Summary (after the app's classic cleaning; errors = edit distance to the truth)

| engine | exact | char errors | CER |
|---|---|---|---|
| lens one look | 47/63 | 47 | 4.2% |
| lens format png | 47/63 | 47 | 4.2% |
| lens format jpeg95 | 46/63 | 51 | 4.5% |
| lens format jpeg85 | 48/63 | 41 | 3.6% |
| lens format jpeg70 | 48/63 | 42 | 3.7% |
| lens format jpeg40 | 47/63 | 47 | 4.2% |
| lens letters alone (diagnostic) | 48/61 | 59 | 5.2% |
| lens two views: letters half (diagnostic) | 48/61 | 66 | 5.8% |
| lens two views: picture half (diagnostic) | 51/61 | 36 | 3.2% |
| lens two views: fused (diagnostic) | 50/61 | 56 | 5.0% |
| lens app (multi-view) | 58/63 | 11 | 1.0% |

## Shape kept (lines, dialogue dashes, punctuation — after the app's Lens/Vision cleaning)

| engine | exact shape |
|---|---|
| lens one look | 43/63 |
| lens format png | 43/63 |
| lens format jpeg95 | 42/63 |
| lens format jpeg85 | 44/63 |
| lens format jpeg70 | 44/63 |
| lens format jpeg40 | 43/63 |
| lens app (multi-view) | 56/63 |
