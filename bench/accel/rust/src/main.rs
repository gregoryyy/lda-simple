// (C) 2026, lda-simple revival. GPL v3.
//
// Collapsed Gibbs sampling for LDA in Rust, the same kernel as
// bench/accel/c/lda.c and bench/accel/java/AccelBench.java.
//
//   RUSTFLAGS="-C target-cpu=native" cargo build --release
//   target/release/lda-accel flat|twopass|lanes|float K iterations [corpus [docs]]
//
// flat:    one pass with the cumulative weights;
// twopass: the weights, then a scalar search (the sum is a strict
//          left-to-right reduction, which LLVM does not vectorise);
// lanes:   twopass with 8 explicit partial sums, which LLVM vectorises
//          without fast-math;
// float:   lanes in single precision.
use std::fs::File;
use std::io::{BufRead, BufReader};
use std::time::Instant;

struct Rng([u64; 4]);

impl Rng {
    fn new(mut x: u64) -> Rng {
        let mut s = [0u64; 4];
        for v in s.iter_mut() {
            x = x.wrapping_add(0x9e3779b97f4a7c15);
            let mut z = x;
            z = (z ^ (z >> 30)).wrapping_mul(0xbf58476d1ce4e5b9);
            z = (z ^ (z >> 27)).wrapping_mul(0x94d049bb133111eb);
            *v = z ^ (z >> 31);
        }
        Rng(s)
    }
    // xoshiro256+
    #[inline(always)]
    fn uniform(&mut self) -> f64 {
        let s = &mut self.0;
        let r = s[0].wrapping_add(s[3]);
        let t = s[1] << 17;
        s[2] ^= s[0];
        s[3] ^= s[1];
        s[1] ^= s[2];
        s[0] ^= s[3];
        s[2] ^= t;
        s[3] = s[3].rotate_left(45);
        (r >> 11) as f64 * (1.0 / (1u64 << 53) as f64)
    }
}

fn lgamma(x: f64) -> f64 {
    // Lanczos approximation (g = 7, n = 9), as precise as needed for a log likelihood
    const C: [f64; 9] = [
        0.99999999999980993, 676.5203681218851, -1259.1392167224028, 771.32342877765313,
        -176.61502916214059, 12.507343278686905, -0.13857109526572012, 9.9843695780195716e-6,
        1.5056327351493116e-7,
    ];
    if x < 0.5 {
        return (std::f64::consts::PI / (std::f64::consts::PI * x).sin()).ln() - lgamma(1.0 - x);
    }
    let x = x - 1.0;
    let mut a = C[0];
    let t = x + 7.5;
    for (i, c) in C.iter().enumerate().skip(1) {
        a += c / (x + i as f64);
    }
    0.5 * (2.0 * std::f64::consts::PI).ln() + (x + 0.5) * t.ln() - t + a.ln()
}

