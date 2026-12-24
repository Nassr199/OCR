# The letters' networks

What the app calls «عزل النص» is done by four small networks of its own (`app/src/main/assets/nets`), trained from nothing
with the code of this folder, and run by `native/rust/src/net.rs`, `reader.rs` and `language.rs`:

| file | what it does | weights |
|---|---|---|
| `finder.bin` | looks at the whole picture, small, and says where letters and their outline are: the line's colours come from it | 643 121 |
| `closer.bin` | looks at the picture by those colours (`gen2.view`), letters 50 pixels high, and tells letters, tashkeel and outline from the scene | 643 121 |
| `reader.bin` | reads a row of the subtitle: it sees the picture in its own colours, the closer's page and the closed shapes' page at once, and says for every place along the row which letter is there (3.0.53) | 7.3 million, a byte each |
| `language.bin` | which letters follow which in subtitles: a light word on readings the shapes leave in doubt (3.0.53) | 543 000 |

Everything they are taught with is made by a program: lines of Arabic text, in many fonts and any colours, drawn over open
pictures the way a video shows them (`gen.py`). No subtitle or frame of a release was used, nor any of a user's.

The finder and the closer, on two processor cores:

    export LETTERS=/some/folder                       # everything below goes there; some 30 GB
    export RATE=1e-3                                  # the learning rate at the start
    python3 sources.py                                # fonts, pictures, words (NOTICE.md names them and their licences)
    python3 ring.py finder 0 1200 0,1,2,3,4,5,6,7,8,9,10,11 1 once     # training pictures; one more part, kept aside, is val_finder.npy
    python3 train.py finder f1 16,48,80,96 7000 $RATE
    python3 ring.py closer 0 1200 0,1,2,3,4,5,6,7,8,9,10,11,12,13,14,15 2 once    # ...and val_closer.npy
    python3 train.py closer d1 16,48,80,96 9000 $RATE
    python3 train.py closer d2 16,48,80,96 9000 $RATE $LETTERS/d1.pt   # on, with new pictures (ring.py with another seed)
    python3 export.py f1 finder.bin; python3 export.py d2 closer.bin

The reader and the language, on some twenty machines of four cores for a few hours:

- `lines.py` takes the sentences out of the Arabic file of OPUS OpenSubtitles; `words3.py OUT 384 MINUTES` teaches the language.
- `sources.py` (`family`, `more`, `hugging`) brings the fonts and pictures; `lamheh.py` and `near.py` make further fonts of them —
  «له» in one shape, dots and hamzas that touch their letters, two dots in one stroke, heavier letters — such as subtitles
  have and few open fonts do.
- `rows3.py OUT N SEED` makes rows quickly, as the app would find them. `frames3.py DIR N SEED` makes whole pictures, for the
  app's own code to find the rows of: `RowsOf.kt` (built with `app/src/main/java/.../core/*.kt`), then
  `native/rust/examples/rowcli.rs`, then `match3.py`, which says what is written on each. Two of three rows it learns from are
  of these: a reader taught with the quickly made ones alone reads real episodes worse the longer it is taught. HAND, HANDS
  and LEFT say how many of the rows are in fonts as a hand or a brush writes them, and how many of those that lean, lean to
  the left: songs are often set so. SPOTS: how many pictures have spots of the scene where a letter's dots could be.
- `train3.py OUT MINUTES FROM TO INIT` teaches it on one machine. All go on from the same start, each with rows of its own;
  `mean3.py` makes one of them, and they go on from that.
- `export.py NAME reader.bin`, `export.py NAME language.bin`.

Two runs do not give the same file: the pictures are made at random. What decides is the measure: how many lines of real
episodes are read letter for letter with them.
