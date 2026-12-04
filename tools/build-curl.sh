#!/usr/bin/env bash
###############################################################################
# tools/build-curl.sh —— 为 libesurf.so 交叉编译“精简版” libcurl 静态库
#
# 目标
#   从 curl-8.11.1 源码出发，自动打完两个 aarch64/Android 必需的补丁，configure
#   出一份最小配置，编出静态库 libcurl.a（不产出 libcurl.so）。
#   这个 libcurl.a 被静态链接进 libesurf.so，因此 APK 的 lib/arm64-v8a/ 里只有
#   libesurf.so / libssl.so.3 / libcrypto.so.3 三个文件，没有 libcurl.so。
#
# 依赖
#   - curl-8.11.1 源码（默认自动下载；也可以 CURL_TARBALL 指向本地 tar.gz）
#   - clang（Termux: `pkg install clang`；或 Android NDK 的 clang）
#   - aarch64 Android 的 sysroot 头文件（Termux: `pkg install ndk-sysroot`；
#     或 NDK 自带 sysroot、或自己 staged 的 prefix）
#   - OpenSSL 3 的头文件 + libssl/libcrypto（Termux: `pkg install openssl`；
#     交叉环境自己准备一个 prefix，只要 include/openssl/ssl.h 与 lib/ 存在）
#   - GNU make、patch、tar（Termux: `pkg install make patch tar`）
#
# 用法
#   Termux 里本机（原生）编译，最省事：
#     pkg install clang make patch tar openssl ndk-sysroot
#     ./tools/build-curl.sh                 # SYSROOT 留空 = 不套 --target/--sysroot
#
#   参考环境（本项目实际出包用的方式：staged Termux prefix 做 sysroot）：
#     CC=/root/workspace/tc/prefix/bin/clang \
#     SYSROOT=/root/workspace/tc/prefix \
#     EXTRA_INCLUDE=/root/workspace/tc/hdrs \
#     OPENSSL_PREFIX=/root/workspace/tc/ossl \
#     ./tools/build-curl.sh
#
#   产物默认在 $BUILD_ROOT/curl-8.11.1/lib/.libs/libcurl.a，脚本结束会打印
#   路径、大小和 sha256。重复运行会跳过已完成源码（CLEAN=1 可强制重来）。
#
# 参数（全部用环境变量覆盖）
#   CURL_VERSION      默认 8.11.1
#   CURL_TARBALL      本地源码包路径；留空则从 https://curl.se/download 下载
#   BUILD_ROOT        工作目录，默认 $HOME/curlbuild（在仓库外，避免污染 git）
#   TARGET            clang --target 值，默认 aarch64-linux-android26
#   SYSROOT           clang --sysroot 值；留空 = 原生编译（Termux 默认这样）
#   OPENSSL_PREFIX    OpenSSL 的 --with-openssl 前缀；默认取 SYSROOT，再退到 $PREFIX
#   EXTRA_INCLUDE     额外 -I 目录（staged 头文件时用，可留空）
#   CC                编译器，默认 clang（可以是绝对路径或 PATH 里的名字）
#   AR                归档器，默认找 CC 同目录的 llvm-ar，再退到 ar
#   RANLIB            默认找 CC 同目录的 llvm-ranlib，找不到就用 true（llvm-ar 已建索引）
#   JOBS              并行数，默认 CPU 核数
#   CLEAN             1 = 删掉旧源码目录重来
#   CONFIGURE_EXTRA   追加给 configure 的参数（可选，原样拼接）
#
# 两个补丁（都在 tools/patches/，按顺序打，脚本会自动处理）
#   1) curl-8.11.1-01-curl_printf.patch
#      lib/curl_printf.h 里 CURL_TEMP_PRINTF 的 #error 换成空宏。必须在 configure 前打。
#   2) curl-8.11.1-02-curl_config-off_t.patch
#      configure 生成的 lib/curl_config.h 末尾追加 CURL_OFF_T_C。必须在 configure 后打。
#      这个文件的末尾内容依赖 configure 探测结果，若补丁上下文对不上，脚本会退化为
#      直接追加同样的宏并告警（效果一致）。
#
# 本脚本产出的 libcurl.a 怎么链进 libesurf.so
# ---------------------------------------------------------------------------
# 1) 引擎源码：上游 ESurfingClient-CVersion（Apache-2.0）的 C 源码 + 一层 JNI 胶水
#    （JNI 胶水不随本仓库分发，仓库里只有编译好的 libs/arm64-v8a/libesurf.so）。
# 2) 编译引擎对象（C11、PIC、静态 curl 必须定义 CURL_STATICLIB）：
#
#      $CC -O2 -fPIC -std=c11 -DCURL_STATICLIB \
#          -I<engine>/app/include -I<engine>/app/src -I<engine>/app/third_party \
#          -I"$CURL_SRC/include" -I"$OPENSSL_PREFIX/include" \
#          -c <按上游 app/CMakeLists.txt 列出的 .c/.cpp> -o <对应 .o>
#
# 3) 链接成共享库（顺序别换：libcurl.a 在使用它的 .o 之后、ssl/crypto 之前）：
#
#      $CC -shared -o libesurf.so objs/*.o \
#          "$CURL_SRC/lib/.libs/libcurl.a" \
#          -L"$OPENSSL_PREFIX/lib" -lssl -lcrypto \
#          -llog -lm -ldl -pthread -latomic
#
#    注意：
#    * 不要给 libcurl.a 套 -Wl,--whole-archive，链接器按需拉取即可，否则 .so 更大。
#    * 产物要 strip：llvm-strip --strip-unneeded libesurf.so（仓库里的 libesurf.so
#      已 strip，无 .symtab；不 strip 会大出好几百 KB）。
#    * 运行时 DT_NEEDED 是 libssl.so.3 / libcrypto.so.3 / liblog.so / libm.so / libdl.so，
#      所以 libssl.so.3 与 libcrypto.so.3 必须和 libesurf.so 一起放进
#      libs/arm64-v8a/（系统里没有 OpenSSL 3，App 从自己的 native lib 目录加载）。
#    * libcurl 是静态链接的，APK 里不会出现 libcurl.so。
#
# 4) 打包：把 libesurf.so / libssl.so.3 / libcrypto.so.3 放进 libs/arm64-v8a/ 后，
#    运行 ./build.sh <versionCode> <versionName>，其中 tools/pack.py 会把这些 .so
#    按 4 字节对齐打进 APK（等价 zipalign，缺对齐会导致图标/资源异常）。
#
# 5) CI 不跑本脚本：.github/workflows/build.yml 直接用仓库里已提交的 libs/，
#    只有需要升级 curl / 重编 native 时才在本地（或 Termux）跑一次并提交 .so。
###############################################################################

