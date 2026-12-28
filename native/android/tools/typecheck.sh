#!/usr/bin/env bash
# Quick type check of the Android app's Kotlin on a Mac without Gradle.
#
#   native/android/tools/typecheck.sh
#
# THIS IS NOT THE REAL BUILD. A pass does NOT prove that CI will pass:
#   - AndroidX and Compose are whatever versions this machine has cached, NEWER
#     than the ones pinned in gradle/libs.versions.toml. An API that is too new
#     for the pinned versions passes here and fails in CI.
#   - Libraries that are not cached (Material 3, Navigation, security-crypto,
#     viewModel(), OkHttp, tailnet.aar) are hand-written stubs in tools/stubs,
#     from memory. A wrong stub hides a real error or reports a false one.
#   - The compiler is newer than the pinned Kotlin, and the serialization plugin
#     does not run, so mistakes in @Serializable classes are not found.
#   - The Gradle scripts, manifest merging and lint are not checked, and nothing
#     is executed: no tests, no app.
# What it does find: syntax errors, missing imports, wrong types and arguments,
# misuse of @Composable, and broken resources.
#
# Installs and downloads nothing. Everything it writes goes to its own temporary
# folder, removed at the end, so several people can run it at once.
# Exit code: 0 passed, 1 errors in the code, 2 a tool is missing on this machine.
set -uo pipefail

android="$(cd "$(dirname "$0")/.." && pwd)"
gradle_home="${GRADLE_USER_HOME:-$HOME/.gradle}"
cache="$gradle_home/caches/modules-2/files-2.1"
dists="$gradle_home/wrapper/dists"

missing() {
  echo "typecheck: cannot run on this machine: $1" >&2
  exit 2
}

[ -d "$cache" ] || missing "no Gradle dependency cache at $cache"

work="$(mktemp -d "${TMPDIR:-/tmp}/ragini-typecheck.XXXXXX")" || missing "no temporary folder"
work="$(cd "$work" && pwd -P)"
trap 'rm -rf "$work"' EXIT
trap 'exit 130' INT TERM

# ── Tools and libraries already on this machine ─────────────────────────────

# in_cache <group> <artifact> [version]: its jar or aar; the newest by default.
in_cache() {
  local version="${3:-}"
  [ -n "$version" ] || version="$(ls "$cache/$1/$2" 2>/dev/null | sort -V | tail -n 1)"
  [ -n "$version" ] || return 0
  find "$cache/$1/$2/$version" -type f \( -name '*.jar' -o -name '*.aar' \) \
    ! -name '*-sources.jar' ! -name '*-javadoc.jar' 2>/dev/null | head -n 1
}

# need <group> <artifact> [version]: like in_cache, but it has to exist.
need() {
  local file
  file="$(in_cache "$@")"
  [ -n "$file" ] || missing "$1:$2${3:+:$3} is not in $cache"
  echo "$file"
}

# need_any <group> <artifact>: from the cache, or bundled with a Gradle.
need_any() {
  local file
  file="$(in_cache "$1" "$2")"
  [ -n "$file" ] || file="$(find "$dists" -path '*/lib/*' -name "$2-[0-9]*.jar" 2>/dev/null | sort -V | tail -n 1)"
  [ -n "$file" ] || missing "$1:$2 is neither in $cache nor in $dists"
  echo "$file"
}

java="${JAVA_HOME:+$JAVA_HOME/bin/}java"
"$java" -version >/dev/null 2>&1 || missing "no working Java ($java)"
"${java}c" -version >/dev/null 2>&1 || missing "no Java compiler (${java}c); a full JDK is needed"

kt=org.jetbrains.kotlin
# The compiler has to match the Compose plugin exactly.
plugin="$(need $kt kotlin-compose-compiler-plugin-embeddable)" || exit 2
kotlin="$(basename "$plugin" .jar)"; kotlin="${kotlin##*-}"
compiler=""
for part in \
  "$(need $kt kotlin-compiler-embeddable "$kotlin")" \
  "$(need $kt kotlin-stdlib "$kotlin")" \
  "$(need_any $kt kotlin-script-runtime)" \
  "$(need_any $kt kotlin-reflect)" \
  "$(need_any $kt kotlin-daemon-embeddable)" \
  "$(need_any org.jetbrains.kotlinx kotlinx-coroutines-core-jvm)" \
  "$(need_any org.jetbrains annotations)"; do
  [ -n "$part" ] || exit 2 # need has already said what is missing
  compiler="$compiler:$part"
done
compiler="${compiler#:}"

sdk=""
for dir in "${ANDROID_HOME:-}" "${ANDROID_SDK_ROOT:-}" "$HOME/Library/Android/sdk" \
  /opt/homebrew/share/android-commandlinetools /usr/local/share/android-commandlinetools; do
  if [ -n "$dir" ] && [ -f "$dir/platforms/android-35/android.jar" ]; then sdk="$dir"; break; fi
done
[ -n "$sdk" ] || missing "no Android platform 35 (platforms/android-35/android.jar); set ANDROID_HOME"
platform="$sdk/platforms/android-35/android.jar"
aapt2="$(ls -d "$sdk"/build-tools/*/aapt2 2>/dev/null | sort -V | tail -n 1)"
[ -n "$aapt2" ] || missing "no aapt2 in $sdk/build-tools"

