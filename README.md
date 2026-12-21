# OmniClone

解锁 vivo OriginOS 原生应用分身白名单的 LSPosed 模块：让所有第三方应用都能通过系统原生界面（桌面长按菜单、分身设置页、跨应用双开选择器）创建分身。

- 包名：`io.github.x0wlx.omniclone`
- 作用域：`com.bbk.launcher2`（系统桌面）+ `com.vivo.doubleinstance`（应用分身）+ `com.vivo.sps`，不 Hook `android`（system_server）
- 纯内存 Hook，不修改系统分区与 `/data/bbkcore` 白名单文件
- 基于 libxposed API 100，minSdk 30 / targetSdk 34

## 兼容性

基于 vivo OriginOS 4（Android 14）样本逆向开发，**尚未完成真机实测**；其他 OriginOS 版本与 iQOO 机型未测试，不保证可用。

## 开源协议

GPL-3.0 OR MITNC-1.0 双协议二选一，GPL 为主。详见 `LICENSE` 与 `LICENSE-MITNC-1.0`。