set -euo pipefail

# --------------------------------------------------------------------------- #
# 参数：全部可用环境变量覆盖
# --------------------------------------------------------------------------- #
CURL_VERSION="${CURL_VERSION:-8.11.1}"
CURL_TARBALL="${CURL_TARBALL:-}"
BUILD_ROOT="${BUILD_ROOT:-${HOME:-/tmp}/curlbuild}"
TARGET="${TARGET:-aarch64-linux-android26}"
SYSROOT="${SYSROOT:-}"
OPENSSL_PREFIX="${OPENSSL_PREFIX:-${SYSROOT:-${PREFIX:-}}}"
EXTRA_INCLUDE="${EXTRA_INCLUDE:-}"
CC="${CC:-clang}"
AR="${AR:-}"
RANLIB="${RANLIB:-}"
JOBS="${JOBS:-$(getconf _NPROCESSORS_ONLN 2>/dev/null || echo 4)}"
CLEAN="${CLEAN:-0}"
CONFIGURE_EXTRA="${CONFIGURE_EXTRA:-}"

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PATCH_DIR="$SCRIPT_DIR/patches"
PATCH1="$PATCH_DIR/curl-8.11.1-01-curl_printf.patch"
PATCH2="$PATCH_DIR/curl-8.11.1-02-curl_config-off_t.patch"
SRC="$BUILD_ROOT/curl-$CURL_VERSION"
LIB="$SRC/lib/.libs/libcurl.a"
LOG="$BUILD_ROOT/build-curl.log"

# --------------------------------------------------------------------------- #
# 小工具
# --------------------------------------------------------------------------- #
log()  { printf '[build-curl] %s\n' "$*"; }
warn() { printf '[build-curl] WARN: %s\n' "$*" >&2; }
die()  { printf '[build-curl] ERROR: %s\n' "$*" >&2; exit 1; }

