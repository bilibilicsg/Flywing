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
tools/                   pack.py、Sign.java
```

## 致谢

- [ESurfingClient-CVersion](https://github.com/BadGhost520/ESurfingClient-CVersion) —— 认证引擎与协议实现
- [ESurfingClient-CVersion-Android-APK](https://github.com/anshenglv/ESurfingClient-CVersion-Android-APK) —— JNI 集成与网络绑定思路参考

## 协议

[Apache-2.0](LICENSE)
