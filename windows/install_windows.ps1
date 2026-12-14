# ═══════════════════════════════════════════════════════════════════════
# install_windows.ps1 — Acceso directo Menú Inicio + Asociación de archivos
#                       Hi-Fi (.flac, .dsf, .dff, .iso, .cue) sin UAC Admin
# ═══════════════════════════════════════════════════════════════════════
$ErrorActionPreference = "Stop"

$exePath = Join-Path $PSScriptRoot "KAIROPlayer.exe"
if (-not (Test-Path $exePath)) {
    $exePath = "C:\Users\Rodri\.gemini\antigravity-ide\scratch\HiFiDACPlayerNative\dist\KAIROPlayer.exe"
}
if (-not (Test-Path $exePath)) { throw "No se encontró KAIROPlayer.exe" }
$exeDir = Split-Path $exePath

# 1. Acceso directo en Menú Inicio y Escritorio
$wshell = New-Object -ComObject WScript.Shell
$startMenu = Join-Path $env:APPDATA "Microsoft\Windows\Start Menu\Programs\KAIRO Player.lnk"
$desktop   = Join-Path ([Environment]::GetFolderPath("Desktop")) "KAIRO Player.lnk"

foreach ($lnkPath in @($startMenu, $desktop)) {
    $sc = $wshell.CreateShortcut($lnkPath)
    $sc.TargetPath = $exePath
    $sc.WorkingDirectory = $exeDir
    $sc.IconLocation = "$exePath,0"
    $sc.Description = "KAIRO Player — Bit-Perfect PCM & Native DSD"
    $sc.Save()
}

# 2. Asociación de archivos Hi-Fi por usuario (HKCU, no requiere permisos Admin)
$progId = "KAIROPlayer.AudioFile"
New-Item -Path "HKCU:\Software\Classes\$progId" -Force | Out-Null
Set-ItemProperty -Path "HKCU:\Software\Classes\$progId" -Name "(default)" -Value "Hi-Fi Audio File (KAIRO Player)"
New-Item -Path "HKCU:\Software\Classes\$progId\DefaultIcon" -Force | Out-Null
Set-ItemProperty -Path "HKCU:\Software\Classes\$progId\DefaultIcon" -Name "(default)" -Value "`"$exePath`",0"
New-Item -Path "HKCU:\Software\Classes\$progId\shell\open\command" -Force | Out-Null
Set-ItemProperty -Path "HKCU:\Software\Classes\$progId\shell\open\command" -Name "(default)" -Value "`"$exePath`" `"%1`""

foreach ($ext in @(".flac", ".dsf", ".dff", ".cue", ".wav")) {
    New-Item -Path "HKCU:\Software\Classes\$ext\OpenWithProgids" -Force | Out-Null
    New-ItemProperty -Path "HKCU:\Software\Classes\$ext\OpenWithProgids" -Name $progId -PropertyType String -Value "" -Force | Out-Null
}

Write-Host "OK: KAIRO Player instalado en Menú Inicio, Escritorio y menú 'Abrir con' (.flac, .dsf, .dff, .cue, .wav)."
