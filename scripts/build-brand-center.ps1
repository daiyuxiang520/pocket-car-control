param(
    [string]$Key,
    [string]$OutputDir,
    [string]$WebsiteRoot,
    [string]$CertificateSha256,
    [switch]$SkipSign
)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$brands = @('lixiang', 'deepal', 'changan')
$catalogBrands = @()
$date = if ($env:SOURCE_DATE_EPOCH) { [DateTimeOffset]::FromUnixTimeSeconds([long]$env:SOURCE_DATE_EPOCH) } else { [DateTimeOffset]::UtcNow }

if (!$OutputDir -and !$WebsiteRoot) { $OutputDir = Join-Path $root 'artifacts/brand-center' }
$targets = @()
if ($OutputDir) { $targets += $OutputDir }
if ($WebsiteRoot) { $targets += (Join-Path (Resolve-Path -LiteralPath $WebsiteRoot).Path 'public') }

if (!$CertificateSha256) {
    $certPath = Join-Path $root '.local/certificate.pem'
    if (!(Test-Path -LiteralPath $certPath -PathType Leaf)) {
        throw 'Pass -CertificateSha256 or prepare .local/certificate.pem first.'
    }
    $pem = Get-Content -LiteralPath $certPath -Raw
    $base64 = ($pem -replace '-----BEGIN CERTIFICATE-----', '' -replace '-----END CERTIFICATE-----', '' -replace '\s', '')
    $der = [Convert]::FromBase64String($base64)
    $hex = [Convert]::ToHexString([Security.Cryptography.SHA256]::HashData($der)).ToUpperInvariant()
    $CertificateSha256 = (($hex -split '(.{2})' | Where-Object { $_ }) -join ':')
}
if ($CertificateSha256 -notmatch '^([0-9A-F]{2}:){31}[0-9A-F]{2}$') {
    $CertificateSha256 = $CertificateSha256.ToUpperInvariant()
}
if ($CertificateSha256 -notmatch '^([0-9A-F]{2}:){31}[0-9A-F]{2}$') {
    throw 'CertificateSha256 must contain 32 colon-separated hex bytes.'
}

foreach ($slug in $brands) {
    $rulesPath = Join-Path $root "brand-packs/$slug.json"
    $rules = Get-Content -LiteralPath $rulesPath -Raw | ConvertFrom-Json
    if ($rules.schema -ne 2) { throw "$slug.json must use schema 2 for the resource center." }
    $version = [int]$rules.version
    $prefix = "$slug/v$version"
    $packName = "$slug-v$version.brandpack"
    $packPath = Join-Path $root "brand-packs/$packName"
    if ($Key -and !$SkipSign) {
        & "$PSScriptRoot/sign-brand-pack.ps1" -Rules $rulesPath -Key $Key -Output $packPath -AssetsRoot (Join-Path $root 'brand-packs/assets')
        if ($LASTEXITCODE -ne 0) { throw "Failed to sign $slug" }
    }
    if (!(Test-Path -LiteralPath $packPath -PathType Leaf)) { throw "Missing signed pack: $packPath" }
    $iconRelative = [string]$rules.icon.path
    if ($iconRelative -ne "$prefix/icon.webp") { throw "$slug icon path must be $prefix/icon.webp" }
    $assetDir = Join-Path $root "brand-packs/assets/$prefix"
    $iconPath = Join-Path $assetDir 'icon.webp'
    $previewPath = Join-Path $assetDir 'preview.webp'
    foreach ($asset in @($iconPath, $previewPath)) {
        if (!(Test-Path -LiteralPath $asset -PathType Leaf)) { throw "Missing brand asset: $asset" }
        if ((Get-Item -LiteralPath $asset).Length -gt 128 * 1024) { throw "Brand asset exceeds 128 KiB: $asset" }
    }
    $iconHash = (Get-FileHash -LiteralPath $iconPath -Algorithm SHA256).Hash.ToLowerInvariant()
    if ($iconHash -ne $rules.icon.sha256) { throw "$slug icon digest does not match signed rules." }

    $features = @('车况')
    if ($rules.controls -and $rules.controls.actions) {
        foreach ($action in $rules.controls.actions) {
            $label = [string]$action.label
            if ($label -and ($features -notcontains $label)) { $features += $label }
        }
    } elseif ($rules.ownerButtons) {
        foreach ($label in @('车锁', '空调', '寻车', '切换车窗')) {
            if ($features -notcontains $label) { $features += $label }
        }
    }
    if ($features -notcontains '语音') { $features += '语音' }

    $entry = [ordered]@{
        id = $slug
        name = [string]$rules.name
        version = $version
        minPhoneVersionCode = [int]$rules.minPhoneVersionCode
        officialVersionName = [string]$rules.officialVersionName
        officialVersion = [long]$rules.officialVersion
        package = "$prefix/$slug.brandpack"
        icon = "$prefix/icon.webp"
        features = $features
        status = '试用'
        androidPackage = [string]$rules.packageName
    }
    $catalogBrands += $entry

    foreach ($target in $targets) {
        $versionDir = Join-Path $target "brands/$prefix"
        New-Item -ItemType Directory -Path $versionDir -Force | Out-Null
        Copy-Item -LiteralPath $packPath -Destination (Join-Path $versionDir "$slug.brandpack") -Force
        Copy-Item -LiteralPath $iconPath -Destination (Join-Path $versionDir 'icon.webp') -Force
        Copy-Item -LiteralPath $previewPath -Destination (Join-Path $versionDir 'preview.webp') -Force
    }
}

$catalog = [ordered]@{
    schema = 1
    generatedAt = $date.UtcDateTime.ToString('yyyy-MM-ddTHH:mm:ssZ')
    brands = $catalogBrands
}
$assetLinks = @(
    [ordered]@{
        relation = @('delegate_permission/common.handle_all_urls')
        target = [ordered]@{
            namespace = 'android_app'
            package_name = 'com.otrong.carcontrol.phone'
            sha256_cert_fingerprints = @($CertificateSha256)
        }
    }
)
foreach ($target in $targets) {
    New-Item -ItemType Directory -Path (Join-Path $target 'brands') -Force | Out-Null
    New-Item -ItemType Directory -Path (Join-Path $target '.well-known') -Force | Out-Null
    $catalog | ConvertTo-Json -Depth 8 | Set-Content -LiteralPath (Join-Path $target 'brands/catalog.json') -Encoding utf8NoBOM
    ConvertTo-Json -InputObject $assetLinks -Depth 6 | Set-Content -LiteralPath (Join-Path $target '.well-known/assetlinks.json') -Encoding utf8NoBOM
    Write-Output "Wrote brand center to $target"
}
Write-Output ("Catalog: " + (($catalogBrands | ForEach-Object { "$($_.id) v$($_.version)" }) -join ', '))