usage() {
  awk 'NR==1{next}
       /^#!/{next}
       /^#+[[:space:]]*$/{print ""; next}
       /^#/{sub(/^# ?/,""); print; next}
       {exit}' "${BASH_SOURCE[0]}"
}

if [ "${1:-}" = "-h" ] || [ "${1:-}" = "--help" ]; then
  usage
  exit 0
fi

# --------------------------------------------------------------------------- #
# 前置检查
# --------------------------------------------------------------------------- #
command -v tar   >/dev/null 2>&1 || die "缺 tar"
command -v make  >/dev/null 2>&1 || die "缺 make（Termux: pkg install make）"
command -v patch >/dev/null 2>&1 || die "缺 patch（Termux: pkg install patch）"
[ -f "$PATCH1" ] || die "找不到补丁：$PATCH1"
[ -f "$PATCH2" ] || die "找不到补丁：$PATCH2"

CC_BIN="$(command -v "$CC" 2>/dev/null || true)"
[ -n "$CC_BIN" ] || die "找不到编译器：CC=$CC（Termux: pkg install clang）"

if [ -z "$AR" ]; then
  if [ -x "$(dirname "$CC_BIN")/llvm-ar" ]; then
    AR="$(dirname "$CC_BIN")/llvm-ar"
  else
    AR="ar"
  fi
fi
command -v "$AR" >/dev/null 2>&1 || [ -x "$AR" ] || die "找不到归档器：AR=$AR"

if [ -z "$RANLIB" ]; then
  if [ -x "$(dirname "$CC_BIN")/llvm-ranlib" ]; then
    RANLIB="$(dirname "$CC_BIN")/llvm-ranlib"
  else
    RANLIB="true"
  fi
fi

[ -n "$OPENSSL_PREFIX" ] || die "请设置 OPENSSL_PREFIX（含 include/openssl/ssl.h 与 lib/ 的 OpenSSL 3 前缀）"
[ -f "$OPENSSL_PREFIX/include/openssl/ssl.h" ] || \
  die "OPENSSL_PREFIX=$OPENSSL_PREFIX 下没有 include/openssl/ssl.h（Termux: pkg install openssl）"
if [ ! -d "$OPENSSL_PREFIX/lib" ] && [ ! -d "$OPENSSL_PREFIX/lib64" ]; then
  die "OPENSSL_PREFIX=$OPENSSL_PREFIX 下找不到 lib/ 或 lib64/"
fi

if [ -n "$SYSROOT" ] && [ ! -d "$SYSROOT" ]; then
  die "SYSROOT=$SYSROOT 不存在"
fi

mkdir -p "$BUILD_ROOT"
: > "$LOG"

log "curl $CURL_VERSION"
log "  BUILD_ROOT   = $BUILD_ROOT"
log "  CC           = $CC_BIN"
log "  AR / RANLIB  = $AR / $RANLIB"
log "  target       = ${TARGET}（SYSROOT 为空时表示原生编译，不传 --target）"
log "  SYSROOT      = ${SYSROOT:-<原生>}"
log "  OPENSSL      = $OPENSSL_PREFIX"
log "  JOBS         = $JOBS"

# --------------------------------------------------------------------------- #
# 1. 取源码
# --------------------------------------------------------------------------- #
if [ "$CLEAN" = "1" ]; then
  log "CLEAN=1：删除旧源码目录 $SRC"
  rm -rf "$SRC"
fi

if [ ! -f "$SRC/configure" ]; then
  if [ -n "$CURL_TARBALL" ]; then
    [ -f "$CURL_TARBALL" ] || die "CURL_TARBALL 不存在：$CURL_TARBALL"
    TARBALL="$CURL_TARBALL"
  else
    TARBALL="$BUILD_ROOT/curl-$CURL_VERSION.tar.gz"
    if [ ! -f "$TARBALL" ]; then
      URL="https://curl.se/download/curl-$CURL_VERSION.tar.gz"
      log "下载 $URL"
      if command -v curl >/dev/null 2>&1; then
        curl -fL --retry 3 -o "$TARBALL.part" "$URL"
      elif command -v wget >/dev/null 2>&1; then
        wget -O "$TARBALL.part" "$URL"
      elif command -v python3 >/dev/null 2>&1; then
        python3 - "$URL" "$TARBALL.part" <<'PY'
