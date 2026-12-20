# Test install/remote/install.ps1 end to end (Windows PowerShell 5.1 and PowerShell 7):
# local HTTPS server, test certificate, throwaway keys, attacks refused before any execution.
#   bash dev/test/make-test-release-set.sh <directory>      (on Linux, macOS or Git Bash)
#   pwsh -File dev/test/test-install.ps1 -Set <directory>   (or powershell -File ...)
# The test certificate is added to the computer's "Trusted Root" store (administrator rights)
# and removed at the end. Run on a disposable machine: GitHub CI does it on a Windows runner.
# Keep this file ASCII: Windows PowerShell 5.1 reads a BOM-less file as ANSI.
param([Parameter(Mandatory = $true)][string]$Set)
$ErrorActionPreference = "Stop"
$Set = (Resolve-Path -LiteralPath $Set).Path
$version = (Get-Content -LiteralPath (Join-Path $Set "VERSION")).Trim()
$self = (Get-Process -Id $PID).Path
$work = Join-Path ([IO.Path]::GetTempPath()) ("zen-test-" + [guid]::NewGuid().ToString("N").Substring(0, 8))
$srv = Join-Path $work "srv"
New-Item -ItemType Directory -Force $srv | Out-Null
$script:pass = 0; $script:fail = 0
$server = $null
$certName = "zenhome-test"

function Ok([string]$name) { $script:pass++; Write-Host "  ok   $name" }
function Bad([string]$name, [string]$detail) { $script:fail++; Write-Host "  FAIL $name"; if ($detail) { Write-Host "       $detail" } }

function Publish([string[]]$dirs, [hashtable]$override = @{}) {
    Get-ChildItem -LiteralPath $srv -Force | Remove-Item -Recurse -Force
    foreach ($d in $dirs) { Copy-Item -Path (Join-Path $d "*") -Destination $srv -Force }
    foreach ($k in $override.Keys) { Copy-Item -LiteralPath $override[$k] -Destination (Join-Path $srv $k) -Force }
}

# Run the installer as in the README, in a separate process; returns output, exit code, execution marker
function Invoke-Installer([string]$installer, [string[]]$kitArgs = @("version"), [hashtable]$extra = @{}) {
    $ran = Join-Path $work "ran"
    if (Test-Path $ran) { Remove-Item $ran -Force }
    $vars = @{ ZEN_DATA = (Join-Path $work "data"); ZEN_BASE_URL = "https://127.0.0.1:$script:port"; ZEN_RAN = $ran }
    foreach ($k in $extra.Keys) { $vars[$k] = $extra[$k] }
    $saved = @{}
    foreach ($k in $vars.Keys) { $saved[$k] = [Environment]::GetEnvironmentVariable($k); [Environment]::SetEnvironmentVariable($k, $vars[$k]) }
    $prevEap = $ErrorActionPreference
    $ErrorActionPreference = "Continue"   # otherwise Windows PowerShell 5.1 turns a stderr line into a fatal error
    try {
        $cmd = "& ([scriptblock]::Create((Get-Content -Raw -LiteralPath '$installer'))) " + ($kitArgs -join " ") + "; exit `$LASTEXITCODE"
        $out = (& $self -NoProfile -ExecutionPolicy Bypass -Command $cmd 2>&1 | Out-String)
        $rc = $LASTEXITCODE
    } finally { $ErrorActionPreference = $prevEap; foreach ($k in $saved.Keys) { [Environment]::SetEnvironmentVariable($k, $saved[$k]) } }
    return @{ Out = $out; Rc = $rc; Ran = (Test-Path $ran) }
}
function Reset-Data { if (Test-Path (Join-Path $work "data")) { Remove-Item (Join-Path $work "data") -Recurse -Force } }
function Expect-Ok([string]$name, $r, [string]$pattern) {
    if ($r.Rc -eq 0 -and $r.Out -match $pattern) { Ok $name } else { Bad $name ("rc=" + $r.Rc + " output: " + ($r.Out -replace "\s+", " ")) }
}
# A refusal: non-zero exit code, right message, and the kit was never executed
function Expect-Refused([string]$name, $r, [string]$pattern) {
    if ($r.Rc -ne 0 -and $r.Out -match $pattern -and -not $r.Ran) { Ok $name } else { Bad $name ("rc=" + $r.Rc + " executed=" + $r.Ran + " output: " + ($r.Out -replace "\s+", " ")) }
}

