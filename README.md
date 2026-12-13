# 主屏切换（Moto Razr 2022 / XT2251-1）

把外屏设为系统主屏（“全功能外屏”），并可恢复内屏。应用通过 root 或 Shizuku 以 shell 命令修改系统显示设置，因此需要高权限。

> **仅支持 Moto Razr 2022（XT2251-1）**，其他机型不支持，请勿使用。

## 功能

- 一键把主屏切到外屏，或恢复正常内屏
- 为当前主屏保存分辨率与密度，切换完成后自动应用到新主屏
- 折叠锁定：展开 / 跟随铰链 / 折叠
- 刘海屏设置：瀑布屏 / 默认
- 快捷设置磁贴：不打开应用即可切换

## 系统要求

- Moto Razr 2022（XT2251-1）
- Android 12（API 31）及以上
- root 授权，或已启动并授权的 [Shizuku](https://github.com/RikkaApps/Shizuku)

## 安装

从 [Releases](https://github.com/aaxianyu/MainScreenSwitch/releases) 下载 `MainScreenSwitch.apk` 安装（需允许安装未知来源应用），或用 adb：

```powershell
adb install MainScreenSwitch.apk
```

也可以自行构建，见下方「构建」。

若设备上装过调试签名的旧版本，需先卸载再安装，否则会因签名不一致而失败。

## 使用

### 选择执行方式

在「执行方式」中选择 **Root** 或 **Shizuku**：

- Root：点 Root 后授予 root 权限，应用会检查 `id` 输出确认已授权
- Shizuku：先在 Shizuku 应用内启动服务，再点 Shizuku 并在弹窗中允许授权

未授权时所有操作都会提示「执行方式未授权」。

### 切换到外屏

点「切换为外屏主显示」，然后合上手机，合上后自动开始切换。设备会软重启（约 30 秒），完成后外屏成为系统主屏。

### 恢复正常内屏

点「恢复正常内屏」，设备会完整重启（约 1 分钟）。展开状态下恢复可能不生效，建议先合上手机再点恢复。

### 快捷磁贴

在系统快捷设置面板中编辑磁贴，添加「主屏切换」。磁贴按当前状态切换：外屏主显示时点击恢复内屏，否则切到外屏。磁贴切换同样会重启设备。

### 分辨率与密度

选择预设或输入数值后立即应用到当前主屏并保存。10 秒内点「保存更改」保留，超时自动还原。切换完成后保存的值会应用到新主屏。

密度过低可能导致桌面反复停止，请谨慎设置。

### 折叠锁定与刘海

- 折叠锁定分「展开 / 默认 / 折叠」三态，10 秒内可还原，超时自动还原
- 刘海设置作用于当前主屏，与对调切换相互独立；切换外屏时会应用瀑布屏，恢复内屏时还原默认

## 注意事项

- 切换会软重启系统服务，恢复会完整重启整机，期间屏幕不可用，请勿中途断电
- 应用会修改系统的显示覆盖、刘海仿真覆盖层与部分 `persist` 属性
- 展开状态下恢复正常内屏可能不生效，恢复前请先合上手机
- 卸载前请先恢复正常内屏，否则系统可能保留显示覆盖设置
- 仅在你自己的设备上使用。应用以 root 或 Shizuku 权限执行 shell 命令

## 排障

- 应用底部「执行日志」会显示每次命令的结果
- 切换脚本的输出写入设备上的 `/data/local/tmp/main_screen_switch.log`，可用 root shell 查看：

```powershell
adb shell su -c "tail -50 /data/local/tmp/main_screen_switch.log"
```

- 提示未授权：确认 root 管理器已授权，或 Shizuku 服务正在运行且本应用已获得授权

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
├─ README.md
├─ THIRD_PARTY_NOTICES.md
├─ third_party/  Apache-2.0 全文
└─ MainScreenSwitch/
   ├─ app/      源码（src、res、libs）与离线构建脚本 build.ps1
   └─ release/  构建输出
```

## 许可

本项目以 MIT 许可发布，见 [LICENSE](LICENSE)。

`MainScreenSwitch/app/libs` 下的第三方二进制用于离线构建，来源与许可见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。

## 版本

1.0（versionCode 1）