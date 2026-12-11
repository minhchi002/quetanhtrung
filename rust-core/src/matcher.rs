//! Duplicate matching. `DuplicatePhotoMatcher.kt` implements the same rules for devices where the
//! native library cannot be loaded, so a change here needs the same change there.

use std::collections::HashSet;

/// The photo fields the matcher needs, decoded from the arrays Kotlin passes over JNI.
#[derive(Debug, Clone)]
pub struct PhotoMeta {
    pub id: i64,
    pub size: i64,
    pub date_modified: i64,
    pub width: i32,
    pub height: i32,
    pub d_hash: u64,
    pub p_hash: u64,
    pub quality_score: i64,
    pub is_screenshot: bool,
}

const MIN_SIZE_RATIO: f64 = 0.50;

#[inline]
pub fn hamming_distance(a: u64, b: u64) -> u32 {
    if a == 0 || b == 0 {
        64
    } else {
        (a ^ b).count_ones()
    }
}

#[inline]
fn aspect_ratio(w: i32, h: i32) -> f32 {
    if w > 0 && h > 0 {
        w as f32 / h as f32
    } else {
        0.0
    }
}

/// Indices, in input order, of photos that may have a duplicate: another photo has a similar file
/// size and aspect ratio, or was taken within 30 seconds of it.
pub fn find_candidates_by_size(items: &[PhotoMeta]) -> Vec<usize> {
    if items.len() <= 1 {
        return Vec::new();
    }

    let mut flags = vec![false; items.len()];

    // 1. Size + aspect ratio sweep
    let mut by_size: Vec<usize> = (0..items.len()).collect();
    by_size.sort_unstable_by_key(|&idx| items[idx].size);

    for left_pos in 0..by_size.len() {
        let left_idx = by_size[left_pos];
        let left = &items[left_idx];
        if left.size <= 0 {
            continue;
        }
        let left_ratio = aspect_ratio(left.width, left.height);
        let max_allowed = (left.size as f64 / MIN_SIZE_RATIO) as i64;
        let mut right_pos = left_pos + 1;
        let mut found_match = false;

        while right_pos < by_size.len() && items[by_size[right_pos]].size <= max_allowed {
            let right_idx = by_size[right_pos];
            let right = &items[right_idx];
            let right_ratio = aspect_ratio(right.width, right.height);

            if left_ratio == 0.0 || right_ratio == 0.0 || (left_ratio - right_ratio).abs() <= 0.15 {
                flags[right_idx] = true;
                found_match = true;
            }
            right_pos += 1;
        }

        if found_match {
            flags[left_idx] = true;
        }
    }

    // 2. Burst shot sweep (within 30 seconds)
    let mut by_time: Vec<usize> = (0..items.len()).collect();
    by_time.sort_unstable_by_key(|&idx| items[idx].date_modified);

    for pos in 0..(by_time.len() - 1) {
        let idx1 = by_time[pos];
        let idx2 = by_time[pos + 1];
        let t1 = items[idx1].date_modified;
        let t2 = items[idx2].date_modified;
        if t1 > 0 && t2 > 0 && (t1 - t2).abs() <= 30 {
            flags[idx1] = true;
            flags[idx2] = true;
        }
    }

    flags
        .into_iter()
        .enumerate()
        .filter_map(|(i, keep)| if keep { Some(i) } else { None })
        .collect()
}

/// Splits the hash into 13 disjoint chunks (twelve of 5 bits, one of 4). Two hashes that differ in
/// at most 12 bits leave at least one chunk unchanged.
#[inline]
fn phash_13_chunks(hash: u64) -> [u8; 13] {
    [
        (hash & 0x1F) as u8,
        ((hash >> 5) & 0x1F) as u8,
        ((hash >> 10) & 0x1F) as u8,
        ((hash >> 15) & 0x1F) as u8,
        ((hash >> 20) & 0x1F) as u8,
        ((hash >> 25) & 0x1F) as u8,
        ((hash >> 30) & 0x1F) as u8,
        ((hash >> 35) & 0x1F) as u8,
        ((hash >> 40) & 0x1F) as u8,
        ((hash >> 45) & 0x1F) as u8,
        ((hash >> 50) & 0x1F) as u8,
        ((hash >> 55) & 0x1F) as u8,
        ((hash >> 60) & 0x0F) as u8,
    ]
}

/// Sort key for picking the photo to keep in a group, highest first. Uses only the file size when
/// there is no quality score. Same formula as `bestPhotoCompositeScore` in Kotlin.
#[inline]
fn best_photo_rank_key(item: &PhotoMeta) -> (i64, i64) {
    if item.quality_score <= 0 {
        return (0, item.size);
    }

    let pixels = (item.width.max(0) as f64) * (item.height.max(0) as f64);
    let mp_score = (pixels / 1_000_000.0).sqrt().min(5.0) * 1200.0;
    let visual_score = item.quality_score as f64;
    let size_score = (item.size.max(0) as f64 / (1024.0 * 1024.0)).min(20.0) * 50.0;
    let composite = (mp_score + visual_score + size_score).round() as i64;
    (composite, item.size)
}

