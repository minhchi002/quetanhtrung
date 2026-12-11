// Only the JNI functions in this file use unsafe code.
#[forbid(unsafe_code)]
pub mod hashing;
#[forbid(unsafe_code)]
pub mod matcher;

use jni::objects::{JClass, JIntArray, JLongArray, JString, ReleaseMode};
use jni::sys::{jint, jintArray, jlongArray};
use jni::JNIEnv;
use std::panic::{catch_unwind, AssertUnwindSafe};

use crate::hashing::analyze_argb_pixels;
use crate::matcher::{
    cluster_duplicates_mih, decode_candidate_metas, decode_cluster_metas, find_candidates_by_size,
};

/// Runs `f` and returns `fallback` if it panics. A panic must not unwind into the JVM, which
/// would crash the app.
#[inline]
fn run_jni<T>(fallback: T, f: impl FnOnce() -> T) -> T {
    catch_unwind(AssertUnwindSafe(f)).unwrap_or(fallback)
}

/// BLAKE3 digest of the file behind `raw_fd`. The descriptor stays open and its position is not moved.
#[cfg(unix)]
fn blake3_from_fd(raw_fd: i32) -> std::io::Result<String> {
    use std::fs::File;
    use std::mem::ManuallyDrop;
    use std::os::unix::fs::FileExt;
    use std::os::unix::io::FromRawFd;

    if raw_fd < 0 {
        return Err(std::io::Error::new(
            std::io::ErrorKind::InvalidInput,
            "invalid file descriptor",
        ));
    }

    // SAFETY: `raw_fd` is non-negative and owned by the Kotlin `ParcelFileDescriptor`, which closes it.
    // `ManuallyDrop` keeps this `File` from closing it too, and `read_at` leaves the file position alone.
    let file = ManuallyDrop::new(unsafe { File::from_raw_fd(raw_fd) });
    let mut hasher = blake3::Hasher::new();
    let mut buf = [0u8; 64 * 1024];
    let mut offset = 0u64;

    loop {
        let read_bytes = file.read_at(&mut buf, offset)?;
        if read_bytes == 0 {
            break;
        }
        hasher.update(&buf[..read_bytes]);
        offset += read_bytes as u64;
    }

    Ok(hasher.finalize().to_hex().to_string())
}

#[cfg(not(unix))]
fn blake3_from_fd(_raw_fd: i32) -> std::io::Result<String> {
    Err(std::io::Error::new(
        std::io::ErrorKind::Unsupported,
        "raw fd hashing is only supported on Unix/Android targets",
    ))
}

/// JNI: `vn.edu.quetanhtrung.nativebridge.RustPhotoEngine.nativeAnalyzePixels(pixels: IntArray, width: Int, height: Int): LongArray`
/// Returns `[dHash, pHash, sharpnessX100, exposureX100, qualityScore]`, all zero for invalid input.
#[no_mangle]
pub extern "system" fn Java_vn_edu_quetanhtrung_nativebridge_RustPhotoEngine_nativeAnalyzePixels(
    mut env: JNIEnv,
    _class: JClass,
    pixels: JIntArray,
    width: jint,
    height: jint,
) -> jlongArray {
    let result_arr = match env.new_long_array(5) {
        Ok(arr) => arr,
        Err(_) => return std::ptr::null_mut(),
    };

    let w = width.max(0) as usize;
    let h = height.max(0) as usize;
    let needed = match w.checked_mul(h) {
        Some(n) if n > 0 => n,
        _ => {
            let zeros = [0i64; 5];
            let _ = env.set_long_array_region(&result_arr, 0, &zeros);
            return result_arr.into_raw();
        }
    };

    // SAFETY: `pixels` is a live local reference on this thread's `JNIEnv`. The elements are only
    // read, and `NoCopyBack` releases them on drop without writing back to the Java array.
    let elements = match unsafe { env.get_array_elements(&pixels, ReleaseMode::NoCopyBack) } {
        Ok(el) => el,
        Err(_) => return result_arr.into_raw(),
    };

    if elements.len() < needed {
        let zeros = [0i64; 5];
        let _ = env.set_long_array_region(&result_arr, 0, &zeros);
        return result_arr.into_raw();
    }

    let analysis = run_jni(None, || Some(analyze_argb_pixels(&elements[..needed], w, h)));
    drop(elements);

    if let Some(a) = analysis {
        let packed = [
            a.d_hash as i64,
            a.p_hash as i64,
            a.sharpness_x100,
            a.exposure_x100,
            a.quality_score,
        ];
        let _ = env.set_long_array_region(&result_arr, 0, &packed);
    }
    result_arr.into_raw()
}

