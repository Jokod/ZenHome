# =====================================================================
#  Android TV kit - reversible debloat + Zen Home launcher
#  Windows PowerShell 5.1+, started by install\windows\start.bat
#  Same program as unbloat.sh: same lists, same backup file names.
# =====================================================================
$ErrorActionPreference = "Continue"
[Console]::OutputEncoding = [Text.Encoding]::UTF8
$Root      = Split-Path -Parent $PSScriptRoot
$Lists    = Join-Path $PSScriptRoot "lists"
# User data (backups, photos, adb, chosen TV). In the repository: next to the kit.
# Started by install.ps1: ZEN_DATA points to a separate folder, outside the downloaded kit.
$Data = if ($env:ZEN_DATA) { $env:ZEN_DATA } else { $Root }
if (-not [IO.Path]::IsPathRooted($Data)) { Write-Host "ZEN_DATA doit être un chemin absolu / ZEN_DATA must be an absolute path"; exit 2 }
$Local    = Join-Path $Data ".local"      # data specific to this machine (ignored by git)
$Tools    = $Local                       # adb: $Local\platform-tools
$Saves    = Join-Path $Data "backups"
$ApkPath  = Join-Path $Root "dist\ZenHome.apk"
$PhotosDir= Join-Path $Data "photos"
$ConfFile = Join-Path $Local "tv.json"
$ZenPkg   = "tv.zenhome"
$ZenMinSdk = 21   # minSdkVersion of the APK (Android 5.0): release-check verifies it matches the manifest
$GtvFallback = "com.google.android.tungsten.setupwraith"   # Google TV fallback home screen
$LangFr = ((Get-UICulture).Name -like "fr*") -or ((Get-Culture).Name -like "fr*")

function T([string]$txtFr, [string]$txtEn) { if ($script:LangFr) { $txtFr } else { $txtEn } }
function Say([string]$fr, [string]$en, [string]$color = "Gray") { Write-Host (T $fr $en) -ForegroundColor $color }
function Ok([string]$fr, [string]$en)   { Say ("  ✔ " + $fr) ("  ✔ " + $en) "Green" }
function Warn([string]$fr, [string]$en) { Say ("  ! " + $fr) ("  ! " + $en) "Yellow" }
function Err([string]$fr, [string]$en)  { $script:Failed = $true; Say ("  ✖ " + $fr) ("  ✖ " + $en) "Red" }
# --yes: ask nothing, every answer takes its default.
$script:Yes = ($env:ZEN_YES -eq "1")
function Ask([string]$fr, [string]$en) { if ($script:Yes) { return "" }; Read-Host (T $fr $en) }
function YesNo([string]$fr, [string]$en, [bool]$default = $true) {
    if ($script:Yes) { return $default }
    $sfx = if ($default) { T " [O/n]" " [Y/n]" } else { T " [o/N]" " [y/N]" }
    $r = (Read-Host ((T $fr $en) + $sfx)).Trim().ToLower()
    if ($r -eq "") { return $default }
    return ($r -in @("o","oui","y","yes"))
}
function Pause-Kit { [void](Read-Host (T "`nEntrée pour revenir au menu" "`nPress Enter to go back to the menu")) }

# ---------------------------------------------------------------- command line
# unbloat.ps1                         interactive menu
# unbloat.ps1 <IP>                    installs Zen Home on the TV
# unbloat.ps1 <command> [IP] [...]    one action, no menu
$KitVersion = "dev"
$versionFile = Join-Path $Root "VERSION"
if (Test-Path -LiteralPath $versionFile) { $KitVersion = (Get-Content -LiteralPath $versionFile -Raw).Trim() }
$script:Cmd = ""; $script:CliTv = ""; $script:A1 = ""
$script:AllowPublic = ($env:ZEN_ALLOW_PUBLIC -eq "1")
$script:Failed = $false

