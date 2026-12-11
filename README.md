# Quét ảnh trùng

Ứng dụng Android tìm ảnh trùng lặp trong thư viện ảnh và đề xuất dọn dẹp.
Phần phân tích ảnh (perceptual hash, điểm chất lượng, so khớp) chạy trong lõi
Rust qua JNI; toàn bộ giao diện viết bằng Kotlin + Jetpack Compose.

## Tính năng

- Quét thư viện ảnh và gom các ảnh trùng/gần trùng thành từng cụm.
- Mỗi cụm được xếp hạng, giữ lại bản tốt nhất (ưu tiên độ phân giải và điểm chất lượng).
- Chọn nhanh theo cụm, xem trước ảnh, xoá vào thùng rác hoặc xoá vĩnh viễn.
- Lịch sử quét và quét định kỳ trong nền (WorkManager).
- Giao diện sáng/tối, hỗ trợ màn hình ngang và máy tính bảng.

## Cấu trúc

```
app/                          Ứng dụng Android
  src/main/java/vn/edu/quetanhtrung/
    data/                     Truy vấn MediaStore, băm ảnh, gom cụm
    data/db/                  Room: lịch sử quét, nhóm ảnh trùng
    nativebridge/             Cầu JNI sang libphoton_rust.so
    ui/                       ViewModel, component, screen
    worker/                   Worker quét định kỳ
rust-core/                    Lõi xử lý ảnh
  src/hashing.rs              dHash, pHash (DCT), độ nét, phơi sáng, điểm chất lượng
  src/matcher.rs              Lọc ứng viên theo kích thước/burst, gom cụm theo Hamming
  src/lib.rs                  Các hàm JNI
  verify-android.ps1          Kiểm tra symbol JNI và căn lề 16 KB của thư viện đã build
```

Dữ liệu ảnh truyền qua JNI dưới dạng `LongArray` phẳng để tránh tạo object
trong vòng lặp. Nếu thư viện native không nạp được (ví dụ khi chạy unit test
trên JVM), `ImageHashEngine` tự tính hash bằng Kotlin.

## Build

Yêu cầu: JDK 21, Android SDK 37, Android NDK 27.3.13750724.

```powershell
# 1. Build lõi Rust
cd rust-core
$env:ANDROID_NDK_HOME = "$env:LOCALAPPDATA\Android\Sdk\ndk\27.3.13750724"
cargo ndk -t arm64-v8a -t armeabi-v7a -t x86_64 -o ../app/src/main/jniLibs build --release

# 2. Kiểm tra thư viện: symbol JNI + LOAD segment căn 16 KB
.\verify-android.ps1

# 3. Build APK
cd ..
.\gradlew.bat :app:assembleDebug
```

Chỉ sửa phần Kotlin thì có thể bỏ qua bước 1–2 vì `app/src/main/jniLibs` đã có
sẵn thư viện của cả ba ABI.

## Test

```powershell
.\gradlew.bat :app:testDebugUnitTest
```

`DuplicatePhotoMatcherTest` kiểm tra khoảng cách Hamming, lọc ứng viên theo
kích thước và burst 30 giây, gom cụm và thứ tự ưu tiên trong cụm.

## Ghi chú

- `minSdk` 24, `targetSdk` 37.
- Ứng dụng cần quyền đọc ảnh; xoá ảnh trên Android 11+ dùng thùng rác của hệ thống.
- Chuỗi giao diện nằm trong `app/src/main/res/values/strings.xml`.
