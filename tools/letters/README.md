# The letters' networks

What the app calls «عزل النص» is done by three small networks of its own (`app/src/main/assets/nets`), trained from nothing
with the code of this folder, on two processor cores, and run by `native/rust/src/net.rs` and `reader.rs`:

| file | what it does | weights |
|---|---|---|
| `finder.bin` | looks at the whole picture, small, and says where letters and their outline are: the line's colours come from it | 643 121 |
| `closer.bin` | looks at the picture by those colours (`gen2.view`), letters 50 pixels high, and tells letters, tashkeel and outline from the scene | 643 121 |
| `reader.bin` | says of a row of the letters alone what letters its shapes are; it chooses among readings, and never gives one of its own | 1.7 million |
| `words.bin` | not a network: a filter of the words subtitles are written with (`words.py`) | |

The pictures are made by a program: lines of Arabic text, in many fonts and any colours, drawn over open pictures the way a
video shows them (`gen.py`). No subtitle or frame of a release was used, nor any of a user's.

    export LETTERS=/some/folder                       # everything below goes there; some 30 GB
    export RATE=1e-3                                  # the learning rate at the start
    python3 sources.py                                # fonts, pictures, words (NOTICE.md names them and their licences)
    python3 ring.py finder 0 1200 0,1,2,3,4,5,6,7,8,9,10,11 1 once     # training pictures; one more part, kept aside, is val_finder.npy
    python3 train.py finder f1 16,48,80,96 7000 $RATE
    python3 ring.py closer 0 1200 0,1,2,3,4,5,6,7,8,9,10,11,12,13,14,15 2 once    # ...and val_closer.npy
    python3 train.py closer d1 16,48,80,96 9000 $RATE
    python3 train.py closer d2 16,48,80,96 9000 $RATE $LETTERS/d1.pt   # on, with new pictures (ring.py with another seed)
    for k in 0 1 2 3 4 5 6 7 8 9; do python3 recpool.py $LETTERS/rpool/q$k 12000 $k; done; python3 recpool.py $LETTERS/rval 2000 99
    python3 recreal.py d1 $LETTERS/rpool/real0 9000 7; python3 recreal.py d1 $LETTERS/rpool/real1 9000 8    # rows as the closer leaves them
    python3 rectrain.py r3 32,64,96 192 8000 $RATE
    python3 export.py f1 finder.bin; python3 export.py d2 closer.bin; python3 export.py r3 reader.bin
    python3 words.py $LETTERS/ar_full.txt words.bin

Two runs do not give the same file: the pictures are made at random. What decides is the measure: how many lines of real
episodes are read letter for letter with them.