try {
    certutil -addstore -f Root (Join-Path $Set "tls.crt") | Out-Null
    $python = (Get-Command python -ErrorAction SilentlyContinue)
    if (-not $python) { $python = Get-Command python3 }
    $portFile = Join-Path $work "port"
    $server = Start-Process -FilePath $python.Source -ArgumentList @((Join-Path $PSScriptRoot "test-https-server.py"), $srv, (Join-Path $Set "tls.crt"), (Join-Path $Set "tls.key"), $portFile) -PassThru -WindowStyle Hidden
    for ($i = 0; $i -lt 100 -and -not (Test-Path $portFile); $i++) { Start-Sleep -Milliseconds 100 }
    $script:port = (Get-Content $portFile -Raw).Trim()
    $good = Join-Path $Set "good"

    Write-Host "PowerShell installer $($PSVersionTable.PSVersion) (kit $version)"

    # 1. nominal path and kit already present
    Reset-Data; Publish @($good)
    Expect-Ok "valid release: kit verified, installed and launched" (Invoke-Installer (Join-Path $good "install.ps1")) "Zen Home kit $version"
    Expect-Ok "second run: already verified kit reused" (Invoke-Installer (Join-Path $good "install.ps1")) "already present and verified|d\u00e9j\u00e0 pr\u00e9sent et v\u00e9rifi\u00e9"

    # 2. tampered manifest (signature of the genuine manifest kept)
    Reset-Data
    $tampered = Join-Path $work "tampered-manifest.txt"
    (Get-Content -Raw -LiteralPath (Join-Path $good "manifest.txt")) -replace "versioncode \d+", "versioncode 1" | Set-Content -NoNewline -LiteralPath $tampered
    Publish @($good) @{ "manifest.txt" = $tampered }
    Expect-Refused "tampered manifest: signature refused" (Invoke-Installer (Join-Path $good "install.ps1")) "INVALID SIGNATURE|SIGNATURE INVALIDE"

    # 3. tampered kit: one byte changes, the size stays
    Reset-Data
    $badZip = Join-Path $work "bad.zip"
    $bytes = [IO.File]::ReadAllBytes((Join-Path $good "zenhome-kit-$version.zip"))
    $bytes[$bytes.Length - 20] = $bytes[$bytes.Length - 20] -bxor 0xFF
    [IO.File]::WriteAllBytes($badZip, $bytes)
    Publish @($good) @{ "zenhome-kit-$version.zip" = $badZip }
    Expect-Refused "tampered kit: SHA-256 refused" (Invoke-Installer (Join-Path $good "install.ps1")) "SHA-256 mismatch|SHA-256 du kit incorrect"

    # 4. manifest signed by another key
    Reset-Data
    $other = Join-Path $Set "other"
    Publish @($other) @{ "manifest.txt.sig.raw" = (Join-Path $good "manifest.txt.sig.raw") }
    Expect-Refused "manifest signed by another key: refused" (Invoke-Installer (Join-Path $other "install.ps1")) "INVALID SIGNATURE|SIGNATURE INVALIDE"

    # 5. non-HTTPS address
    Reset-Data; Publish @($good)
    Expect-Refused "http URL refused" (Invoke-Installer (Join-Path $good "install.ps1") @("version") @{ ZEN_BASE_URL = "http://127.0.0.1:$script:port" }) "must be https|doit \u00eatre en https"

    # 6. downgrade
    Reset-Data; Publish @($good)
    [void](Invoke-Installer (Join-Path $good "install.ps1"))
    Set-Content -LiteralPath (Join-Path $work "data\last-versioncode") -Value "999999" -Encoding ASCII
    Expect-Refused "older versionCode: refused" (Invoke-Installer (Join-Path $good "install.ps1")) "older than|plus ancienne"
    Expect-Ok "ZEN_ALLOW_DOWNGRADE=1 allows it" (Invoke-Installer (Join-Path $good "install.ps1") @("version") @{ ZEN_ALLOW_DOWNGRADE = "1" }) "Zen Home kit $version"

    # 7. booby-trapped but correctly signed archives
    foreach ($kind in @("traversal", "absolute", "backslash", "colon", "outside")) {
        Reset-Data
        $evil = Join-Path $Set "evil-$kind"
        Publish @($evil)
        Expect-Refused "signed booby-trapped archive ($kind): refused before execution" (Invoke-Installer (Join-Path $evil "install.ps1")) "archive refused|archive refus\u00e9e"
    }
    if (-not (Test-Path (Join-Path $work "evil.txt")) -and -not (Test-Path (Join-Path $work "data\evil.txt")) -and -not (Test-Path (Join-Path $work "data\kits\evil.txt"))) { Ok "no file written outside the kit" } else { Bad "file written outside the kit" "" }

    # 8. detached installer signature: same key as the manifest (verified on the Linux side by test-install.sh)
    if ((Test-Path (Join-Path $good "install.ps1.sig"))) { Ok "install.ps1.sig present in the release" } else { Bad "install.ps1.sig missing" "" }
}
finally {
    if ($server) { Stop-Process -Id $server.Id -Force -ErrorAction SilentlyContinue }
    certutil -delstore Root $certName | Out-Null
    Remove-Item -LiteralPath $work -Recurse -Force -ErrorAction SilentlyContinue
}
Write-Host ""
Write-Host "$script:pass passed, $script:fail failed"
if ($script:fail -gt 0) { exit 1 }
