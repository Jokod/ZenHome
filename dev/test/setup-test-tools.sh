#!/bin/bash
# Install the TEST tooling (developers only) into .local/test-tools/:
# portable Apache Maven, verified by SHA-512. It only resolves JUnit, Robolectric and JaCoCo;
# the APK itself is always built with javac + aapt + d8 (dev/build/build-apk.sh).
#   bash dev/test/setup-test-tools.sh        (or: make test-tools)
set -eu
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
TT="$ROOT/.local/test-tools"
MAVEN_VERSION=3.9.9
MAVEN_SHA512=a555254d6b53d267965a3404ecb14e53c3827c09c3b94b5678835887ab404556bfaf78dcfe03ba76fa2508649dca8531c74bca4d5846513522404d48e8c4ac8b
URL="https://repo1.maven.org/maven2/org/apache/maven/apache-maven/$MAVEN_VERSION/apache-maven-$MAVEN_VERSION-bin.tar.gz"
mkdir -p "$TT/lib"

# Hash helpers: GNU coreutils on Linux, shasum on macOS.
sha_of() {   # bits file
    if command -v "sha${1}sum" >/dev/null 2>&1; then "sha${1}sum" "$2" | cut -d' ' -f1; else shasum -a "$1" "$2" | cut -d' ' -f1; fi
}

# Robolectric depends on two AARs (Google Maven) that Maven can download but not put on the classpath:
# extract their classes.jar (SHA-256 verified), referenced by app/test/pom.xml.
fetch_aar() {   # maven-path  name  sha256
    local path="$1" name="$2" sha="$3" tmp
    [ -f "$TT/lib/$name.jar" ] && return 0
    echo "-> Downloading $name..."
    tmp="$(mktemp -d)"
    curl -fsSL -o "$tmp/$name.aar" "https://maven.google.com/$path/$name.aar"
    got="$(sha_of 256 "$tmp/$name.aar")"
    [ "$got" = "$sha" ] || { rm -rf "$tmp"; echo "ERROR: unexpected SHA-256 for $name ($got)." >&2; exit 1; }
    (cd "$tmp" && unzip -q -o "$name.aar" classes.jar)
    mv "$tmp/classes.jar" "$TT/lib/$name.jar"
    rm -rf "$tmp"
}
fetch_aar androidx/test/monitor/1.7.2 monitor-1.7.2 868cc120d10d024b886fa157e1e1eaee0e6a8e5d55e7f765ef41d8fc0fea775b
fetch_aar androidx/test/espresso/espresso-idling-resource/3.6.1 espresso-idling-resource-3.6.1 bc63a8780f1c707724e389f530cb2e1a6847da97f6a8114604c002aba2fd86ca

[ -x "$TT/maven/bin/mvn" ] && { echo "Maven already installed: $TT/maven"; exit 0; }
echo "-> Downloading Maven $MAVEN_VERSION..."
curl -fsSL -o "$TT/maven.tgz" "$URL"
got="$(sha_of 512 "$TT/maven.tgz")"
if [ "$got" != "$MAVEN_SHA512" ]; then
    rm -f "$TT/maven.tgz"
    echo "ERROR: unexpected Maven SHA-512 ($got). Download removed." >&2
    exit 1
fi
tar -xzf "$TT/maven.tgz" -C "$TT"
mv "$TT/apache-maven-$MAVEN_VERSION" "$TT/maven"
rm -f "$TT/maven.tgz"
echo "OK : $TT/maven"
