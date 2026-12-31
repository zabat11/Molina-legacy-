#!/bin/bash
# Arma y firma el APK. En Ubuntu 24.04:
#   apt install aapt zipalign apksigner dalvik-exchange android-sdk-platform-23
# Uso: FIRMA=/ruta/firma.jks CLAVE=... ./construir.sh salida.apk
# Para una versión nueva, sube versionCode y versionName en AndroidManifest.xml y usa la MISMA firma.
set -euo pipefail
sal=$(realpath -m "$1"); FIRMA=$(realpath "$FIRMA"); export CLAVE; cd "$(dirname "$0")"
jar=/usr/lib/android-sdk/platforms/android-23/android.jar; t=$(mktemp -d); trap 'rm -rf "$t"' EXIT
mkdir -p "$t/assets" "$t/clases"
cp ../motor.js ../explica.js ../lecciones.js ../juego.js ../veta.png ../marmol.png fuentes/* "$t/assets/"
sed -e 's|https://fonts.googleapis.com/css2[^"]*|fuentes.css|' -e 's|solo en este navegador|solo en este teléfono|' ../index.html > "$t/assets/index.html"
! grep -q googleapis "$t/assets/index.html"
aapt package -f -M AndroidManifest.xml -S res -A "$t/assets" -I "$jar" -F "$t/a.apk"
javac -nowarn --release 8 -cp "$jar" -d "$t/clases" $(find java -name '*.java')
(cd "$t" && dalvik-exchange --dex --min-sdk-version=24 --output=classes.dex clases && aapt add a.apk classes.dex >/dev/null)
zipalign -f -p 4 "$t/a.apk" "$t/b.apk"
apksigner sign --ks "$FIRMA" --ks-pass env:CLAVE --out "$sal" "$t/b.apk"; rm -f "$sal.idsig"
apksigner verify --min-sdk-version 24 --verbose "$sal" | head -4