function Show-Usage {
    Write-Host (T @'
Usage :
  unbloat.ps1                        menu interactif
  unbloat.ps1 IP                     installe Zen Home sur la TV (IP ou IP:port)
  unbloat.ps1 COMMANDE [IP] [OPTIONS]

Commandes :
  install        installer ou mettre à jour Zen Home (assistant)
  update         mettre à jour l'APK seulement, réglages conservés
  backup         diagnostic et sauvegarde (ne modifie rien)
  slim           alléger : pubs, télémétrie, applis inutiles (réversible)
  photos         envoyer vos photos (dossier photos\)
  screenshot     capture d'écran de la TV
  restore        tout remettre comme avant
  safe-mode M    M = on, off ou status : mode sans échec de Zen Home
  status         état de la TV et de Zen Home (ne modifie rien)
  pair IP:PORT CODE   jumelage Android 11+ (Débogage sans fil)
  version        version du kit
  help           cette aide

Sans IP, la dernière TV choisie est réutilisée.

Options :
  -y, --yes            ne rien demander : réponses par défaut
      --lang fr|en     langue des messages
      --allow-public-ip  accepter une adresse hors réseau local (déconseillé)
  -h, --help           cette aide
'@ @'
Usage:
  unbloat.ps1                        interactive menu
  unbloat.ps1 IP                     install Zen Home on the TV (IP or IP:port)
  unbloat.ps1 COMMAND [IP] [OPTIONS]

Commands:
  install        install or update Zen Home (wizard)
  update         update the APK only, settings kept
  backup         diagnosis and backup (changes nothing)
  slim           slim down: ads, telemetry, useless apps (reversible)
  photos         send your photos (photos\ folder)
  screenshot     take a TV screenshot
  restore        put everything back as before
  safe-mode M    M = on, off or status: Zen Home safe mode
  status         TV and Zen Home state (changes nothing)
  pair IP:PORT CODE   Android 11+ pairing (Wireless debugging)
  version        kit version
  help           this help

Without an IP, the last TV you chose is reused.

Options:
  -y, --yes            ask nothing: default answers
      --lang fr|en     message language
      --allow-public-ip  accept an address outside the local network (discouraged)
  -h, --help           this help
'@)
}
function Stop-Cli([string]$fr, [string]$en) {
    Err $fr $en
    Say "   Aide : unbloat.ps1 --help" "   Help: unbloat.ps1 --help" "DarkGray"
    exit 2
}
function Test-LooksLikeTarget([string]$t) { return ($t -match '^\d+\.\d+\.\d+\.\d+(:\d+)?$') }
# Private address (10/8, 172.16/12, 192.168/16, link-local 169.254/16, loopback 127/8): a TV is always at home.
function Test-Target([string]$t) {
    # No leading zero: adb (inet_aton) would read "010" as octal, so 010.0.0.1 would be 8.0.0.1, a public address.
    if (-not ($t -match '^(0|[1-9]\d{0,2})\.(0|[1-9]\d{0,2})\.(0|[1-9]\d{0,2})\.(0|[1-9]\d{0,2})(?::([1-9]\d{0,4}))?$')) { return $false }
    $o = @([int]$Matches[1], [int]$Matches[2], [int]$Matches[3], [int]$Matches[4])
    foreach ($x in $o) { if ($x -gt 255) { return $false } }
    if ($Matches[5]) { $p = [int]$Matches[5]; if ($p -lt 1 -or $p -gt 65535) { return $false } }
    if ($script:AllowPublic) { return $true }
    return (($o[0] -eq 10) -or ($o[0] -eq 127) -or ($o[0] -eq 192 -and $o[1] -eq 168) -or ($o[0] -eq 169 -and $o[1] -eq 254) -or ($o[0] -eq 172 -and $o[1] -ge 16 -and $o[1] -le 31))
}
function Read-CliArgs([string[]]$list) {
    $commands = @("install","update","backup","slim","photos","screenshot","restore","safe-mode","status","pair","version","help","menu")
    for ($i = 0; $i -lt $list.Count; $i++) {
        $a = [string]$list[$i]
        if ($a -in @("-h","--help")) { $script:Cmd = "help" }
        elseif ($a -in @("-y","--yes")) { $script:Yes = $true }
        elseif ($a -eq "--allow-public-ip") { $script:AllowPublic = $true }
        elseif ($a -eq "--lang" -or $a -like "--lang=*") {
            if ($a -eq "--lang") { $i++; $l = if ($i -lt $list.Count) { [string]$list[$i] } else { "" } } else { $l = $a.Substring(7) }
            if ($l -eq "fr") { $script:LangFr = $true } elseif ($l -eq "en") { $script:LangFr = $false }
            else { Stop-Cli "--lang : fr ou en." "--lang: fr or en." }
        }
        elseif ($a.StartsWith("-")) { Stop-Cli "Option inconnue : $a" "Unknown option: $a" }
        elseif (Test-LooksLikeTarget $a) {
            if ($script:CliTv) { Stop-Cli "Une seule adresse à la fois." "Only one address at a time." }
            $script:CliTv = $a
        }
        elseif (-not $script:Cmd) {
            if ($a -notin $commands) { Stop-Cli "Commande inconnue : $a" "Unknown command: $a" }
            $script:Cmd = $a
        }
        elseif (-not $script:A1) { $script:A1 = $a }
        else { Stop-Cli "Argument en trop : $a" "Unexpected argument: $a" }
    }
    # a lone address means install Zen Home
    if (-not $script:Cmd -and $script:CliTv) { $script:Cmd = "install" }
    if ($script:CliTv -and -not (Test-Target $script:CliTv)) {
        Stop-Cli "Adresse refusée : $($script:CliTv) (IPv4 d'un réseau local attendue, ex. 192.168.1.50)." "Address refused: $($script:CliTv) (a local-network IPv4 is expected, e.g. 192.168.1.50)."
    }
    if ($script:Cmd -eq "safe-mode" -and $script:A1 -notin @("on","off","status")) { Stop-Cli "safe-mode demande on, off ou status." "safe-mode needs on, off or status." }
    if ($script:Cmd -eq "pair" -and (-not $script:CliTv -or $script:A1 -notmatch '^\d{6}$')) { Stop-Cli "pair demande IP:PORT et le code à 6 chiffres." "pair needs IP:PORT and the 6-digit code." }
}
Read-CliArgs @($args)
if ($script:Cmd -eq "help") { Show-Usage; exit 0 }
if ($script:Cmd -eq "version") { Write-Host "Zen Home kit $KitVersion"; exit 0 }
# Without a terminal (pipe, scheduled task...) any question would go unanswered: --yes is required.
if (-not $script:Yes -and [Console]::IsInputRedirected) {
    Err "Pas de terminal pour répondre aux questions : ajoutez --yes." "No terminal to answer questions: add --yes."
    exit 2
}

# ---------------------------------------------------------------- migration
# Older kit versions kept mes_photos\, sauvegardes\, outils\, .build-tools\, config_tv.json
# and the signing key elsewhere. They are moved without ever overwriting.
function Merge-Dir([string]$old, [string]$new) {
    if (-not (Test-Path $old -PathType Container)) { return }
    New-Item -ItemType Directory -Force $new | Out-Null
    foreach ($f in Get-ChildItem -LiteralPath $old -Force) {
        if ($f.Name -eq "LISEZMOI_README.txt") { Remove-Item -LiteralPath $f.FullName -Force; continue }
        $dest = Join-Path $new $f.Name
        if (-not (Test-Path -LiteralPath $dest)) { Move-Item -LiteralPath $f.FullName -Destination $dest }
    }
    if (-not (Get-ChildItem -LiteralPath $old -Force)) { Remove-Item -LiteralPath $old -Force }
}
function Move-Legacy {
    $moved = $false
    New-Item -ItemType Directory -Force $Local | Out-Null
    foreach ($m in @(
        @{ Old = "sauvegardes"; New = $Saves },
        @{ Old = "mes_photos"; New = $PhotosDir },
        @{ Old = "outils"; New = $Local },
        @{ Old = ".build-tools"; New = (Join-Path $Local "build-tools") })) {
        $o = Join-Path $Root $m.Old
        if (Test-Path $o -PathType Container) { Merge-Dir $o $m.New; $moved = $true }
    }
    foreach ($m in @(
        @{ Old = (Join-Path $Root "config_tv.json"); New = $ConfFile },
        @{ Old = (Join-Path $Root "ecran-accueil\source\key.jks"); New = (Join-Path $Local "key.jks") })) {
        if ((Test-Path $m.Old -PathType Leaf) -and -not (Test-Path $m.New)) { Move-Item -LiteralPath $m.Old -Destination $m.New; $moved = $true }
    }
    foreach ($d in @("ecran-accueil\source", "ecran-accueil", "scripts\listes", "scripts")) {
        $o = Join-Path $Root $d
        if ((Test-Path $o -PathType Container) -and -not (Get-ChildItem -LiteralPath $o -Force)) { Remove-Item -LiteralPath $o -Force }
    }
    if ($moved) { Ok "Anciens dossiers déplacés (photos\, backups\, .local\)" "Old folders moved (photos\, backups\, .local\)" }
    New-Item -ItemType Directory -Force $Tools, $Saves | Out-Null
}
Move-Legacy

# Old file names in backups\<series>\ (state, screenshots, backups, logs) -> English names.
function Rn([string]$old, [string]$new) {
    if ((Test-Path -LiteralPath $old) -and -not (Test-Path -LiteralPath $new)) { Move-Item -LiteralPath $old -Destination $new }
}
function Move-BackupNames {
    if (-not (Test-Path $Saves -PathType Container)) { return }
    $shots = @{ "etat_initial"="initial_state"; "avant_allegement"="before_slimming"; "apres_allegement"="after_slimming"; "photos_perso"="custom_photos"; "apres_restauration"="after_restore"; "capture"="screenshot" }
    $files = @{ "appareil.txt"="device.txt"; "paquets_tous.txt"="packages_all.txt"; "paquets_desactives.txt"="packages_disabled.txt"; "paquets_installes_par_vous.txt"="packages_user.txt"; "ecran_accueil.txt"="home_screen.txt"; "stockage.txt"="storage.txt"; "processus.txt"="processes.txt"; "capture.png"="screenshot.png"; "RESUME.txt"="SUMMARY.txt" }
    foreach ($tv in Get-ChildItem -LiteralPath $Saves -Directory | Where-Object { $_.Name -ne "logs" }) {
        $old = Join-Path $tv.FullName "etat_kit.json"; $new = Join-Path $tv.FullName "state.json"
        if ((Test-Path $old) -and -not (Test-Path $new)) {
            (Get-Content -LiteralPath $old -Raw -Encoding UTF8) -replace "sauvegardes", "backups" -replace "sauvegarde_", "backup_" | Set-Content -LiteralPath $new -Encoding UTF8
            Remove-Item -LiteralPath $old -Force
        }
        Rn (Join-Path $tv.FullName "captures") (Join-Path $tv.FullName "screenshots")
        $sd = Join-Path $tv.FullName "screenshots"
        if (Test-Path $sd) {
            foreach ($f in Get-ChildItem -LiteralPath $sd -Filter "*.png") {
                foreach ($k in $shots.Keys) {
                    if ($f.Name.EndsWith("_$k.png")) { Rn $f.FullName (Join-Path $sd ($f.Name.Substring(0, $f.Name.Length - $k.Length - 5) + "_" + $shots[$k] + ".png")); break }
                }
            }
        }
        foreach ($b in Get-ChildItem -LiteralPath $tv.FullName -Directory -Filter "sauvegarde_*") {
            foreach ($k in $files.Keys) { Rn (Join-Path $b.FullName $k) (Join-Path $b.FullName $files[$k]) }
            Rn $b.FullName (Join-Path $tv.FullName ("backup_" + $b.Name.Substring("sauvegarde_".Length)))
        }
    }
    foreach ($j in Get-ChildItem -LiteralPath $Saves -File -Filter "journal_*.txt") {
        New-Item -ItemType Directory -Force (Join-Path $Saves "logs") | Out-Null
        Rn $j.FullName (Join-Path $Saves ("logs\log_" + $j.Name.Substring(8)))
    }
}
Move-BackupNames

# ---------------------------------------------------------------- ADB
# adb: the kit's own, else the system's, else a download of the version pinned in toolkit\adb-pins.txt
# (HTTPS only, SHA-256 verified before any extraction).
function Get-Adb {
    $p = Join-Path $Tools "platform-tools\adb.exe"
    if (Test-Path $p) { return $p }
    $g = Get-Command adb -ErrorAction SilentlyContinue
    if ($g) { return $g.Source }
    $pin = $null
    $pinFile = Join-Path $PSScriptRoot "adb-pins.txt"
    if (Test-Path -LiteralPath $pinFile) {
        $pin = Get-Content -LiteralPath $pinFile | Where-Object { $_ -notmatch '^\s*#' -and $_ -match '^\S+\s+win\s+[0-9a-f]{64}\s*$' } | Select-Object -First 1
    }
    if (-not $pin) { Err "toolkit\adb-pins.txt illisible : adb non téléchargé." "toolkit\adb-pins.txt unreadable: adb not downloaded."; return $p }
    $ver, $os, $want = $pin -split '\s+'
    Say "Téléchargement d'ADB $ver, outil officiel de Google (environ 7 Mo)..." "Downloading ADB $ver, Google's official tool (about 7 MB)..." "Cyan"
    [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
    New-Item -ItemType Directory -Force $Tools | Out-Null
    $tmp = Join-Path $Tools ("dl." + [guid]::NewGuid().ToString("N").Substring(0, 8))
    New-Item -ItemType Directory -Force $tmp | Out-Null
    $zip = Join-Path $tmp "platform-tools.zip"
    $ProgressPreference = "SilentlyContinue"
    try {
        Invoke-WebRequest "https://dl.google.com/android/repository/platform-tools_$ver-win.zip" -OutFile $zip -UseBasicParsing -ErrorAction Stop
        $got = (Get-FileHash -LiteralPath $zip -Algorithm SHA256).Hash.ToLower()
        if ($got -ne $want) { Err "Empreinte SHA-256 d'ADB incorrecte : fichier rejeté." "ADB SHA-256 mismatch: file rejected."; return $p }
        Expand-Archive $zip -DestinationPath $tmp -Force
        if (Test-Path (Join-Path $Tools "platform-tools")) { Remove-Item -LiteralPath (Join-Path $Tools "platform-tools") -Recurse -Force }
        Move-Item -LiteralPath (Join-Path $tmp "platform-tools") -Destination (Join-Path $Tools "platform-tools")
    } catch { Err "Téléchargement d'ADB impossible." "Could not download ADB."; return $p } finally { Remove-Item -LiteralPath $tmp -Recurse -Force -ErrorAction SilentlyContinue }
    return $p
}
$adb = Get-Adb
if (-not (Test-Path -LiteralPath $adb) -and -not (Get-Command $adb -ErrorAction SilentlyContinue)) {
    Err "ADB introuvable et téléchargement impossible." "ADB not found and download failed."
    exit 1
}
$script:T_ = $null      # TV ip:port
$script:Id = $null      # unique TV identifier
$script:Info = $null

function A { & $adb -s $script:T_ @args 2>&1 | ForEach-Object { "$_" } }
function Sh([string]$cmd) { (A shell $cmd) }
function Prop([string]$k) { ((Sh "getprop $k") -join "").Trim() }

function Get-TvIdentity {
    $serial = Prop "ro.serialno"
    if (-not $serial -or $serial -eq "unknown") { $serial = Prop "ro.boot.serialno" }
    $aid = ((Sh "settings get secure android_id") -join "").Trim()
    $id = if ($serial -and $serial -ne "unknown") { $serial } else { "aid-$aid" }
    [pscustomobject]@{
        Id = ($id -replace '[^A-Za-z0-9_-]', '_')
        Brand = Prop "ro.product.brand"; Model = Prop "ro.product.model"
        Manufacturer = Prop "ro.product.manufacturer"
        Android = Prop "ro.build.version.release"; Sdk = Prop "ro.build.version.sdk"
        Patch = Prop "ro.build.version.security_patch"; Build = Prop "ro.build.display.id"
        Name = ((Sh "settings get global device_name") -join "").Trim()
    }
}

function Connect-Target([string]$target) {
    if ($target -notmatch ":") { $target = "$target`:5555" }
    $script:T_ = $target
    $asked = $false; $refused = 0; $unreach = 0
    for ($i = 0; $i -lt 60; $i++) {
        $out = ((& $adb connect $target 2>&1) -join " ")
        $st = ((& $adb -s $target get-state 2>&1) -join "")
        if ($st -match "^device") { return $true }
        # tell apart: reachable TV waiting for authorization / TV refusing (network debugging off) / unreachable TV
        if ("$out $st" -match "unauthorized|authenticate") {
            if (-not $asked) { Say ">>> Regardez la TV : « Autoriser le débogage ? » doit s'afficher. Cochez « Toujours autoriser » puis OK." ">>> Look at the TV: 'Allow debugging?' should appear. Tick 'Always allow' then OK." "Cyan"; $asked = $true }
        }
        elseif ($out -match "refused|10061") {
            if (++$refused -ge 3) {
                Err "La TV répond mais refuse la connexion : son débogage réseau n'est pas actif." "The TV answers but refuses the connection: its network debugging is not enabled."
                Say "   Dans les options pour les développeurs, activez « Débogage ADB réseau » (ou « ADB over network »). Sur Android 11 et plus, utilisez « Débogage sans fil » et le jumelage par code." "   In developer options, enable 'Network ADB debugging' (or 'ADB over network'). On Android 11 and later, use 'Wireless debugging' and pairing with a code." "DarkGray"
                return $false
            }
        }
        elseif ($out -match "timed out|10060|unreachable|10065|No route") {
            if (++$unreach -ge 2) {
                Err "Aucun appareil ne répond à l'adresse $target." "No device answers at $target."
                Say "   Vérifiez l'adresse IP, que la TV est allumée (pas en veille) et sur le même réseau que l'ordinateur (pas un réseau invité). Un VPN sur l'ordinateur peut aussi bloquer." "   Check the IP address, that the TV is on (not in standby) and on the same network as the computer (not a guest network). A VPN on the computer can also block it." "DarkGray"
                return $false
            }
        }
        elseif ($i -eq 1 -and -not $asked) { Say ">>> Regardez la TV : si « Autoriser le débogage ? » s'affiche, cochez « Toujours autoriser » puis OK." ">>> Look at the TV: if 'Allow debugging?' appears, tick 'Always allow' then OK." "Cyan"; $asked = $true }
        Start-Sleep 2
    }
    return $false
}

function Choose-TV {
    Write-Host ""
    Say "Trouvez l'adresse IP de la TV : Paramètres > Réseau (ou À propos > État)." "Find the TV's IP address: Settings > Network (or About > Status)." "Cyan"
    Say "Le débogage ADB doit être activé (voir README)." "ADB debugging must be enabled (see README)." "DarkGray"
    $ip = (Ask "Adresse IP de la TV (ex. 192.168.1.50)" "TV IP address (e.g. 192.168.1.50)").Trim()
    if (-not $ip) { return $false }
    if (-not (Connect-Target $ip)) {
        Err "Connexion impossible." "Could not connect."
        if (YesNo "Votre TV affiche-t-elle un code de jumelage (Débogage sans fil, Android 11+) ?" "Does your TV show a pairing code (Wireless debugging, Android 11+)?" $false) {
            $pp = (Ask "IP:port de JUMELAGE affiché sur la TV" "PAIRING IP:port shown on the TV").Trim()
            $code = (Ask "Code de jumelage" "Pairing code").Trim()
            & $adb pair $pp $code
            $cp = (Ask "IP:port de CONNEXION (écran Débogage sans fil)" "CONNECTION IP:port (Wireless debugging screen)").Trim()
            if (-not (Connect-Target $cp)) { Err "Toujours impossible. Voir README > Dépannage." "Still failing. See README > Troubleshooting."; return $false }
        } else { return $false }
    }
    $info = Get-TvIdentity
    Write-Host ""
    Say "Appareil trouvé :" "Device found:" "White"
    Write-Host ("   {0} {1}  ({2})  - Android {3}, patch {4}" -f $info.Brand, $info.Model, $info.Name, $info.Android, $info.Patch)
    Write-Host ("   ID : {0}" -f $info.Id)
    if (-not (YesNo "Est-ce bien la TV que vous voulez modifier ?" "Is this the TV you want to modify?" $true)) {
        & $adb disconnect $script:T_ | Out-Null; $script:T_ = $null; return $false
    }
    $script:Id = $info.Id; $script:Info = $info
    @{ target = $script:T_; id = $info.Id; label = "$($info.Brand) $($info.Model)" } | ConvertTo-Json | Set-Content $ConfFile -Encoding UTF8
    Ok "TV enregistrée. Toutes les actions vérifieront qu'il s'agit bien d'elle." "TV saved. Every action will check it is the same TV."
    return $true
}

# Reconnects the saved TV and checks its identity before any action
function Ensure-TV {
    if (-not (Test-Path $ConfFile)) { return (Choose-TV) }
    $c = Get-Content $ConfFile -Raw | ConvertFrom-Json
    if (-not (Connect-Target $c.target)) {
        Err "La TV $($c.label) ($($c.target)) ne répond pas. Allumée ? Même Wi-Fi ? IP changée ?" "TV $($c.label) ($($c.target)) is not answering. On? Same Wi-Fi? IP changed?"
        if (-not $script:Yes -and (YesNo "Saisir une autre adresse ?" "Enter another address?" $true)) { Remove-Item $ConfFile; return (Choose-TV) }
        return $false
    }
    $info = Get-TvIdentity
    if ($info.Id -ne $c.id) {
        Err "SÉCURITÉ : l'appareil à cette adresse n'est PAS la TV enregistrée ($($info.Brand) $($info.Model)). Rien n'a été fait." "SAFETY: the device at this address is NOT the saved TV ($($info.Brand) $($info.Model)). Nothing was done."
        & $adb disconnect $script:T_ | Out-Null
        return $false
    }
    $script:Id = $info.Id; $script:Info = $info
    Ok "TV vérifiée : $($c.label)" "TV verified: $($c.label)"
    return $true
}

# ---------------------------------------------------------------- state / backup
function TvDir { $d = Join-Path $Saves $script:Id; New-Item -ItemType Directory -Force $d | Out-Null; $d }
function StateFile { Join-Path (TvDir) "state.json" }
function Get-State {
    $f = StateFile
    if (Test-Path $f) { $s = Get-Content $f -Raw | ConvertFrom-Json } else { $s = $null }
    $h = @{ disabled = @(); anim = $null; original_home = $null; launcher_disabled = $null; backup = $null }
    if ($s) { foreach ($p in $s.PSObject.Properties) { $h[$p.Name] = $p.Value } }
    if ($null -eq $h.disabled) { $h.disabled = @() }
    $h.disabled = @($h.disabled)
    return $h
}
function Save-State($h) { $h | ConvertTo-Json -Depth 4 | Set-Content (StateFile) -Encoding UTF8 }

function Capture-TV([string]$name) {
    $dir = Join-Path (TvDir) "screenshots"; New-Item -ItemType Directory -Force $dir | Out-Null
    $dest = Join-Path $dir ((Get-Date -Format "yyyyMMdd_HHmmss") + "_" + $name + ".png")
    A shell screencap -p /sdcard/_kit_cap.png | Out-Null
    A pull /sdcard/_kit_cap.png $dest | Out-Null
    A shell rm /sdcard/_kit_cap.png | Out-Null
    if (Test-Path $dest) { Write-Host ("   " + (T "Capture : " "Screenshot: ") + $dest) -ForegroundColor DarkGray }
    return $dest
}

function Get-Perf {
    $mem = (Sh "cat /proc/meminfo") -join "`n"
    $tot = if ($mem -match "MemTotal:\s+(\d+)") { [int]$Matches[1] / 1024 } else { 0 }
    $av  = if ($mem -match "MemAvailable:\s+(\d+)") { [int]$Matches[1] / 1024 } else { 0 }
    $cpu = $null
    $top = (Sh "top -b -n 1 -m 5") -join "`n"
    if ($top -match "(\d+)%cpu.*?(\d+)%idle") { $cpu = [math]::Round(100 * (1 - [double]$Matches[2] / [double]$Matches[1])) }
    [pscustomobject]@{ RamTotalMo = [math]::Round($tot); RamDispoMo = [math]::Round($av); CpuPct = $cpu }
}

function Get-Home {
    $r = Sh "cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME"
    $line = ($r | ForEach-Object { $_.Trim() } | Where-Object { $_ -match "^[\w\.]+/[\w\.\$]+$" } | Select-Object -Last 1)
    if ($line -and $line -notmatch "^android/") { return $line.Trim() }
    return $null
}
function Get-Packages([string]$flag) { Sh "pm list packages $flag" | Where-Object { $_ -like "package:*" } | ForEach-Object { ($_ -replace "^package:", "").Trim() } }

function Do-Backup([bool]$quiet = $false) {
    $d = Join-Path (TvDir) ("backup_" + (Get-Date -Format "yyyyMMdd_HHmmss"))
    New-Item -ItemType Directory -Force $d | Out-Null
    Say "Sauvegarde de l'état de la TV (lecture seule)..." "Backing up the TV's state (read-only)..." "Cyan"
    $script:Info | Format-List | Out-String | Set-Content "$d\device.txt" -Encoding UTF8
    Sh "getprop" | Set-Content "$d\getprop.txt" -Encoding UTF8
    Sh "pm list packages -f" | Set-Content "$d\packages_all.txt" -Encoding UTF8
    Sh "pm list packages -d" | Set-Content "$d\packages_disabled.txt" -Encoding UTF8
    Sh "pm list packages -3" | Set-Content "$d\packages_user.txt" -Encoding UTF8
    foreach ($ns in "global","secure","system") { Sh "settings list $ns" | Set-Content "$d\settings_$ns.txt" -Encoding UTF8 }
    $homeAct = Get-Home
    "$homeAct" | Set-Content "$d\home_screen.txt" -Encoding UTF8
    Sh "df -h" | Set-Content "$d\storage.txt" -Encoding UTF8
    Sh "top -b -n 1 -m 25" | Set-Content "$d\processes.txt" -Encoding UTF8
    $wifi = (Sh "dumpsys wifi") -join "`n"
    $perf = Get-Perf
    $freq = if ($wifi -match "Frequency: (\d+)") { [int]$Matches[1] } else { 0 }
    $rssi = if ($wifi -match "RSSI: (-?\d+)") { [int]$Matches[1] } else { 0 }
    $speed= if ($wifi -match "Link speed: (\d+)") { [int]$Matches[1] } else { 0 }
    $st = Get-State
    if (-not $st.backup) { $st.backup = $d; $st.original_home = $homeAct }   # 1st backup = original state
    if (-not $st.anim) {
        $st.anim = @{
            window = ((Sh "settings get global window_animation_scale") -join "").Trim()
            transition = ((Sh "settings get global transition_animation_scale") -join "").Trim()
            animator = ((Sh "settings get global animator_duration_scale") -join "").Trim()
        }
    }
    Save-State $st
    # what the kit disabled but the TV re-enabled by itself (common on Google TV)
    if ($st.disabled.Count -gt 0) {
        $offNow = @(Get-Packages "-d")
        $back = @($st.disabled | Where-Object { $offNow -notcontains $_ })
        if ($back.Count -gt 0) { Warn ("Réactivés par la TV depuis le passage du kit : " + ($back -join ", ") + ". Relancez l'option 2 ou 3 si besoin.") ("Re-enabled by the TV since the kit ran: " + ($back -join ", ") + ". Run option 2 or 3 again if needed.") }
    }
    $cap = Capture-TV "initial_state"
    if ($cap -and (Test-Path $cap)) { Copy-Item $cap "$d\screenshot.png" }
    $sum = @(
        (T "Appareil" "Device") + " : $($script:Info.Brand) $($script:Info.Model) - Android $($script:Info.Android) (SDK $($script:Info.Sdk)), patch $($script:Info.Patch)",
        (T "Écran d'accueil" "Home screen") + " : $homeAct",
        "RAM : $($perf.RamDispoMo) / $($perf.RamTotalMo) Mo " + (T "disponibles" "available"),
        (T "Processeur utilisé (instantané)" "CPU used (snapshot)") + " : $($perf.CpuPct) %",
        "Wi-Fi : " + $(if ($freq -gt 4000) { "5 GHz" } elseif ($freq -gt 0) { "2.4 GHz" } else { (T "câble ou inconnu" "cable or unknown") }) + ", $rssi dBm, $speed Mb/s"
    )
    $sum | Set-Content "$d\SUMMARY.txt" -Encoding UTF8
    if (-not $quiet) { Write-Host ""; $sum | ForEach-Object { Write-Host "   $_" } }
    if ($freq -gt 0 -and $freq -lt 3000) { Warn "La TV est en Wi-Fi 2,4 GHz : préférez le 5 GHz ou un câble pour le streaming." "The TV uses 2.4 GHz Wi-Fi: prefer 5 GHz or a cable for streaming." }
    if ($perf.RamTotalMo -gt 0 -and $perf.RamDispoMo -lt 400) { Warn "Peu de mémoire disponible : l'allègement (menu 2) devrait aider." "Low available memory: slimming (menu 2) should help." }
    Ok "Sauvegarde : $d" "Backup: $d"
    return $d
}
function Ensure-Backup { $st = Get-State; if (-not $st.backup) { Say "Première utilisation sur cette TV : sauvegarde d'abord." "First use on this TV: backing up first." "Cyan"; [void](Do-Backup $true) } }

# ---------------------------------------------------------------- lists
function Read-List([string]$file) {
    $out = @()
    foreach ($l in Get-Content (Join-Path $Lists $file) -Encoding UTF8) {
        $l = $l.Trim()
        if (-not $l -or $l.StartsWith("#")) { continue }
        $parts = $l -split "\|"
        # a line can group several packages of one feature: package1,package2 | ...
        $pk = @($parts[0] -split "," | ForEach-Object { $_.Trim() } | Where-Object { $_ })
        $out += [pscustomobject]@{ Pkgs = $pk; Fr = $(if ($parts.Count -gt 1) { $parts[1].Trim() } else { "" }); En = $(if ($parts.Count -gt 2) { $parts[2].Trim() } else { "" }) }
    }
    return $out
}
$Protected = @("android","com.android.systemui","com.android.settings","com.android.tv.settings","com.android.vending",
    "com.google.android.gms","com.google.android.gsf","com.android.providers.settings","com.android.providers.tv",
    "com.google.android.webview","com.android.webview","com.android.bluetooth","com.android.phone","com.android.shell",
    "com.android.packageinstaller","com.google.android.packageinstaller","com.android.inputdevices","com.android.externalstorage",
    "com.android.providers.media","com.android.providers.downloads","com.google.android.inputmethod.latin",$ZenPkg)

function Disable-Packages([string[]]$pkgs, [string]$why) {
    $st = Get-State
    $homePkg = (Get-Home) -replace "/.*$", ""
    $skipped = 0
    foreach ($p in $pkgs) {
        if ($Protected -contains $p) { Warn "$p protégé, ignoré" "$p is protected, skipped"; continue }
        if ($p -eq $homePkg -and $why -ne "launcher") { Warn "$p est l'écran d'accueil actuel : ignoré (voir menu 3)" "$p is the current home screen: skipped (see menu 3)"; continue }
        $r = (Sh "pm disable-user --user 0 $p") -join " "
        if ($r -match "disabled") { Ok $p $p; if ($st.disabled -notcontains $p) { $st.disabled += $p } }
        else {
            # the TV refuses (locked system package, absent, etc.): skip and carry on
            Write-Host ("  - " + $p + (T " : ignoré (non modifiable sur cette TV)" " : skipped (cannot be changed on this TV)")) -ForegroundColor DarkGray
            $skipped++
        }
    }
    Save-State $st
    if ($skipped -gt 0) { Say "  $skipped élément(s) ignoré(s) : c'est normal, rien n'a été modifié pour eux." "  $skipped item(s) skipped: that's normal, nothing was changed for them." "DarkGray" }
}

# ---------------------------------------------------------------- 2. slimming
function Do-Slim {
    Ensure-Backup
    $enabled = @(Get-Packages "-e")
    $homePkg = (Get-Home) -replace "/.*$", ""
    # keeps only the packages present and enabled on THIS TV (the others are ignored)
    $keep = { param($e) $e.Pkgs = @($e.Pkgs | Where-Object { $enabled -contains $_ -and $_ -ne $homePkg }); $e.Pkgs.Count -gt 0 }
    $safe = @(Read-List "ads-telemetry.txt" | Where-Object { & $keep $_ })
    $opt  = @(Read-List "optional.txt" | Where-Object { & $keep $_ })
    $before = Get-Perf
    Capture-TV "before_slimming" | Out-Null
    Write-Host ""
    if ($safe.Count -gt 0) {
        Say "Publicités, télémétrie et services inutiles trouvés sur cette TV :" "Ads, telemetry and useless services found on this TV:" "White"
        $safe | ForEach-Object { Write-Host ("   - {0,-48} {1}" -f ($_.Pkgs -join ", "), $(if ($LangFr) { $_.Fr } else { $_.En })) }
        if (YesNo "Les désactiver (réversible, rien n'est désinstallé) ?" "Disable them (reversible, nothing is uninstalled)?" $true) {
            Disable-Packages @($safe | ForEach-Object { $_.Pkgs }) "slim"
        }
    } else { Ok "Aucune pub/télémétrie connue trouvée." "No known ads/telemetry found." }

    if ($opt.Count -gt 0) {
        Write-Host ""
        Say "Fonctions et applis que vous utilisez peut-être (une question par élément) :" "Features and apps you may use (one question each):" "White"
        $toOff = @()
        foreach ($o in $opt) {
            $lbl = if ($LangFr) { $o.Fr } else { $o.En }
            if (-not (YesNo "   Utilisez-vous : $lbl ?" "   Do you use: $lbl ?" $true)) { $toOff += $o.Pkgs }
        }
        if ($toOff.Count -gt 0) { Disable-Packages $toOff "slim" }
    }

    Write-Host ""
    if (YesNo "Accélérer les animations (×0,5) ?" "Speed up animations (×0.5)?" $true) {
        foreach ($k in "window_animation_scale","transition_animation_scale","animator_duration_scale") { Sh "settings put global $k 0.5" | Out-Null }
        Ok "Animations ×0,5" "Animations ×0.5"
    }
    Say "Libération de la mémoire..." "Freeing memory..." "Cyan"
    Sh "am kill-all" | Out-Null
    Start-Sleep 15
    Sh "input keyevent KEYCODE_HOME" | Out-Null
    Start-Sleep 6
    $after = Get-Perf
    Capture-TV "after_slimming" | Out-Null
    Write-Host ""
    Write-Host ("   RAM " + (T "disponible" "available") + " : $($before.RamDispoMo) Mo → $($after.RamDispoMo) Mo") -ForegroundColor White
    Write-Host ("   CPU : $($before.CpuPct) % → $($after.CpuPct) %  " + (T "(instantané, varie d'une mesure à l'autre)" "(snapshot, varies between readings)")) -ForegroundColor White
    Say "Astuce : le plus gros gain vient souvent du remplacement de l'écran d'accueil (menu 3)." "Tip: the biggest gain often comes from replacing the home screen (menu 3)." "DarkGray"
}

# ---------------------------------------------------------------- 3. home screen
$KnownDock = [ordered]@{
    "com.netflix.ninja"="Netflix"; "com.google.android.youtube.tv"="YouTube"; "com.amazon.amazonvideo.livingroom"="Prime Video"
    "com.disney.disneyplus"="Disney+"; "com.canal.android.canal"="myCANAL"; "com.wbd.stream"="Max"
    "com.apple.atve.androidtv.appletv"="Apple TV"; "com.spotify.tv.android"="Spotify"; "com.plexapp.android"="Plex"
    "fr.francetv.pluzz"="france.tv"; "fr.tf1.mytf1"="TF1+"; "fr.m6.m6replay"="M6+"; "tv.arte.plus7"="Arte"
    "tv.molotov.app"="Molotov"; "com.cbs.ott"="Paramount+"; "com.dazn"="DAZN"; "tv.twitch.android.app"="Twitch"
    "org.xbmc.kodi"="Kodi"; "com.google.android.youtube.tvkids"="YouTube Kids"
}
# Android 10+: the default home is a system "role", in addition to set-home-activity
function Set-HomeRole([string]$pkg) {
    if ([int]("0" + $script:Info.Sdk) -ge 29) { Sh "cmd role add-role-holder android.app.role.HOME $pkg" | Out-Null }
}

# Disables the original home (and Google TV's fallback screen), then checks that Zen Home really took over.
# If the TV is left without a usable home, everything is re-enabled at once: the TV never stays without a home.
function Disable-OrigHome([string]$origPkg) {
    $toOff = @($origPkg)
    # Google TV: without its home, the setupwraith fallback screen takes over (Google TV logo in a loop)
    if ((Get-Packages "-e") -contains $GtvFallback) { $toOff += $GtvFallback }
    Disable-Packages $toOff "launcher"
    $st = Get-State; $st.launcher_disabled = $origPkg; Save-State $st
    Sh "cmd package set-home-activity $ZenPkg/.Home" | Out-Null
    Set-HomeRole $ZenPkg
    Sh "input keyevent KEYCODE_HOME" | Out-Null
    Start-Sleep 5
    if ((Get-Home) -like "$ZenPkg/*") { return $true }
    Err "La TV n'accepte pas Zen Home sans son accueil d'origine : réactivation immédiate, rien n'est perdu." "The TV won't accept Zen Home without its original home screen: re-enabling it now, nothing is lost."
    foreach ($q in $toOff) { Sh "pm enable $q" | Out-Null }
    $st = Get-State; $st.disabled = @($st.disabled | Where-Object { $toOff -notcontains $_ }); $st.launcher_disabled = $null; Save-State $st
    Sh "input keyevent KEYCODE_HOME" | Out-Null
    return $false
}

# Web panel remote keyboard: Zen Home accessibility service (opt-in, never silent).
function Offer-TextService {
    $comp = "$ZenPkg/$ZenPkg.TextService"
    $cur = ((Sh "settings get secure enabled_accessibility_services") -join "").Trim()
    if ($cur -like "*$comp*") { return }
    Say "Clavier à distance : permet de taper du texte dans la TV depuis le panneau web (réseau local + PIN)." "Remote keyboard: lets you type text on the TV from the web panel (local network + PIN)." "DarkGray"
    Say "Active le service d'accessibilité « Zen Home : clavier à distance ». Il n'envoie rien sur Internet." "Enables the « Zen Home: remote keyboard » accessibility service. It sends nothing to the Internet." "DarkGray"
    if (-not (YesNo "Activer le clavier à distance ?" "Enable the remote keyboard?" $false)) { return }
    if ($cur -eq "" -or $cur -eq "null") { $cur = $comp } else { $cur = "${cur}:$comp" }
    Sh "settings put secure enabled_accessibility_services $cur" | Out-Null
    Sh "settings put secure accessibility_enabled 1" | Out-Null
    Ok "Clavier à distance activé" "Remote keyboard enabled"
}

# ---------------------------------------------------------------- install: explanations and checks
# A refused install leaves the previous version in place: nothing is broken.
function Explain-InstallFailure([string]$r) {
    if ($r -match "VERSION_DOWNGRADE") { Warn "La TV a une version plus récente de Zen Home : Android refuse le retour en arrière. Reconstruisez l'ancienne version avec « make rollback TAG=... » (voir docs/recovery.md)." "The TV has a newer Zen Home: Android refuses downgrades. Rebuild the old version with `"make rollback TAG=...`" (see docs/recovery.md)." }
    elseif ($r -match "UPDATE_INCOMPATIBLE|SIGNATURE") { Warn "Zen Home est signé avec une autre clé que celle de la TV. Voir docs/recovery.md (clé perdue)." "Zen Home is signed with a different key than the one on the TV. See docs/recovery.md (lost key)." }
    elseif ($r -match "OLDER_SDK") { Warn "Cette TV tourne sous une version d'Android trop ancienne pour Zen Home (Android 5.0 minimum)." "This TV runs an Android version too old for Zen Home (Android 5.0 minimum)." }
    elseif ($r -match "INSUFFICIENT_STORAGE") { Warn "Pas assez de place sur la TV : libérez de l'espace puis recommencez." "Not enough free space on the TV: free some space and try again." }
    Say "L'ancienne version de Zen Home reste en place." "The previous Zen Home stays in place." "DarkGray"
}
# Is the TV's Android recent enough for the APK? (otherwise Android would refuse the install anyway)
function Test-ZenCompat {
    $sdk = "$($script:Info.Sdk)".Trim()
    if ($sdk -notmatch '^\d+$') {
        Warn "Version d'Android de la TV illisible : l'installation sera tentée, Android la refusera si elle est incompatible." "Could not read the TV's Android version: the install will be tried and Android will refuse it if incompatible."
        return $true
    }
    if ([int]$sdk -lt $ZenMinSdk) {
        Err "Android $($script:Info.Android) (SDK $sdk) est trop ancien : Zen Home demande Android 5.0 (SDK $ZenMinSdk) minimum. Rien n'a été installé ni modifié." "Android $($script:Info.Android) (SDK $sdk) is too old: Zen Home needs Android 5.0 (SDK $ZenMinSdk) or newer. Nothing was installed or changed."
        return $false
    }
    return $true
}
function Get-CrashCount { @((Sh "logcat -b crash -d") | Select-String -SimpleMatch $ZenPkg).Count }
# After install: is Zen Home running, with no new crash?
function Test-ZenHealth([int]$before = 0) {
    Say "Vérification du démarrage de Zen Home..." "Checking that Zen Home starts..." "DarkGray"
    $pidOut = ""
    for ($i = 0; $i -lt 6; $i++) {
        $pidOut = ((Sh "pidof $ZenPkg") -join "").Trim()
        if ($pidOut) { break }
        Start-Sleep 2
    }
    Start-Sleep 3
    $after = Get-CrashCount
    if ($pidOut -and $after -le $before) { Ok "Zen Home tourne (aucun plantage détecté)" "Zen Home is running (no crash detected)"; return $true }
    Err "Zen Home ne semble pas démarrer correctement." "Zen Home does not seem to start correctly."
    Say "   Rien n'est perdu : après 3 échecs, Zen Home passe en mode sans échec et le panneau web reste joignable." "   Nothing is lost: after 3 failures Zen Home switches to safe mode and the web panel stays reachable." "Yellow"
    Say "   Envoyez un correctif (option 3), ou option 6 pour tout restaurer. Détails : docs/recovery.md" "   Send a fix (option 3), or option 6 to restore everything. Details: docs/recovery.md" "Yellow"
    return $false
}

function Do-LauncherUpdateOnly {
    Say "Mise à jour de Zen Home (APK seul, sans toucher aux réglages)..." "Updating Zen Home (APK only, settings unchanged)..." "Cyan"
    $crashes = Get-CrashCount
    $r = (A install -r $ApkPath) -join " "
    if ($r -notmatch "Success") { Err "Échec de la mise à jour : $r" "Update failed: $r"; Explain-InstallFailure $r; return }
    Ok "APK mis à jour" "APK updated"
    Sh "pm grant $ZenPkg android.permission.READ_EXTERNAL_STORAGE" | Out-Null
    Offer-TextService
    Sh "am force-stop $ZenPkg" | Out-Null
    Sh "input keyevent KEYCODE_HOME" | Out-Null
    Start-Sleep 2
    [void](Test-ZenHealth $crashes)   # prints the failure itself (Err)
    $webHost = ($script:T_ -split ":")[0]
    Say "Titre, dock, fonds, MQTT et PIN inchangés." "Title, dock, wallpapers, MQTT and PIN unchanged." "DarkGray"
    Say "Panneau web : http://${webHost}:8080" "Web panel: http://${webHost}:8080" "DarkGray"
}

function Do-Launcher {
    if ($script:Info.Brand -match "Amazon" -or $script:Info.Manufacturer -match "Amazon") {
        Err "Fire TV : Amazon bloque le remplacement de l'écran d'accueil. Utilisez seulement l'allègement (menu 2)." "Fire TV: Amazon blocks replacing the home screen. Use slimming only (menu 2)."
        return
    }
    if (-not (Test-Path $ApkPath)) { Err "ZenHome.apk introuvable dans dist\" "ZenHome.apk not found in dist\"; return }
    if (-not (Test-ZenCompat)) { return }
    Ensure-Backup
    $st = Get-State
    $curHome = Get-Home
    if ($curHome -and $curHome -notlike "$ZenPkg/*" -and -not $st.original_home) { $st.original_home = $curHome; Save-State $st }

    $installed = @(Get-Packages "") -contains $ZenPkg
    if ($installed) {
        Write-Host ""
        Say "Zen Home est déjà installé. Que faire ?" "Zen Home is already installed. What next?" "White"
        Write-Host ("   1. " + (T "Mettre à jour l'APK seulement (garde tous les réglages)" "Update the APK only (keep all settings)"))
        Write-Host ("   2. " + (T "Réinstaller avec l'assistant (titre, dock, disposition)" "Reinstall with the wizard (title, dock, layout)"))
        $mode = (Ask "Votre choix (Entrée = 1)" "Your choice (Enter = 1)").Trim()
        if ($mode -ne "2") { Do-LauncherUpdateOnly; return }
    }

    Write-Host ""
    # --- title ---
    $devName = ((Sh "settings get global device_name") -join "").Trim()
    if (-not $devName -or $devName -eq "null") { $devName = $script:Info.Model }
    Say "Titre affiché en haut à gauche de l'écran d'accueil :" "Title shown at the top left of the home screen:" "White"
    Say "   Entrée = nom de la TV (« $devName »)   ·   tapez - pour ne rien afficher" "   Enter = the TV's name ('$devName')   ·   type - to show nothing" "DarkGray"
    $title = (Ask "Titre (ex. « Salon », « Chambre de Léa »)" "Title (e.g. 'Living room', 'Emma's room')").Trim()
    $titleMode = if ($title -eq "") { "device" } elseif ($title -eq "-") { "none" } else { "custom" }

    # --- layout ---
    Write-Host ""
    Say "Disposition du dock :" "Dock layout:" "White"
    Write-Host ("   1. " + (T "4 applis, grandes tuiles" "4 apps, large tiles"))
    Write-Host ("   2. " + (T "6 applis sur une ligne" "6 apps in one row"))
    Write-Host ("   3. " + (T "8 applis sur deux lignes" "8 apps in two rows"))
    $lc = (Ask "Votre choix (Entrée = 1)" "Your choice (Enter = 1)").Trim()
    $layout = switch ($lc) { "2" { 6 } "3" { 8 } default { 4 } }

    # --- dock apps ---
    $enabled = @(Get-Packages "-e")
    $found = @($KnownDock.Keys | Where-Object { $enabled -contains $_ })
    $dockCsv = "auto"
    if ($found.Count -gt 0) {
        Write-Host ""
        Say "Applis trouvées pour le dock ($layout maximum) :" "Apps found for the dock ($layout max):" "White"
        for ($i = 0; $i -lt $found.Count; $i++) { Write-Host ("   {0}. {1}" -f ($i + 1), $KnownDock[$found[$i]]) }
        $sel = Ask "Numéros dans l'ordre voulu, ex. 1,2,4 (Entrée = choix automatique)" "Numbers in the order you want, e.g. 1,2,4 (Enter = automatic)"
        if ($sel.Trim()) {
            $pk = @(); foreach ($n in ($sel -split "[,; ]+")) { if ($n -match "^\d+$") { $k = [int]$n - 1; if ($k -ge 0 -and $k -lt $found.Count -and $pk -notcontains $found[$k]) { $pk += $found[$k] } } }
            if ($pk.Count -gt 0) { $dockCsv = ($pk | Select-Object -First $layout) -join "," }
        }
    }
    Say "   Vous pourrez tout changer ensuite directement sur la TV (appui long sur OK)." "   You can change everything later right on the TV (long-press OK)." "DarkGray"

    Say "Installation de Zen Home..." "Installing Zen Home..." "Cyan"
    $crashes = Get-CrashCount
    $r = (A install -r $ApkPath) -join " "
    if ($r -notmatch "Success") { Err "Échec de l'installation : $r" "Install failed: $r"; Explain-InstallFailure $r; return }
    Ok "Installé" "Installed"
    Sh "settings put global zenhome_title_mode $titleMode" | Out-Null
    if ($titleMode -eq "custom") { Sh ("settings put global zenhome_title_b64 " + [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($title))) | Out-Null }
    else { Sh "settings delete global zenhome_title_b64" | Out-Null }
    Sh "settings put global zenhome_layout $layout" | Out-Null
    Sh "settings put global zenhome_dock $dockCsv" | Out-Null
    Sh ("settings put global zenhome_rev " + [DateTimeOffset]::UtcNow.ToUnixTimeSeconds()) | Out-Null   # the TV applies this config
    Sh "pm grant $ZenPkg android.permission.READ_EXTERNAL_STORAGE" | Out-Null
    Offer-TextService

    Sh "cmd package set-home-activity $ZenPkg/.Home" | Out-Null
    Set-HomeRole $ZenPkg
    Sh "am force-stop $ZenPkg" | Out-Null
    Sh "input keyevent KEYCODE_HOME" | Out-Null
    Start-Sleep 6
    [void](Test-ZenHealth $crashes)
    $now = Get-Home
    $origPkg = if ($st.original_home) { $st.original_home -replace "/.*$", "" } else { $null }
    $hasOrig = $origPkg -and $origPkg -ne $ZenPkg
    Write-Host ""
    if ($now -like "$ZenPkg/*") {
        Ok "Zen Home est l'écran d'accueil." "Zen Home is the home screen."
        if ($hasOrig) {
            Say "L'écran d'accueil d'origine ($origPkg) tourne souvent en fond et consomme beaucoup." "The original home screen ($origPkg) often runs in the background and uses a lot of resources." "White"
            Warn "Sur certaines TV (surtout Google TV), la touche Source de la télécommande ne marche plus dans les applis une fois l'accueil d'origine désactivé. L'option 6 remet tout." "On some TVs (especially Google TV), the remote's Source button stops working inside apps once the original home screen is disabled. Option 6 puts everything back."
            if (YesNo "Le désactiver (recommandé, réversible) ?" "Disable it (recommended, reversible)?" $true) { [void](Disable-OrigHome $origPkg) }
        }
    }
    elseif ($hasOrig) {
        # Google TV and others refuse another home while theirs is active: the only way is to disable it
        Warn "La TV garde son accueil d'origine ($origPkg) et refuse Zen Home tant qu'il est actif (fréquent sur Google TV)." "The TV keeps its original home screen ($origPkg) and refuses Zen Home while it is active (common on Google TV)."
        Say "Le kit peut le désactiver pour forcer Zen Home. Il vérifie ensuite que la TV accepte Zen Home, et réactive tout de suite l'accueil d'origine sinon." "The kit can disable it to force Zen Home. It then checks that the TV accepts Zen Home, and re-enables the original home screen right away otherwise." "White"
        Warn "Sur certaines TV (surtout Google TV), la touche Source de la télécommande ne marche plus dans les applis une fois l'accueil d'origine désactivé. L'option 6 remet tout." "On some TVs (especially Google TV), the remote's Source button stops working inside apps once the original home screen is disabled. Option 6 puts everything back."
        if (YesNo "Forcer Zen Home (réversible) ?" "Force Zen Home (reversible)?" $true) {
            if (Disable-OrigHome $origPkg) { Ok "Zen Home est l'écran d'accueil." "Zen Home is the home screen." }
        } else { Say "Rien n'a été désactivé. Zen Home reste disponible dans « Toutes les applis »." "Nothing was disabled. Zen Home stays available in 'All apps'." "DarkGray" }
    }
    else {
        Warn "La TV n'a pas confirmé Zen Home par défaut ($now). Appuyez sur la touche Accueil : si un choix s'affiche, prenez « Zen Home » puis « Toujours »." "The TV did not confirm Zen Home as default ($now). Press Home: if a chooser appears, pick 'Zen Home' then 'Always'."
    }
    Capture-TV "zen_home" | Out-Null
    Write-Host ""
    Say "Sur la TV : appui long sur OK (ou touche Menu) sur une appli du dock pour la déplacer, la remplacer, la retirer, changer la disposition ou le titre." "On the TV: long-press OK (or the Menu key) on a dock app to move, replace or remove it, or change the layout or title." "Cyan"
    $webHost = ($script:T_ -split ":")[0]
    Say "Panneau web local : ouvrez http://${webHost}:8080 — PIN affiché en bas à gauche de Zen Home. Home Assistant : docs/home-assistant.yaml" "Local web panel: open http://${webHost}:8080 — PIN shown at the bottom left of Zen Home. Home Assistant: docs/home-assistant.yaml" "DarkGray"
    $p = Get-Perf
    Write-Host ("   RAM " + (T "disponible" "available") + " : $($p.RamDispoMo) Mo") -ForegroundColor White
}

# ---------------------------------------------------------------- 4. custom photos
function Do-Photos {
    if (-not (Test-Path $PhotosDir)) { New-Item -ItemType Directory -Force $PhotosDir | Out-Null }
    $files = @(Get-ChildItem $PhotosDir -File | Where-Object { $_.Extension -match "^\.(jpe?g|png|webp)$" })
    Write-Host ""
    Say "Dossier de vos photos : $PhotosDir" "Your photos folder: $PhotosDir" "White"
    if ($files.Count -eq 0) {
        Warn "Aucune photo dedans. Copiez-y des .jpg (paysage, 1920×1080 idéalement) puis revenez ici." "No photos in it. Copy .jpg files there (landscape, ideally 1920×1080) then come back."
        if (YesNo "Revenir aux photos fournies avec Zen Home ?" "Go back to the photos bundled with Zen Home?" $false) {
            Sh "rm -rf /sdcard/ZenHome /sdcard/Android/data/$ZenPkg/files/ZenHome" | Out-Null; Sh "am force-stop $ZenPkg" | Out-Null; Sh "input keyevent KEYCODE_HOME" | Out-Null
            Ok "Photos d'origine rétablies." "Bundled photos restored."
        }
        Start-Process explorer.exe $PhotosDir
        return
    }
    Say "$($files.Count) photo(s) à envoyer." "$($files.Count) photo(s) to send." "White"
    Sh "rm -rf /sdcard/ZenHome /sdcard/Android/data/$ZenPkg/files/ZenHome" | Out-Null
    Sh "mkdir -p /sdcard/ZenHome" | Out-Null
    foreach ($f in $files) { A push $f.FullName "/sdcard/ZenHome/$($f.Name)" | Out-Null; Write-Host "   → $($f.Name)" }
    Sh "pm grant $ZenPkg android.permission.READ_EXTERNAL_STORAGE" | Out-Null
    Sh "pm grant $ZenPkg android.permission.WRITE_EXTERNAL_STORAGE" | Out-Null
    Sh "am force-stop $ZenPkg" | Out-Null
    Sh "input keyevent KEYCODE_HOME" | Out-Null
    Start-Sleep 5
    Capture-TV "custom_photos" | Out-Null
    Ok "Photos envoyées. Elles remplacent celles fournies." "Photos sent. They replace the bundled ones."
    $iv = Ask "Secondes entre deux photos (Entrée = 60)" "Seconds between photos (Enter = 60)"
    if ($iv -match "^\d+$") { Sh "settings put global zenhome_interval $iv" | Out-Null; Sh "am force-stop $ZenPkg" | Out-Null; Sh "input keyevent KEYCODE_HOME" | Out-Null }
}

# ---------------------------------------------------------------- 6. restore
function Do-Restore {
    $st = Get-State
    Write-Host ""
    Say "Restauration : réactive tout ce que le kit a désactivé sur cette TV, remet l'écran d'accueil et les animations d'origine." "Restore: re-enables everything the kit disabled on this TV, puts back the original home screen and animations." "White"
    if (-not (YesNo "Continuer ?" "Continue?" $true)) { return }
    foreach ($p in $st.disabled) {
        $r = (Sh "pm enable $p") -join " "
        if ($r -match "enabled") { Ok $p $p }
        else { Write-Host ("  - " + $p + (T " : déjà actif ou introuvable, ignoré" " : already enabled or not found, skipped")) -ForegroundColor DarkGray }
    }
    if ($st.anim) {
        foreach ($pair in @(@("window_animation_scale",$st.anim.window),@("transition_animation_scale",$st.anim.transition),@("animator_duration_scale",$st.anim.animator))) {
            if ($pair[1] -and $pair[1] -ne "null") { Sh "settings put global $($pair[0]) $($pair[1])" | Out-Null } else { Sh "settings delete global $($pair[0])" | Out-Null }
        }
        Ok "Animations d'origine" "Original animations"
    }
    if ($st.original_home -and $st.original_home -notlike "$ZenPkg/*") { Sh "cmd package set-home-activity $($st.original_home)" | Out-Null; Set-HomeRole ($st.original_home -replace "/.*$", ""); Ok "Écran d'accueil : $($st.original_home)" "Home screen: $($st.original_home)" }
    $zen = @(Get-Packages "") -contains $ZenPkg
    if ($zen) {
        if (YesNo "Désinstaller Zen Home ?" "Uninstall Zen Home?" $true) { A uninstall $ZenPkg | Out-Null; Ok "Zen Home désinstallé" "Zen Home uninstalled" }
        foreach ($k in "zenhome_title_b64","zenhome_title_mode","zenhome_layout","zenhome_dock","zenhome_rev","zenhome_interval") { Sh "settings delete global $k" | Out-Null }
        Sh "rm -rf /sdcard/ZenHome /sdcard/Android/data/$ZenPkg/files/ZenHome" | Out-Null
    }
    $st.disabled = @(); $st.launcher_disabled = $null
    Save-State $st
    Sh "input keyevent KEYCODE_HOME" | Out-Null
    Start-Sleep 6
    Capture-TV "after_restore" | Out-Null
    Ok "Restauration terminée. Redémarrez la TV pour finir proprement." "Restore done. Restart the TV to finish cleanly."
}

# ---------------------------------------------------------------- menu
function Menu-Loop {
while ($true) {
    Clear-Host
    Write-Host "  ╔══════════════════════════════════════════════╗" -ForegroundColor DarkCyan
    Write-Host ("  ║   " + (T "Kit TV Android - allègement + Zen Home   " "Android TV kit - slimming + Zen Home      ") + "  ║") -ForegroundColor DarkCyan
    Write-Host "  ╚══════════════════════════════════════════════╝" -ForegroundColor DarkCyan
    if (Test-Path $ConfFile) { $c = Get-Content $ConfFile -Raw | ConvertFrom-Json; Write-Host ("   TV : " + $c.label + "  (" + $c.target + ")") -ForegroundColor Gray }
    else { Say "   Aucune TV choisie" "   No TV selected" "DarkGray" }
    Write-Host ""
    Write-Host ("   1. " + (T "Diagnostic + sauvegarde (ne modifie rien)" "Diagnosis + backup (changes nothing)"))
    Write-Host ("   2. " + (T "Alléger : pubs, télémétrie, applis inutiles" "Slim down: ads, telemetry, useless apps"))
    Write-Host ("   3. " + (T "Installer / mettre à jour Zen Home" "Install / update Zen Home"))
    Write-Host ("   4. " + (T "Mettre mes propres photos" "Use my own photos"))
    Write-Host ("   5. " + (T "Capture d'écran de la TV" "Take a TV screenshot"))
    Write-Host ("   6. " + (T "Tout restaurer comme avant" "Restore everything as before"))
    Write-Host ("   7. " + (T "Choisir une autre TV" "Choose another TV"))
    Write-Host ("   0. " + (T "Quitter" "Quit"))
    Write-Host ""
    $ch = (Read-Host (T "Votre choix" "Your choice")).Trim()
    if ($ch -eq "0") { break }
    if ($ch -eq "7") { if (Test-Path $ConfFile) { Remove-Item $ConfFile }; [void](Choose-TV); Pause-Kit; continue }
    if ($ch -notin @("1","2","3","4","5","6")) { continue }
    New-Item -ItemType Directory -Force (Join-Path $Saves "logs") | Out-Null
    $log = Join-Path $Saves ("logs\log_" + (Get-Date -Format "yyyyMMdd") + ".txt")
    Start-Transcript -Path $log -Append | Out-Null
    try {
        if (Ensure-TV) {
            switch ($ch) {
                "1" { [void](Do-Backup) }
                "2" { Do-Slim }
                "3" { Do-Launcher }
                "4" { Do-Photos }
                "5" { $f = Capture-TV "screenshot"; if ($f -and (Test-Path $f)) { Start-Process $f } }
                "6" { Do-Restore }
            }
        }
    } catch { Err "Erreur : $_" "Error: $_" }
    Stop-Transcript | Out-Null
    Pause-Kit
}
}

# ---------------------------------------------------------------- commands without a menu
# TV given on the command line: connect, show its identity, save it (like Choose-TV, without questions).
function Select-CliTV {
    if (-not (Connect-Target $script:CliTv)) { Err "Connexion impossible à $($script:CliTv)." "Could not connect to $($script:CliTv)."; return $false }
    $info = Get-TvIdentity
    Say "Appareil trouvé :" "Device found:" "White"
    Write-Host ("   {0} {1}  ({2})  - Android {3}, patch {4}" -f $info.Brand, $info.Model, $info.Name, $info.Android, $info.Patch)
    Write-Host ("   ID : {0}" -f $info.Id)
    if (Test-Path $ConfFile) {
        $c = Get-Content $ConfFile -Raw | ConvertFrom-Json
        if ($c.target -eq $script:T_ -and $c.id -ne $info.Id) {
            Err "SÉCURITÉ : à cette adresse, l'appareil n'est plus la TV enregistrée. Rien n'a été fait. Pour changer de TV, lancez le menu (option 7)." "SAFETY: the device at this address is no longer the saved TV. Nothing was done. To switch TV, use the menu (option 7)."
            & $adb disconnect $script:T_ | Out-Null
            return $false
        }
    }
    $script:Id = $info.Id; $script:Info = $info
    @{ target = $script:T_; id = $info.Id; label = "$($info.Brand) $($info.Model)" } | ConvertTo-Json | Set-Content $ConfFile -Encoding UTF8
    return $true
}

function Do-Update {
    if (-not (Test-Path $ApkPath)) { Err "ZenHome.apk introuvable dans dist\" "ZenHome.apk not found in dist\"; return }
    if (-not (Test-ZenCompat)) { return }
    if (-not (@(Get-Packages "") -contains $ZenPkg)) { Err "Zen Home n'est pas installé sur cette TV : utilisez « install »." "Zen Home is not installed on this TV: use 'install'."; return }
    Do-LauncherUpdateOnly
}

function Do-SafeMode([string]$mode) {
    if ($mode -eq "status") {
        $v = ((Sh "settings get global zenhome_safe") -join "").Trim()
        Say "zenhome_safe = $v" "zenhome_safe = $v" "White"
        return
    }
    $v = if ($mode -eq "on") { 1 } else { 0 }
    Sh "settings put global zenhome_safe $v" | Out-Null
    Sh "am force-stop $ZenPkg" | Out-Null
    Sh "am start -a android.intent.action.MAIN -c android.intent.category.HOME -n $ZenPkg/.Home" | Out-Null
    Ok "Mode sans échec $mode : zenhome_safe = $v, accueil relancé." "Safe mode ${mode}: zenhome_safe = $v, home restarted."
}

function Do-Status {
    $i = $script:Info
    Write-Host ""
    Write-Host ("   {0} {1}  ({2})  - Android {3} (SDK {4}), patch {5}" -f $i.Brand, $i.Model, $i.Name, $i.Android, $i.Sdk, $i.Patch)
    Write-Host ("   ID : {0}" -f $i.Id)
    Write-Host ("   {0} : {1}" -f (T "Accueil actuel" "Current home"), (Get-Home))
    if (@(Get-Packages "") -contains $ZenPkg) {
        $pk = (Sh "dumpsys package $ZenPkg") -join "`n"
        $name = if ($pk -match 'versionName=(\S+)') { $Matches[1] } else { "?" }
        $code = if ($pk -match 'versionCode=(\d+)') { $Matches[1] } else { "?" }
        Ok "Zen Home installé (versionName=$name, versionCode=$code)" "Zen Home installed (versionName=$name, versionCode=$code)"
        Write-Host ("   zenhome_safe = {0}" -f (((Sh "settings get global zenhome_safe") -join "").Trim()))
        Write-Host ("   {0} : http://{1}:8080" -f (T "Panneau web" "Web panel"), (($script:T_ -split ":")[0]))
    } else { Warn "Zen Home n'est pas installé." "Zen Home is not installed." }
}

function Invoke-Cli {
    if ($script:Cmd -eq "pair") {
        & $adb pair $script:CliTv $script:A1 2>&1 | ForEach-Object { "$_" }
        if ($LASTEXITCODE -ne 0) { $script:Failed = $true }
        Say "Jumelage fait ? Lancez maintenant la commande avec l'IP:port de CONNEXION (écran Débogage sans fil)." "Paired? Now run the command with the CONNECTION IP:port (Wireless debugging screen)." "DarkGray"
        return
    }
    if ($script:CliTv) { if (-not (Select-CliTV)) { $script:Failed = $true; return } }
    elseif (-not (Test-Path $ConfFile)) { Err "Aucune TV enregistrée : ajoutez son adresse IP à la commande." "No saved TV: add its IP address to the command."; return }
    elseif (-not (Ensure-TV)) { $script:Failed = $true; return }
    switch ($script:Cmd) {
        "install"    { Do-Launcher }
        "update"     { Do-Update }
        "backup"     { [void](Do-Backup) }
        "slim"       { Do-Slim }
        "photos"     { Do-Photos }
        "screenshot" { [void](Capture-TV "screenshot") }
        "restore"    { Do-Restore }
        "safe-mode"  { Do-SafeMode $script:A1 }
        "status"     { Do-Status }
    }
}

if (-not $script:Cmd -or $script:Cmd -eq "menu") { Menu-Loop }
else {
    New-Item -ItemType Directory -Force (Join-Path $Saves "logs") | Out-Null
    Start-Transcript -Path (Join-Path $Saves ("logs\log_" + (Get-Date -Format "yyyyMMdd") + ".txt")) -Append | Out-Null
    try { Invoke-Cli } catch { Err "Erreur : $_" "Error: $_" }
    Stop-Transcript | Out-Null
    if ($script:Failed) { exit 1 }
}