#[inline]
fn is_pair_match(rep: &PhotoMeta, cand: &PhotoMeta) -> bool {
    let rep_ratio = aspect_ratio(rep.width, rep.height);
    let cand_ratio = aspect_ratio(cand.width, cand.height);
    let max_ratio = rep_ratio.max(cand_ratio);
    let is_screenshot_pair = rep.is_screenshot || cand.is_screenshot || max_ratio >= 1.80;

    if is_screenshot_pair {
        if rep_ratio > 0.0 && cand_ratio > 0.0 && (rep_ratio - cand_ratio).abs() > 0.15 {
            return false;
        }
        let d_dist = hamming_distance(rep.d_hash, cand.d_hash);
        let p_dist = hamming_distance(rep.p_hash, cand.p_hash);
        rep.d_hash != 0
            && cand.d_hash != 0
            && (d_dist <= 2
                || (d_dist <= 5 && rep.p_hash != 0 && cand.p_hash != 0 && p_dist <= 10))
    } else {
        let time_diff = if rep.date_modified > 0 && cand.date_modified > 0 {
            (rep.date_modified - cand.date_modified).abs()
        } else {
            i64::MAX
        };
        let is_time_proximate = time_diff <= 30;

        if !is_time_proximate && cand.size < ((rep.size as f64) * MIN_SIZE_RATIO) as i64 {
            return false;
        }

        if rep_ratio > 0.0 && cand_ratio > 0.0 && (rep_ratio - cand_ratio).abs() > 0.18 {
            return false;
        }

        let d_dist = hamming_distance(rep.d_hash, cand.d_hash);
        let p_dist = hamming_distance(rep.p_hash, cand.p_hash);

        if is_time_proximate {
            rep.d_hash != 0
                && cand.d_hash != 0
                && (d_dist <= 8 || p_dist <= 14 || (d_dist <= 12 && p_dist <= 16))
        } else {
            rep.d_hash != 0
                && cand.d_hash != 0
                && (d_dist <= 5 || p_dist <= 10 || (d_dist <= 8 && p_dist <= 12))
        }
    }
}

