# OmniClone 真机验证清单（v1.0.0）

> **兼容范围与状态说明**
> - **已逆向侦察的目标基线**：vivo OriginOS 4（Android 14 / SDK 34，机型 PD2353）、系统桌面 `com.bbk.launcher2` `15.0.1.660`、`com.vivo.doubleinstance` `1.2.0`、KernelSU（临时 Root）+ LSPosed（libxposed API 100）。
> - **未实测声明**：本清单对应首版构建产物，**尚未在真机完成端到端实测**；其他 OriginOS 版本或桌面版本号（`b0.c.N` 混淆名可能变化）未做适配与验证，遇到找不到类/方法时模块会打印告警日志并安全降级。

---

## 1. 模块信息与安装

- **包名**：`io.github.x0wlx.omniclone`
- **版本**：`versionCode = 1` / `versionName = 1.0.0`（纯无界面模块，安装后桌面无独立 App 图标）
- **安装包路径**：`./omni-clone/OmniClone-v1.0.0.apk`

```bash
adb install -r ./omni-clone/OmniClone-v1.0.0.apk
```

---

## 2. LSPosed 勾选作用域与生效方式

1. 打开 **LSPosed Manager** -> **模块** -> 启用 **OmniClone**。
2. 确认勾选以下 **3 个作用域**（`META-INF/xposed/scope.list` 已预声明）：
   - `com.bbk.launcher2`（OriginOS 系统桌面）
   - `com.vivo.doubleinstance`（应用分身设置页，实际进程 `com.vivo.doubleinstance:ui`）
   - `com.vivo.sps`（`WhitelistQureyService` 宿主进程）
3. **严禁勾选 `android`（系统框架 / `system_server`）** —— 本模块不 Hook `system_server`，零 Watchdog 软重启掉 Root 风险。
4. **生效方式（无需重启手机，优先 `am force-stop`）**：
   ```bash
   adb shell am force-stop com.bbk.launcher2
   adb shell am force-stop com.vivo.doubleinstance
   # 可选：若需立刻让 WhitelistQureyService 在 com.vivo.sps 中重新加载模块（sps 强停后会由系统自动拉起）
   adb shell am force-stop com.vivo.sps
   ```
   > 强停桌面后按一次 Home 键回到桌面即可触发 `com.bbk.launcher2` 重启并注入模块；打开系统「设置 -> 应用 -> 应用分身」即可触发 `com.vivo.doubleinstance:ui` 启动并注入。

---

## 3. 日志核验（`logcat -s OmniClone`）

在操作前另开终端执行：
```bash
adb logcat -c && adb logcat -s OmniClone
```

**预期关键日志**：
- 桌面注入成功：
  - `Module loaded in process=com.bbk.launcher2, isSystemServer=false, api=100`
  - `Target hit: pkg=com.bbk.launcher2 process=com.bbk.launcher2`
  - `[launcher2] hooked b0.c.N(com.bbk.launcher2.data.info.i)`
- 分身设置页注入成功（打开设置页后出现）：
  - `Module loaded in process=com.vivo.doubleinstance:ui, isSystemServer=false, api=100`
  - `[doubleinstance:ui] hooked com.vivo.doubleinstance.c.N(int, String)`
- `com.vivo.sps` 宿主注入成功（`WhitelistQureyService` 被绑定时出现）：
  - `Host process com.vivo.sps initialized, waiting for com.vivo.doubleinstance load`
  - `[sps] hooked com.vivo.doubleinstance.ConfigHelper.y(String)`
  - `[sps] hooked com.vivo.doubleinstance.ConfigHelper.t()`
- 放行日志：长按或打开设置页时出现 `[launcher2] allow third-party pkg=<包名>`、`[doubleinstance:ui] allow third-party pkg=<包名>`。
- 若出现 `failed to hook ... degrading safely`，说明当前设备桌面/分身包版本与侦察版本不一致，请保留完整 `OmniClone` 日志排查。

---

## 4. 核心功能验证项

### 4.1 桌面长按非白名单第三方应用创建分身
1. 找一个**不在官方白名单且未分身**的第三方测试 App（例如 `mark.via` 或任意第三方浏览器/工具 App）。
2. 在 OriginOS 桌面（或抽屉）**长按**该 App 图标：
   - [ ] 预期：弹出原生快捷菜单，包含**「应用分身」**菜单项。
