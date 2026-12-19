# Run after build.ps1 -IncludeInstaller. Generates a local preview only.
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$manifest = Get-Content -LiteralPath "$root/band/src/manifest.json" -Raw | ConvertFrom-Json
$tag = 'v' + $manifest.versionName
$installer = Get-Content -LiteralPath "$root/android/installer/build/outputs/apk/debug/output-metadata.json" -Raw | ConvertFrom-Json
$installerTag = 'installer-v' + $installer.elements[0].versionName
$output = Join-Path $root 'artifacts/brand-pack-preview'
& "$PSScriptRoot/publish-cf-pages.ps1" -CompanionTag $tag -InstallerTag $installerTag -OutputDir $output
$html = Get-Content -LiteralPath "$output/index.html" -Raw
foreach ($name in 'lixiang-v3.brandpack', 'deepal-v4.brandpack', 'changan-v2.brandpack', 'gwm-v1.brandpack', 'nio-v1.brandpack', 'onvo-v1.brandpack', 'leapmotor-v1.brandpack', 'voyah-v1.brandpack', 'byd-v1.brandpack', 'chery-v1.brandpack', 'avatr-v1.brandpack', 'xpeng-v1.brandpack', 'mg-v1.brandpack', 'xiaomi-v1.brandpack', 'qiyuan-v1.brandpack') {
    if (!$html.Contains("./$tag/$name") -or
        (Get-FileHash -LiteralPath "$root/brand-packs/$name").Hash -ne
        (Get-FileHash -LiteralPath "$output/$tag/$name").Hash) {
        throw "Missing or changed brand pack: $name"
    }
}
if ($html.Contains('/deepal.brandpack')) { throw 'Obsolete Deepal pack listed' }
foreach ($file in 'latest.json', 'updates/latest.json', 'installer/latest.json') {
    if ((Get-Content -LiteralPath "$output/$file" -Raw).Contains('.brandpack')) {
        throw "Brand pack leaked into application updates: $file"
    }
}
