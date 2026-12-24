//! speechcli NET: raw 16 kHz mono samples (16 bits) on stdin -> for every 32 ms a byte on stdout, how likely it is that somebody speaks.
use hsocr_letters::speech::{Ear, Speech};
use std::io::{Read, Write};
fn main() {
    let net = Speech::load(&std::fs::read(std::env::args().nth(1).expect("the net")).expect("the file")).expect("a net");
    let (mut ear, mut i, mut b) = (Ear::default(), std::io::stdin().lock(), vec![0u8; 1 << 16]);
    let (mut had, mut spent) = (0, std::time::Duration::ZERO);
    loop {
        let n = i.read(&mut b[had..]).expect("sound");
        if n == 0 { break }
        let all = had + n;
        let x: Vec<f32> = b[..all / 2 * 2].chunks_exact(2).map(|q| i16::from_le_bytes([q[0], q[1]]) as f32 / 32768.0).collect();
        let t = std::time::Instant::now();
        ear.hear(&net, &x);
        spent += t.elapsed();
        had = all % 2;
        if had > 0 { b[0] = b[all - 1] }
    }
    ear.done(&net);
    std::io::stdout().write_all(&ear.said).unwrap();
    eprintln!("{} s of sound heard in {:.2} s", ear.said.len() * 32 / 1000, spent.as_secs_f64());
}
