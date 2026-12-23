//! clock READER: how long one core takes to read a row of the usual width (480 places wide, 48 high), and three of them.
use hsocr_letters::reader::{Page, Picture, Reader};
fn main() {
    let r = Reader::load(&std::fs::read(std::env::args().nth(1).expect("READER")).unwrap()).expect("not a reader");
    // a line of blocks as high as letters are, on a page 1000 wide
    let (w, h) = (820usize, 90usize);
    let mut px = vec![255u8; w * h];
    for k in 0..18 {
        for y in 28..60 {
            for x in 0..24 {
                px[y * w + 20 + k * 43 + x] = 0;
            }
        }
    }
    let argb: Vec<i32> = px.iter().map(|&v| (0xFF000000u32 | (v as u32) << 16 | (v as u32) << 8 | v as u32) as i32).collect();
    let page = Page { px: &px, w, h };
    let one = || {
        let t = std::time::Instant::now();
        let s = r.see(Picture { px: &argb, w, h }, Some(page), Some(page), 40.0).expect("no row");
        (t.elapsed().as_secs_f64() * 1000.0, s.rows.clone())
    };
    let v: Vec<_> = (0..5).map(|_| one()).collect();
    println!("{:?} places: {:.0} ms on one core", v[0].1, v.iter().map(|x| x.0).fold(f64::MAX, f64::min));
}
