# NeLuaJ+ Builder

主线用于 NeLua 开发。已发布的 LuaJ++ 工具链保留在 `legacy` 分支，按标签查看 [Builder 1.3.4](https://github.com/znzsofficial/NeLuaJ-Builder/tree/legacy-1.3.4) 与[本体 77](https://github.com/znzsofficial/NeLuaJ/tree/legacy-77)。

[NeLua 实验打包](bundle-runtime/README.md)支持由同签名 IDE 向手机端实验 Builder 发送工程快照，编译、打包、安装或另存为独立 APK。另保留电脑端 Gradle 入口。普通 Builder 和已有底包仍按下文使用。

[![License](https://img.shields.io/badge/License-Apache%202.0-blue.svg)](LICENSE)
[![Platform](https://img.shields.io/badge/Platform-Android-green.svg)](https://developer.android.com/)
[![Min SDK](https://img.shields.io/badge/Min%20SDK-26-orange.svg)]()
[![Kotlin](https://img.shields.io/badge/Kotlin-2.4+-purple.svg)]()

**APK Build Tool for [NeLuaJ+](https://github.com/znzsofficial/NeLuaJ) Projects**

[English](#english) | [简体中文](#简体中文)

---

[1.3.4 · Changelog / 更新日志](./CHANGELOG.md) · [Maintenance / 维护说明](./docs/BuilderMaintenance.md)

## English

### About

NeLuaJ+ Builder is a companion tool for the [NeLuaJ+](https://github.com/znzsofficial/NeLuaJ) Lua IDE. It takes your Lua project and packages it into a standalone Android APK — modifying the package name, version, permissions, icons, and more — then signs it ready for distribution.

### Features

- 📦 **One-tap APK Build** — Decode base APK → inject Lua project → repackage → sign
- ✏️ **Config Editor** — Edit app name, package name, version, SDK targets, debug mode
- 🔐 **Signature Management** — Built-in keystore generation with customizable signing config
- 📋 **Permission Manager** — Browse and select Android permissions from a searchable list
- 🧹 **Class Removal** — Decompile to Smali and selectively remove Java classes
- 🎨 **Material Design 3** — Dynamic Colors, MD3 Expressive grouped card layout
- 🌐 **Bilingual UI** — English and Chinese

In **Build options → Base runtime**, choose the installed IDE (default), Standard (experimental), or a custom single APK by package name. The choice applies to all projects. If the project's `min_sdk` is lower than the base requires, review stops before packaging. Choose a compatible base or update `init.lua` explicitly.

### Choosing the output

| Lua output | What goes into the APK |
|---|---|
| Keep as is | Original file bytes |
| Debug bytecode | Compiled `.lua` with available line numbers and project-relative source paths |
| Stripped bytecode | Compiled `.lua` without debug names or line numbers. Constants can still be read. |

Builder checks existing `.luac` files and copies them unchanged. Bytecode does not encrypt secrets. Review the chosen base and Lua mode before building. Build history distinguishes project paths and flags legacy entries matched by package name alone.

The default IDE base includes Sora, Agent and MCP classes. To omit those implementations, install Standard Runtime 76 on the build device and select it as the base. Both bases require `min_sdk` 26 or higher. A missing value defaults to 21. Users of the exported APK do not need Builder or the base installed.

### How It Works

```
NeLuaJ+ (IDE)          NeLuaJ+ Builder
┌──────────┐           ┌──────────────────┐
│ Write Lua │  ──────>  │ Select Project   │
│ Scripts   │           │ Edit Config      │
│ Test Run  │           │ Build APK        │
└──────────┘           │ Sign & Export    │
                        └──────────────────┘
                               │
                               ▼
                        ┌──────────────┐
                        │ Standalone   │
                        │ .APK File    │
                        └──────────────┘
```

### Requirements

- Android 8.0+ (API 26)
- An installed compatible base APK, such as [NeLuaJ+](https://github.com/znzsofficial/NeLuaJ) or Standard Runtime
- Storage permission for reading projects from `/sdcard/LuaJ/Projects/`

### Building from Source

Use JDK 21 with a Java 17 toolchain and install Android SDK Platform 37.2 (`platforms;android-37.2`).

```bash
git clone https://github.com/znzsofficial/NeLuaJ-Builder.git
cd NeLuaJ-Builder
chmod +x gradlew
./gradlew :app:assembleRelease
```

The unsigned APK is in `app/build/outputs/apk/release/`. Sign it with your own release key before installing.

### Project Structure

```
app/src/main/java/com/nekolaska/
├── adapter/        # RecyclerView adapters
├── apk/            # APK editing, signing, manifest manipulation
├── base/           # Base Fragment with utility extensions
├── data/           # Data models (ProjectItem, InitConfig)
├── dialog/         # Config, Permission, Signing, Progress dialogs
├── fragments/      # UI screens (ProjectList, Detail, Build)
├── ktx/            # Kotlin extension functions
├── utils/          # CrashHandler, Toaster, PermissionHelper
└── view/           # Custom views
```

### Maintainer Documentation

See [docs/BuilderMaintenance.md](docs/BuilderMaintenance.md) for the cross-app protocol, `init.lua` safety model, build workspace, signing key export, APK installation flow, and verification checklist.

### License

```
Copyright 2024 znzsofficial

Licensed under the Apache License, Version 2.0
```

See [LICENSE](LICENSE) for the full text.

---

## 简体中文

### 关于

NeLuaJ+ Builder 是 [NeLuaJ+](https://github.com/znzsofficial/NeLuaJ) Lua IDE 的配套打包工具。它可以将你的 Lua 项目打包成独立的 Android APK —— 修改包名、版本号、权限、图标等配置，然后签名生成可分发的安装包。

### 功能特性

- 📦 **一键打包** — 反编译基础 APK → 注入 Lua 项目 → 重新打包 → 签名
- ✏️ **配置编辑** — 编辑应用名称、包名、版本号、SDK 版本、调试模式
- 🔐 **签名管理** — 内置密钥库生成，支持自定义签名配置
- 📋 **权限管理** — 从可搜索的列表中浏览和选择 Android 权限
- 🧹 **类移除** — 反编译为 Smali 并选择性移除 Java 类
- 🎨 **Material Design 3** — 动态取色、MD3 Expressive 分组卡片布局
- 🌐 **双语界面** — 支持中文和英文

「打包选项 → 底包」可以选择已安装的本体（默认）、Standard（试验）或自定义单 APK 包名。选择对所有工程生效。工程 `min_sdk` 低于底包要求时预检会停止，请换兼容底包或自行调整 `init.lua`。未声明时默认为 21，当前本体和 Standard 均要求 26。

### 选择 Lua 输出

| 模式 | APK 中的内容 |
|---|---|
| 原样保留 | 逐字节复制原文件 |
| 调试字节码 | 编译 `.lua`，保留可用行号和工程相对路径 |
| 精简字节码 | 编译 `.lua`，去掉调试源码名和行号，常量仍可能保留 |

已有 `.luac` 通过检查后原样复制。字节码无法保护密钥。构建前可在复核页查看底包和 Lua 模式，构建历史按工程路径区分，仅靠包名匹配的旧记录会单独提示。

默认本体底包带有 Sora、Agent 和 MCP 类。需要排除这些实现时，在打包设备上安装 Standard Runtime 76 并选为底包。导出的应用无需另装底包或 Builder。

### 工作流程

```
NeLuaJ+ (编辑器)        NeLuaJ+ Builder (打包器)
┌──────────┐           ┌──────────────────┐
│ 编写 Lua  │  ──────>  │ 选择项目         │
│ 脚本      │           │ 编辑配置         │
│ 测试运行  │           │ 打包 APK         │
└──────────┘           │ 签名并导出       │
                        └──────────────────┘
                               │
                               ▼
                        ┌──────────────┐
                        │  独立 APK    │
                        │  安装包      │
                        └──────────────┘
```

### 使用要求

- Android 8.0+（API 26）
- 已安装兼容底包，例如 [NeLuaJ+](https://github.com/znzsofficial/NeLuaJ) 或 Standard Runtime
- 存储权限（用于读取 `/sdcard/LuaJ/Projects/` 中的项目）

### 从源码构建

使用 JDK 21 和 Java 17 工具链，安装 Android SDK Platform 37.2（`platforms;android-37.2`）。

```bash
git clone https://github.com/znzsofficial/NeLuaJ-Builder.git
cd NeLuaJ-Builder
chmod +x gradlew
./gradlew :app:assembleRelease
```

未签名 APK 位于 `app/build/outputs/apk/release/`。安装前请使用自己的发布密钥签名。

### 维护文档

后续修改 Builder 前请阅读 [docs/BuilderMaintenance.md](docs/BuilderMaintenance.md)，其中记录了跨应用协议、`init.lua` 安全边界、构建 workspace、签名文件导出、APK 安装流程和验证清单。

### 许可证

```
Copyright 2024 znzsofficial

基于 Apache License 2.0 开源
```

完整协议见 [LICENSE](LICENSE)。
