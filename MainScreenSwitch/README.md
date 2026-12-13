# 主屏切换（Moto Razr 2022 / XT2251-1）

一键把外屏设为系统主屏（“全功能外屏”），并支持恢复内屏。需 root 或 Shizuku 授权。

> **支持机型：仅 Moto Razr 2022（XT2251-1）**，其他机型不支持、请勿使用。

## 目录

```
MainScreenSwitch/            仓库根（.git、.gitignore）
  MainScreenSwitch/
    app/        源码（src、res、libs）与离线构建脚本 build.ps1
    release/    构建产物 MainScreenSwitch.apk
    ux-review/  UI 评审材料
    README.md
```

## 构建

```powershell
powershell -ExecutionPolicy Bypass -File D:\MainScreenSwitch\MainScreenSwitch\app\build.ps1
```

输出：`D:\MainScreenSwitch\MainScreenSwitch\release\MainScreenSwitch.apk`

## 版本

当前 1.0（versionCode 1）
