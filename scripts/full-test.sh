#!/data/data/ai.antigem/files/usr/bin/bash
# full-test.sh — 完整单元测试通道（glibc proot + 单次 daemon）
#
# 背景：~/.gradle/gradle.properties 把 org.gradle.java.home 固定成 bionic JDK，
# 直接用 scripts/proot-gradle.sh 会让测试 worker 继续用 bionic，Robolectric NATIVE
# 全部 libdl.so.2 失败。这里显式覆盖为 glibc JDK，并强制单次 daemon。
#
# 用法:
#   scripts/full-test.sh                         # 全部用例
#   scripts/full-test.sh --tests "ai.xiaole.app.agent.harness.*"
#
set -e
REPO="$(cd "$(dirname "$0")/.." && pwd)"
JDK="$HOME/.gradle/jdks/eclipse_adoptium-25-aarch64-linux"

if [ ! -x "$JDK/bin/java" ]; then
  echo "找不到 glibc JDK: $JDK" >&2
  echo "需要 Temurin 25 aarch64（glibc）解包到 ~/.gradle/jdks/eclipse_adoptium-25-aarch64-linux" >&2
  exit 1
fi

"$REPO/scripts/proot-gradle.sh" --stop >/dev/null 2>&1 || true
exec "$REPO/scripts/proot-gradle.sh" --no-daemon \
  -Dorg.gradle.java.home="$JDK" \
  -PfullSuite=true \
  :app:testDebugUnitTest "$@"
