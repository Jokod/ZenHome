#!/usr/bin/env bash
# =====================================================================
#  Android TV kit - reversible debloat + Zen Home launcher
#  macOS / Linux (bash 3.2+), started by install/macos/start.command or install/linux/start.sh
#  Same program as unbloat.ps1: same lists, same backup file names.
# =====================================================================
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
LISTS="$ROOT/toolkit/lists"
# User data (backups, photos, adb, chosen TV). In the repository: next to the kit.
# Started by install.sh / install.ps1: ZEN_DATA points to a separate folder, outside the downloaded kit.
DATA="${ZEN_DATA:-$ROOT}"
case "$DATA" in /*) ;; *) echo "ZEN_DATA doit être un chemin absolu / ZEN_DATA must be an absolute path" >&2; exit 2 ;; esac
LOCAL="$DATA/.local"            # data specific to this machine (ignored by git)
TOOLS="$LOCAL"                 # adb: $LOCAL/platform-tools
SAVES="$DATA/backups"
APK_PATH="$ROOT/dist/ZenHome.apk"
PHOTOS_DIR="$DATA/photos"
CONF_FILE="$LOCAL/tv.json"
ZEN_PKG="tv.zenhome"
ZEN_MIN_SDK=21   # minSdkVersion of the APK (Android 5.0): release-check verifies it matches the manifest
GTV_FALLBACK="com.google.android.tungsten.setupwraith"   # Google TV fallback home screen

LANG_FR=0
case "${LC_ALL:-${LC_MESSAGES:-${LANG:-}}}" in fr*) LANG_FR=1 ;; esac
if [ "$(uname)" = "Darwin" ]; then
    case "$(defaults read -g AppleLocale 2>/dev/null)" in fr*) LANG_FR=1 ;; esac
fi

if [ -t 1 ]; then
    C_Gray=$'\033[0;37m'; C_DarkGray=$'\033[0;90m'; C_White=$'\033[1;37m'; C_Cyan=$'\033[0;36m'
    C_DarkCyan=$'\033[0;36m'; C_Green=$'\033[0;32m'; C_Yellow=$'\033[0;33m'; C_Red=$'\033[0;31m'; C_0=$'\033[0m'
else
    # shellcheck disable=SC2034  # the colors are read indirectly by color(): eval "$C_<name>"
    C_Gray=; C_DarkGray=; C_White=; C_Cyan=; C_DarkCyan=; C_Green=; C_Yellow=; C_Red=; C_0=
fi
color() { eval "printf '%s' \"\$C_$1\""; }

T()    { if [ "$LANG_FR" = 1 ]; then printf '%s' "$1"; else printf '%s' "$2"; fi; }
Say()  { printf '%s%s%s\n' "$(color "${3:-Gray}")" "$(T "$1" "$2")" "$C_0"; }
Ok()   { Say "  ✔ $1" "  ✔ $2" Green; }
Warn() { Say "  ! $1" "  ! $2" Yellow; }
ZEN_FAILED=0   # set to 1 as soon as an error is printed: exit code of the commands without a menu
Err()  { ZEN_FAILED=1; Say "  ✖ $1" "  ✖ $2" Red; }
# ZEN_YES=1 (--yes option): ask nothing, every answer takes its default.
ZEN_YES="${ZEN_YES:-0}"
Ask()  { local r; [ "$ZEN_YES" = 1 ] && return 0; printf '%s: ' "$(T "$1" "$2")" >&2; IFS= read -r r; printf '%s' "$r"; }
YesNo() {
    local sfx r
    if [ "$ZEN_YES" = 1 ]; then [ "${3:-1}" = 1 ]; return; fi
    if [ "${3:-1}" = 1 ]; then sfx="$(T " [O/n]" " [Y/n]")"; else sfx="$(T " [o/N]" " [y/N]")"; fi
    printf '%s%s: ' "$(T "$1" "$2")" "$sfx" >&2
    IFS= read -r r
    r="$(printf '%s' "$r" | tr -d '[:space:]' | tr '[:upper:]' '[:lower:]')"
    [ -z "$r" ] && { [ "${3:-1}" = 1 ]; return; }
    case "$r" in o|oui|y|yes) return 0 ;; *) return 1 ;; esac
}
Pause_Kit() { printf '\n%s' "$(T "Entrée pour revenir au menu" "Press Enter to go back to the menu")"; read -r _; }
trim() { printf '%s' "$1" | sed -e 's/^[[:space:]]*//' -e 's/[[:space:]]*$//'; }
trim_all() { sed -e 's/^[[:space:]]*//' -e 's/[[:space:]]*$//'; }
now()  { date +%Y%m%d_%H%M%S; }
open_path() { if command -v open >/dev/null 2>&1 && [ "$(uname)" = "Darwin" ]; then open "$1"; elif command -v xdg-open >/dev/null 2>&1; then xdg-open "$1" >/dev/null 2>&1 & fi; }

# ---------------------------------------------------------------- command line
# unbloat.sh                         interactive menu
# unbloat.sh <IP>                    installs Zen Home on the TV
# unbloat.sh <command> [IP] [...]    one action, no menu
KIT_VERSION="dev"
[ -r "$ROOT/VERSION" ] && KIT_VERSION="$(tr -d '[:space:]' < "$ROOT/VERSION")"
CLI_CMD=""; CLI_TV=""; CLI_A1=""; ZEN_ALLOW_PUBLIC="${ZEN_ALLOW_PUBLIC:-0}"

Usage() {
    local u
    u="$(T "Usage :
  unbloat.sh                        menu interactif
  unbloat.sh IP                     installe Zen Home sur la TV (IP ou IP:port)
  unbloat.sh COMMANDE [IP] [OPTIONS]

Commandes :
  install        installer ou mettre à jour Zen Home (assistant)
  update         mettre à jour l'APK seulement, réglages conservés
  backup         diagnostic et sauvegarde (ne modifie rien)
  slim           alléger : pubs, télémétrie, applis inutiles (réversible)
  photos         envoyer vos photos (dossier photos/)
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
  -h, --help           cette aide" "Usage:
  unbloat.sh                        interactive menu
  unbloat.sh IP                     install Zen Home on the TV (IP or IP:port)
  unbloat.sh COMMAND [IP] [OPTIONS]

Commands:
  install        install or update Zen Home (wizard)
  update         update the APK only, settings kept
  backup         diagnosis and backup (changes nothing)
  slim           slim down: ads, telemetry, useless apps (reversible)
  photos         send your photos (photos/ folder)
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
  -h, --help           this help")"
    printf '%s\n' "$u"
}
Cli_Die() { Err "$1" "$2"; Say "   Aide : unbloat.sh --help" "   Help: unbloat.sh --help" DarkGray; exit 2; }

# Dotted-quad IPv4, optional port
Looks_Like_Target() { printf '%s' "$1" | grep -Eq '^[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+(:[0-9]+)?$'; }
# Private address (10/8, 172.16/12, 192.168/16, link-local 169.254/16, loopback 127/8): a TV is always at home.
Valid_Target() {
    local ip="${1%%:*}" port="" o1 o2 o3 o4 rest o
    # No leading zero: adb (inet_aton) would read "010" as octal, so 010.0.0.1 would be 8.0.0.1, a public address.
    printf '%s' "$1" | grep -Eq '^(0|[1-9][0-9]{0,2})(\.(0|[1-9][0-9]{0,2})){3}(:[1-9][0-9]{0,4})?$' || return 1
    case "$1" in *:*) port="${1#*:}" ;; esac
    rest="$ip"; o1="${rest%%.*}"; rest="${rest#*.}"; o2="${rest%%.*}"; rest="${rest#*.}"; o3="${rest%%.*}"; o4="${rest#*.}"
    for o in "$o1" "$o2" "$o3" "$o4"; do
        [ "$((10#$o))" -le 255 ] || return 1
    done
    if [ -n "$port" ]; then [ "$((10#$port))" -le 65535 ] || return 1; fi
    [ "$ZEN_ALLOW_PUBLIC" = 1 ] && return 0
    o1=$((10#$o1)); o2=$((10#$o2))
    case "$o1.$o2" in 10.*|192.168|169.254|127.*) return 0 ;; esac
    [ "$o1" = 172 ] && [ "$o2" -ge 16 ] && [ "$o2" -le 31 ]
}

Parse_Args() {
    local a
    while [ $# -gt 0 ]; do
        a="$1"; shift
        case "$a" in
            -h|--help) CLI_CMD="help" ;;
            -y|--yes) ZEN_YES=1 ;;
            --allow-public-ip) ZEN_ALLOW_PUBLIC=1 ;;
            --lang) [ $# -gt 0 ] || Cli_Die "--lang demande fr ou en." "--lang needs fr or en."
                    case "$1" in fr) LANG_FR=1 ;; en) LANG_FR=0 ;; *) Cli_Die "--lang : fr ou en." "--lang: fr or en." ;; esac; shift ;;
            --lang=fr) LANG_FR=1 ;;
            --lang=en) LANG_FR=0 ;;
            -*) Cli_Die "Option inconnue : $a" "Unknown option: $a" ;;
            *)
                if Looks_Like_Target "$a"; then
                    [ -z "$CLI_TV" ] || Cli_Die "Une seule adresse à la fois." "Only one address at a time."
                    CLI_TV="$a"
                elif [ -z "$CLI_CMD" ]; then
                    case "$a" in
                        install|update|backup|slim|photos|screenshot|restore|safe-mode|status|pair|version|help|menu) CLI_CMD="$a" ;;
                        *) Cli_Die "Commande inconnue : $a" "Unknown command: $a" ;;
                    esac
                elif [ -z "$CLI_A1" ]; then CLI_A1="$a"
                else Cli_Die "Argument en trop : $a" "Unexpected argument: $a"
                fi ;;
        esac
    done
    # a lone address means install Zen Home
    if [ -z "$CLI_CMD" ] && [ -n "$CLI_TV" ]; then CLI_CMD="install"; fi
    if [ -n "$CLI_TV" ] && ! Valid_Target "$CLI_TV"; then
        Cli_Die "Adresse refusée : $CLI_TV (IPv4 d'un réseau local attendue, ex. 192.168.1.50)." "Address refused: $CLI_TV (a local-network IPv4 is expected, e.g. 192.168.1.50)."
    fi
    case "$CLI_CMD" in
        safe-mode) case "$CLI_A1" in on|off|status) ;; *) Cli_Die "safe-mode demande on, off ou status." "safe-mode needs on, off or status." ;; esac ;;
        pair) if [ -z "$CLI_TV" ] || ! printf '%s' "$CLI_A1" | grep -Eq '^[0-9]{6}$'; then Cli_Die "pair demande IP:PORT et le code à 6 chiffres." "pair needs IP:PORT and the 6-digit code."; fi ;;
    esac
}
Parse_Args "$@"
case "$CLI_CMD" in
    help) Usage; exit 0 ;;
    version) printf 'Zen Home kit %s\n' "$KIT_VERSION"; exit 0 ;;
