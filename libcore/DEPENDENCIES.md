# nemubox 1.0.0 核心依赖

按 NekoBox for Android 1.4.2 提交 5768494 锁定 MatsuriDayo/sing-box 1.12.19-neko-1、libneko 和 quic-go。完整提交见 buildScript/lib/core/get_source_env.sh。Go 工具链固定为 1.25.6（与原版正式 ARM64 APK 的实际编译版本一致），构建启用 with_gvisor。gomobile 使用 master2 的固定提交和该分支最后一份 Go 1.23 模块声明，保留缓存目录及自定义 gobind 支持。

保留 nemubox 节点测速、IP 和流量显示桥接层。GeoIP、GeoSite、连接跟踪与 TUN 使用对应版本接口。未重新加入独立网络工具。
