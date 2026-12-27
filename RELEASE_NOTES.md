# nemubox 0.9.0 私有测试

基于 0.8.1 的 `8dad5e45`。保留 nemubox 的界面、壁纸、地球、测速、收藏、自定义应用图标和本地备份。只在原有布局中调整涉及兼容性的选项。

- 使用 NekoBox for Android 1.4.2 对应的 MatsuriDayo sing-box 1.12.19-neko-1、libneko、Go 1.23.6 和 quic-go 0.52.0-sing-box-mod.3。
- 「设置 → 软件设置 → TUN 实现」可选 gVisor、System、Mixed。旧 Sing-Tun 设置按 gVisor 处理。
- 路由、DNS 和自定义配置按该内核的格式处理。移除额外的 IPv6 DNS 和 IPv4 回退逻辑。仅适用于 1.15 的自定义 JSON 可能需要手动调整。
- Mieru 需安装兼容的外部插件。停止支持 VLESS XHTTP、Snell、Juicity、ShadowsocksR 和 AmneziaWG。已保存的这类节点不会因升级而删除。
- Android ARM64 测试包沿用 0.8.1 的包名和签名。建议升级前导出本地备份。Android 通常会阻止直接安装低版本，卸载会清除应用数据。

# nemubox 0.2.0 测试版

- 加入跨分组收藏与切换，支持随节点备份恢复。
- 保留 sing-box 1.15.0-beta.1，接入 NekoBox 使用的 libneko 组件。
- 使用手动节点选择。旧策略组可指定一个成员。保留全局和用户规则模式、分应用代理、本地备份及恢复。
- 移除 WebDAV 云备份、智能区域分流、旧应用图标预设、上游更新和推广入口。
- 使用独立包名与 GitHub Actions 测试流程。旧版数据需要导出和导入。

本次为测试版本。安装前请阅读 [签名规划](SECURITY.md) 和 [迁移说明](README.md)。