esac
# Without a terminal (pipe, cron...) any question would go unanswered: --yes is required.
if [ "$ZEN_YES" != 1 ] && [ ! -t 0 ]; then
    Err "Pas de terminal pour répondre aux questions : ajoutez --yes." "No terminal to answer questions: add --yes."
    exit 2
fi

# ---------------------------------------------------------------- migration
# Older kit versions kept mes_photos/, sauvegardes/, outils/, .build-tools/, config_tv.json
# and the signing key elsewhere. They are moved without ever overwriting.
Merge_Dir() {   # Merge_Dir old new: moves what is missing, removes the old folder if empty
    local old="$1" new="$2" f base
    [ -d "$old" ] || return 0
    mkdir -p "$new"
    for f in "$old"/* "$old"/.[!.]*; do
        [ -e "$f" ] || continue
        base="$(basename "$f")"
        [ "$base" = "LISEZMOI_README.txt" ] && { rm -f "$f"; continue; }
        [ -e "$new/$base" ] || mv "$f" "$new/$base"
    done
    rmdir "$old" 2>/dev/null
    return 0
}
Migrate_Legacy() {
    local moved=0
    mkdir -p "$LOCAL"
    [ -d "$ROOT/sauvegardes" ] && { Merge_Dir "$ROOT/sauvegardes" "$ROOT/backups"; moved=1; }
    [ -d "$ROOT/mes_photos" ]  && { Merge_Dir "$ROOT/mes_photos" "$ROOT/photos"; moved=1; }
    [ -d "$ROOT/outils" ]      && { Merge_Dir "$ROOT/outils" "$LOCAL"; moved=1; }
    [ -d "$ROOT/.build-tools" ] && { Merge_Dir "$ROOT/.build-tools" "$LOCAL/build-tools"; moved=1; }
    if [ -f "$ROOT/config_tv.json" ] && [ ! -e "$LOCAL/tv.json" ]; then mv "$ROOT/config_tv.json" "$LOCAL/tv.json"; moved=1; fi
    if [ -f "$ROOT/ecran-accueil/source/key.jks" ] && [ ! -e "$LOCAL/key.jks" ]; then mv "$ROOT/ecran-accueil/source/key.jks" "$LOCAL/key.jks"; moved=1; fi
    rmdir "$ROOT/ecran-accueil/source" "$ROOT/ecran-accueil" "$ROOT/scripts/listes" "$ROOT/scripts" 2>/dev/null
    [ "$moved" = 1 ] && Ok "Anciens dossiers déplacés (photos/, backups/, .local/)" "Old folders moved (photos/, backups/, .local/)"
    mkdir -p "$TOOLS" "$SAVES"
}
# Old file names in backups/<series>/ (state, screenshots, backups, logs) -> English names.
Rn() { [ -e "$1" ] && [ ! -e "$2" ] && mv "$1" "$2"; return 0; }
Migrate_Backup_Names() {
    local tv b nb f old new
    [ -d "$SAVES" ] || return 0
    for tv in "$SAVES"/*/; do
        [ -d "$tv" ] || continue
        tv="${tv%/}"
        [ "$(basename "$tv")" = "logs" ] && continue
        if [ -f "$tv/etat_kit.json" ] && [ ! -e "$tv/state.json" ]; then
            sed -e 's/sauvegardes/backups/g' -e 's/sauvegarde_/backup_/g' "$tv/etat_kit.json" > "$tv/state.json" && rm -f "$tv/etat_kit.json"
        fi
        Rn "$tv/captures" "$tv/screenshots"
        for f in "$tv"/screenshots/*.png; do
            [ -e "$f" ] || continue
            for old in etat_initial:initial_state avant_allegement:before_slimming apres_allegement:after_slimming photos_perso:custom_photos apres_restauration:after_restore; do
                case "$f" in *"_${old%%:*}.png") Rn "$f" "${f%"_${old%%:*}.png"}_${old##*:}.png"; break ;; esac
            done
            case "$f" in *_capture.png) Rn "$f" "${f%_capture.png}_screenshot.png" ;; esac
        done
        for b in "$tv"/sauvegarde_*; do
            [ -d "$b" ] || continue
            for old in appareil.txt:device.txt paquets_tous.txt:packages_all.txt paquets_desactives.txt:packages_disabled.txt paquets_installes_par_vous.txt:packages_user.txt ecran_accueil.txt:home_screen.txt stockage.txt:storage.txt processus.txt:processes.txt capture.png:screenshot.png RESUME.txt:SUMMARY.txt; do
                Rn "$b/${old%%:*}" "$b/${old##*:}"
            done
            nb="$tv/backup_${b##*/sauvegarde_}"
            Rn "$b" "$nb"
        done
    done
    for f in "$SAVES"/journal_*.txt; do
        [ -e "$f" ] || continue
        mkdir -p "$SAVES/logs"
        Rn "$f" "$SAVES/logs/log_$(basename "$f" .txt | sed 's/^journal_//').txt"
    done
}
Migrate_Legacy
Migrate_Backup_Names

# ---------------------------------------------------------------- minimal JSON
# Also reads the files written by unbloat.ps1 (BOM, multi-line ConvertTo-Json).
BOM="$(printf '\357\273\277')"
json_flat() { LC_ALL=C sed "1s/^$BOM//" "$1" | tr -d '\r\n'; }
json_str() {
    json_flat "$1" | LC_ALL=C grep -oE "\"$2\"[[:space:]]*:[[:space:]]*\"([^\"\\\\]|\\\\.)*\"" | head -n 1 \
        | LC_ALL=C sed -e 's/^[^:]*:[[:space:]]*"//' -e 's/"$//' -e 's/\\"/"/g' -e 's/\\\\/\\/g'
}
json_arr() {
    local flat; flat="$(json_flat "$1")"
    if printf '%s' "$flat" | grep -q "\"$2\"[[:space:]]*:[[:space:]]*\["; then
        printf '%s' "$flat" | LC_ALL=C grep -o "\"$2\"[[:space:]]*:[[:space:]]*\[[^]]*\]" | head -n 1 \
            | LC_ALL=C sed 's/^[^[]*\[//' | LC_ALL=C grep -o '"[^"]*"' | tr -d '"'
    else
        json_str "$1" "$2"
    fi
}
jq_s() { if [ -z "$1" ]; then printf 'null'; else printf '"%s"' "$(printf '%s' "$1" | sed -e 's/\\/\\\\/g' -e 's/"/\\"/g')"; fi; }

# ---------------------------------------------------------------- ADB
Sha256_Of() {
    if command -v sha256sum >/dev/null 2>&1; then sha256sum "$1" | cut -d' ' -f1
    elif command -v shasum >/dev/null 2>&1; then shasum -a 256 "$1" | cut -d' ' -f1
    else openssl dgst -sha256 "$1" | sed 's/^.*= //'; fi
}
# adb: the kit's own, else the system's, else a download of the version pinned in toolkit/adb-pins.txt
# (HTTPS only, SHA-256 verified before any extraction).
Get_Adb() {
    local p="$TOOLS/platform-tools/adb" os ver want got zip tmp url
    if [ -x "$p" ]; then printf '%s' "$p"; return; fi
    if command -v adb >/dev/null 2>&1; then command -v adb; return; fi
    case "$(uname)" in Darwin) os=darwin ;; *) os=linux ;; esac
    read -r ver want <<EOF2
$(awk -v os="$os" '$1 !~ /^#/ && $2 == os { print $1, $3; exit }' "$ROOT/toolkit/adb-pins.txt" 2>/dev/null)
EOF2
    if [ -z "${ver:-}" ] || [ -z "${want:-}" ]; then Err "toolkit/adb-pins.txt illisible : adb non téléchargé." "toolkit/adb-pins.txt unreadable: adb not downloaded." >&2; return; fi
    Say "Téléchargement d'ADB $ver, outil officiel de Google (environ 7 Mo)..." "Downloading ADB $ver, Google's official tool (about 7 MB)..." Cyan >&2
    mkdir -p "$TOOLS"
    tmp="$(mktemp -d "$TOOLS/dl.XXXXXX")" || return
    zip="$tmp/platform-tools.zip"
    url="https://dl.google.com/android/repository/platform-tools_${ver}-${os}.zip"
    if command -v curl >/dev/null 2>&1; then curl --proto '=https' --tlsv1.2 -fsSL -o "$zip" "$url"
    else wget -q --https-only -O "$zip" "$url"; fi \
        || { Err "Téléchargement d'ADB impossible." "Could not download ADB." >&2; rm -rf "$tmp"; return; }
    got="$(Sha256_Of "$zip" 2>/dev/null)"
    if [ "$got" != "$want" ]; then
        Err "Empreinte SHA-256 d'ADB incorrecte : fichier rejeté." "ADB SHA-256 mismatch: file rejected." >&2
        rm -rf "$tmp"; return
    fi
    unzip -q -o "$zip" -d "$tmp" && rm -rf "$TOOLS/platform-tools" && mv "$tmp/platform-tools" "$TOOLS/platform-tools"
    rm -rf "$tmp"
    printf '%s' "$p"
}
ADB="$(Get_Adb)"
if [ ! -x "$ADB" ] && ! command -v "$ADB" >/dev/null 2>&1; then
    Err "ADB introuvable et téléchargement impossible (curl/wget et unzip nécessaires)." "ADB not found and download failed (curl/wget and unzip required)."
    exit 1
