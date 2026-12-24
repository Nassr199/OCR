//! soundcli SAID LINES [--one-rate] [--one-part] [-v]: subtitles put in step with a film's speech (native/rust: sound.rs), for measuring.
//! SAID: a byte for every 32 ms (speechcli); LINES: "=name", then "T\tstart ms\tend ms\ttext" each.
use hsocr_letters::sound::sync_sound;
use hsocr_letters::sync::{Line, Options};
use std::io::Write;
fn main() {
    let a: Vec<String> = std::env::args().collect();
    let said = std::fs::read(&a[1]).expect("the sound");
    let all = std::fs::read_to_string(&a[2]).expect("the lines");
    let opt = Options { rates: !a.contains(&"--one-rate".into()), parts: !a.contains(&"--one-part".into()), reach: 0 };
    let verbose = a.contains(&"-v".into());
    let mut out = std::io::BufWriter::new(std::io::stdout().lock());
    for block in all.split("\n=").map(|b| b.trim_start_matches('=')).filter(|b| !b.trim().is_empty()) {
        let mut l = block.lines();
        let name = l.next().unwrap_or("");
        let t: Vec<Line> = l.filter_map(|l| { let c: Vec<&str> = l.splitn(4, '\t').collect(); Some(Line { start: c.get(1)?.parse().ok()?, end: c.get(2)?.parse().ok()?, text: c.get(3)?.replace("\\n", "\n") }) }).collect();
        let at = std::time::Instant::now();
        let got = sync_sound(&said, &t, &opt, &|_| true);
        let ms = at.elapsed().as_secs_f64() * 1000.0;
        match got {
            Some(x) => {
                writeln!(out, "={name}\t{ms:.1}\t{:.6}\t{}\t{}\t{:.3}\t{:.0}\t{}\t{}\t{}", x.rate, x.counted, x.found, x.odds, x.off,
                    x.parts.iter().map(|p| format!("{}-{}:{:.0}:{}/{}:{:.0}", p.from, p.to, p.shift, p.found, p.counted - p.lacking, p.odds)).collect::<Vec<_>>().join(" "), x.trust as u8, x.lacking).unwrap();
                if verbose { for (i, (s, e)) in x.times.iter().enumerate() { writeln!(out, "{s}\t{e}\t{}", x.partner[i]).unwrap() } }
            }
            None => writeln!(out, "={name}\t{ms:.1}\tnone").unwrap(),
        }
    }
}
