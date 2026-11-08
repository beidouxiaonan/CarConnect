# 0.1.19 SD8227 完整连接重建验证

日期：2026-11-08；实车验证状态：待用户测试。

- 精确功能基线：已发布 0.1.18 SD8227 APK，SHA256 `84c561306b862079da12a6c3a9831c7af30d590b90098695f5f22d73d77deb5f`。
- 31 项 JVM 测试：一次断开与一次回连、接口返回不能冒充确认、释放不回执、HFP/A2DP/HID/SPP 释放与重新占用、身份暂缺/永久缺失/其他手机、稳定期抖动、截止边界、取消、呼叫干预、记录写入失败、签名与重复编号拒绝、读取实际 1.7.9 AIDL。
- 3 项独立 Manifest 回归：除版本升级元数据外完整结构不变；SD8227 软件渲染入口及加速业务 Activity、原 Application、私有分享 provider 权限、services 保留。
- 全 DEX canonical 审计：0.1.18 全部旧类保留，10005 类不变，21 类为明确的版本文字、手动恢复/UI及附加锁接口变更，新增 13 个 helper 类。所有原 OemTransport 方法逐方法保留；仅附加三个共用锁/冷却接口。原主 Activity、MultiDex 适配、首帧 30000ms 实际指令、音频/方向盘/USB/iAP2 代码保留。
- classes2.dex、三份 ARMv7 ELF32 库、核心资源和其他 assets 原字节不变。仅主/第三 DEX、版本 Manifest、about/releases 元数据变更。无新增权限或额外后台自动恢复入口。
- API17 编译、DEX035、minSdk17、versionCode62，API17/19/24 的纯 V1 同证书签名、经典 ZIP CRC 与对齐检查。
- 无模块 power/reset、清除配对、ROOT 或 shell 调用；正常连接仍走原有模式。新流程必须手动确认，并限定在精确 1.7.9 样本。

测试使用主机 fake 状态与已有原车样本；没有声称真实模块已经释放或实车问题已解决。签名工具对原有 META-INF 非签名资源的提示沿用基线，不改变保留这些条目的策略。最终 APK 哈希和大小以同名 `.apk.sha256` 与 `.audit.json` 为准。