fi
T_=""      # TV ip:port
ID=""      # unique TV identifier

A()    { "$ADB" -s "$T_" "$@" 2>&1 | tr -d '\r'; }
Sh()   { A shell "$1"; }
Prop() { trim "$(Sh "getprop $1" | tr -d '\n')"; }

Get_TvIdentity() {
    local serial aid id
    serial="$(Prop ro.serialno)"
    if [ -z "$serial" ] || [ "$serial" = "unknown" ]; then serial="$(Prop ro.boot.serialno)"; fi
    aid="$(trim "$(Sh "settings get secure android_id" | tr -d '\n')")"
    if [ -n "$serial" ] && [ "$serial" != "unknown" ]; then id="$serial"; else id="aid-$aid"; fi
    INFO_Id="$(printf '%s' "$id" | sed 's/[^A-Za-z0-9_-]/_/g')"
    INFO_Brand="$(Prop ro.product.brand)"; INFO_Model="$(Prop ro.product.model)"
    INFO_Manufacturer="$(Prop ro.product.manufacturer)"
    INFO_Android="$(Prop ro.build.version.release)"; INFO_Sdk="$(Prop ro.build.version.sdk)"
    # shellcheck disable=SC2034  # INFO_Build is kept with the other device facts
    INFO_Patch="$(Prop ro.build.version.security_patch)"; INFO_Build="$(Prop ro.build.display.id)"
    INFO_Name="$(trim "$(Sh "settings get global device_name" | tr -d '\n')")"
}

Connect_Target() {
    local target="$1" i st out asked=0 refused=0 unreach=0
    case "$target" in *:*) ;; *) target="$target:5555" ;; esac
    T_="$target"
    i=0
    while [ $i -lt 60 ]; do
        out="$("$ADB" connect "$target" 2>&1 | tr -d '\r' | tr '\n' ' ')"
        st="$("$ADB" -s "$target" get-state 2>&1 | tr -d '\r\n')"
        case "$st" in device*) return 0 ;; esac
        # tell apart: reachable TV waiting for authorization / TV refusing (network debugging off) / unreachable TV
        case "$out $st" in
            *unauthorized*|*authenticate*)
                [ $asked = 0 ] && { Say ">>> Regardez la TV : « Autoriser le débogage ? » doit s'afficher. Cochez « Toujours autoriser » puis OK." ">>> Look at the TV: 'Allow debugging?' should appear. Tick 'Always allow' then OK." Cyan; asked=1; } ;;
            *refused*|*10061*)
                refused=$((refused + 1))
                if [ $refused -ge 3 ]; then
                    Err "La TV répond mais refuse la connexion : son débogage réseau n'est pas actif." "The TV answers but refuses the connection: its network debugging is not enabled."
                    Say "   Dans les options pour les développeurs, activez « Débogage ADB réseau » (ou « ADB over network »). Sur Android 11 et plus, utilisez « Débogage sans fil » et le jumelage par code." "   In developer options, enable 'Network ADB debugging' (or 'ADB over network'). On Android 11 and later, use 'Wireless debugging' and pairing with a code." DarkGray
                    return 1
                fi ;;
            *"timed out"*|*10060*|*nreachable*|*10065*|*"No route"*)
                unreach=$((unreach + 1))
                if [ $unreach -ge 2 ]; then
                    Err "Aucun appareil ne répond à l'adresse $target." "No device answers at $target."
                    Say "   Vérifiez l'adresse IP, que la TV est allumée (pas en veille) et sur le même réseau que l'ordinateur (pas un réseau invité). Un VPN sur l'ordinateur peut aussi bloquer." "   Check the IP address, that the TV is on (not in standby) and on the same network as the computer (not a guest network). A VPN on the computer can also block it." DarkGray
                    return 1
                fi ;;
            *)
                [ $i -eq 1 ] && [ $asked = 0 ] && { Say ">>> Regardez la TV : si « Autoriser le débogage ? » s'affiche, cochez « Toujours autoriser » puis OK." ">>> Look at the TV: if 'Allow debugging?' appears, tick 'Always allow' then OK." Cyan; asked=1; } ;;
        esac
        sleep 2
        i=$((i + 1))
    done
    return 1
}

Choose_TV() {
    local ip pp code cp
    echo
    Say "Trouvez l'adresse IP de la TV : Paramètres > Réseau (ou À propos > État)." "Find the TV's IP address: Settings > Network (or About > Status)." Cyan
    Say "Le débogage ADB doit être activé (voir README)." "ADB debugging must be enabled (see README)." DarkGray
    ip="$(trim "$(Ask "Adresse IP de la TV (ex. 192.168.1.50)" "TV IP address (e.g. 192.168.1.50)")")"
    [ -z "$ip" ] && return 1
    if ! Connect_Target "$ip"; then
        Err "Connexion impossible." "Could not connect."
        if YesNo "Votre TV affiche-t-elle un code de jumelage (Débogage sans fil, Android 11+) ?" "Does your TV show a pairing code (Wireless debugging, Android 11+)?" 0; then
            pp="$(trim "$(Ask "IP:port de JUMELAGE affiché sur la TV" "PAIRING IP:port shown on the TV")")"
            code="$(trim "$(Ask "Code de jumelage" "Pairing code")")"
            "$ADB" pair "$pp" "$code"
            cp="$(trim "$(Ask "IP:port de CONNEXION (écran Débogage sans fil)" "CONNECTION IP:port (Wireless debugging screen)")")"
            if ! Connect_Target "$cp"; then Err "Toujours impossible. Voir README > Dépannage." "Still failing. See README > Troubleshooting."; return 1; fi
        else return 1; fi
    fi
    Get_TvIdentity
    echo
    Say "Appareil trouvé :" "Device found:" White
    printf '   %s %s  (%s)  - Android %s, patch %s\n' "$INFO_Brand" "$INFO_Model" "$INFO_Name" "$INFO_Android" "$INFO_Patch"
    printf '   ID : %s\n' "$INFO_Id"
    if ! YesNo "Est-ce bien la TV que vous voulez modifier ?" "Is this the TV you want to modify?" 1; then
        "$ADB" disconnect "$T_" >/dev/null 2>&1; T_=""; return 1
    fi
    ID="$INFO_Id"
    printf '{\n    "target":  %s,\n    "id":  %s,\n    "label":  %s\n}\n' "$(jq_s "$T_")" "$(jq_s "$INFO_Id")" "$(jq_s "$INFO_Brand $INFO_Model")" > "$CONF_FILE"
    Ok "TV enregistrée. Toutes les actions vérifieront qu'il s'agit bien d'elle." "TV saved. Every action will check it is the same TV."
    return 0
}

# Reconnects the saved TV and checks its identity before any action
Ensure_TV() {
    local c_target c_id c_label
    [ -f "$CONF_FILE" ] || { Choose_TV; return; }
    c_target="$(json_str "$CONF_FILE" target)"; c_id="$(json_str "$CONF_FILE" id)"; c_label="$(json_str "$CONF_FILE" label)"
    if ! Connect_Target "$c_target"; then
        Err "La TV $c_label ($c_target) ne répond pas. Allumée ? Même Wi-Fi ? IP changée ?" "TV $c_label ($c_target) is not answering. On? Same Wi-Fi? IP changed?"
        if [ "$ZEN_YES" != 1 ] && YesNo "Saisir une autre adresse ?" "Enter another address?" 1; then rm -f "$CONF_FILE"; Choose_TV; return; fi
        return 1
    fi
    Get_TvIdentity
    if [ "$INFO_Id" != "$c_id" ]; then
        Err "SÉCURITÉ : l'appareil à cette adresse n'est PAS la TV enregistrée ($INFO_Brand $INFO_Model). Rien n'a été fait." "SAFETY: the device at this address is NOT the saved TV ($INFO_Brand $INFO_Model). Nothing was done."
        "$ADB" disconnect "$T_" >/dev/null 2>&1
        return 1
    fi
    ID="$INFO_Id"
    Ok "TV vérifiée : $c_label" "TV verified: $c_label"
    return 0
}

