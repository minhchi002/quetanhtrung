use std::sync::OnceLock;

/// Kotlin scales photos to at most 128 x 128 before analysis, so their luminance fits on the stack.
pub const MAX_STACK_PIXELS: usize = 128 * 128;

/// Hashes and quality scores of one decoded photo. Scores range from 0 to 10000.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct PhotoAnalysis {
    pub d_hash: u64,
    pub p_hash: u64,
    pub sharpness_x100: i64,
    pub exposure_x100: i64,
    pub quality_score: i64,
}

static COS_CACHE: OnceLock<[[f64; 8]; 32]> = OnceLock::new();

fn cos_cache() -> &'static [[f64; 8]; 32] {
    COS_CACHE.get_or_init(|| {
        let mut table = [[0.0f64; 8]; 32];
        for (i, row) in table.iter_mut().enumerate() {
            for (j, cell) in row.iter_mut().enumerate() {
                *cell = (((2 * i + 1) * j) as f64 * std::f64::consts::PI / 64.0).cos();
            }
        }
        table
    })
}

/// Converts ARGB_8888 pixels to 8-bit luminance with integer BT.601 weights.
#[inline]
pub fn argb_to_luminance_into(pixels: &[i32], dst: &mut [u8]) {
    for (&p, out) in pixels.iter().zip(dst.iter_mut()) {
        let u = p as u32;
        let r = (u >> 16) & 0xff;
        let g = (u >> 8) & 0xff;
        let b = u & 0xff;
        *out = ((r * 77 + g * 150 + b * 29) >> 8) as u8;
    }
}

/// [`argb_to_luminance_into`] with a new buffer, for inputs too large for the stack.
#[inline]
pub fn argb_to_luminance(pixels: &[i32]) -> Vec<u8> {
    let mut lum = vec![0u8; pixels.len()];
    argb_to_luminance_into(pixels, &mut lum);
    lum
}

/// Bilinear resize of an 8-bit grayscale plane, sampling at pixel centers. Writes values from 0.0 to
/// 255.0 into `dst`, or zeros when either size is invalid.
pub fn resize_bilinear_into(
    src: &[u8],
    src_w: usize,
    src_h: usize,
    dst: &mut [f32],
    dst_w: usize,
    dst_h: usize,
) {
    let dst_len = dst_w.saturating_mul(dst_h);
    if src_w == 0
        || src_h == 0
        || dst_w == 0
        || dst_h == 0
        || src.len() < src_w.saturating_mul(src_h)
        || dst.len() < dst_len
    {
        for v in dst.iter_mut().take(dst_len) {
            *v = 0.0;
        }
        return;
    }

    if src_w == dst_w && src_h == dst_h {
        for (&s, d) in src[..dst_len].iter().zip(dst[..dst_len].iter_mut()) {
            *d = s as f32;
        }
        return;
    }

    let scale_x = src_w as f32 / dst_w as f32;
    let scale_y = src_h as f32 / dst_h as f32;
    let max_x = (src_w - 1) as f32;
    let max_y = (src_h - 1) as f32;

    for dy in 0..dst_h {
        let gy = ((dy as f32 + 0.5) * scale_y - 0.5).clamp(0.0, max_y);
        let y0 = gy.floor() as usize;
        let y1 = (y0 + 1).min(src_h - 1);
        let fy = gy - y0 as f32;
        let row0 = y0 * src_w;
        let row1 = y1 * src_w;
        let out_row = dy * dst_w;

        for dx in 0..dst_w {
            let gx = ((dx as f32 + 0.5) * scale_x - 0.5).clamp(0.0, max_x);
            let x0 = gx.floor() as usize;
            let x1 = (x0 + 1).min(src_w - 1);
            let fx = gx - x0 as f32;

            let p00 = src[row0 + x0] as f32;
            let p10 = src[row0 + x1] as f32;
            let p01 = src[row1 + x0] as f32;
            let p11 = src[row1 + x1] as f32;

            let top = p00 + (p10 - p00) * fx;
            let bottom = p01 + (p11 - p01) * fx;
            dst[out_row + dx] = top + (bottom - top) * fy;
        }
    }
}

/// 64-bit difference hash: one bit per pair of horizontally adjacent pixels in a 9 x 8 thumbnail.
pub fn compute_dhash(lum: &[u8], width: usize, height: usize) -> u64 {
    if width == 0 || height == 0 || lum.len() < width.saturating_mul(height) {
        return 0;
    }
    let mut scaled = [0.0f32; 9 * 8];
    resize_bilinear_into(lum, width, height, &mut scaled, 9, 8);

    let mut hash = 0u64;
    let mut bit_idx = 0u32;
    for row in 0..8 {
        let base = row * 9;
        for col in 0..8 {
            if scaled[base + col] > scaled[base + col + 1] {
                hash |= 1u64 << bit_idx;
            }
            bit_idx += 1;
        }
    }
    hash
}

