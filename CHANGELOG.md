## 1.1.2 (private test)

- Apply the approved centered, wider, low mint/teal navigation capsule, immediate selected icon/label tint, and larger aligned launch button.
- Draw the node list through the transparent gesture area, retaining safe bottom scroll clearance.
- Fix the selected pill width when only one group is visible; keep the existing multi-group adaptive layout.

## 1.1.1 (private test)

- Align NekoBox 1.4.2 route presets and route reload behavior.
- Restore standard protocol editor fields and multiplexing; retain visual design, favorites and globe.
- Retired authentication options are rejected rather than silently weakened.

# 变更记录

## 1.0.0 私有测试

- 基于 0.9.0，实际 Go 工具链固定为 1.25.6，与 NekoBox 1.4.2 官方 ARM64 APK 一致。
- Android 本地 DNS 解析器恢复到原版提交 5768494 的实现，保留 A/AAAA 查询、正常 IPv6 支持及原版旧 Android 兼容逻辑。
- 保持 sing-box、TUN、QUIC、其余依赖、UI 和现有功能不变，沿用测试包名与测试签名。

## 0.9.0 私有测试

基于 0.8.1 的 `8dad5e45`。保留 nemubox 的界面、壁纸、地球、测速、收藏、自定义应用图标和本地备份。只在原有布局中调整涉及兼容性的选项。

- 使用 NekoBox for Android 1.4.2 对应的 MatsuriDayo sing-box 1.12.19-neko-1、libneko、Go 1.23.6 和 quic-go 0.52.0-sing-box-mod.3。
- 「设置 → 软件设置 → TUN 实现」可选 gVisor、System、Mixed。旧 Sing-Tun 设置按 gVisor 处理。
- 路由、DNS 和自定义配置按该内核的格式处理。移除额外的 IPv6 DNS 和 IPv4 回退逻辑。仅适用于 1.15 的自定义 JSON 可能需要手动调整。
- Mieru 需安装兼容的外部插件。停止支持 VLESS XHTTP、Snell、Juicity、ShadowsocksR 和 AmneziaWG。已保存的这类节点不会因升级而删除。
- Android ARM64 测试包沿用 0.8.1 的包名和签名。建议升级前导出本地备份。Android 通常会阻止直接安装低版本，卸载会清除应用数据。

## 0.8.1 私有测试

清理已下线的旧网络工具实现、接口与无用依赖，保留网络、备份和自定义图标三个分页，以及现有节点测速、路由、DNS 和流量统计。

## 0.8.0 私有测试

主页名称自动适应字体宽度，统一隐藏 Reality 标签，保留节点协议配置。列表滑到屏幕底部，四页导航缩小并悬浮居中。连接和停止改用透明圆形按钮。地球采用离线夜景，支持双指缩放。分离节点入口解析与 IPv6 出口测试，单次延迟测试失败不再显示整条网络不可用。

## 0.7.0 私有测试

统一应用页面、弹窗、输入框和图表的字体，修复简洁模式下的额外行和设置返回位置。连接详情随当前节点显示，启动与停止采用不同图形。精简节点菜单、通知和网络工具，移除网络选项及快捷设置磁贴。计费网络和规则集更新移至杂项，新增原图导入和桌面快捷入口。

## 0.6.0 开发版

更新四页配色、控件、节点列表与设置层级。折叠分组时一并隐藏订阅信息。合并分应用代理入口，调整五类设置并补齐 VPN 的可选 HTTP 代理。

## 0.5.0 测试版

2026-12-25 加入节点分组折叠、右侧纸飞机、上滑隐藏连接栏和离线节点地球。减轻卡片遮挡，将分页壁纸移入用户界面设置。移除网络诊断。

## 0.4.0 测试版

2026-12-25 改为四页玻璃导航。加入独立壁纸、横向连接状态和长按版本号打开关于页。取消侧栏和模式切换。

## 0.3.0 测试版

2026-12-25 更新侧边栏、节点菜单、字体与功能图标。移除教程和贡献者展示、头像下载与关联的设置入口。

## 0.2.0

见 [测试版变更](RELEASE_NOTES.md)。

## 0.1.2

2026-12-24 更新应用名称、界面标识和图标。
