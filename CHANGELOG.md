# NeLuaJ+ Builder 更新日志

## 1.3.4 · 版本码 15 · 2026-12-14

### 打包选项

- 可选择已安装的 IDE、Standard Runtime 或自定义单 APK 底包。选择对所有工程生效。IDE 仍为默认项，切换到 Standard 可以排除 IDE 专用实现。
- 预检对照底包最低 SDK 和工程配置，冲突时停止并说明原因。未声明 `min_sdk` 的工程沿用 21，本体与 Standard 76 均要求至少 26。
- Lua 输出新增调试字节码，保留可用行号和相对源码名。原样保留与精简字节码分别对应旧开关的关闭和开启。已有 `.luac` 经检查后复制，精简字节码不提供加密保护。
- 复核页显示 Lua 模式，构建回执写入 `lua.mode` 并保留 `lua.precompiled`。

### 工程历史与兼容

- 按工程相对路径区分构建记录。旧记录仅按包名匹配、同目录包名变化时提供提示。安装与分享前继续校验实际 APK。
- 底包更新、解包缓存不完整或标记损坏时重建缓存。仅切换 Lua 模式可复用符合条件的解包结果。
- 保留底包所需的 OkHttp 公共后缀表，工程同名文件冲突时提示处理。

### English summary

Select an installed IDE, Standard Runtime or a custom base, and check SDK compatibility before packaging. Choose original Lua files, debug bytecode or stripped bytecode. Build history distinguishes project directories, and the decode cache is rebuilt after base changes or corruption. See the [maintenance notes](./docs/BuilderMaintenance.md) and [NeLuaJ+ 76 changelog](https://github.com/znzsofficial/NeLuaJ/blob/main/CHANGELOG.md).