/// 64-bit perceptual hash: the lowest 8 x 8 DCT frequencies of a 32 x 32 thumbnail, each compared
/// with their mean.
pub fn compute_phash(lum: &[u8], width: usize, height: usize) -> u64 {
    if width == 0 || height == 0 || lum.len() < width.saturating_mul(height) {
        return 0;
    }
    let mut scaled = [0.0f32; 32 * 32];
    resize_bilinear_into(lum, width, height, &mut scaled, 32, 32);
    let cos = cos_cache();

    // Pass 1: 1D-DCT along rows (32 x 8)
    let mut intermediate = [[0.0f64; 8]; 32];
    for x in 0..32 {
        let row = &scaled[x * 32..(x + 1) * 32];
        for v in 0..8 {
            let mut sum = 0.0f64;
            for y in 0..32 {
                sum += row[y] as f64 * cos[y][v];
            }
            intermediate[x][v] = sum;
        }
    }

    // Pass 2: 1D-DCT along columns (8 x 8)
    let inv_sqrt2 = std::f64::consts::FRAC_1_SQRT_2;
    let mut coeffs = [0.0f64; 64];
    for u in 0..8 {
        let cu = if u == 0 { inv_sqrt2 } else { 1.0 };
        for v in 0..8 {
            let cv = if v == 0 { inv_sqrt2 } else { 1.0 };
            let mut sum = 0.0f64;
            for x in 0..32 {
                sum += intermediate[x][v] * cos[x][u];
            }
            coeffs[u * 8 + v] = 0.25 * cu * cv * sum;
        }
    }

    let total_dct: f64 = coeffs[1..64].iter().sum();
    let avg_dct = total_dct / 63.0;

    let mut hash = 0u64;
    for (i, &c) in coeffs.iter().enumerate() {
        if c > avg_dct {
            hash |= 1u64 << i;
        }
    }
    hash
}

/// Returns `(sharpness, exposure, quality)` measured on a 64 x 64 thumbnail. Sharpness comes from
/// the spread of the Laplacian; exposure favours mid-tone brightness and contrast and penalises
/// clipped pixels. Images smaller than 3 x 3 get neutral scores.
pub fn compute_quality_metrics(lum: &[u8], width: usize, height: usize) -> (i64, i64, i64) {
    if width < 3 || height < 3 || lum.len() < width.saturating_mul(height) {
        return (5000, 5000, 5000);
    }

    const EVAL_SIZE: usize = 64;
    let mut grid = [0.0f32; EVAL_SIZE * EVAL_SIZE];
    resize_bilinear_into(lum, width, height, &mut grid, EVAL_SIZE, EVAL_SIZE);

    // 1. Exposure & Contrast statistics
    let n = (EVAL_SIZE * EVAL_SIZE) as f64;
    let mut sum = 0.0f64;
    let mut sum_sq = 0.0f64;
    let mut clipped_count = 0usize;

    for &val in &grid {
        let v = val as f64;
        sum += v;
        sum_sq += v * v;
        if !(12.0..=243.0).contains(&val) {
            clipped_count += 1;
        }
    }

    let mean = sum / n;
    let variance = (sum_sq / n - mean * mean).max(0.0);
    let contrast_std = variance.sqrt();
    let clip_ratio = clipped_count as f64 / n;

    let mean_norm = ((mean - 128.0).abs() / 128.0).clamp(0.0, 1.0);
    let mean_score = 1.0 - 0.60 * mean_norm * mean_norm;
    let contrast_score = contrast_std / (contrast_std + 28.0);
    let clip_penalty = (1.0 - clip_ratio * 1.4).clamp(0.20, 1.0);
    let exposure_x100 = (10000.0 * mean_score * (0.45 + 0.55 * contrast_score) * clip_penalty)
        .clamp(0.0, 10000.0)
        .round() as i64;

    // 2. Sharpness via 4-neighbor Laplacian variance on interior pixels (62 x 62)
    let mut lap_sum = 0.0f64;
    let mut lap_sq_sum = 0.0f64;
    let mut lap_count = 0usize;

    for y in 1..(EVAL_SIZE - 1) {
        let row = y * EVAL_SIZE;
        let up_row = (y - 1) * EVAL_SIZE;
        let down_row = (y + 1) * EVAL_SIZE;
        for x in 1..(EVAL_SIZE - 1) {
            let center = grid[row + x] as f64;
            let lap = 4.0 * center
                - grid[up_row + x] as f64
                - grid[down_row + x] as f64
                - grid[row + x - 1] as f64
                - grid[row + x + 1] as f64;
            lap_sum += lap;
            lap_sq_sum += lap * lap;
            lap_count += 1;
        }
    }

    let lap_mean = lap_sum / lap_count as f64;
    let lap_var = (lap_sq_sum / lap_count as f64 - lap_mean * lap_mean).max(0.0);
    let lap_std = lap_var.sqrt();
    let sharpness_x100 = ((lap_std / (lap_std + 20.0)) * 10000.0)
        .clamp(0.0, 10000.0)
        .round() as i64;

    let quality_score = ((sharpness_x100 as f64 * 0.65) + (exposure_x100 as f64 * 0.35))
        .round()
        .clamp(0.0, 10000.0) as i64;

    (sharpness_x100, exposure_x100, quality_score)
}

