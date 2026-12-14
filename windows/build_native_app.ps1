$ErrorActionPreference = "Stop"

$wingetPkgs = "C:\Users\Rodri\AppData\Local\Microsoft\WinGet\Packages"
$gpp = Get-ChildItem -Path $wingetPkgs -Filter "g++.exe" -Recurse -ErrorAction SilentlyContinue | Select-Object -First 1
if (-not $gpp) { throw "No se encontró g++.exe de WinLibs MinGW-w64." }

$mingwBin = $gpp.DirectoryName
$env:PATH = "$mingwBin;$env:PATH"
$gcc     = Join-Path $mingwBin "gcc.exe"
$gppExe  = Join-Path $mingwBin "g++.exe"
$windres = Join-Path $mingwBin "windres.exe"

$nativeRoot  = "C:\Users\Rodri\.gemini\antigravity-ide\scratch\HiFiDACPlayerNative"
$desktopCpp  = "C:\Users\Rodri\.gemini\antigravity-ide\scratch\HiFiDACPlayerDesktop\native"
$androidCpp  = "C:\Users\Rodri\.gemini\antigravity-ide\scratch\HiFiDACPlayer\app\src\main\cpp"

$objDir  = Join-Path $nativeRoot "build_obj"
$distDir = Join-Path $nativeRoot "dist"
$uiDist  = Join-Path $distDir "ui"

New-Item -ItemType Directory -Force -Path $objDir, $distDir, $uiDist | Out-Null

$compatHeader = Join-Path $desktopCpp "include_compat\win_posix_compat.h"

$incFlags = @(
    "-I$nativeRoot\src",
    "-I$nativeRoot\third_party",
    "-I$nativeRoot\third_party\webview2\build\native\include",
    "-I$desktopCpp\include_compat",
    "-I$desktopCpp\src",
    "-I$androidCpp",
    "-I$androidCpp\audio",
    "-I$androidCpp\dsd",
    "-I$androidCpp\third_party",
    "-I$androidCpp\third_party\dstdec"
)

# 1. Decodificador DST Lossless (C11)
$cSources = @(
    "$androidCpp\third_party\dstdec\ccp_calc.c",
    "$androidCpp\third_party\dstdec\dst_ac.c",
    "$androidCpp\third_party\dstdec\dst_data.c",
    "$androidCpp\third_party\dstdec\dst_fram.c",
    "$androidCpp\third_party\dstdec\dst_init.c",
    "$androidCpp\third_party\dstdec\unpack_dst.c"
)

$objs = @()
foreach ($src in $cSources) {
    $name = [IO.Path]::GetFileNameWithoutExtension($src)
    $obj = Join-Path $objDir "$name.o"
    if (-not (Test-Path $obj) -or (Get-Item $src).LastWriteTime -gt (Get-Item $obj).LastWriteTime) {
        Write-Host "CC  $name.c"
        & $gcc -std=c11 -O2 -DNO_SSE2=1 $incFlags -c $src -o $obj
        if ($LASTEXITCODE -ne 0) { throw "Failed compiling $src" }
    }
    $objs += $obj
}

# 2. Motor C++20 completo (DSD/SACD/FLAC/EQ + WASAPI/ASIO + Library + HTTP/UDP Connect + Win32 WebView2)
$cppSources = @(
    "$androidCpp\audio\parametric_eq.cpp",
    "$androidCpp\dsd\dsf_reader.cpp",
    "$androidCpp\dsd\dff_reader.cpp",
    "$androidCpp\dsd\sacd_iso_reader.cpp",
    "$androidCpp\dsd\dop_packer.cpp",
    "$desktopCpp\src\desktop_logging.cpp",
    "$desktopCpp\src\wasapi_output.cpp",
    "$desktopCpp\src\asio_output.cpp",
    "$desktopCpp\src\desktop_audio_engine.cpp",
    "$nativeRoot\src\library_manager.cpp",
    "$nativeRoot\src\autoeq_db.cpp",
    "$nativeRoot\src\discord_rpc.cpp",
    "$nativeRoot\src\lastfm_scrobbler.cpp",
    "$nativeRoot\src\win_smtc.cpp",
    "$nativeRoot\src\app_backend.cpp",
    "$nativeRoot\src\main_win32.cpp"
)

$newestHeader = (Get-ChildItem "$nativeRoot\src\*.h", "$desktopCpp\src\*.h", "$desktopCpp\include_compat\*.h" -ErrorAction SilentlyContinue |
    Sort-Object LastWriteTime -Descending | Select-Object -First 1).LastWriteTime

foreach ($src in $cppSources) {
    $name = [IO.Path]::GetFileNameWithoutExtension($src)
    $obj = Join-Path $objDir "$name.o"
    $srcTime = (Get-Item $src).LastWriteTime
    $needBuild = (-not (Test-Path $obj)) -or ($srcTime -gt (Get-Item $obj).LastWriteTime) -or ($newestHeader -and $newestHeader -gt (Get-Item $obj).LastWriteTime)
    if ($needBuild) {
        Write-Host "CXX $name.cpp"
        & $gppExe -std=c++20 -O2 -D_FILE_OFFSET_BITS=64 -DNO_SSE2=1 -DUNICODE -D_UNICODE `
            -include $compatHeader $incFlags -Wno-unused-parameter -Wno-missing-field-initializers `
            -c $src -o $obj
        if ($LASTEXITCODE -ne 0) { throw "Failed compiling $src" }
    }
    $objs += $obj
}

# 2b. Compilar recurso de ícono de alta resolución (.ico -> .o)
$rcFile = Join-Path $nativeRoot "res\app_icon.rc"
$rcObj  = Join-Path $objDir "app_icon.o"
if ((Test-Path $rcFile) -and (Test-Path $windres)) {
    Write-Host "RC  app_icon.rc"
    & $windres $rcFile -O coff -o $rcObj
    if ($LASTEXITCODE -eq 0) { $objs += $rcObj }
}

# 3. Enlazar ejecutable nativo Windows GUI (-mwindows, 100% autocontenido, cero MinGW DLLs, cero JVM)
$oldExe = Join-Path $distDir "HiFiDACPlayer.exe"
if (Test-Path $oldExe) { Remove-Item $oldExe -Force -ErrorAction SilentlyContinue }
$outExe = Join-Path $distDir "KAIROPlayer.exe"
Write-Host "LD  KAIROPlayer.exe"
& $gppExe -mwindows -municode -o $outExe $objs `
    -static -static-libgcc -static-libstdc++ `
    -lole32 -loleaut32 -luuid -lmfplat -lmfreadwrite -lmfuuid -lpropsys `
    -ladvapi32 -luser32 -lgdi32 -ldwmapi -lshell32 -lws2_32 -liphlpapi -lwinhttp
if ($LASTEXITCODE -ne 0) { throw "Failed linking KAIROPlayer.exe" }

Copy-Item "$nativeRoot\third_party\webview2\build\native\x64\WebView2Loader.dll" "$distDir\WebView2Loader.dll" -Force
if (Test-Path "$nativeRoot\ui") {
    Copy-Item "$nativeRoot\ui\*" $uiDist -Recurse -Force
}
if (Test-Path "$nativeRoot\install_windows.ps1") {
    Copy-Item "$nativeRoot\install_windows.ps1" "$distDir\install_windows.ps1" -Force
}

Write-Host "SUCCESS: $outExe ($((Get-Item $outExe).Length) bytes)"
