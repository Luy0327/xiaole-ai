#!/data/data/ai.antigem/files/usr/bin/bash
# proot-gradle.sh — 在 glibc proot 环境运行 Gradle（完整测试/验证通道）
#
# 本机宿主（Bionic）的结构性限制：
#   - robolectric-nativeruntime / conscrypt 的 manylinux JNI 无法加载（符号版本墙）；
#   - legacy SQLite 无 aarch64 支持（SQLiteLibraryLoader 架构映射抛异常）。
# 因此完整套件（含 SQLite/Room 与 NATIVE 图形类）只在本 glibc 环境可跑。
#
# 用法: scripts/proot-gradle.sh <gradle 参数...>
#   例:  scripts/proot-gradle.sh -PfullSuite=true testDebugUnitTest lintDebug assembleDebug
#
# 前置（已就绪，勿删）：
#   - ubuntu rootfs（proot-distro），提供 glibc loader 与用户态；
#   - ~/.gradle/jdks/eclipse_adoptium-25-aarch64-linux = glibc JDK 25（由 Temurin tar 包解出）；
#   - 绑定 /data（SDK shim 的软链指向 Termux usr/bin）、/system /apex /vendor（bionic 工具可执行）；
#   - LC_ALL=C.UTF-8（rootfs 无 en_US.UTF-8；内核名含中文，locale 不对会导致 SystemInfo 崩溃）。
set -e
ROOTFS=/data/user/0/ai.antigem/files/usr/var/lib/proot-distro/containers/ubuntu/rootfs
JDK=/data/user/0/ai.antigem/files/home/.gradle/jdks/eclipse_adoptium-25-aarch64-linux
proot -0 -r "$ROOTFS" -b /dev -b /proc -b /sys -b /data -b /system -b /system_ext -b /apex -b /vendor -b /odm -b /my_product \
  -w /data/user/0/ai.antigem/files/home/xiaole-ai \
  /bin/bash -c "export LC_ALL=C.UTF-8 LANG=C.UTF-8 JAVA_HOME=$JDK LD_LIBRARY_PATH=/apex/com.android.tethering/lib64:/apex/com.android.runtime/lib64/bionic:/apex/com.android.conscrypt/lib64:/system/lib64:/system_ext/lib64:/vendor/lib64:/odm/lib64:/my_product/lib64:\$JAVA_HOME/lib:\$LD_LIBRARY_PATH; export PATH=\$JAVA_HOME/bin:\$PATH; ./gradlew $*"