# ---------------------------------------------------------------- state / backup
TvDir() { mkdir -p "$SAVES/$ID"; printf '%s' "$SAVES/$ID"; }
StateFile() { printf '%s/state.json' "$(TvDir)"; }
# state loaded into ST_* variables (ST_DISABLED = one package per line)
Get_State() {
    local f; f="$(StateFile)"
    ST_DISABLED=""; ST_HAS_ANIM=0; ST_ANIM_WINDOW=""; ST_ANIM_TRANSITION=""; ST_ANIM_ANIMATOR=""
    ST_ORIGINAL_HOME=""; ST_LAUNCHER_DISABLED=""; ST_BACKUP=""
    [ -f "$f" ] || return 0
    ST_DISABLED="$(json_arr "$f" disabled)"
    if json_flat "$f" | grep -q '"anim"[[:space:]]*:[[:space:]]*{'; then
        ST_HAS_ANIM=1
        ST_ANIM_WINDOW="$(json_str "$f" window)"; ST_ANIM_TRANSITION="$(json_str "$f" transition)"; ST_ANIM_ANIMATOR="$(json_str "$f" animator)"
    fi
    ST_ORIGINAL_HOME="$(json_str "$f" original_home)"
    ST_LAUNCHER_DISABLED="$(json_str "$f" launcher_disabled)"
    ST_BACKUP="$(json_str "$f" backup)"
}
Save_State() {
    local arr="" p anim="null"
    while IFS= read -r p; do [ -n "$p" ] && arr="$arr${arr:+,}
        $(jq_s "$p")"; done <<EOF
$ST_DISABLED
EOF
    if [ "$ST_HAS_ANIM" = 1 ]; then
        anim="{
        \"window\":  $(jq_s "$ST_ANIM_WINDOW"),
        \"transition\":  $(jq_s "$ST_ANIM_TRANSITION"),
        \"animator\":  $(jq_s "$ST_ANIM_ANIMATOR")
    }"
    fi
    cat > "$(StateFile)" <<EOF
{
    "disabled":  [$arr
    ],
    "anim":  $anim,
    "original_home":  $(jq_s "$ST_ORIGINAL_HOME"),
    "launcher_disabled":  $(jq_s "$ST_LAUNCHER_DISABLED"),
    "backup":  $(jq_s "$ST_BACKUP")
}
EOF
}
in_list() { printf '%s\n' "$2" | grep -qxF -- "$1"; }

Capture_TV() {
    local dir dest
    dir="$(TvDir)/screenshots"; mkdir -p "$dir"
    dest="$dir/$(now)_$1.png"
    A shell screencap -p /sdcard/_kit_cap.png >/dev/null
    A pull /sdcard/_kit_cap.png "$dest" >/dev/null
    A shell rm /sdcard/_kit_cap.png >/dev/null
    [ -f "$dest" ] && printf '%s   %s%s%s\n' "$C_DarkGray" "$(T "Capture : " "Screenshot: ")" "$dest" "$C_0" >&2
    CAPTURE="$dest"
}

# PERF_TOTAL / PERF_DISPO in MB, PERF_CPU in %
Get_Perf() {
    local mem top line tot idle
    mem="$(Sh "cat /proc/meminfo")"
    PERF_TOTAL="$(printf '%s\n' "$mem" | awk '/^MemTotal:/ { printf "%d", $2 / 1024 + 0.5 }')"; PERF_TOTAL="${PERF_TOTAL:-0}"
    PERF_DISPO="$(printf '%s\n' "$mem" | awk '/^MemAvailable:/ { printf "%d", $2 / 1024 + 0.5 }')"; PERF_DISPO="${PERF_DISPO:-0}"
    PERF_CPU=""
    top="$(Sh "top -b -n 1 -m 5")"
    line="$(printf '%s\n' "$top" | grep -o '[0-9][0-9]*%cpu.*[^0-9][0-9][0-9]*%idle' | head -n 1)"
    if [ -n "$line" ]; then
        tot="$(printf '%s' "$line" | sed 's/%cpu.*//')"
        idle="$(printf '%s' "$line" | sed 's/.*[^0-9]\([0-9][0-9]*\)%idle$/\1/')"
        PERF_CPU="$(awk -v t="$tot" -v i="$idle" 'BEGIN { if (t > 0) printf "%d", 100 * (1 - i / t) + 0.5 }')"
    fi
}

Get_Home() {
    local line
    line="$(Sh "cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME" \
        | sed -e 's/^[[:space:]]*//' -e 's/[[:space:]]*$//' | grep -E '^[A-Za-z0-9_.]+/[A-Za-z0-9_.$]+$' | tail -n 1)"
    case "$line" in ""|android/*) ;; *) printf '%s' "$line" ;; esac
}
Get_Packages() { Sh "pm list packages $1" | grep '^package:' | sed -e 's/^package://' -e 's/[[:space:]]*$//'; }

Do_Backup() {
    local quiet="${1:-0}" d homeAct wifi freq rssi speed wf sum
    d="$(TvDir)/backup_$(now)"
    mkdir -p "$d"
    Say "Sauvegarde de l'état de la TV (lecture seule)..." "Backing up the TV's state (read-only)..." Cyan
    {
        for k in Id Brand Model Manufacturer Android Sdk Patch Build Name; do eval "printf '%-12s : %s\n' \"$k\" \"\$INFO_$k\""; done
    } > "$d/device.txt"
    Sh "getprop" > "$d/getprop.txt"
    Sh "pm list packages -f" > "$d/packages_all.txt"
    Sh "pm list packages -d" > "$d/packages_disabled.txt"
    Sh "pm list packages -3" > "$d/packages_user.txt"
    for ns in global secure system; do Sh "settings list $ns" > "$d/settings_$ns.txt"; done
    homeAct="$(Get_Home)"
    printf '%s\n' "$homeAct" > "$d/home_screen.txt"
    Sh "df -h" > "$d/storage.txt"
    Sh "top -b -n 1 -m 25" > "$d/processes.txt"
    wifi="$(Sh "dumpsys wifi")"
    Get_Perf
    freq="$(printf '%s\n' "$wifi" | sed -n 's/.*Frequency: \([0-9][0-9]*\).*/\1/p' | head -n 1)"; freq="${freq:-0}"
    rssi="$(printf '%s\n' "$wifi" | sed -n 's/.*RSSI: \(-\{0,1\}[0-9][0-9]*\).*/\1/p' | head -n 1)"; rssi="${rssi:-0}"
    speed="$(printf '%s\n' "$wifi" | sed -n 's/.*Link speed: \([0-9][0-9]*\).*/\1/p' | head -n 1)"; speed="${speed:-0}"
    Get_State
    if [ -z "$ST_BACKUP" ]; then ST_BACKUP="$d"; ST_ORIGINAL_HOME="$homeAct"; fi   # 1st backup = original state
    if [ "$ST_HAS_ANIM" != 1 ]; then
        ST_HAS_ANIM=1
        ST_ANIM_WINDOW="$(trim "$(Sh "settings get global window_animation_scale" | tr -d '\n')")"
        ST_ANIM_TRANSITION="$(trim "$(Sh "settings get global transition_animation_scale" | tr -d '\n')")"
        ST_ANIM_ANIMATOR="$(trim "$(Sh "settings get global animator_duration_scale" | tr -d '\n')")"
    fi
    Save_State
    # what the kit disabled but the TV re-enabled by itself (common on Google TV)
    if [ -n "$ST_DISABLED" ]; then
        local offNow back="" q
        offNow="$(Get_Packages -d)"
        for q in $ST_DISABLED; do in_list "$q" "$offNow" || back="$back${back:+, }$q"; done
        [ -n "$back" ] && Warn "Réactivés par la TV depuis le passage du kit : $back. Relancez l'option 2 ou 3 si besoin." "Re-enabled by the TV since the kit ran: $back. Run option 2 or 3 again if needed."
    fi
    Capture_TV "initial_state"
    [ -f "$CAPTURE" ] && cp "$CAPTURE" "$d/screenshot.png"
    if [ "$freq" -gt 4000 ]; then wf="5 GHz"; elif [ "$freq" -gt 0 ]; then wf="2.4 GHz"; else wf="$(T "câble ou inconnu" "cable or unknown")"; fi
    sum="$(T "Appareil" "Device") : $INFO_Brand $INFO_Model - Android $INFO_Android (SDK $INFO_Sdk), patch $INFO_Patch
$(T "Écran d'accueil" "Home screen") : $homeAct
RAM : $PERF_DISPO / $PERF_TOTAL Mo $(T "disponibles" "available")
$(T "Processeur utilisé (instantané)" "CPU used (snapshot)") : $PERF_CPU %
Wi-Fi : $wf, $rssi dBm, $speed Mb/s"
    printf '%s\n' "$sum" > "$d/SUMMARY.txt"
    if [ "$quiet" != 1 ]; then echo; printf '%s\n' "$sum" | sed 's/^/   /'; fi
    if [ "$freq" -gt 0 ] && [ "$freq" -lt 3000 ]; then Warn "La TV est en Wi-Fi 2,4 GHz : préférez le 5 GHz ou un câble pour le streaming." "The TV uses 2.4 GHz Wi-Fi: prefer 5 GHz or a cable for streaming."; fi
    if [ "$PERF_TOTAL" -gt 0 ] && [ "$PERF_DISPO" -lt 400 ]; then Warn "Peu de mémoire disponible : l'allègement (menu 2) devrait aider." "Low available memory: slimming (menu 2) should help."; fi
    Ok "Sauvegarde : $d" "Backup: $d"
}
Ensure_Backup() { Get_State; if [ -z "$ST_BACKUP" ]; then Say "Première utilisation sur cette TV : sauvegarde d'abord." "First use on this TV: backing up first." Cyan; Do_Backup 1; fi; }

# ---------------------------------------------------------------- lists
# Fills L_PKGS[i] (space-separated packages), L_FR[i], L_EN[i]
Read_List() {
    local l pk fr en n=0
    L_PKGS=(); L_FR=(); L_EN=()
    while IFS= read -r l || [ -n "$l" ]; do
        l="$(trim "$(printf '%s' "$l" | LC_ALL=C sed "s/^$BOM//" | tr -d '\r')")"
        case "$l" in ""|"#"*) continue ;; esac
        # a line can group several packages of one feature: package1,package2 | ...
        pk="$(printf '%s' "$l" | cut -d'|' -f1 | tr ',' ' ' | xargs)"
        fr=""; en=""
        case "$l" in *"|"*) fr="$(trim "$(printf '%s' "$l" | cut -d'|' -f2)")" ;; esac
        case "$l" in *"|"*"|"*) en="$(trim "$(printf '%s' "$l" | cut -d'|' -f3)")" ;; esac
        [ -z "$pk" ] && continue
        L_PKGS[$n]="$pk"; L_FR[$n]="$fr"; L_EN[$n]="$en"; n=$((n + 1))
    done < "$LISTS/$1"
}
PROTECTED="android com.android.systemui com.android.settings com.android.tv.settings com.android.vending
com.google.android.gms com.google.android.gsf com.android.providers.settings com.android.providers.tv
com.google.android.webview com.android.webview com.android.bluetooth com.android.phone com.android.shell
com.android.packageinstaller com.google.android.packageinstaller com.android.inputdevices com.android.externalstorage
com.android.providers.media com.android.providers.downloads com.google.android.inputmethod.latin $ZEN_PKG"
PROTECTED="$(printf '%s' "$PROTECTED" | tr ' ' '\n')"