import sys, urllib.request
urllib.request.urlretrieve(sys.argv[1], sys.argv[2])
PY
      else
        die "没有 curl/wget/python3 可下载源码；请用 CURL_TARBALL 指定本地 tar.gz"
      fi
      mv "$TARBALL.part" "$TARBALL"
    fi
  fi

  log "解压 $(basename "$TARBALL") -> $BUILD_ROOT"
  tar -xzf "$TARBALL" -C "$BUILD_ROOT"
fi

[ -f "$SRC/configure" ] || \
  die "源码目录不对：$SRC/configure 不存在（tar 包顶层目录应为 curl-$CURL_VERSION/）"

if [ -f "$LIB" ] && [ "$CLEAN" != "1" ]; then
  log "已存在 $LIB，跳过编译（要重编请加 CLEAN=1）"
  ls -l "$LIB"
  exit 0
fi

# --------------------------------------------------------------------------- #
# 2. 打补丁 1（configure 之前）
# --------------------------------------------------------------------------- #
apply_patch1() {
  local f="$SRC/lib/curl_printf.h"

  if grep -q 'define CURL_TEMP_PRINTF(fmt, args)' "$f"; then
    log "补丁 1 已应用，跳过"
    return 0
  fi

  log "应用补丁 1：$PATCH1"
  if patch -p1 -d "$SRC" --batch --forward < "$PATCH1" >>"$LOG" 2>&1; then
    log "补丁 1 完成"
    return 0
  fi

  warn "补丁 1 未能干净应用，退化为 sed 替换（等价）"
  sed -i 's|^#error "CURL_TEMP_PRINTF must be set before including curl/mprintf.h"$|#define CURL_TEMP_PRINTF(fmt, args)|' "$f"
  rm -f "$f.rej" "$f.orig"
  grep -q 'define CURL_TEMP_PRINTF(fmt, args)' "$f" || die "补丁 1 失败：$f 未改动"
  log "补丁 1 完成（sed 兜底）"
}
apply_patch1

# --------------------------------------------------------------------------- #
# 3. 组装编译器包装（可选：交叉编译时补 --target/--sysroot）
# --------------------------------------------------------------------------- #
CONFIG_CC="$CC_BIN"
if [ -n "$SYSROOT" ]; then
  WRAPPER="$BUILD_ROOT/ccwrap.sh"
  # 用 %q 逐参数转义，路径里有空格也不会坏
  CARGS=( "$CC_BIN" "--target=$TARGET" "--sysroot=$SYSROOT" )
  MULTIARCH_INC="$SYSROOT/include/aarch64-linux-android"
  if [ -d "$MULTIARCH_INC" ]; then
    CARGS+=( "-I$MULTIARCH_INC" )
  else
    warn "没有 $MULTIARCH_INC（非 Termux 风格 sysroot？可忽略或用 EXTRA_INCLUDE 补）"
  fi
  if [ -n "$EXTRA_INCLUDE" ]; then
    CARGS+=( "-I$EXTRA_INCLUDE" )
  fi

  {
    printf '#!/bin/sh\n'
    printf 'exec'
    printf ' %q' "${CARGS[@]}"
    printf ' "$@"\n'
  } > "$WRAPPER"
  chmod +x "$WRAPPER"
  CONFIG_CC="$WRAPPER"
  log "交叉编译：CC 包装脚本 $WRAPPER"
  if [ -n "$EXTRA_INCLUDE" ]; then
    log "  EXTRA_INCLUDE = $EXTRA_INCLUDE"
  fi
else
  log "原生编译模式：不套 --target/--sysroot（Termux 默认走这里）"
fi

# --------------------------------------------------------------------------- #
# 4. configure（最小配置：不要 zlib/brotli/zstd/psl/ssh2/idn2，不要 http2，
#    不要 ldap/rtsp/ftp 之外的一堆协议，静态库 + OpenSSL）
# --------------------------------------------------------------------------- #
log "configure ...（日志 $LOG）"
CONFIGURE_ARGS=(
  --enable-static
  --disable-shared
  --disable-dependency-tracking
  --without-zlib
  --without-libidn2
  --without-libpsl
  --without-brotli
  --without-zstd
  --without-libssh2
  --disable-ldap
  --disable-ldaps
  --disable-rtsp
  --disable-dict
  --disable-telnet
  --disable-tftp
  --disable-pop3
  --disable-imap
  --disable-smtp
  --disable-gopher
  --disable-mqtt
  --disable-smb
  --disable-http2
  --disable-manual
  --disable-docs
  "--with-openssl=$OPENSSL_PREFIX"
)
if [ -n "$SYSROOT" ]; then
  CONFIGURE_ARGS+=( "--host=$TARGET" )