3. 点击**「应用分身」**：
   - [ ] 预期：若 `user 999` 尚未初始化则弹出原生「正在创建应用分身」弹窗；若 `user 999` 已存在则弹出原生提示「分身图标已添加至桌面」（或「分身应用已添加至抽屉界面」）。
4. 点击新生成的分身图标（带双开角标）：
   - [ ] 预期：正常启动，与主应用账号/数据相互独立。
   - [ ] 可用 `adb shell pm list packages --user 999 | grep <包名>` 确认已安装在 `user 999`。

### 4.2 分身设置页展示与开关
1. 进入系统设置 -> **应用 -> 应用分身**（或执行 `adb shell am start -n com.vivo.doubleinstance/.DoubleInstanceSettingsPreferenceActivity`）：
   - [ ] 预期：列表中正常显示本机已安装的**非白名单第三方应用**（且已有分身的 App 开关为开启状态，未分身的为关闭状态）。
2. 对一个未分身的第三方 App **打开开关**：
   - [ ] 预期：开关出现短暂 Loading 后切换为开启，弹出原生「已添加应用分身」Toast，桌面生成分身图标。
3. 对该测试 App **关闭开关**并确认卸载弹窗：
   - [ ] 预期：开关关闭，弹出原生删除提示 Toast，桌面分身图标消失。

### 4.3 外部跳转双开选择器（`DoubleAppResolverActivity`）
1. 为一个能处理通用链接/文件的非白名单第三方 App（如第三方浏览器 `mark.via`）创建分身。
2. 在其他 App（如便签/聊天软件）点击一个网页链接，或在另一 App 分享内容给该 App：
   - [ ] 预期：若系统已通过 `ConfigHelper.K()` 同步过 `SupportedAppPackageName`（或在重启/云控同步后），弹出原生双开选择器（主应用 vs 分身）。
   - *说明*：若刚创建分身尚未触发过 `ConfigHelper.K()` 同步，可先重启 `com.vivo.sps` 或重启后复测该项。

---

## 5. 状态边界负向验证（必测）

- [ ] **已分身 App 不重复出现入口**：长按 4.1 中**已创建过分身**的主应用图标，快捷菜单中**不应**再出现「应用分身」。
- [ ] **分身图标本身不出现入口**：长按桌面上的**分身图标（`user 999`）**，快捷菜单中**不应**出现「应用分身」。
- [ ] **系统应用不放行**：
  - 长按系统核心应用（如「设置」「电话」「信息」「相机」），快捷菜单中**不应**出现「应用分身」。
  - 打开「应用分身」设置页，列表中**不应**混入系统核心包。
- [ ] **新装 App 动态生效**：安装一个全新的第三方测试 App，**不重启桌面也不重启手机**，直接长按其图标，预期立刻出现「应用分身」菜单项。

---

## 6. 掉 Root 存活复验（临时 Root 专项）

1. 使用一个非白名单测试 App 创建分身，打开分身并写入可辨识的本地数据（例如浏览器书签或设置项）。
2. 在 **LSPosed Manager** 中**关闭 OmniClone 模块**（或直接卸载模块）。
3. 执行**软重启**（或在临时 Root 环境下重启至无 Root/无 LSPosed 状态）。
4. 重启完成后核验：
   - [ ] 桌面上的测试 App 分身图标依然存在。
   - [ ] 点击分身图标可正常启动。
   - [ ] 第 1 步写入的本地数据完好无损。

---

## 7. 停用与卸载回滚

1. **仅停用模块**：在 LSPosed Manager 中关闭 **OmniClone** 开关，执行：
   ```bash
   adb shell am force-stop com.bbk.launcher2
   adb shell am force-stop com.vivo.doubleinstance
   adb shell am force-stop com.vivo.sps
   ```
   桌面与设置页立即恢复官方白名单状态；**已创建的分身及其数据不受影响**。
2. **彻底卸载模块**：
   ```bash
   adb uninstall io.github.x0wlx.omniclone
   ```
   本模块不修改任何系统分区文件或 `/data/bbkcore` 加密配置，卸载后零残留。