Disable_Packages() {
    local why="$1" homePkg skipped=0 p r; shift
    Get_State
    homePkg="$(Get_Home)"; homePkg="${homePkg%%/*}"
    for p in "$@"; do
        if in_list "$p" "$PROTECTED"; then Warn "$p protégé, ignoré" "$p is protected, skipped"; continue; fi
        if [ "$p" = "$homePkg" ] && [ "$why" != "launcher" ]; then Warn "$p est l'écran d'accueil actuel : ignoré (voir menu 3)" "$p is the current home screen: skipped (see menu 3)"; continue; fi
        r="$(Sh "pm disable-user --user 0 $p" | tr '\n' ' ')"
        case "$r" in
            *disabled*) Ok "$p" "$p"; in_list "$p" "$ST_DISABLED" || ST_DISABLED="$ST_DISABLED${ST_DISABLED:+
}$p" ;;
            *)  # the TV refuses (locked system package, absent, etc.): skip and carry on
                printf '%s  - %s%s%s\n' "$C_DarkGray" "$p" "$(T " : ignoré (non modifiable sur cette TV)" " : skipped (cannot be changed on this TV)")" "$C_0"
                skipped=$((skipped + 1)) ;;
        esac
    done
    Save_State
    [ $skipped -gt 0 ] && Say "  $skipped élément(s) ignoré(s) : c'est normal, rien n'a été modifié pour eux." "  $skipped item(s) skipped: that's normal, nothing was changed for them." DarkGray
    return 0
}

