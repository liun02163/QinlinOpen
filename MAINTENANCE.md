# 亲邻开门 长期维护约定

底座：rponeawa/QinlinOpen（MIT），Fork 为 liun02163/QinlinOpen。

## 分支
- `main`：我们长期使用的正式分支。我们的改动（包名 app.qinlin.door、应用名、AGP 版本、后续功能）都在这里，构建出包只从 main。
- `upstream-sync`：只跟原项目走，不放我们的改动。同步原项目更新时先落到这里，审查后再合入 main。
- 标签 `v1.0.0-base`：Fork 时原项目 v1.0.0 的基线点，方便比对原项目后续改了什么。
- 功能开发用 `feature/<名字>` 短分支，合回 main 后删除。

## 同步原项目更新（不定期）
1. `git fetch upstream`
2. `git log upstream-sync..upstream/main` 看原项目新提交，逐条审查：协议层（QinlinApi）改动优先，安全相关必看，纯界面改动可跳过。
3. 审查通过的合入 upstream-sync，再 merge 到 main；冲突时保我们的包名/应用名/签名配置，协议逻辑以原项目新版为准并实测。
4. 合并后在 Ops 构建、真机验登录+开门，再发新版 APK；版本号升补丁位。
5. 原项目若改协议盐/密钥/版本号伪装，属紧急同步，优先处理。

## 构建
- 本机内存不足时在 Ops 构建：JDK17 + Android SDK 在 Ops `~/build-tools/`，源码 `~/qinlin-open`，命令 `gradle assembleDebug --no-configuration-cache --no-watch-fs`（Ops 文件系统不支持 VFS watch，必须加 --no-watch-fs）。
- 正式版需 release 签名 + R8 瘦身，keystore 不进代码仓。

## 红线
- 协议硬编码盐/密钥只在源码里，不抄进聊天、记忆、文档。
- sessionId 等于开门凭证，不外发、不进日志。
