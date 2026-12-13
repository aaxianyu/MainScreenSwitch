# 主屏切换（Moto Razr 2022 / XT2251-1）

把外屏设为系统主屏（“全功能外屏”），并可恢复内屏。执行需要 root 或 Shizuku 授权。

> **仅支持 Moto Razr 2022（XT2251-1）**，其他机型不支持，请勿使用。

## 功能

- 一键把主屏切到外屏，或恢复正常内屏（切换会软重启，恢复为完整重启）
- 为当前主屏保存分辨率与密度，切换完成后应用到新主屏
- 折叠锁定：展开 / 跟随 / 折叠
- 刘海屏设置：瀑布屏 / 默认
- 快捷设置磁贴：一键切换

## 构建

前提：JDK 17、Android SDK（build-tools 与 platform android-34）、Python 3。

在仓库根执行：

```powershell
powershell -ExecutionPolicy Bypass -File .\MainScreenSwitch\app\build.ps1
```

输出 `MainScreenSwitch\release\MainScreenSwitch.apk`。

脚本依次使用 `ANDROID_HOME`、`ANDROID_SDK_ROOT`、`%LOCALAPPDATA%\Android\Sdk` 作为 SDK 路径，自动选用最新的 build-tools 与已安装的 JDK 17。

## 签名

未提供发布密钥时使用本机 debug keystore 签名，产物仅供本机测试。发布构建通过环境变量提供密钥：

```powershell
$env:MS_KEYSTORE = 'C:\path\to\release.jks'
$env:MS_KSPASS   = '<store password>'
$env:MS_KEYALIAS = 'mainscreen'      # 省略时为 mainscreen
$env:MS_KEYPASS  = '<key password>'  # 省略时与 MS_KSPASS 相同
```

密钥与口令不随仓库分发。

## 目录

```
.
├─ .gitignore
├─ LICENSE
├─ THIRD_PARTY_NOTICES.md
├─ third_party/  Apache-2.0 全文
└─ MainScreenSwitch/
   ├─ app/      源码（src、res、libs）与离线构建脚本 build.ps1
   ├─ release/  构建输出
   └─ README.md
```

## 许可

本项目以 MIT 许可发布，见 [LICENSE](../LICENSE)。

`app/libs` 下的第三方二进制用于离线构建，来源与许可见 [THIRD_PARTY_NOTICES.md](../THIRD_PARTY_NOTICES.md)。

## 版本

1.0（versionCode 1）