# keeps only the packages present and enabled on THIS TV (the others are ignored)
Filter_List() {
    local i p keep
    F_PKGS=(); F_FR=(); F_EN=()
    for i in "${!L_PKGS[@]}"; do
        keep=""
        for p in ${L_PKGS[$i]}; do in_list "$p" "$ENABLED" && [ "$p" != "$HOME_PKG" ] && keep="$keep${keep:+ }$p"; done
        [ -n "$keep" ] && { F_PKGS[${#F_PKGS[@]}]="$keep"; F_FR[${#F_FR[@]}]="${L_FR[$i]}"; F_EN[${#F_EN[@]}]="${L_EN[$i]}"; }
    done
}

# ---------------------------------------------------------------- 2. slimming
Do_Slim() {
    local i lbl toOff="" safeAll="" b_dispo b_cpu k
    Ensure_Backup
    ENABLED="$(Get_Packages -e)"
    HOME_PKG="$(Get_Home)"; HOME_PKG="${HOME_PKG%%/*}"
    Read_List "ads-telemetry.txt"; Filter_List
    S_PKGS=("${F_PKGS[@]}"); S_FR=("${F_FR[@]}"); S_EN=("${F_EN[@]}")
    Read_List "optional.txt"; Filter_List
    Get_Perf; b_dispo="$PERF_DISPO"; b_cpu="$PERF_CPU"
    Capture_TV "before_slimming"
    echo
    if [ ${#S_PKGS[@]} -gt 0 ]; then
        Say "Publicités, télémétrie et services inutiles trouvés sur cette TV :" "Ads, telemetry and useless services found on this TV:" White
        for i in "${!S_PKGS[@]}"; do
            printf '   - %-48s %s\n' "$(printf '%s' "${S_PKGS[$i]}" | sed 's/ /, /g')" "$(T "${S_FR[$i]}" "${S_EN[$i]}")"
            safeAll="$safeAll ${S_PKGS[$i]}"
        done
        if YesNo "Les désactiver (réversible, rien n'est désinstallé) ?" "Disable them (reversible, nothing is uninstalled)?" 1; then
            Disable_Packages slim $safeAll
        fi
    else Ok "Aucune pub/télémétrie connue trouvée." "No known ads/telemetry found."; fi

    if [ ${#F_PKGS[@]} -gt 0 ]; then
        echo
        Say "Fonctions et applis que vous utilisez peut-être (une question par élément) :" "Features and apps you may use (one question each):" White
        for i in "${!F_PKGS[@]}"; do
            lbl="$(T "${F_FR[$i]}" "${F_EN[$i]}")"
            YesNo "   Utilisez-vous : $lbl ?" "   Do you use: $lbl ?" 1 || toOff="$toOff ${F_PKGS[$i]}"
        done
        [ -n "$toOff" ] && Disable_Packages slim $toOff
    fi

    echo
    if YesNo "Accélérer les animations (×0,5) ?" "Speed up animations (×0.5)?" 1; then
        for k in window_animation_scale transition_animation_scale animator_duration_scale; do Sh "settings put global $k 0.5" >/dev/null; done
        Ok "Animations ×0,5" "Animations ×0.5"
    fi
    Say "Libération de la mémoire..." "Freeing memory..." Cyan
    Sh "am kill-all" >/dev/null
    sleep 15
    Sh "input keyevent KEYCODE_HOME" >/dev/null
    sleep 6
    Get_Perf
    Capture_TV "after_slimming"
    echo
    printf '%s   RAM %s : %s Mo → %s Mo%s\n' "$C_White" "$(T "disponible" "available")" "$b_dispo" "$PERF_DISPO" "$C_0"
    printf '%s   CPU : %s %% → %s %%  %s%s\n' "$C_White" "$b_cpu" "$PERF_CPU" "$(T "(instantané, varie d'une mesure à l'autre)" "(snapshot, varies between readings)")" "$C_0"
    Say "Astuce : le plus gros gain vient souvent du remplacement de l'écran d'accueil (menu 3)." "Tip: the biggest gain often comes from replacing the home screen (menu 3)." DarkGray
}

# ---------------------------------------------------------------- 3. home screen
DOCK_PKGS=(com.netflix.ninja com.google.android.youtube.tv com.amazon.amazonvideo.livingroom
    com.disney.disneyplus com.canal.android.canal com.wbd.stream
    com.apple.atve.androidtv.appletv com.spotify.tv.android com.plexapp.android
    fr.francetv.pluzz fr.tf1.mytf1 fr.m6.m6replay tv.arte.plus7
    tv.molotov.app com.cbs.ott com.dazn tv.twitch.android.app
    org.xbmc.kodi com.google.android.youtube.tvkids)
DOCK_NAMES=("Netflix" "YouTube" "Prime Video"
    "Disney+" "myCANAL" "Max"
    "Apple TV" "Spotify" "Plex"
    "france.tv" "TF1+" "M6+" "Arte"
    "Molotov" "Paramount+" "DAZN" "Twitch"
    "Kodi" "YouTube Kids")
# Android 10+: the default home is a system "role", in addition to set-home-activity
Set_HomeRole() { [ "${INFO_Sdk:-0}" -ge 29 ] 2>/dev/null && Sh "cmd role add-role-holder android.app.role.HOME $1" >/dev/null; return 0; }

# Disables the original home (and Google TV's fallback screen), then checks that Zen Home really took over.
# If the TV is left without a usable home, everything is re-enabled at once: the TV never stays without a home.
Disable_OrigHome() {
    local orig="$1" toOff q
    toOff="$orig"
    # Google TV: without its home, the setupwraith fallback screen takes over (Google TV logo in a loop)
    in_list "$GTV_FALLBACK" "$(Get_Packages -e)" && toOff="$toOff $GTV_FALLBACK"
    Disable_Packages launcher $toOff
    Get_State; ST_LAUNCHER_DISABLED="$orig"; Save_State
    Sh "cmd package set-home-activity $ZEN_PKG/.Home" >/dev/null
    Set_HomeRole "$ZEN_PKG"
    Sh "input keyevent KEYCODE_HOME" >/dev/null
    sleep 5
    case "$(Get_Home)" in "$ZEN_PKG"/*) return 0 ;; esac
    Err "La TV n'accepte pas Zen Home sans son accueil d'origine : réactivation immédiate, rien n'est perdu." "The TV won't accept Zen Home without its original home screen: re-enabling it now, nothing is lost."
    for q in $toOff; do Sh "pm enable $q" >/dev/null; done
    Get_State
    for q in $toOff; do ST_DISABLED="$(printf '%s\n' "$ST_DISABLED" | grep -vxF -- "$q")"; done
    ST_LAUNCHER_DISABLED=""; Save_State
    Sh "input keyevent KEYCODE_HOME" >/dev/null
    return 1
}

# Web panel remote keyboard: Zen Home accessibility service (opt-in, never silent).
Offer_TextService() {
    local comp="$ZEN_PKG/$ZEN_PKG.TextService" cur
    cur="$(Sh "settings get secure enabled_accessibility_services" | tr -d '\r\n')"
    case "$cur" in *"$comp"*) return 0 ;; esac
    Say "Clavier à distance : permet de taper du texte dans la TV depuis le panneau web (réseau local + PIN)." "Remote keyboard: lets you type text on the TV from the web panel (local network + PIN)." DarkGray
    Say "Active le service d'accessibilité « Zen Home : clavier à distance ». Il n'envoie rien sur Internet." "Enables the « Zen Home: remote keyboard » accessibility service. It sends nothing to the Internet." DarkGray
    YesNo "Activer le clavier à distance ?" "Enable the remote keyboard?" 0 || return 0
    case "$cur" in ""|null) cur="$comp" ;; *) cur="$cur:$comp" ;; esac
    Sh "settings put secure enabled_accessibility_services $cur" >/dev/null
    Sh "settings put secure accessibility_enabled 1" >/dev/null
    Ok "Clavier à distance activé" "Remote keyboard enabled"
}

# ---------------------------------------------------------------- install: explanations and checks
# A refused install leaves the previous version in place: nothing is broken.
Explain_Install_Failure() {
    case "$1" in
        *VERSION_DOWNGRADE*) Warn "La TV a une version plus récente de Zen Home : Android refuse le retour en arrière. Reconstruisez l'ancienne version avec « make rollback TAG=... » (voir docs/recovery.md)." "The TV has a newer Zen Home: Android refuses downgrades. Rebuild the old version with \"make rollback TAG=...\" (see docs/recovery.md)." ;;
        *UPDATE_INCOMPATIBLE*|*SIGNATURE*) Warn "Zen Home est signé avec une autre clé que celle de la TV. Voir docs/recovery.md (clé perdue)." "Zen Home is signed with a different key than the one on the TV. See docs/recovery.md (lost key)." ;;
        *OLDER_SDK*) Warn "Cette TV tourne sous une version d'Android trop ancienne pour Zen Home (Android 5.0 minimum)." "This TV runs an Android version too old for Zen Home (Android 5.0 minimum)." ;;
        *INSUFFICIENT_STORAGE*) Warn "Pas assez de place sur la TV : libérez de l'espace puis recommencez." "Not enough free space on the TV: free some space and try again." ;;
    esac
    Say "L'ancienne version de Zen Home reste en place." "The previous Zen Home stays in place." DarkGray
}
# Is the TV's Android recent enough for the APK? (otherwise Android would refuse the install anyway)
Check_Compat() {
    case "${INFO_Sdk:-}" in
        ""|*[!0-9]*)
            Warn "Version d'Android de la TV illisible : l'installation sera tentée, Android la refusera si elle est incompatible." "Could not read the TV's Android version: the install will be tried and Android will refuse it if incompatible." ;;
        *)
            if [ "$INFO_Sdk" -lt "$ZEN_MIN_SDK" ]; then
                Err "Android $INFO_Android (SDK $INFO_Sdk) est trop ancien : Zen Home demande Android 5.0 (SDK $ZEN_MIN_SDK) minimum. Rien n'a été installé ni modifié." "Android $INFO_Android (SDK $INFO_Sdk) is too old: Zen Home needs Android 5.0 (SDK $ZEN_MIN_SDK) or newer. Nothing was installed or changed."
                return 1
            fi ;;
    esac
    return 0
}
Crash_Count() { Sh "logcat -b crash -d" 2>/dev/null | grep -c "$ZEN_PKG" | tr -d '[:space:]'; }
# After install: is Zen Home running, with no new crash?
Health_Check() {
    local before="${1:-0}" pid="" after i
    Say "Vérification du démarrage de Zen Home..." "Checking that Zen Home starts..." DarkGray
    for i in 1 2 3 4 5 6; do
        pid="$(Sh "pidof $ZEN_PKG" 2>/dev/null | tr -d '\r\n ')"
        [ -n "$pid" ] && break
        sleep 2
    done
    sleep 3
    after="$(Crash_Count)"; after="${after:-0}"
    if [ -n "$pid" ] && [ "$after" -le "$before" ]; then
        Ok "Zen Home tourne (aucun plantage détecté)" "Zen Home is running (no crash detected)"
        return 0
    fi
    Err "Zen Home ne semble pas démarrer correctement." "Zen Home does not seem to start correctly."
    Say "   Rien n'est perdu : après 3 échecs, Zen Home passe en mode sans échec et le panneau web reste joignable." "   Nothing is lost: after 3 failures Zen Home switches to safe mode and the web panel stays reachable." Yellow
    Say "   Envoyez un correctif (option 3), ou option 6 pour tout restaurer. Détails : docs/recovery.md" "   Send a fix (option 3), or option 6 to restore everything. Details: docs/recovery.md" Yellow
    return 1
}

Do_Launcher_UpdateOnly() {
    local r web_host crashes
    Say "Mise à jour de Zen Home (APK seul, sans toucher aux réglages)..." "Updating Zen Home (APK only, settings unchanged)..." Cyan
    crashes="$(Crash_Count)"
    r="$(A install -r "$APK_PATH" | tr '\n' ' ')"
    case "$r" in *Success*) ;; *) Err "Échec de la mise à jour : $r" "Update failed: $r"; Explain_Install_Failure "$r"; return 1 ;; esac
    Ok "APK mis à jour" "APK updated"
    Sh "pm grant $ZEN_PKG android.permission.READ_EXTERNAL_STORAGE" >/dev/null
    Offer_TextService
    Sh "am force-stop $ZEN_PKG" >/dev/null
    Sh "input keyevent KEYCODE_HOME" >/dev/null
    sleep 2
    Health_Check "${crashes:-0}"
    web_host="${T_%%:*}"
    Say "Titre, dock, fonds, MQTT et PIN inchangés." "Title, dock, wallpapers, MQTT and PIN unchanged." DarkGray
    Say "Panneau web : http://${web_host}:8080" "Web panel: http://${web_host}:8080" DarkGray
    return 0
}

Do_Launcher() {
    local curHome title titleMode devName lc layout enabled i n k sel dockCsv="auto" found=() fnames=() pk=() r origPkg nowHome hasOrig mode crashes
    case "$INFO_Brand $INFO_Manufacturer" in *Amazon*)
        Err "Fire TV : Amazon bloque le remplacement de l'écran d'accueil. Utilisez seulement l'allègement (menu 2)." "Fire TV: Amazon blocks replacing the home screen. Use slimming only (menu 2)."
        return 1 ;;
    esac
    if [ ! -f "$APK_PATH" ]; then Err "ZenHome.apk introuvable dans dist/" "ZenHome.apk not found in dist/"; return 1; fi
    Check_Compat || return
    Ensure_Backup
    Get_State
    curHome="$(Get_Home)"
    case "$curHome" in ""|"$ZEN_PKG"/*) ;; *) [ -z "$ST_ORIGINAL_HOME" ] && { ST_ORIGINAL_HOME="$curHome"; Save_State; } ;; esac

    if in_list "$ZEN_PKG" "$(Get_Packages "")"; then
        echo
        Say "Zen Home est déjà installé. Que faire ?" "Zen Home is already installed. What next?" White
        echo "   1. $(T "Mettre à jour l'APK seulement (garde tous les réglages)" "Update the APK only (keep all settings)")"
        echo "   2. $(T "Réinstaller avec l'assistant (titre, dock, disposition)" "Reinstall with the wizard (title, dock, layout)")"
        mode="$(trim "$(Ask "Votre choix (Entrée = 1)" "Your choice (Enter = 1)")")"
        case "$mode" in 2) ;; *) Do_Launcher_UpdateOnly; return ;; esac
    fi

    echo
    # --- title ---
    devName="$(trim "$(Sh "settings get global device_name" | tr -d '\n')")"
    { [ -z "$devName" ] || [ "$devName" = "null" ]; } && devName="$INFO_Model"
    Say "Titre affiché en haut à gauche de l'écran d'accueil :" "Title shown at the top left of the home screen:" White
    Say "   Entrée = nom de la TV (« $devName »)   ·   tapez - pour ne rien afficher" "   Enter = the TV's name ('$devName')   ·   type - to show nothing" DarkGray
    title="$(trim "$(Ask "Titre (ex. « Salon », « Chambre de Léa »)" "Title (e.g. 'Living room', 'Emma's room')")")"
    if [ -z "$title" ]; then titleMode="device"; elif [ "$title" = "-" ]; then titleMode="none"; else titleMode="custom"; fi

    # --- layout ---
    echo
    Say "Disposition du dock :" "Dock layout:" White
    echo "   1. $(T "4 applis, grandes tuiles" "4 apps, large tiles")"
    echo "   2. $(T "6 applis sur une ligne" "6 apps in one row")"
    echo "   3. $(T "8 applis sur deux lignes" "8 apps in two rows")"
    lc="$(trim "$(Ask "Votre choix (Entrée = 1)" "Your choice (Enter = 1)")")"
    case "$lc" in 2) layout=6 ;; 3) layout=8 ;; *) layout=4 ;; esac

    # --- dock apps ---
    enabled="$(Get_Packages -e)"
    for i in "${!DOCK_PKGS[@]}"; do
        in_list "${DOCK_PKGS[$i]}" "$enabled" && { found[${#found[@]}]="${DOCK_PKGS[$i]}"; fnames[${#fnames[@]}]="${DOCK_NAMES[$i]}"; }
    done
    if [ ${#found[@]} -gt 0 ]; then
        echo
        Say "Applis trouvées pour le dock ($layout maximum) :" "Apps found for the dock ($layout max):" White
        for i in "${!found[@]}"; do printf '   %d. %s\n' $((i + 1)) "${fnames[$i]}"; done
        sel="$(Ask "Numéros dans l'ordre voulu, ex. 1,2,4 (Entrée = choix automatique)" "Numbers in the order you want, e.g. 1,2,4 (Enter = automatic)")"
        if [ -n "$(trim "$sel")" ]; then
            for n in $(printf '%s' "$sel" | tr ',;' '  '); do
                case "$n" in *[!0-9]*|"") continue ;; esac
                k=$((10#$n - 1))
                if [ $k -ge 0 ] && [ $k -lt ${#found[@]} ] && [ ${#pk[@]} -lt $layout ]; then
                    in_list "${found[$k]}" "$(printf '%s\n' "${pk[@]}")" || pk[${#pk[@]}]="${found[$k]}"
                fi
            done
            [ ${#pk[@]} -gt 0 ] && dockCsv="$(IFS=,; printf '%s' "${pk[*]}")"
        fi
    fi
    Say "   Vous pourrez tout changer ensuite directement sur la TV (appui long sur OK)." "   You can change everything later right on the TV (long-press OK)." DarkGray

    Say "Installation de Zen Home..." "Installing Zen Home..." Cyan
    crashes="$(Crash_Count)"
    r="$(A install -r "$APK_PATH" | tr '\n' ' ')"
    case "$r" in *Success*) ;; *) Err "Échec de l'installation : $r" "Install failed: $r"; Explain_Install_Failure "$r"; return ;; esac
    Ok "Installé" "Installed"
    Sh "settings put global zenhome_title_mode $titleMode" >/dev/null
    if [ "$titleMode" = "custom" ]; then Sh "settings put global zenhome_title_b64 $(printf '%s' "$title" | base64 | tr -d '\n')" >/dev/null
    else Sh "settings delete global zenhome_title_b64" >/dev/null; fi
    Sh "settings put global zenhome_layout $layout" >/dev/null
    Sh "settings put global zenhome_dock $dockCsv" >/dev/null
    Sh "settings put global zenhome_rev $(date +%s)" >/dev/null   # the TV applies this config
    Sh "pm grant $ZEN_PKG android.permission.READ_EXTERNAL_STORAGE" >/dev/null
    Offer_TextService

    Sh "cmd package set-home-activity $ZEN_PKG/.Home" >/dev/null
    Set_HomeRole "$ZEN_PKG"
    Sh "am force-stop $ZEN_PKG" >/dev/null
    Sh "input keyevent KEYCODE_HOME" >/dev/null
    sleep 6
    Health_Check "${crashes:-0}"
    nowHome="$(Get_Home)"
    origPkg="${ST_ORIGINAL_HOME%%/*}"
    hasOrig=0; [ -n "$origPkg" ] && [ "$origPkg" != "$ZEN_PKG" ] && hasOrig=1
    echo
    case "$nowHome" in
        "$ZEN_PKG"/*)
            Ok "Zen Home est l'écran d'accueil." "Zen Home is the home screen."
            if [ $hasOrig = 1 ]; then
                Say "L'écran d'accueil d'origine ($origPkg) tourne souvent en fond et consomme beaucoup." "The original home screen ($origPkg) often runs in the background and uses a lot of resources." White
                Warn "Sur certaines TV (surtout Google TV), la touche Source de la télécommande ne marche plus dans les applis une fois l'accueil d'origine désactivé. L'option 6 remet tout." "On some TVs (especially Google TV), the remote's Source button stops working inside apps once the original home screen is disabled. Option 6 puts everything back."
                if YesNo "Le désactiver (recommandé, réversible) ?" "Disable it (recommended, reversible)?" 1; then Disable_OrigHome "$origPkg"; fi
            fi ;;
        *)
            if [ $hasOrig = 1 ]; then
                # Google TV and others refuse another home while theirs is active: the only way is to disable it
                Warn "La TV garde son accueil d'origine ($origPkg) et refuse Zen Home tant qu'il est actif (fréquent sur Google TV)." "The TV keeps its original home screen ($origPkg) and refuses Zen Home while it is active (common on Google TV)."
                Say "Le kit peut le désactiver pour forcer Zen Home. Il vérifie ensuite que la TV accepte Zen Home, et réactive tout de suite l'accueil d'origine sinon." "The kit can disable it to force Zen Home. It then checks that the TV accepts Zen Home, and re-enables the original home screen right away otherwise." White
                Warn "Sur certaines TV (surtout Google TV), la touche Source de la télécommande ne marche plus dans les applis une fois l'accueil d'origine désactivé. L'option 6 remet tout." "On some TVs (especially Google TV), the remote's Source button stops working inside apps once the original home screen is disabled. Option 6 puts everything back."
                if YesNo "Forcer Zen Home (réversible) ?" "Force Zen Home (reversible)?" 1; then
                    Disable_OrigHome "$origPkg" && Ok "Zen Home est l'écran d'accueil." "Zen Home is the home screen."
                else Say "Rien n'a été désactivé. Zen Home reste disponible dans « Toutes les applis »." "Nothing was disabled. Zen Home stays available in 'All apps'." DarkGray; fi
            else
                Warn "La TV n'a pas confirmé Zen Home par défaut ($nowHome). Appuyez sur la touche Accueil : si un choix s'affiche, prenez « Zen Home » puis « Toujours »." "The TV did not confirm Zen Home as default ($nowHome). Press Home: if a chooser appears, pick 'Zen Home' then 'Always'."
            fi ;;
    esac
    Capture_TV "zen_home"
    echo
    Say "Sur la TV : appui long sur OK (ou touche Menu) sur une appli du dock pour la déplacer, la remplacer, la retirer, changer la disposition ou le titre." "On the TV: long-press OK (or the Menu key) on a dock app to move, replace or remove it, or change the layout or title." Cyan
    web_host="${T_%%:*}"
    Say "Panneau web local : ouvrez http://${web_host}:8080 — PIN affiché en bas à gauche de Zen Home. Home Assistant : docs/home-assistant.yaml" "Local web panel: open http://${web_host}:8080 — PIN shown at the bottom left of Zen Home. Home Assistant: docs/home-assistant.yaml" DarkGray
    Get_Perf
    printf '%s   RAM %s : %s Mo%s\n' "$C_White" "$(T "disponible" "available")" "$PERF_DISPO" "$C_0"
}

# ---------------------------------------------------------------- 4. custom photos
Do_Photos() {
    local files=() f iv
    mkdir -p "$PHOTOS_DIR"
    for f in "$PHOTOS_DIR"/*; do
        [ -f "$f" ] || continue
        case "$(printf '%s' "$f" | tr '[:upper:]' '[:lower:]')" in *.jpg|*.jpeg|*.png|*.webp) files[${#files[@]}]="$f" ;; esac
    done
    echo
    Say "Dossier de vos photos : $PHOTOS_DIR" "Your photos folder: $PHOTOS_DIR" White
    if [ ${#files[@]} -eq 0 ]; then
        Warn "Aucune photo dedans. Copiez-y des .jpg (paysage, 1920×1080 idéalement) puis revenez ici." "No photos in it. Copy .jpg files there (landscape, ideally 1920×1080) then come back."
        if YesNo "Revenir aux photos fournies avec Zen Home ?" "Go back to the photos bundled with Zen Home?" 0; then
            Sh "rm -rf /sdcard/ZenHome /sdcard/Android/data/$ZEN_PKG/files/ZenHome" >/dev/null; Sh "am force-stop $ZEN_PKG" >/dev/null; Sh "input keyevent KEYCODE_HOME" >/dev/null
            Ok "Photos d'origine rétablies." "Bundled photos restored."
        fi
        open_path "$PHOTOS_DIR"
        return
    fi
    Say "${#files[@]} photo(s) à envoyer." "${#files[@]} photo(s) to send." White
    Sh "rm -rf /sdcard/ZenHome /sdcard/Android/data/$ZEN_PKG/files/ZenHome" >/dev/null
    Sh "mkdir -p /sdcard/ZenHome" >/dev/null
    for f in "${files[@]}"; do A push "$f" "/sdcard/ZenHome/$(basename "$f")" >/dev/null; printf '   → %s\n' "$(basename "$f")"; done
    Sh "pm grant $ZEN_PKG android.permission.READ_EXTERNAL_STORAGE" >/dev/null
    Sh "pm grant $ZEN_PKG android.permission.WRITE_EXTERNAL_STORAGE" >/dev/null
    Sh "am force-stop $ZEN_PKG" >/dev/null
    Sh "input keyevent KEYCODE_HOME" >/dev/null
    sleep 5
    Capture_TV "custom_photos"
    Ok "Photos envoyées. Elles remplacent celles fournies." "Photos sent. They replace the bundled ones."
    iv="$(Ask "Secondes entre deux photos (Entrée = 60)" "Seconds between photos (Enter = 60)")"
    case "$iv" in ""|*[!0-9]*) ;; *) Sh "settings put global zenhome_interval $iv" >/dev/null; Sh "am force-stop $ZEN_PKG" >/dev/null; Sh "input keyevent KEYCODE_HOME" >/dev/null ;; esac
}

# ---------------------------------------------------------------- 6. restore
Do_Restore() {
    local p r k v
    Get_State
    echo
    Say "Restauration : réactive tout ce que le kit a désactivé sur cette TV, remet l'écran d'accueil et les animations d'origine." "Restore: re-enables everything the kit disabled on this TV, puts back the original home screen and animations." White
    YesNo "Continuer ?" "Continue?" 1 || return
    for p in $ST_DISABLED; do
        r="$(Sh "pm enable $p" | tr '\n' ' ')"
        case "$r" in
            *enabled*) Ok "$p" "$p" ;;
            *) printf '%s  - %s%s%s\n' "$C_DarkGray" "$p" "$(T " : déjà actif ou introuvable, ignoré" " : already enabled or not found, skipped")" "$C_0" ;;
        esac
    done
    if [ "$ST_HAS_ANIM" = 1 ]; then
        for k in window_animation_scale:"$ST_ANIM_WINDOW" transition_animation_scale:"$ST_ANIM_TRANSITION" animator_duration_scale:"$ST_ANIM_ANIMATOR"; do
            v="${k#*:}"; k="${k%%:*}"
            if [ -n "$v" ] && [ "$v" != "null" ]; then Sh "settings put global $k $v" >/dev/null; else Sh "settings delete global $k" >/dev/null; fi
        done
        Ok "Animations d'origine" "Original animations"
    fi
    case "$ST_ORIGINAL_HOME" in ""|"$ZEN_PKG"/*) ;; *) Sh "cmd package set-home-activity $ST_ORIGINAL_HOME" >/dev/null; Set_HomeRole "${ST_ORIGINAL_HOME%%/*}"; Ok "Écran d'accueil : $ST_ORIGINAL_HOME" "Home screen: $ST_ORIGINAL_HOME" ;; esac
    if in_list "$ZEN_PKG" "$(Get_Packages "")"; then
        if YesNo "Désinstaller Zen Home ?" "Uninstall Zen Home?" 1; then A uninstall "$ZEN_PKG" >/dev/null; Ok "Zen Home désinstallé" "Zen Home uninstalled"; fi
        for k in zenhome_title_b64 zenhome_title_mode zenhome_layout zenhome_dock zenhome_rev zenhome_interval; do Sh "settings delete global $k" >/dev/null; done
        Sh "rm -rf /sdcard/ZenHome /sdcard/Android/data/$ZEN_PKG/files/ZenHome" >/dev/null
    fi
    ST_DISABLED=""; ST_LAUNCHER_DISABLED=""
    Save_State
    Sh "input keyevent KEYCODE_HOME" >/dev/null
    sleep 6
    Capture_TV "after_restore"
    Ok "Restauration terminée. Redémarrez la TV pour finir proprement." "Restore done. Restart the TV to finish cleanly."
}

Run_Choice() {
    Ensure_TV || return 0
    case "$1" in
        1) Do_Backup ;;
        2) Do_Slim ;;
        3) Do_Launcher ;;
        4) Do_Photos ;;
        5) Capture_TV "screenshot"; [ -f "$CAPTURE" ] && open_path "$CAPTURE" ;;
        6) Do_Restore ;;
    esac
}

# ---------------------------------------------------------------- menu
Menu_Loop() {
while true; do
    clear
    printf '%s  ╔══════════════════════════════════════════════╗%s\n' "$C_DarkCyan" "$C_0"
    printf '%s  ║   %s  ║%s\n' "$C_DarkCyan" "$(T "Kit TV Android - allègement + Zen Home   " "Android TV kit - slimming + Zen Home      ")" "$C_0"
    printf '%s  ╚══════════════════════════════════════════════╝%s\n' "$C_DarkCyan" "$C_0"
    if [ -f "$CONF_FILE" ]; then printf '%s   TV : %s  (%s)%s\n' "$C_Gray" "$(json_str "$CONF_FILE" label)" "$(json_str "$CONF_FILE" target)" "$C_0"
    else Say "   Aucune TV choisie" "   No TV selected" DarkGray; fi
    echo
    echo "   1. $(T "Diagnostic + sauvegarde (ne modifie rien)" "Diagnosis + backup (changes nothing)")"
    echo "   2. $(T "Alléger : pubs, télémétrie, applis inutiles" "Slim down: ads, telemetry, useless apps")"
    echo "   3. $(T "Installer / mettre à jour Zen Home" "Install / update Zen Home")"
    echo "   4. $(T "Mettre mes propres photos" "Use my own photos")"
    echo "   5. $(T "Capture d'écran de la TV" "Take a TV screenshot")"
    echo "   6. $(T "Tout restaurer comme avant" "Restore everything as before")"
    echo "   7. $(T "Choisir une autre TV" "Choose another TV")"
    echo "   0. $(T "Quitter" "Quit")"
    echo
    ch="$(trim "$(Ask "Votre choix" "Your choice")")"
    [ "$ch" = "0" ] && break
    if [ "$ch" = "7" ]; then rm -f "$CONF_FILE"; Choose_TV; Pause_Kit; continue; fi
    case "$ch" in 1|2|3|4|5|6) ;; *) continue ;; esac
    log="$SAVES/logs/log_$(date +%Y%m%d).txt"; mkdir -p "$SAVES/logs"
    # session log, like Start-Transcript in unbloat.ps1
    { echo "===== $(date) - menu $ch ====="; Run_Choice "$ch"; } 2>&1 | tee -a "$log"
    Pause_Kit
done
}

# ---------------------------------------------------------------- commands without a menu
# TV given on the command line: connect, show its identity, save it (like Choose_TV, without questions).
Select_Cli_TV() {
    local saved_t saved_id
    if ! Connect_Target "$CLI_TV"; then Err "Connexion impossible à $CLI_TV." "Could not connect to $CLI_TV."; return 1; fi
    Get_TvIdentity
    Say "Appareil trouvé :" "Device found:" White
    printf '   %s %s  (%s)  - Android %s, patch %s\n   ID : %s\n' "$INFO_Brand" "$INFO_Model" "$INFO_Name" "$INFO_Android" "$INFO_Patch" "$INFO_Id"
    if [ -f "$CONF_FILE" ]; then
        saved_t="$(json_str "$CONF_FILE" target)"; saved_id="$(json_str "$CONF_FILE" id)"
        if [ "$saved_t" = "$T_" ] && [ "$saved_id" != "$INFO_Id" ]; then
            Err "SÉCURITÉ : à cette adresse, l'appareil n'est plus la TV enregistrée. Rien n'a été fait. Pour changer de TV, lancez le menu (option 7)." "SAFETY: the device at this address is no longer the saved TV. Nothing was done. To switch TV, use the menu (option 7)."
            "$ADB" disconnect "$T_" >/dev/null 2>&1
            return 1
        fi
    fi
    ID="$INFO_Id"
    printf '{\n    "target":  %s,\n    "id":  %s,\n    "label":  %s\n}\n' "$(jq_s "$T_")" "$(jq_s "$INFO_Id")" "$(jq_s "$INFO_Brand $INFO_Model")" > "$CONF_FILE"
    return 0
}

Do_Update() {
    if [ ! -f "$APK_PATH" ]; then Err "ZenHome.apk introuvable dans dist/" "ZenHome.apk not found in dist/"; return 1; fi
    Check_Compat || return 1
    if ! in_list "$ZEN_PKG" "$(Get_Packages "")"; then Err "Zen Home n'est pas installé sur cette TV : utilisez « install »." "Zen Home is not installed on this TV: use 'install'."; return 1; fi
    Do_Launcher_UpdateOnly
}

Do_SafeMode() {
    local v
    case "$1" in
        status) v="$(trim "$(Sh "settings get global zenhome_safe" | tr -d '\n')")"; Say "zenhome_safe = $v" "zenhome_safe = $v" White; return 0 ;;
        on) v=1 ;;
        *) v=0 ;;
    esac
    Sh "settings put global zenhome_safe $v" >/dev/null
    Sh "am force-stop $ZEN_PKG" >/dev/null
    Sh "am start -a android.intent.action.MAIN -c android.intent.category.HOME -n $ZEN_PKG/.Home" >/dev/null
    Ok "Mode sans échec $1 : zenhome_safe = $v, accueil relancé." "Safe mode $1: zenhome_safe = $v, home restarted."
}

Do_Status() {
    local pk ver
    echo
    printf '   %s %s  (%s)  - Android %s (SDK %s), patch %s\n' "$INFO_Brand" "$INFO_Model" "$INFO_Name" "$INFO_Android" "$INFO_Sdk" "$INFO_Patch"
    printf '   ID : %s\n' "$INFO_Id"
    printf '   %s : %s\n' "$(T "Accueil actuel" "Current home")" "$(Get_Home)"
    if in_list "$ZEN_PKG" "$(Get_Packages "")"; then
        pk="$(Sh "dumpsys package $ZEN_PKG")"
        ver="$(printf '%s\n' "$pk" | grep -m1 'versionName=' | trim_all)"
        Ok "Zen Home installé ($ver, $(printf '%s\n' "$pk" | grep -m1 -o 'versionCode=[0-9]*'))" "Zen Home installed ($ver, $(printf '%s\n' "$pk" | grep -m1 -o 'versionCode=[0-9]*'))"
        printf '   zenhome_safe = %s\n' "$(trim "$(Sh "settings get global zenhome_safe" | tr -d '\n')")"
        printf '   %s : http://%s:8080\n' "$(T "Panneau web" "Web panel")" "${T_%%:*}"
    else
        Warn "Zen Home n'est pas installé." "Zen Home is not installed."
    fi
}

Run_Cli() {
    if [ "$CLI_CMD" = "pair" ]; then
        "$ADB" pair "$CLI_TV" "$CLI_A1" 2>&1 | tr -d '\r'
        Say "Jumelage fait ? Lancez maintenant la commande avec l'IP:port de CONNEXION (écran Débogage sans fil)." "Paired? Now run the command with the CONNECTION IP:port (Wireless debugging screen)." DarkGray
        return "${PIPESTATUS[0]}"
    fi
    if [ -n "$CLI_TV" ]; then Select_Cli_TV || return 1
    elif [ ! -f "$CONF_FILE" ]; then Err "Aucune TV enregistrée : ajoutez son adresse IP à la commande." "No saved TV: add its IP address to the command."; return 1
    else Ensure_TV || return 1; fi
    case "$CLI_CMD" in
        install) Do_Launcher ;;
        update) Do_Update ;;
        backup) Do_Backup ;;
        slim) Do_Slim ;;
        photos) Do_Photos ;;
        screenshot) Capture_TV "screenshot" ;;
        restore) Do_Restore ;;
        safe-mode) Do_SafeMode "$CLI_A1" ;;
        status) Do_Status ;;
    esac
    [ "$ZEN_FAILED" = 0 ]
}

case "$CLI_CMD" in
    ""|menu) Menu_Loop ;;
    *)
        mkdir -p "$SAVES/logs"
        { echo "===== $(date) - $CLI_CMD ====="; Run_Cli; } 2>&1 | tee -a "$SAVES/logs/log_$(date +%Y%m%d).txt"
        exit "${PIPESTATUS[0]}" ;;
esac
