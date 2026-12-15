param(
    [ValidateSet("Debug", "Release")]
    [string]$Configuration = "Release"
)

$ErrorActionPreference = "Stop"
$XboxRoot = Split-Path -Parent $MyInvocation.MyCommand.Path
$ProjDir = Join-Path $XboxRoot "KAIROPlayer.Xbox"
$SlnPath = Join-Path $XboxRoot "KAIROPlayer.Xbox.sln"
$PfxPath = Join-Path $ProjDir "KAIROPlayer.Xbox_TemporaryKey.pfx"
$CerPath = Join-Path $ProjDir "KAIROPlayer.Xbox_DevCert.cer"

$vswhere = "${env:ProgramFiles(x86)}\Microsoft Visual Studio\Installer\vswhere.exe"
$msbuild = $null
if (Test-Path $vswhere) {
    $vsPath = & $vswhere -latest -requires Microsoft.Component.MSBuild -property installationPath
    if ($vsPath) {
        $cand = Join-Path $vsPath "MSBuild\Current\Bin\MSBuild.exe"
        if (Test-Path $cand) { $msbuild = $cand }
    }
}
if (-not $msbuild) {
    $cmd = Get-Command msbuild -ErrorAction SilentlyContinue
    if ($cmd) { $msbuild = $cmd.Source }
}
if (-not $msbuild) {
    throw "MSBuild not found. Install Visual Studio 2022 with the UWP workload, or build via GitHub Actions (xbox-uwp)."
}

$uapDir = "C:\Program Files (x86)\Windows Kits\10\Platforms\UAP"
$sdkVer = "10.0.22621.0"
if (Test-Path $uapDir) {
    $foundSdk = Get-ChildItem $uapDir -Directory | Sort-Object Name -Descending | Select-Object -First 1 -ExpandProperty Name
    if ($foundSdk) { $sdkVer = $foundSdk }
}
Write-Host "Using MSBuild: $msbuild (UAP SDK: $sdkVer)"

if (Test-Path $PfxPath) { Remove-Item -Force $PfxPath }

$cert = Get-ChildItem "Cert:\CurrentUser\My" -CodeSigningCert | Where-Object { $_.Subject -eq "CN=VIDRIOR124" } | Sort-Object NotAfter -Descending | Select-Object -First 1
if (-not $cert) {
    Write-Host "Generating self-signed Dev Mode certificate (CN=VIDRIOR124)..."
    $cert = New-SelfSignedCertificate -Type Custom -Subject "CN=VIDRIOR124" -KeyUsage DigitalSignature -FriendlyName "KAIRO Player Xbox Dev" -CertStoreLocation "Cert:\CurrentUser\My" -TextExtension @("2.5.29.37={text}1.3.6.1.5.5.7.3.3", "2.5.29.19={text}")
}
Export-Certificate -Cert $cert -FilePath $CerPath | Out-Null

& $msbuild $SlnPath /t:Restore /p:Configuration=$Configuration /p:Platform=x64 /p:TargetPlatformVersion=$sdkVer
if ($LASTEXITCODE -ne 0) { throw "MSBuild Restore failed" }

& $msbuild $SlnPath /p:Configuration=$Configuration /p:Platform=x64 /p:AppxBundle=Never /p:UapAppxPackageBuildMode=SideloadOnly /p:GenerateAppxPackageOnBuild=true /p:AppxPackageSigningEnabled=true /p:PackageCertificateThumbprint=$($cert.Thumbprint) /p:TargetPlatformVersion=$sdkVer
if ($LASTEXITCODE -ne 0) { throw "MSBuild Package failed" }

Write-Host "Xbox package generated under: $ProjDir\AppPackages"
