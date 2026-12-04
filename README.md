# Flywing

面向**广东天翼校园网**的 Android 客户端：把开源认证引擎内置进 App，用原生安卓界面完成一键认证、后台保活、掉线自动重连，并实时显示网速、延迟与当前 Wi-Fi。

> 认证逻辑来自 [ESurfingClient-CVersion](https://github.com/BadGhost520/ESurfingClient-CVersion)（Apache-2.0）。
> 本项目只做 Android 外壳与交互层。仅供学习交流，请遵守所在学校的网络使用规定。

## 功能

- **一键认证**：账号 / 密码 / 认证通道（Windows / Linux / Android / iOS / macOS）
- **内置引擎（JNI）**：引擎编译为 `libesurf.so`，与 App 同进程运行，不 exec 外部二进制
- **认证请求强制走 Wi-Fi**：`bindProcessToNetwork` 真正管辖引擎 socket，避免被移动数据抢走
- **可选 SSID 白名单**：只在指定 Wi-Fi 下认证；读不到 SSID 时按开关降级
- **保活组合**：前台服务 + CPU 唤醒锁 + 看门狗线程 + 开机自启 + JobScheduler + AlarmManager 定时唤醒 + 电池优化引导
- **掉线检测**：可调间隔（10–300 秒，默认 45）探测 `generate_204`，亮屏/解锁、网络切换时立即加探，被踢即换身份重认证
- **实时监控**：上下行速率、TCP 延迟、本次累计流量、掉线次数、当前 Wi-Fi 名称
- **状态联动**：日志出现「已认证/已连接/认证失败」时，状态、胶囊、通知栏同步变化，失败原因翻译成人话
- **通知栏操作**：常驻通知带「重试」「暂停」按钮
- **权限引导**：四步引导（通知 / 定位 / 电池优化 / 账号），每项说明用途
- **检查更新**：查 GitHub Releases，有新版本弹窗询问 → 带进度下载 → 自动拉起安装器；失败可跳转 GitHub 手动下载
- **快捷磁贴**：控制中心一键认证/断开，状态实时跟随
- **其他**：运行日志（自动跟随 + 手动滚动）、一键诊断、配置导入导出、认证时段、关于页

## 截图

| 首页 | 设置 | 关于 |
|:--:|:--:|:--:|
| ![首页](docs/home.jpg) | ![设置](docs/settings.jpg) | ![关于](docs/about.jpg) |

## 工作原理

```
MainActivity（原生界面，纯 Java，无 AndroidX）
      │
      ▼
EsurfService（前台服务）
  ├─ auth 线程：写配置 → 调 JNI 启动引擎 → 尾随日志 → 状态机
  ├─ stats 线程：TrafficStats 速率 + TCP 延迟
  ├─ probe 线程：generate_204 探测，被踢即重认证
  ├─ watchdog：线程/引擎状态自检
  └─ 网络回调：默认网络变化 → 停止/恢复认证
      │ JNI
      ▼
libesurf.so（上游 C 引擎，编译自 ESurfingClient-CVersion）
```

**为什么用 JNI 而不是子进程**：子进程的 socket 不受 `bindProcessToNetwork` 管辖，无法保证认证请求走 Wi-Fi；同进程运行后绑定真正生效，也去掉了 `targetSdk < 29` 的限制（现为 33）。

**为什么不重写认证协议**：服务端按 Algo-ID 下发不同的加密算法（DES 六密钥、3DES、XXTEA、SM4 变体、SNOW3G、ZUC 等十余种），重写等于复刻一整套密码学。

## 构建

不依赖 Gradle；用 JDK + aapt2 + R8(d8) + apksig 直接出包。

**依赖**
| 工具 | 说明 |
|---|---|
| JDK 17 | `javac` / `keytool` |
| aapt2 | 资源与清单编译 |
| R8 | 提供 `d8`，class → dex |
| apksig | v2 签名 |
| `tools/pack.py` | 打包并对存储条目做 4 字节对齐（等价 `zipalign`，**不对齐会导致图标加载失败**） |

```bash
# 准备：tools/r8.jar、tools/apksig.jar、android.jar、aapt2、release.p12
./build.sh 1 1.0     # 版本号 版本名
# 产物：Feiyi.apk
```

`libs/arm64-v8a/` 只保留三个文件：`libesurf.so`（静态链接了精简版 libcurl）、`libssl.so.3`、`libcrypto.so.3`。
安装包约 3.3 MB。

打 tag（`v7.3` 这种）会触发 `.github/workflows/build.yml`，用同样的流程在 GitHub Actions 里出包并上传 Release。CI 直接用仓库里已提交的 `libs/`，**不重编 native**；工具链固定用 build-tools r34 + platform 34 的官方 zip（aapt2 / d8 / apksigner / android.jar）。签名证书取自仓库 secret `KEYSTORE_BASE64` / `KEYSTORE_PASS`（PKCS12，别名 `feiyi`）；没配置时 CI 会生成一次性证书，能出包但不能覆盖安装正式版。

### 安装包体积构成

3.3 MB 里几乎全是 native 库（dex + 资源 + 图标合计只有约 0.1 MB）：

| 文件 | 原始大小 | APK 内压缩后 | 占比 |
|---|---:|---:|---:|
| `libs/arm64-v8a/libcrypto.so.3` | ~5.0 MB | ~2.3 MB | ~72% |
| `libs/arm64-v8a/libesurf.so` | ~0.90 MB | ~0.44 MB | ~13% |
| `libs/arm64-v8a/libssl.so.3` | ~0.84 MB | ~0.37 MB | ~12% |
| 其他（`classes.dex`、资源、图标） | — | ~0.1 MB | ~3% |

- `libcrypto.so.3` 是绝对大头：引擎只用到摘要/对称算法和 TLS 底层，但 Android 系统里没有 OpenSSL 3，只能自己带。
- `libssl.so.3` 是 TLS 层，依赖 `libcrypto.so.3`；两者都从 App 私有 native 库目录加载。
- `libesurf.so` 已把精简版 `libcurl.a` 静态链进去，所以 APK 里没有 `libcurl.so`。三个 .so 都是 strip 过的（无 `.symtab`；`libesurf.so` 是编译后用 `llvm-strip --strip-unneeded` 处理的）。

## 如何复现 native 引擎

仓库只提交编译好的 `libs/arm64-v8a/*.so`；native 源码不随本仓库分发，来自上游
[ESurfingClient-CVersion](https://github.com/BadGhost520/ESurfingClient-CVersion)（Apache-2.0）。
需要重编时，准备一台 aarch64 环境（Termux 即可），共三步：

1. **编 `libcurl.a`**：`tools/build-curl.sh` 从 curl-8.11.1 源码出发，自动打两个补丁、按最小配置 configure，产出静态库 `libcurl.a`。参数全部用环境变量暴露（`CC` / `SYSROOT` / `OPENSSL_PREFIX` / `EXTRA_INCLUDE` / `TARGET` / `BUILD_ROOT`），完整说明看脚本头部注释。

   ```bash
   # Termux 原生编译（最省事）
   pkg install clang make patch tar openssl ndk-sysroot
   ./tools/build-curl.sh

   # 本项目出包时用的交叉方式：staged prefix 做 sysroot
   CC=<prefix>/bin/clang SYSROOT=<prefix> EXTRA_INCLUDE=<headers> \
   OPENSSL_PREFIX=<openssl-prefix> ./tools/build-curl.sh
   ```

   两个补丁是必需的，都在 `tools/patches/`：

   - `curl-8.11.1-01-curl_printf.patch`：`lib/curl_printf.h` 里 `CURL_TEMP_PRINTF` 的 `#error` 换成空宏（configure **之前**打）；
   - `curl-8.11.1-02-curl_config-off_t.patch`：给 configure 生成的 `lib/curl_config.h` 补 `CURL_OFF_T_C`（configure **之后**打）。

2. **编译引擎并链接**：用同一套 clang 编译上游 C 引擎 + JNI 胶水，把 `libcurl.a` 静态链接进去。关键点：定义 `-DCURL_STATICLIB`；链接顺序是「引擎 .o → `libcurl.a` → `-lssl -lcrypto`」；引擎源码与 JNI 胶水的文件清单参考 [ESurfingClient-CVersion-Android-APK](https://github.com/anshenglv/ESurfingClient-CVersion-Android-APK) 的 `app/src/main/cpp/CMakeLists.txt`。完整命令模板在 `tools/build-curl.sh` 头部注释第 3 节。

   ```bash
   $CC -shared -o libesurf.so objs/*.o "$CURL_SRC/lib/.libs/libcurl.a" \
       -L"$OPENSSL_PREFIX/lib" -lssl -lcrypto -llog -lm -ldl -pthread -latomic
   llvm-strip --strip-unneeded libesurf.so
   ```

   运行时依赖是 `libssl.so.3` / `libcrypto.so.3`（系统里没有 OpenSSL 3），必须和 `libesurf.so` 一起放进 `libs/arm64-v8a/`。

3. **打包**：`./build.sh <versionCode> <versionName>`。其中 `tools/pack.py` 把 `libs/arm64-v8a/` 下的 .so 和 `classes.dex` 一起打进 APK，并对所有条目做 4 字节对齐（等价 `zipalign`）。

   ```bash
   ./build.sh 1 1.0
   ```

> 只改 Java/资源时不需要动 native：直接用仓库里的 `libs/` 跑 `./build.sh` 即可。

## 已知限制

- 仅适配**广东**天翼校园网，其他省份认证流程不同
- 只提供 `arm64-v8a`，32 位设备无法使用
- Android 13+ 读 SSID 需要「定位 + 附近设备」权限，且定位开关必须打开；权限为「仅使用时允许」时后台会被系统脱敏
- 国产 ROM 的「自启动 / 后台运行 / 电池优化」是独立开关，需手动允许
- 账号密码目前以明文存于应用私有目录（后续计划用 Android Keystore 加密）

## 目录结构

```
src/com/dsh/esurfing/
├── MainActivity.java    界面：状态/引导/设置/日志/账号弹窗/关于
├── EsurfService.java    前台服务：JNI 引擎、统计、探测、看门狗、通知
├── BootReceiver.java    开机/更新后自启
├── KeepAliveJob.java    JobScheduler 兜底
└── AlarmWake.java       AlarmManager 定时唤醒
res/                     图标与文案
libs/arm64-v8a/          libesurf.so 与 curl/openssl 依赖
tools/                   pack.py、Sign.java、build-curl.sh、patches/
```

## 贡献

欢迎修 bug、补机型兼容、改文档。

1. **Fork 后从 `main` 开分支**，分支名带类型，例如 `fix/ssid-permission-13`、`feat/notify-retry`、`docs/build-curl`。
2. **一个 PR 只做一件事**：不要顺手改版本号，也不要提交 `*.apk` / `*.p12` / `tools/r8.jar` 之类的产物或第三方二进制（`.gitignore` 已忽略前两类）。
3. **提 PR 前至少做到**：
   - 本地能出包：`./build.sh 1 1.0`（依赖见「构建」一节）；
   - 动了 `tools/` 或 `.github/`：`bash -n tools/build-curl.sh` 通过，workflow 改动能被 YAML 解析、tag 触发条件没被破坏；
   - 动了 `libs/` 或 curl 补丁：按「如何复现 native 引擎」重编，并在 PR 里说明验证结果。
4. **PR 描述**写清：改了什么、在什么机型和 Android 版本上测过、怎么验证；涉及界面的附截图。
5. **提交信息**用 `type: 摘要`（`feat:` / `fix:` / `docs:` / `chore:`），与现有提交风格保持一致。

涉及认证协议或上游引擎的改动，建议先开 issue 讨论再动代码。

## 致谢

- [ESurfingClient-CVersion](https://github.com/BadGhost520/ESurfingClient-CVersion) —— 认证引擎与协议实现
- [ESurfingClient-CVersion-Android-APK](https://github.com/anshenglv/ESurfingClient-CVersion-Android-APK) —— JNI 集成与网络绑定思路参考

## 构建与发布约定

- 打 tag 会触发 CI **构建并校验** APK，但**不会**自动覆盖 Release 资产（避免签名/内容被意外替换）
- 需要由 CI 发布时：在 Actions 里手动运行 `Build APK`，勾选 `publish`，并从对应 tag 触发
- 正式签名证书通过仓库 Secrets `KEYSTORE_BASE64` / `KEYSTORE_PASS` 注入（别名 `feiyi`），务必保证与本地一致，否则用户无法覆盖安装

## 协议

[Apache-2.0](LICENSE)
