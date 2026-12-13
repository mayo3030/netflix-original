#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
APP=$(cd .. && pwd)
ROBO_LIBS="${ROBO_LIBS:-$APP/qa/libs}"
OUT="${OUT_DIR:-$APP/out}"
CLASSES="$OUT/qa-classes"
mkdir -p "$CLASSES/com/android/tools" screens
cat > "$CLASSES/com/android/tools/test_config.properties" <<EOF
android_merged_manifest=$APP/AndroidManifest.xml
android_merged_resources=$APP/res
android_merged_assets=$APP/assets
android_resource_apk=$OUT/MinaFlix-Plus.apk
android_custom_package=com.minaflix.updatable
EOF
LIBS=$(printf '%s:' "$ROBO_LIBS"/*.jar)
cp="$CLASSES:$OUT/app.jar:${LIBS%:}"
if [ -n "${ECJ_JAR:-}" ]; then
 compiler=(java -jar "$ECJ_JAR" -8)
else
 compiler=(javac --release 8)
fi
"${compiler[@]}" -proc:none -encoding UTF-8 -classpath "$cp" -d "$CLASSES" *.java
suite=(PlusTest FloatingUiTest com.minaflix.updatable.PlusOverlayTest com.minaflix.updatable.PlusPanelTest PlaybackCheckUiTest com.minaflix.updatable.CapabilityTest Catalog140Test ReportTest com.minaflix.updatable.OpenFilmTest OfflineScreenTest com.minaflix.updatable.OfflineFilesTest DirectRoutesTest PlaybackTest com.minaflix.updatable.PlayerHandoffTest TimerTest ArchiveTest WatchlistsTest UpdateTest ReleaseTest com.minaflix.updatable.ArchiveFlagsTest)
if [[ "${1:-}" == "--online" ]]; then suite=(com.minaflix.updatable.OnlineCheck); fi
if [[ "${1:-}" == "--release" ]]; then suite=(ReleaseTest); fi
java --add-opens=java.base/java.io=ALL-UNNAMED -Djava.awt.headless=true -Xmx1400m -Dfile.encoding=UTF-8 -Drobolectric.dependency.dir="$ROBO_LIBS" -Drobolectric.offline=true -Drobolectric.usePreinstrumentedJars=false -cp "$cp" org.junit.runner.JUnitCore "${suite[@]}"