fn main() {
    let args: Vec<String> = std::env::args().collect();
    let variant = args[1].as_str();
    let k_: usize = args[2].parse().unwrap();
    let niter: usize = args[3].parse().unwrap();
    let file = args.get(4).map(|s| s.as_str()).unwrap_or("data/nips/nips.corpus");
    let maxdocs: usize = args.get(5).map(|s| s.parse().unwrap()).unwrap_or(0);

    let mut w: Vec<u32> = Vec::new();
    let mut doff: Vec<usize> = vec![0];
    let mut v_ = 0usize;
    for line in BufReader::new(File::open(file).expect(file)).lines() {
        if maxdocs > 0 && doff.len() > maxdocs {
            break;
        }
        let line = line.unwrap();
        for f in line.split_whitespace().skip(1) {
            let (t, c) = f.split_once(':').unwrap();
            let t: usize = t.parse().unwrap();
            let c: usize = c.parse().unwrap();
            v_ = v_.max(t + 1);
            w.extend(std::iter::repeat(t as u32).take(c));
        }
        doff.push(w.len());
    }
    let m_ = doff.len() - 1;
    let kk = k_;
    let alpha = 50.0 / kk as f64;
    let beta = 0.01;
    let vbeta = v_ as f64 * beta;
    let mut rng = Rng::new(4711);
    let mut z = vec![0u32; w.len()];
    let mut nwk = vec![0i32; v_ * kk];
    let mut nmk = vec![0i32; m_ * kk];
    let mut nk = vec![0i32; kk];
    for m in 0..m_ {
        for n in doff[m]..doff[m + 1] {
            let k = (rng.uniform() * kk as f64) as usize;
            z[n] = k as u32;
            nwk[w[n] as usize * kk + k] += 1;
            nmk[m * kk + k] += 1;
            nk[k] += 1;
        }
    }
    let mut inv: Vec<f64> = nk.iter().map(|&c| 1.0 / (c as f64 + vbeta)).collect();
    let mut invf: Vec<f32> = inv.iter().map(|&x| x as f32).collect();
    let mut p = vec![0f64; kk];
    let mut pf = vec![0f32; kk];
    let mut secs = Vec::with_capacity(niter);
    for it in 0..niter {
        let t0 = Instant::now();
        for m in 0..m_ {
            let dm = &mut nmk[m * kk..(m + 1) * kk];
            for n in doff[m]..doff[m + 1] {
                let t = w[n] as usize;
                let mut k = z[n] as usize;
                let tk = &mut nwk[t * kk..(t + 1) * kk];
                tk[k] -= 1;
                dm[k] -= 1;
                nk[k] -= 1;
                inv[k] = 1.0 / (nk[k] as f64 + vbeta);
                invf[k] = inv[k] as f32;
                k = match variant {
                    "flat" => {
                        let mut psum = 0.0;
                        for i in 0..kk {
                            psum += (dm[i] as f64 + alpha) * (tk[i] as f64 + beta) * inv[i];
                            p[i] = psum;
                        }
                        let u = rng.uniform() * psum;
                        let mut j = 0;
                        while j < kk - 1 && p[j] < u {
                            j += 1;
                        }
                        j
                    }
                    "twopass" => {
                        let mut psum = 0.0;
                        for i in 0..kk {
                            p[i] = (dm[i] as f64 + alpha) * (tk[i] as f64 + beta) * inv[i];
                            psum += p[i];
                        }
                        search(&p, rng.uniform() * psum)
                    }
                    "lanes" => {
                        // chunks_exact and zip remove the bounds checks, so that LLVM vectorises
                        let mut acc = [0f64; 8];
                        let n8 = kk / 8 * 8;
                        for (((pc, dc), tc), ic) in p[..n8]
                            .chunks_exact_mut(8)
                            .zip(dm[..n8].chunks_exact(8))
                            .zip(tk[..n8].chunks_exact(8))
                            .zip(inv[..n8].chunks_exact(8))
                        {
                            for l in 0..8 {
                                let x = (dc[l] as f64 + alpha) * (tc[l] as f64 + beta) * ic[l];
                                pc[l] = x;
                                acc[l] += x;
                            }
                        }
                        let mut psum: f64 = acc.iter().sum();
                        for i in n8..kk {
                            p[i] = (dm[i] as f64 + alpha) * (tk[i] as f64 + beta) * inv[i];
                            psum += p[i];
                        }
                        search(&p, rng.uniform() * psum)
                    }
                    "float" => {
                        let (a, b) = (alpha as f32, beta as f32);
                        let mut acc = [0f32; 16];
                        let n16 = kk / 16 * 16;
                        for (((pc, dc), tc), ic) in pf[..n16]
                            .chunks_exact_mut(16)
                            .zip(dm[..n16].chunks_exact(16))
                            .zip(tk[..n16].chunks_exact(16))
                            .zip(invf[..n16].chunks_exact(16))
                        {
                            for l in 0..16 {
                                let x = (dc[l] as f32 + a) * (tc[l] as f32 + b) * ic[l];
                                pc[l] = x;
                                acc[l] += x;
                            }
                        }
                        let mut psum: f32 = acc.iter().sum();
                        for i in n16..kk {
                            pf[i] = (dm[i] as f32 + a) * (tk[i] as f32 + b) * invf[i];
                            psum += pf[i];
                        }
                        let mut u = rng.uniform() as f32 * psum;
                        let mut j = 0;
                        while j < kk - 1 {
                            u -= pf[j];
                            if u <= 0.0 {
                                break;
                            }
                            j += 1;
                        }
                        j
                    }
                    _ => panic!("variant {variant}"),
                };
                z[n] = k as u32;
                tk[k] += 1;
                dm[k] += 1;
                nk[k] += 1;
                inv[k] = 1.0 / (nk[k] as f64 + vbeta);
                invf[k] = inv[k] as f32;
            }
        }
        let s = t0.elapsed().as_secs_f64();
        eprintln!("rust-{variant} K={kk} iteration {}: {s:.3} s", it + 1);
        secs.push(s);
    }
    let mut ll = kk as f64 * (lgamma(vbeta) - v_ as f64 * lgamma(beta));
    for &c in &nwk {
        if c > 0 {
            ll += lgamma(c as f64 + beta) - lgamma(beta);
        }
    }
    for &c in &nk {
        ll -= lgamma(c as f64 + vbeta);
    }
    let skip = if niter > 2 { 2 } else { niter - 1 };
    let mut tail = secs[skip..].to_vec();
    tail.sort_by(|a, b| a.partial_cmp(b).unwrap());
    println!(
        "rust-{variant} K={kk} M={m_} W={} V={v_}: {:.4} s/iteration, loglik/token {:.4}",
        w.len(),
        tail[tail.len() / 2],
        ll / w.len() as f64
    );
}

#[inline(always)]
fn search(p: &[f64], mut u: f64) -> usize {
    let n = p.len();
    for (j, &x) in p[..n - 1].iter().enumerate() {
        u -= x;
        if u <= 0.0 {
            return j;
        }
    }
    n - 1
}
