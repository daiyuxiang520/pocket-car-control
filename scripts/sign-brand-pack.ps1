param(
    [Parameter(Mandatory)] [string]$Rules,
    [Parameter(Mandatory)] [string]$Key,
    [Parameter(Mandatory)] [string]$Output
)
$ErrorActionPreference = 'Stop'
$openssl = Get-Command openssl -ErrorAction SilentlyContinue
$program = if ($openssl) { $openssl.Source } else { 'C:\Program Files\Git\usr\bin\openssl.exe' }
$rulesPath = (Resolve-Path -LiteralPath $Rules).Path
$keyPath = (Resolve-Path -LiteralPath $Key).Path
$signatureFile = New-TemporaryFile
try {
    & $program dgst -sha256 -sign $keyPath -out $signatureFile.FullName $rulesPath
    if ($LASTEXITCODE -ne 0) { throw 'Brand pack signing failed.' }
    [ordered]@{
        payload = [Convert]::ToBase64String([IO.File]::ReadAllBytes($rulesPath))
        signature = [Convert]::ToBase64String([IO.File]::ReadAllBytes($signatureFile.FullName))
    } | ConvertTo-Json -Compress | Set-Content -LiteralPath $Output -Encoding ascii
} finally {
    Remove-Item -LiteralPath $signatureFile.FullName
}
