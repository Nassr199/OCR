//! likely LANGUAGE.bin: how likely each line of the standard input is (its letters' numbers, a space between).
use std::io::BufRead;
fn main() {
    let l = hsocr_letters::language::Language::load(&std::fs::read(std::env::args().nth(1).expect("LANGUAGE.bin")).unwrap()).expect("no network");
    let v: Vec<Vec<u8>> = std::io::stdin().lock().lines().map(|x| x.unwrap().split_whitespace().map(|k| k.parse().unwrap()).collect()).collect();
    let t = std::time::Instant::now();
    let p = l.likely(&v);
    p.iter().for_each(|x| println!("{x:.4}"));
    eprintln!("{} lines, {:.1} ms", v.len(), t.elapsed().as_secs_f64() * 1000.0);
}