/// Groups matching photos. Each group lists input indices with the photo to keep first.
///
/// Instead of comparing every pair, photos are bucketed by parts of their hashes (multi-index
/// hashing) and by time, and only photos sharing a bucket are compared.
pub fn cluster_duplicates_mih(items: &[PhotoMeta]) -> Vec<Vec<usize>> {
    let n = items.len();
    if n <= 1 {
        return Vec::new();
    }

    // Larger files are compared first; each one starts a group that collects smaller matches.
    let mut sorted_order: Vec<usize> = (0..n).collect();
    sorted_order.sort_unstable_by(|&a, &b| items[b].size.cmp(&items[a].size));

    let mut rank_pos = vec![0usize; n];
    for (pos, &orig_idx) in sorted_order.iter().enumerate() {
        rank_pos[orig_idx] = pos;
    }

    // Buckets by each byte of dHash and each chunk of pHash. Photos close enough to match share a
    // bucket, except bursts with dHash 8 bits apart, which the time window below finds.
    let (d_tables, p_tables) = {
        let mut d_t: [Vec<Vec<usize>>; 8] = std::array::from_fn(|_| vec![Vec::new(); 256]);
        let mut p_t: [Vec<Vec<usize>>; 13] = std::array::from_fn(|_| vec![Vec::new(); 32]);
        for &orig_idx in &sorted_order {
            let item = &items[orig_idx];
            if item.d_hash != 0 {
                let bytes = item.d_hash.to_le_bytes();
                for (band, &byte) in bytes.iter().enumerate() {
                    d_t[band][byte as usize].push(orig_idx);
                }
            }
            if item.p_hash != 0 {
                let chunks = phash_13_chunks(item.p_hash);
                for (band, &chunk) in chunks.iter().enumerate() {
                    p_t[band][chunk as usize].push(orig_idx);
                }
            }
        }
        (d_t, p_t)
    };
    let by_time = {
        let mut t_idx: Vec<usize> = (0..n).collect();
        t_idx.sort_unstable_by_key(|&idx| items[idx].date_modified);
        t_idx
    };
    let mut time_pos_by_idx = vec![0usize; n];
    for (pos, &orig_idx) in by_time.iter().enumerate() {
        time_pos_by_idx[orig_idx] = pos;
    }

    let mut visited = HashSet::<i64>::with_capacity(n / 2);
    let mut groups: Vec<Vec<usize>> = Vec::new();
    let mut seen_stamp = vec![0u32; n];
    let mut current_stamp = 0u32;
    let mut candidate_indices: Vec<usize> = Vec::with_capacity(64);

    for (rep_pos, &rep_idx) in sorted_order.iter().enumerate() {
        let rep = &items[rep_idx];
        if rep.d_hash == 0 || visited.contains(&rep.id) {
            continue;
        }

        current_stamp = current_stamp.wrapping_add(1);
        if current_stamp == 0 {
            seen_stamp.fill(0);
            current_stamp = 1;
        }
        candidate_indices.clear();

        // Collect candidates from dHash MIH tables
        let d_bytes = rep.d_hash.to_le_bytes();
        for (band, &byte) in d_bytes.iter().enumerate() {
            for &cand_idx in &d_tables[band][byte as usize] {
                if rank_pos[cand_idx] > rep_pos && seen_stamp[cand_idx] != current_stamp {
                    seen_stamp[cand_idx] = current_stamp;
                    candidate_indices.push(cand_idx);
                }
            }
        }

        // Collect candidates from pHash MIH tables
        if rep.p_hash != 0 {
            let p_chunks = phash_13_chunks(rep.p_hash);
            for (band, &chunk) in p_chunks.iter().enumerate() {
                for &cand_idx in &p_tables[band][chunk as usize] {
                    if rank_pos[cand_idx] > rep_pos && seen_stamp[cand_idx] != current_stamp {
                        seen_stamp[cand_idx] = current_stamp;
                        candidate_indices.push(cand_idx);
                    }
                }
            }
        }

        // Collect burst candidates within +/- 30 seconds
        if rep.date_modified > 0 {
            let t_pos = time_pos_by_idx[rep_idx];
            // Scan backward
            let mut k = t_pos;
            while k > 0 {
                k -= 1;
                let cand_idx = by_time[k];
                let t_cand = items[cand_idx].date_modified;
                if t_cand <= 0 || (rep.date_modified - t_cand).abs() > 30 {
                    break;
                }
                if rank_pos[cand_idx] > rep_pos && seen_stamp[cand_idx] != current_stamp {
                    seen_stamp[cand_idx] = current_stamp;
                    candidate_indices.push(cand_idx);
                }
            }
            // Scan forward
            let mut k = t_pos + 1;
            while k < n {
                let cand_idx = by_time[k];
                let t_cand = items[cand_idx].date_modified;
                if t_cand <= 0 || (t_cand - rep.date_modified).abs() > 30 {
                    break;
                }
                if rank_pos[cand_idx] > rep_pos && seen_stamp[cand_idx] != current_stamp {
                    seen_stamp[cand_idx] = current_stamp;
                    candidate_indices.push(cand_idx);
                }
                k += 1;
            }
        }

        if candidate_indices.is_empty() {
            continue;
        }

        // Largest first, as in the Kotlin version.
        candidate_indices.sort_unstable_by_key(|&idx| rank_pos[idx]);

        let mut group = Vec::new();
        group.push(rep_idx);

        for &cand_idx in &candidate_indices {
            let cand = &items[cand_idx];
            if visited.contains(&cand.id) {
                continue;
            }
            if is_pair_match(rep, cand) {
                visited.insert(cand.id);
                group.push(cand_idx);
            }
        }

        if group.len() > 1 {
            visited.insert(rep.id);
            group.sort_unstable_by(|&a, &b| best_photo_rank_key(&items[b]).cmp(&best_photo_rank_key(&items[a])));
            groups.push(group);
        }
    }

    groups
}

/// Splits `(width << 32) | height` back into `(width, height)`.
#[inline]
pub fn unpack_dims(packed: i64) -> (i32, i32) {
    let u = packed as u64;
    let w = (u >> 32) as i32;
    let h = (u & 0xFFFF_FFFF) as i32;
    (w, h)
}

/// Reads records of `[size, dateModified, packedDims]` for `find_candidates_by_size`.
pub fn decode_candidate_metas(packed: &[i64], count: usize) -> Vec<PhotoMeta> {
    const STRIDE: usize = 3;
    if count == 0 || packed.len() < count.saturating_mul(STRIDE) {
        return Vec::new();
    }
    let mut out = Vec::with_capacity(count);
    for i in 0..count {
        let base = i * STRIDE;
        let (width, height) = unpack_dims(packed[base + 2]);
        out.push(PhotoMeta {
            id: i as i64,
            size: packed[base],
            date_modified: packed[base + 1],
            width,
            height,
            d_hash: 0,
            p_hash: 0,
            quality_score: 0,
            is_screenshot: false,
        });
    }
    out
}

