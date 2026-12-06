# 纯净跳过 (PureSkip) · Redmi K70 (HyperOS 3.0.307.0) 专属离线开屏广告跳过工具

参考“李跳跳”与开源项目 GKD 机制，专为 **Redmi K70 · HyperOS 3.0.307.0 (Android 16 / API 36)** 适配，**严格禁止任何信息收集**。

## 规则与能力

- **内置 77 组李跳跳广告规则**（筛选自 `743859910/LiTiaoTiao_Custom_Rules` 的广告关闭与跳过规则，剔除了非广告类的系统权限/更新弹窗规则，严格遵循“仅用于关闭广告”）。
- **兼容李跳跳自定义规则导入**：支持按 `packageName.hashCode()` 索引的 `popup_rules` JSON 导入。
- **全树快查 + 坐标手势点击**：优先使用 `findAccessibilityNodeInfosByText` 与 `dispatchGesture` 点击中心坐标，解决微博等仅监听触摸事件的开屏广告。