fi
# shellcheck disable=SC2206
if [ -n "$CONFIGURE_EXTRA" ]; then
  CONFIGURE_ARGS+=( $CONFIGURE_EXTRA )
fi

(
  cd "$SRC"
  CC="$CONFIG_CC" AR="$AR" RANLIB="$RANLIB" \
    ./configure "${CONFIGURE_ARGS[@]}"
) 2>&1 | tee -a "$LOG" || die "configure 失败，见 $LOG"

# --------------------------------------------------------------------------- #
# 5. 打补丁 2（configure 之后，curl_config.h 已生成）
# --------------------------------------------------------------------------- #
apply_patch2() {
  local f="$SRC/lib/curl_config.h"

  [ -f "$f" ] || die "configure 之后没有生成 $f"

  if grep -q 'CURL_OFF_T_C' "$f"; then
    log "补丁 2 已应用，跳过"
    return 0
  fi

  log "应用补丁 2：$PATCH2"
  if patch -p1 -d "$SRC" --batch --forward < "$PATCH2" >>"$LOG" 2>&1; then
    log "补丁 2 完成"
    return 0
  fi

  warn "补丁 2 的上下文与本次 curl_config.h 不一致，改为直接追加同样的宏"
  rm -f "$f.rej" "$f.orig"
  {
    printf '\n/* added for android build (tools/build-curl.sh fallback) */\n'
    printf '#ifndef CURL_OFF_T_C\n'
    printf '#define CURL_OFF_T_C(X) (X ## LL)\n'
    printf '#endif\n'
  } >> "$f"
  grep -q 'CURL_OFF_T_C(X)' "$f" || die "补丁 2 失败：$f 未改动"
  log "补丁 2 完成（追加兜底）"
}
apply_patch2

# --------------------------------------------------------------------------- #
# 6. 编译静态库
# --------------------------------------------------------------------------- #
log "make -C lib -j$JOBS"
make -C "$SRC/lib" -j"$JOBS" 2>&1 | tee -a "$LOG" || die "make 失败，见 $LOG"

[ -f "$LIB" ] || die "编译结束但没找到 $LIB（可查看 $LOG）"

# --------------------------------------------------------------------------- #
# 7. 汇总
# --------------------------------------------------------------------------- #
SIZE="$(wc -c < "$LIB" | tr -d ' ')"
SHA="$( { sha256sum "$LIB" 2>/dev/null || shasum -a 256 "$LIB" 2>/dev/null; } | awk '{print $1}' || true)"

{
  printf 'CURL_VERSION=%s\n' "$CURL_VERSION"
  printf 'TARGET=%s\n' "$TARGET"
  printf 'SYSROOT=%s\n' "$SYSROOT"
  printf 'OPENSSL_PREFIX=%s\n' "$OPENSSL_PREFIX"
  printf 'CC=%s\n' "$CC_BIN"
  printf 'AR=%s\n' "$AR"
  printf 'RANLIB=%s\n' "$RANLIB"
  printf 'CONFIGURE_ARGS=%s\n' "${CONFIGURE_ARGS[*]}"
} > "$BUILD_ROOT/last-build.env"

cat <<TXT

============================================================
[build-curl] 完成
  libcurl.a : $LIB
  大小      : $SIZE bytes
  sha256    : $SHA
  构建参数  : $BUILD_ROOT/last-build.env
  完整日志  : $LOG

下一步（详见本脚本头部注释 / README「如何复现 native 引擎」）：
  1) 把 libcurl.a 静态链进 libesurf.so（-DCURL_STATICLIB，链接顺序见头部注释）；
  2) llvm-strip --strip-unneeded libesurf.so；
  3) libesurf.so + libssl.so.3 + libcrypto.so.3 放进 libs/arm64-v8a/；
  4) ./build.sh <versionCode> <versionName>  → tools/pack.py 4 字节对齐打包。
============================================================
TXT