core_libs=""
for lib in "$(need $kt kotlin-stdlib "$kotlin")" \
  "$(need org.jetbrains.kotlinx kotlinx-coroutines-core-jvm)" \
  "$(need org.jetbrains.kotlinx kotlinx-serialization-core-jvm)" \
  "$(need org.jetbrains.kotlinx kotlinx-serialization-json-jvm)" \
  "$(need junit junit)"; do
  [ -n "$lib" ] || exit 2
  core_libs="$core_libs:$lib"
done
core_libs="${core_libs#:}"

# These have to be there; everything else of AndroidX is added if cached.
for lib in androidx.compose.runtime:runtime-android androidx.compose.ui:ui-android \
  androidx.compose.foundation:foundation-android androidx.activity:activity-compose \
  androidx.core:core androidx.lifecycle:lifecycle-runtime-compose-android \
  org.jetbrains.kotlinx:kotlinx-coroutines-android; do
  need "${lib%%:*}" "${lib#*:}" >/dev/null || exit 2
done
mkdir -p "$work/libs"
app_libs="$(need org.jetbrains.kotlinx kotlinx-coroutines-android)"
for dir in "$cache"/androidx.*/*/; do
  dir="${dir%/}"; artifact="${dir##*/}"; group="${dir%/*}"; group="${group##*/}"
  case "$group:$artifact" in
    *test*|androidx.databinding:*) continue ;;
    # Covered by tools/stubs; having both would be ambiguous.
    androidx.compose.material3:*|androidx.navigation:*|androidx.security:*) continue ;;
    androidx.lifecycle:lifecycle-viewmodel-compose*) continue ;;
  esac
  file="$(in_cache "$group" "$artifact")"
  case "$file" in
    *.jar) app_libs="$app_libs:$file" ;;
    *.aar)
      if unzip -qp "$file" classes.jar > "$work/libs/$artifact.jar" 2>/dev/null; then
        app_libs="$app_libs:$work/libs/$artifact.jar"
      fi ;;
  esac
done

# ── Copies of the sources ───────────────────────────────────────────────────

# Laid out like the repo, so that messages carry repo-relative paths.
src="$work/src/native/android"
mkdir -p "$src/core/src" "$src/app/src/main" "$src/tools"
cp -R "$android/core/src/main" "$android/core/src/test" "$src/core/src/" &&
  cp -R "$android/app/src/main/kotlin" "$android/app/src/main/res" \
    "$android/app/src/main/AndroidManifest.xml" "$src/app/src/main/" &&
  cp -R "$android/tools/stubs" "$src/tools/" || missing "could not copy the sources"
cd "$work/src" || exit 2

# Foo.serializer() is generated by the serialization plugin. Use the library's
# lookup function instead, which has the same type. Line numbers stay the same.
find native/android/core native/android/app -name '*.kt' -print0 | xargs -0 perl -pi -e '
  s/\b((?:[A-Z]\w*\.)*[A-Z]\w*)\.serializer\(\)/kotlinx.serialization.serializer<$1>()/g;
  s/(?<![\w.>])serializer\(\)/kotlinx.serialization.serializer()/g;
'

# ── Checks ──────────────────────────────────────────────────────────────────

failed=0

# check <name> <command...>: runs it and prints its output only when useful.
check() {
  local name="$1" status; shift
  echo "── $name"
  "$@" > "$work/log" 2>&1
  status=$?
  sed -e "s#file://$work/src/##g" -e "s#$work/src/##g" "$work/log" |
    grep -v -e '^warning: unable to find kotlin' -e 'language version 2\.[0-9] is deprecated' \
      -e '^WARNING: .*sun.misc.Unsafe'
  if [ $status -ne 0 ]; then
    echo "   failed"
    failed=1
  fi
  return $status
}

kotlinc() {
  "$java" -Xmx2g -cp "$compiler" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
    -no-stdlib -no-reflect -jvm-target 17 "$@"
}

manifest="$work/AndroidManifest.xml"
sed -e 's/\${applicationId}/in.ragini.mobile/g' \
  -e 's/<manifest /<manifest package="ragini.mobile" /' \
  native/android/app/src/main/AndroidManifest.xml > "$manifest"

resources() {
  mkdir -p "$work/gen" "$work/classes/r"
  "$aapt2" compile --dir native/android/app/src/main/res -o "$work/res.zip" &&
    "$aapt2" link --manifest "$manifest" -I "$platform" --min-sdk-version 24 \
      --target-sdk-version 35 --java "$work/gen" -o "$work/res.apk" "$work/res.zip" &&
    "${java}c" -nowarn -d "$work/classes/r" "$work/gen/ragini/mobile/R.java"
}

echo "Type check only, with Kotlin $kotlin and stubs — not the real build (see the top of this script)."

check "resources and manifest" resources
check "stubs" kotlinc -Xplugin="$plugin" -nowarn -no-jdk -module-name stubs -d "$work/classes/stubs" \
  -cp "$platform:$core_libs:$app_libs" native/android/tools/stubs
stubs_ok=$?
if [ $stubs_ok -eq 0 ] &&
  check "core, with its tests" kotlinc -module-name core -d "$work/classes/core" \
    -cp "$work/classes/stubs:$core_libs" native/android/core/src; then
  check "app" kotlinc -Xplugin="$plugin" -no-jdk -module-name app -d "$work/classes/app" \
    -cp "$work/classes/core:$work/classes/stubs:$work/classes/r:$platform:$core_libs:$app_libs" \
    native/android/app/src/main/kotlin
else
  echo "── app: skipped, because it needs the step above"
fi

if [ $failed -ne 0 ]; then
  echo "FAILED"
  exit 1
fi
echo "PASSED"
