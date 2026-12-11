<div align="center">

  <img src="app/src/main/ic_launcher-playstore.png" width="110" alt="Quét ảnh trùng" />

  <h1>Quét ảnh trùng</h1>

  <p><b>Tìm và dọn dẹp ảnh trùng lặp trong thư viện ảnh Android</b></p>

  <p>Phân tích ảnh chạy trong lõi Rust qua JNI · Giao diện Jetpack Compose · 100 % offline</p>

  <p>
    <a href="https://kotlinlang.org"><img src="https://img.shields.io/badge/Kotlin-2.5-7F52FF?logo=kotlin&amp;logoColor=white" alt="Kotlin"></a>
    <a href="https://developer.android.com/jetpack/compose"><img src="https://img.shields.io/badge/Jetpack%20Compose-BOM%202026.12-4285F4?logo=jetpackcompose&amp;logoColor=white" alt="Jetpack Compose"></a>
    <a href="https://www.rust-lang.org"><img src="https://img.shields.io/badge/Rust-1.8x-000000?logo=rust&amp;logoColor=white" alt="Rust"></a>
    <a href="https://developer.android.com"><img src="https://img.shields.io/badge/Android-24%20%E2%86%92%2037-3DDC84?logo=android&amp;logoColor=white" alt="Android 24 to 37"></a>
    <a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-blue.svg" alt="License MIT"></a>
  </p>

</div>

---

## Ảnh chụp màn hình

<div align="center">

  <table>
    <tr>
      <td align="center"><img src="docs/screenshots/01-dashboard.png" width="200" alt="Màn hình chính" /><br /><sub><b>Màn hình chính</b></sub></td>
      <td align="center"><img src="docs/screenshots/02-scanning.png" width="200" alt="Đang quét" /><br /><sub><b>Đang quét</b></sub></td>
      <td align="center"><img src="docs/screenshots/03-result.png" width="200" alt="Kết quả phân tích" /><br /><sub><b>Kết quả phân tích</b></sub></td>
    </tr>
    <tr>
      <td align="center"><img src="docs/screenshots/04-cleanup-suggestions.png" width="200" alt="Đề xuất dọn dẹp" /><br /><sub><b>Đề xuất dọn dẹp</b></sub></td>
      <td align="center"><img src="docs/screenshots/05-scan-history.png" width="200" alt="Lịch sử quét" /><br /><sub><b>Lịch sử quét</b></sub></td>
      <td align="center"><img src="docs/screenshots/06-dashboard-dark.png" width="200" alt="Chế độ tối" /><br /><sub><b>Chế độ tối</b></sub></td>
    </tr>
  </table>

</div>

## Giới thiệu

Ứng dụng quét thư viện ảnh của máy, gom các ảnh **trùng hoặc gần trùng** thành
từng cụm, xếp hạng để giữ lại bản đẹp nhất rồi đề xuất dọn dẹp. Không upload
ảnh lên máy chủ, không cần mạng.

Ảnh được so sánh bằng **perceptual hash** (dHash 64 bit + pHash 64 bit) chứ
không phải so sánh từng byte, nên vẫn nhận ra ảnh trùng dù đã bị nén lại, đổi
kích thước hay đổi định dạng. Phần tính toán nặng nằm trong thư viện Rust
(`libquetanhtrung_core.so`) gọi qua JNI để đạt tốc độ xử lý hàng nghìn ảnh.

## Tính năng

| | Tính năng | Mô tả |
|---|---|---|
| 🔍 | **Quét thư viện ảnh** | Đọc MediaStore, lọc ứng viên theo kích thước và thời điểm chụp trước khi băm |
| 🧬 | **So khớp gần trùng** | dHash + pHash, khoảng cách Hamming, tự động gom cụm |
| 🏆 | **Chọn bản tốt nhất** | Ưu tiên độ phân giải, độ nét và độ phơi sáng; ảnh chụp màn hình bị xếp sau |
| 🧹 | **Dọn dẹp an toàn** | Chọn theo cụm / chọn tất cả, xem trước ảnh, xoá vào thùng rác hoặc xoá vĩnh viễn |
| 🕘 | **Lịch sử quét** | Lưu bằng Room, mở lại danh sách ảnh trùng của lần quét gần nhất |
| ⏰ | **Quét định kỳ** | WorkManager chạy nền khi máy đang sạc, gửi thông báo gợi ý dọn dẹp |
| 🌗 | **Giao diện** | Sáng/tối, tự co giãn cho màn hình ngang và máy tính bảng |

## Cách hoạt động

```
 MediaStore ──► PhotoRepository ──► CandidateHasher ──► ImageHashEngine
 (ảnh trong máy)   (truy vấn)         (lọc ứng viên)      (JNI)
                                                             │
                                    ┌────────────────────────┘
                                    ▼
                        ┌────────────────────────────┐
                        │ libquetanhtrung_core.so    │
                        │  dHash · pHash (DCT)       │
                        │  sharpness · exposure      │
                        │  quality score             │
                        └─────────────┬──────────────┘
                                      ▼
                        DuplicatePhotoMatcher ──► Room (lịch sử)
                        (Hamming + gom cụm)  ──► MainViewModel ──► Compose UI
```

**Ba bước xử lý**

1. **Lọc thô** — chỉ những ảnh có kích thước và tỉ lệ gần nhau, hoặc chụp
   trong vòng 30 giây (burst), mới được đem đi băm. Nhờ vậy số ảnh phải giải mã
   giảm mạnh trên thư viện lớn.
2. **Băm ảnh** — ảnh được giải mã ở cạnh ngắn ~64 px, tính dHash, pHash (DCT
   32×32 giữ 8×8 tần số thấp), độ nét và độ phơi sáng. Các giá trị trả về
   trong **một `LongArray` phẳng** thay vì tạo object cho từng ảnh.
