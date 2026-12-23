//! rowcli OUT < what tools/letters/RowsOf.kt writes: the rows of each picture as the phone's reader takes them, to teach it with
//! and to test it: the picture's name, which row, its width, where it lies in the picture (from, to, the middle of its height,
//! as parts of it), and 5 × 48 × width bytes.
use hsocr_letters::reader::{bands, rows, Page, Picture};
use std::io::{BufReader, BufWriter, Read, Write};

struct In<R: Read>(R);
impl<R: Read> In<R> {
    fn u32(&mut self) -> Option<usize> {
        let mut b = [0u8; 4];
        self.0.read_exact(&mut b).ok().map(|_| u32::from_le_bytes(b) as usize)
    }
    fn bytes(&mut self, n: usize) -> Vec<u8> {
        let mut v = vec![0u8; n];
        self.0.read_exact(&mut v).expect("cut short");
        v
    }
}

fn main() {
    let mut r = In(BufReader::with_capacity(1 << 20, std::io::stdin()));
    let mut o = BufWriter::new(std::fs::File::create(std::env::args().nth(1).expect("OUT")).expect("OUT"));
    let (mut n, mut m) = (0, 0);
    while let Some(l) = r.u32() {
        let name = r.bytes(l);
        let (w, h) = (r.u32().unwrap(), r.u32().unwrap());
        let px: Vec<i32> = r.bytes(4 * w * h).chunks_exact(4).map(|c| i32::from_le_bytes(c.try_into().unwrap())).collect();
        let mut pages = Vec::new();
        for _ in 0..2 {
            let (a, b) = (r.u32().unwrap(), r.u32().unwrap());
            pages.push((r.bytes(a * b), a, b));
        }
        let tall = f32::from_le_bytes(r.bytes(4).try_into().unwrap());
        let page = |k: usize| if pages[k].1 == 0 { None } else { Some(Page { px: &pages[k].0, w: pages[k].1, h: pages[k].2 }) };
        let (net, shapes) = (page(0), page(1));
        let got = rows(Picture { px: &px, w, h }, net, shapes, tall);
        n += 1;
        m += got.len();
        let head = |i: usize, rw: usize, at: [f32; 3]| -> Vec<u8> {
            let mut v = (l as u32).to_le_bytes().to_vec();
            v.extend_from_slice(&name);
            [i as u32, rw as u32].iter().for_each(|x| v.extend_from_slice(&x.to_le_bytes()));
            at.iter().for_each(|x| v.extend_from_slice(&x.to_le_bytes()));
            v
        };
        if got.is_empty() {
            o.write_all(&head(0, 0, [0.0; 3])).unwrap();
            continue;
        }
        let first = net.or(shapes).unwrap();
        let on = bands(first, if net.is_some() { shapes } else { None }, tall);
        for (i, ((rw, d), b)) in got.iter().zip(on).enumerate() {
            o.write_all(&head(i, *rw, [b.x0 / first.w as f32, b.x1 / first.w as f32, b.mid / first.h as f32])).unwrap();
            let pw = rw.div_ceil(4) * 4;
            for y in 0..5 * 48 {
                let v: Vec<u8> = d[y * pw..y * pw + rw].iter().map(|v| ((v + 1.0) * 127.5 + 0.5).clamp(0.0, 255.0) as u8).collect();
                o.write_all(&v).unwrap();
            }
        }
    }
    eprintln!("{n} pictures, {m} rows");
}
