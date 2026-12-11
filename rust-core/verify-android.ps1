# Checks the built libraries in jniLibs: every JNI function declared in lib.rs is exported, and the
# 64-bit libraries use 16 KB aligned LOAD segments.
param(
    [string]$NdkRoot = "",
    [string]$JniLibs = (Join-Path $PSScriptRoot "..\app\src\main\jniLibs"),
    [string]$LibRs = (Join-Path $PSScriptRoot "src\lib.rs")
)

$ErrorActionPreference = "Stop"

if ([string]::IsNullOrWhiteSpace($NdkRoot) -or -not (Test-Path $NdkRoot)) {
    $sdkCandidates = @(
        $env:ANDROID_SDK_ROOT,
        $env:ANDROID_HOME,
        (Join-Path $env:LOCALAPPDATA "Android\Sdk")
    ) | Where-Object { -not [string]::IsNullOrWhiteSpace($_) -and (Test-Path $_) }

    foreach ($sdk in $sdkCandidates) {
        $ndkDir = Join-Path $sdk "ndk"
        if (Test-Path $ndkDir) {
            $preferred = Join-Path $ndkDir "27.3.13750724"
            if (Test-Path $preferred) {
                $NdkRoot = $preferred
                break
            }
            $latest = Get-ChildItem -Path $ndkDir -Directory | Sort-Object Name -Descending | Select-Object -First 1
            if ($latest) {
                $NdkRoot = $latest.FullName
                break
            }
        }
    }
}

if ([string]::IsNullOrWhiteSpace($NdkRoot) -or -not (Test-Path $NdkRoot)) {
    throw "Android NDK not found. Pass -NdkRoot <path> or install Android NDK via SDK Manager."
}
$bin = Join-Path $NdkRoot "toolchains\llvm\prebuilt\windows-x86_64\bin"
$nm = Join-Path $bin "llvm-nm.exe"
$readelf = Join-Path $bin "llvm-readelf.exe"

$expectedSymbols = Select-String -Path $LibRs -Pattern 'extern "system" fn (Java_[A-Za-z0-9_]+)' -AllMatches |
    ForEach-Object { $_.Matches } |
    ForEach-Object { $_.Groups[1].Value }

if (-not $expectedSymbols) {
    throw "No JNI symbols found in $LibRs"
}

foreach ($abi in @("arm64-v8a", "armeabi-v7a", "x86_64")) {
    $so = Join-Path $JniLibs "$abi\libquetanhtrung_core.so"
    if (-not (Test-Path $so)) {
        throw "Missing native library: $so"
    }

    $exported = & $nm -D --defined-only $so
    foreach ($sym in $expectedSymbols) {
        if (-not ($exported | Select-String -SimpleMatch $sym)) {
            throw "[$abi] Missing exported JNI symbol: $sym"
        }
    }

    if ($abi -eq "arm64-v8a" -or $abi -eq "x86_64") {
        $segments = & $readelf -l $so | Where-Object { $_ -match "^\s*LOAD\s" }
        foreach ($seg in $segments) {
            $alignHex = ($seg.Trim() -split "\s+")[-1]
            $align = [Convert]::ToUInt64($alignHex.Replace("0x", ""), 16)
            if ($align -lt 0x4000) {
                throw "[$abi] LOAD segment not 16 KB aligned ($alignHex): $seg"
            }
        }
    }

    Write-Host "[OK] $abi : $($expectedSymbols.Count) JNI symbols verified"
}