3. **Gom cụm** — hai ảnh được coi là trùng khi khoảng cách Hamming của hash
   dưới ngưỡng; mỗi cụm được sắp xếp để bản chất lượng cao nhất đứng đầu.

## Công nghệ

| Thành phần | Lựa chọn | Vai trò |
|---|---|---|
| Ngôn ngữ | Kotlin 2.5 | Toàn bộ tầng ứng dụng |
| Giao diện | Jetpack Compose + Material 3 | Khai báo UI, theme sáng/tối tự viết |
| Xử lý ảnh | Rust (`blake3`, `jni`) | Băm ảnh, chấm điểm, gom cụm |
| Cầu nối | JNI (`libquetanhtrung_core.so`) | Kotlin ↔ Rust, dữ liệu dạng mảng phẳng |
| Lưu trữ | Room (KSP) | Lịch sử quét, nhóm ảnh trùng |
| Nền | WorkManager | Quét định kỳ khi đang sạc |
| Ảnh | Coil | Hiển thị thumbnail, cache bộ nhớ |
| Test | JUnit 4 + Robolectric | Chạy unit test không cần thiết bị |

## Cấu trúc thư mục

```
quetanhtrung/
├── app/src/main/java/vn/edu/quetanhtrung/
│   ├── MainActivity.kt            Điều hướng màn hình, quyền, xoá ảnh
│   ├── MediaPermissions.kt        Xin quyền đọc ảnh theo từng phiên bản Android
│   ├── data/
│   │   ├── PhotoRepository.kt     Truy vấn MediaStore
│   │   ├── CandidateHasher.kt     Chọn ứng viên, gọi engine, giới hạn song song
│   │   ├── ImageHashEngine.kt     Giải mã ảnh + gọi Rust (có fallback Kotlin)
│   │   ├── DuplicatePhotoMatcher.kt  Hamming, gom cụm, xếp hạng
│   │   └── db/                    Room: entity, DAO, lưu lịch sử
│   ├── nativebridge/
│   │   └── RustPhotoEngine.kt     Khai báo external fun, đóng gói mảng LongArray
│   ├── ui/
│   │   ├── MainViewModel.kt       Trạng thái màn hình, luồng quét, ghi DB
│   │   ├── components/            Button, Card, Dialog, TopBar dùng chung
│   │   ├── screens/               Dashboard · Scanning · Result · Cleanup · History
│   │   └── theme/                 Màu, typography, theme sáng/tối
│   └── worker/PeriodicScanWorker.kt
├── app/src/main/jniLibs/          libquetanhtrung_core.so cho 3 ABI
├── app/src/test/                  Unit test
└── rust-core/
    ├── src/hashing.rs             dHash, pHash, độ nét, phơi sáng, điểm chất lượng
    ├── src/matcher.rs             Lọc ứng viên, gom cụm
    ├── src/lib.rs                 Các hàm JNI
    └── verify-android.ps1         Kiểm tra symbol JNI + căn lề 16 KB
```

## Build & chạy

**Yêu cầu:** JDK 21 · Android SDK 37 · Android NDK 27.3.13750724 · Rust + cargo-ndk

```bash
# 1. Build lõi Rust cho cả ba ABI (bỏ qua được nếu chỉ sửa Kotlin,
#    vì app/src/main/jniLibs đã có sẵn thư viện)
cd rust-core
export ANDROID_NDK_HOME="$HOME/Android/Sdk/ndk/27.3.13750724"
cargo ndk -t arm64-v8a -t armeabi-v7a -t x86_64 \
      -o ../app/src/main/jniLibs build --release

# 2. Kiểm tra thư viện vừa build: symbol JNI và LOAD segment căn 16 KB
pwsh ./verify-android.ps1

# 3. Build APK debug
cd ..
./gradlew :app:assembleDebug
```

APK nằm ở `app/build/outputs/apk/debug/app-debug.apk`. Cài lên máy:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Test

```bash
./gradlew :app:testDebugUnitTest
```

`DuplicatePhotoMatcherTest` kiểm tra khoảng cách Hamming, lọc ứng viên theo
kích thước và burst 30 giây, gom cụm, và thứ tự ưu tiên trong cụm (ảnh full-res
phải đứng trước thumbnail dù thumbnail có điểm chất lượng nhỉnh hơn).

## Ghi chú kỹ thuật

- **Không tạo object trong vòng lặp nóng.** Danh sách ảnh được đóng gói thành
  `LongArray` (mỗi ảnh 3 hoặc 8 giá trị) rồi truyền một lần sang Rust.
- **Panic không được làm sập app.** Mọi hàm JNI bọc trong `catch_unwind` và trả
  về giá trị rỗng; module thuần Rust được đánh dấu `#[forbid(unsafe_code)]`.
- **Căn lề 16 KB.** Thư viện 64-bit build với `-Wl,-z,max-page-size=16384` theo
  yêu cầu của Android 15+ trên thiết bị page size 16 KB, và được kiểm tra tự
  động bằng `verify-android.ps1`.
- **Fallback Kotlin.** Khi thư viện native không nạp được (ví dụ unit test trên
  JVM), `ImageHashEngine` tự tính dHash/pHash bằng Kotlin, chỉ mất điểm chất lượng.
- **Xoá ảnh đúng chuẩn.** Android 11+ dùng `MediaStore.createDeleteRequest` (hộp
  thoại hệ thống, có thùng rác); Android 10 dùng `RecoverableSecurityException`
  rồi xoá lại sau khi người dùng đồng ý.
- **R8.** Quy tắc giữ class cầu nối JNI nằm trong `app/src/main/keepRules/rules.keep`.

## Giấy phép

Phát hành theo giấy phép [MIT](LICENSE).