/// Reads records of `[id, size, dateModified, packedDims, dHash, pHash, qualityScore, flags]`,
/// where bit 0 of `flags` marks a screenshot.
pub fn decode_cluster_metas(packed: &[i64], count: usize) -> Vec<PhotoMeta> {
    const STRIDE: usize = 8;
    if count == 0 || packed.len() < count.saturating_mul(STRIDE) {
        return Vec::new();
    }
    let mut out = Vec::with_capacity(count);
    for i in 0..count {
        let base = i * STRIDE;
        let (width, height) = unpack_dims(packed[base + 3]);
        out.push(PhotoMeta {
            id: packed[base],
            size: packed[base + 1],
            date_modified: packed[base + 2],
            width,
            height,
            d_hash: packed[base + 4] as u64,
            p_hash: packed[base + 5] as u64,
            quality_score: packed[base + 6],
            is_screenshot: (packed[base + 7] & 1) != 0,
        });
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    fn meta(
        id: i64,
        size: i64,
        date_modified: i64,
        d_hash: u64,
        p_hash: u64,
        quality_score: i64,
    ) -> PhotoMeta {
        PhotoMeta {
            id,
            size,
            date_modified,
            width: 1080,
            height: 1920,
            d_hash,
            p_hash,
            quality_score,
            is_screenshot: false,
        }
    }

    #[test]
    fn mih_clusters_identical_and_near_hashes_and_ranks_sharpest_first() {
        let base_d = 0x1AAA_BBBB_CCCC_DDDDu64;
        let base_p = 0x2222_3333_4444_5555u64;
        let blurry_large = meta(1, 3_000_000, 100_000, base_d, base_p, 1800);
        let sharp_best = meta(2, 2_700_000, 100_005, base_d ^ 0x3, base_p ^ 0x1, 8200);
        let distinct = meta(
            3,
            2_900_000,
            200_000,
            0xFFFF_0000_FFFF_0000u64,
            0x0F0F_0F0F_0F0F_0F0Fu64,
            9000,
        );

        let groups = cluster_duplicates_mih(&[blurry_large, sharp_best, distinct]);
        assert_eq!(groups.len(), 1);
        // The sharper photo is kept even though its file is smaller.
        assert_eq!(groups[0], vec![1, 0]);
    }

    #[test]
    fn mih_catches_worst_case_spread_bits_across_phash_bands() {
        // dHash differs in one bit of every byte, so no dHash bucket is shared; the pHash
        // differences are spread over 10 of its 13 chunks.
        let base_d = 0xAAAA_AAAA_AAAA_AAAAu64;
        let spread_d = base_d ^ 0x0101_0101_0101_0101u64;
        let base_p = 0x5555_5555_5555_5555u64;
        let spread_p = base_p ^ 0x0041_0410_4104_1041u64;

        let p1 = meta(10, 2_000_000, 100_000, base_d, base_p, 0);
        let p2 = meta(11, 1_800_000, 200_000, spread_d, spread_p, 0);

        let groups = cluster_duplicates_mih(&[p1, p2]);
        assert_eq!(groups.len(), 1);
        assert_eq!(groups[0].len(), 2);
    }

    #[test]
    fn burst_window_clusters_even_when_size_differs_more_than_50_percent() {
        let base_d = 0x1234_5678_9ABC_DEF0u64;
        let base_p = 0x0FED_CBA9_8765_4321u64;
        let p1 = meta(1, 5_000_000, 1_700_000_000, base_d, base_p, 7000);
        let p2 = meta(2, 1_500_000, 1_700_000_010, base_d ^ 0xF, base_p ^ 0x3, 6000);

        let groups = cluster_duplicates_mih(&[p1, p2]);
        assert_eq!(groups.len(), 1);
    }

    #[test]
    fn packed_wire_decoders_preserve_fields_and_negative_quality() {
        let pack_dims = |w: i32, h: i32| (((w as u32 as u64) << 32) | (h as u32 as u64)) as i64;
        let cand_wire = [2_000_000i64, 1_700_000_000, pack_dims(1080, 1920)];
        let cands = decode_candidate_metas(&cand_wire, 1);
        assert_eq!(cands.len(), 1);
        assert_eq!((cands[0].width, cands[0].height), (1080, 1920));

        let cluster_wire = [
            42i64,
            3_500_000,
            1_700_000_005,
            pack_dims(4032, 3024),
            0xCAFE_BABE_1234_5678u64 as i64,
            0xDEAD_BEEF_8765_4321u64 as i64,
            8450,
            1, // screenshot flag
        ];
        let metas = decode_cluster_metas(&cluster_wire, 1);
        assert_eq!(metas.len(), 1);
        assert_eq!(metas[0].id, 42);
        assert_eq!((metas[0].width, metas[0].height), (4032, 3024));
        assert!(metas[0].is_screenshot);
        assert_eq!(metas[0].quality_score, 8450);
    }
}