/// JNI: `vn.edu.quetanhtrung.nativebridge.RustPhotoEngine.nativeBlake3Fd(fd: Int): String`
#[no_mangle]
pub extern "system" fn Java_vn_edu_quetanhtrung_nativebridge_RustPhotoEngine_nativeBlake3Fd<'local>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    fd: jint,
) -> JString<'local> {
    let hex = run_jni(String::new(), || blake3_from_fd(fd).unwrap_or_default());
    env.new_string(hex).unwrap_or_else(|_| JString::default())
}

/// JNI: `vn.edu.quetanhtrung.nativebridge.RustPhotoEngine.nativeFindCandidatesPacked(packed: LongArray, count: Int): IntArray`
/// `packed` holds `count` records of `[size, dateModified, packedDims]`.
#[no_mangle]
pub extern "system" fn Java_vn_edu_quetanhtrung_nativebridge_RustPhotoEngine_nativeFindCandidatesPacked<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    packed: JLongArray<'local>,
    count: jint,
) -> jintArray {
    let n = count.max(0) as usize;
    if n <= 1 {
        return env
            .new_int_array(0)
            .map(|a| a.into_raw())
            .unwrap_or(std::ptr::null_mut());
    }

    // SAFETY: `packed` is a live `JLongArray` on this thread's `JNIEnv`, read-only via `NoCopyBack`.
    let elements = match unsafe { env.get_array_elements(&packed, ReleaseMode::NoCopyBack) } {
        Ok(el) => el,
        Err(_) => return std::ptr::null_mut(),
    };

    let candidates = run_jni(Vec::new(), || {
        let metas = decode_candidate_metas(&elements, n);
        find_candidates_by_size(&metas)
            .into_iter()
            .map(|idx| idx as i32)
            .collect()
    });
    drop(elements);

    let out = match env.new_int_array(candidates.len() as i32) {
        Ok(arr) => arr,
        Err(_) => return std::ptr::null_mut(),
    };
    let _ = env.set_int_array_region(&out, 0, &candidates);
    out.into_raw()
}

/// JNI: `vn.edu.quetanhtrung.nativebridge.RustPhotoEngine.nativeClusterDuplicatesPacked(packed: LongArray, count: Int): IntArray`
/// `packed` holds `count` records of 8 values (see `decode_cluster_metas`). Returns
/// `[groupCount, group0Len, idx0, idx1, ..., group1Len, ...]`.
#[no_mangle]
pub extern "system" fn Java_vn_edu_quetanhtrung_nativebridge_RustPhotoEngine_nativeClusterDuplicatesPacked<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    packed: JLongArray<'local>,
    count: jint,
) -> jintArray {
    let n = count.max(0) as usize;
    if n <= 1 {
        return env
            .new_int_array(0)
            .map(|a| a.into_raw())
            .unwrap_or(std::ptr::null_mut());
    }

    // SAFETY: `packed` is a live `JLongArray` on this thread's `JNIEnv`, read-only via `NoCopyBack`.
    let elements = match unsafe { env.get_array_elements(&packed, ReleaseMode::NoCopyBack) } {
        Ok(el) => el,
        Err(_) => return std::ptr::null_mut(),
    };

    let packed_groups: Vec<i32> = run_jni(Vec::new(), || {
        let metas = decode_cluster_metas(&elements, n);
        let groups = cluster_duplicates_mih(&metas);
        let total_len = 1 + groups.iter().map(|g| 1 + g.len()).sum::<usize>();
        let mut buf = Vec::with_capacity(total_len);
        buf.push(groups.len() as i32);
        for g in groups {
            buf.push(g.len() as i32);
            for idx in g {
                buf.push(idx as i32);
            }
        }
        buf
    });
    drop(elements);

    let out = match env.new_int_array(packed_groups.len() as i32) {
        Ok(arr) => arr,
        Err(_) => return std::ptr::null_mut(),
    };
    let _ = env.set_int_array_region(&out, 0, &packed_groups);
    out.into_raw()
}