#[inline]
fn analyze_luminance(lum: &[u8], width: usize, height: usize) -> PhotoAnalysis {
    let d_hash = compute_dhash(lum, width, height);
    let p_hash = compute_phash(lum, width, height);
    let (sharpness_x100, exposure_x100, quality_score) =
        compute_quality_metrics(lum, width, height);
    PhotoAnalysis {
        d_hash,
        p_hash,
        sharpness_x100,
        exposure_x100,
        quality_score,
    }
}

/// Hashes and scores decoded ARGB_8888 pixels. All fields are zero when the size is empty or
/// `pixels` holds fewer than `width * height` values.
pub fn analyze_argb_pixels(pixels: &[i32], width: usize, height: usize) -> PhotoAnalysis {
    let needed = match width.checked_mul(height) {
        Some(n) if n > 0 && pixels.len() >= n => n,
        _ => {
            return PhotoAnalysis {
                d_hash: 0,
                p_hash: 0,
                sharpness_x100: 0,
                exposure_x100: 0,
                quality_score: 0,
            }
        }
    };

    if needed <= MAX_STACK_PIXELS {
        let mut lum_stack = [0u8; MAX_STACK_PIXELS];
        let lum = &mut lum_stack[..needed];
        argb_to_luminance_into(&pixels[..needed], lum);
        analyze_luminance(lum, width, height)
    } else {
        let lum = argb_to_luminance(&pixels[..needed]);
        analyze_luminance(&lum, width, height)
    }
}

/// BLAKE3 digest of a byte slice.
pub fn blake3_bytes(bytes: &[u8]) -> [u8; 32] {
    *blake3::hash(bytes).as_bytes()
}

#[cfg(test)]
mod tests {
    use super::*;

    fn make_pattern_argb(w: usize, h: usize) -> Vec<i32> {
        let mut pixels = Vec::with_capacity(w * h);
        for y in 0..h {
            for x in 0..w {
                let fx = x as f64 / w.max(1) as f64;
                let fy = y as f64 / h.max(1) as f64;
                let wave = ((fx * std::f64::consts::TAU * 2.5).cos()
                    * (fy * std::f64::consts::TAU * 1.5).sin()
                    + 1.0)
                    * 127.0;
                let v = wave.clamp(0.0, 255.0) as i32;
                pixels.push((0xFF << 24) | (v << 16) | (v << 8) | v);
            }
        }
        pixels
    }

    fn make_checkerboard_argb(w: usize, h: usize, block: usize) -> Vec<i32> {
        let mut pixels = Vec::with_capacity(w * h);
        for y in 0..h {
            for x in 0..w {
                let is_white = ((x / block) + (y / block)) % 2 == 0;
                let v = if is_white { 235 } else { 20 };
                pixels.push((0xFF << 24) | (v << 16) | (v << 8) | v);
            }
        }
        pixels
    }

    fn box_blur_3x3(pixels: &[i32], w: usize, h: usize) -> Vec<i32> {
        let mut out = pixels.to_vec();
        for y in 1..(h - 1) {
            for x in 1..(w - 1) {
                let mut sum = 0i32;
                for dy in -1isize..=1 {
                    for dx in -1isize..=1 {
                        let p = pixels[((y as isize + dy) as usize) * w + (x as isize + dx) as usize];
                        sum += p & 0xff;
                    }
                }
                let avg = sum / 9;
                out[y * w + x] = (0xFF << 24) | (avg << 16) | (avg << 8) | avg;
            }
        }
        out
    }

    #[test]
    fn analyzes_input_larger_than_the_stack_buffer() {
        let wide = make_pattern_argb(200, 100);
        let res = analyze_argb_pixels(&wide, 200, 100);
        assert_ne!(res.d_hash, 0);
        assert_ne!(res.p_hash, 0);
        assert!(res.quality_score > 0);
    }

    #[test]
    fn sharp_image_scores_higher_than_blurred_copy() {
        let sharp = make_checkerboard_argb(64, 64, 4);
        let blurred = box_blur_3x3(&box_blur_3x3(&sharp, 64, 64), 64, 64);

        let a_sharp = analyze_argb_pixels(&sharp, 64, 64);
        let a_blur = analyze_argb_pixels(&blurred, 64, 64);

        assert!(
            a_sharp.sharpness_x100 > a_blur.sharpness_x100,
            "expected sharp ({}) > blur ({})",
            a_sharp.sharpness_x100,
            a_blur.sharpness_x100
        );
        assert!(a_sharp.quality_score > a_blur.quality_score);
    }

    #[test]
    fn blake3_distinguishes_content() {
        assert_eq!(blake3_bytes(b"quetanhtrung-test"), blake3_bytes(b"quetanhtrung-test"));
        assert_ne!(blake3_bytes(b"quetanhtrung-test-1"), blake3_bytes(b"quetanhtrung-test-2"));
    }
}
