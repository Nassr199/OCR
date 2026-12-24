//! synccli: puts the subtitle of a file of lines in step with its reference (native/rust: sync.rs), for measuring.
//! Lines: R or T, start ms, end ms, text ("\n" as "\\n"), between tabs. Several pairs: "=name" before each.
use hsocr_letters::sync::{sync, Line, Options};
use std::io::{BufRead, Write};
fn main() {
    let a: Vec<String> = std::env::args().collect();
    let f = std::io::BufReader::new(std::fs::File::open(&a[1]).expect("the file"));
    let opt = Options { rates: !a.contains(&"--one-rate".into()), parts: !a.contains(&"--one-part".into()), reach: 0 };
    let verbose = a.contains(&"-v".into());
    let exact = a.contains(&"--exact".into());
    let out = std::io::stdout();
    let mut out = std::io::BufWriter::new(out.lock());
    let (mut r, mut t, mut name) = (Vec::new(), Vec::new(), String::new());
    let mut go = |name: &str, r: &mut Vec<Line>, t: &mut Vec<Line>| {
        if t.is_empty() { return }
        let at = std::time::Instant::now();
        let got = sync(r, t, &opt, &|_| true);
        let ms = at.elapsed().as_secs_f64() * 1000.0;
        match got {
            Some(x) => {
                writeln!(out, "={name}\t{ms:.1}\t{:.6}\t{}\t{}\t{:.3}\t{:.0}\t{}\t{}\t{}", x.rate, x.counted, x.found, x.odds, x.off,
                    format!("{}{}", if x.bent {"~"} else {""}, x.parts.iter().map(|p| format!("{}-{}:{:.0}:{}/{}:{:.0}", p.from, p.to, p.shift, p.found, p.counted - p.lacking, p.odds)).collect::<Vec<_>>().join(" ")), x.trust as u8, x.lacking).unwrap();
                if verbose { for (i, (s, e)) in (if exact { &x.exact } else { &x.times }).iter().enumerate() { writeln!(out, "{s}\t{e}\t{}", x.partner[i]).unwrap() } }
            }
            None => writeln!(out, "={name}\t{ms:.1}\tnone").unwrap(),
        }
        r.clear(); t.clear();
    };
    for l in f.lines() {
        let l = l.expect("a line");
        if let Some(n) = l.strip_prefix('=') { go(&name, &mut r, &mut t); name = n.to_string(); continue }
        let c: Vec<&str> = l.splitn(4, '\t').collect();
        if c.len() < 3 { continue }
        let x = Line { start: c[1].parse().unwrap_or(0), end: c[2].parse().unwrap_or(0), text: c.get(3).unwrap_or(&"").replace("\\n", "\n") };
        if c[0] == "R" { r.push(x) } else { t.push(x) }
    }
    go(&name, &mut r, &mut t);
}
