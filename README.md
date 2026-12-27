# nemubox

基于个人兴趣爱好，在 [NekoBox for Android](https://github.com/MatsuriDayo/NekoBoxForAndroid) 的基础上编写的 Android 代理客户端。本项目为独立的个人学习与美术设计项目，并非 NekoBox 官方应用。

## 1.1.7 公开测试版

- Android ARM64，代理内核为 sing-box 1.12.19-neko-1，Go 1.25.6；R8 8.8.27 Full。
- 保留节点、分组、设置、地球、节点收藏、壁纸和自定义图标。
- 本项目不提供任何节点、订阅、服务器或账户。用户需自行提供并依法使用所获授权的代理服务。
- 公开源码中的节点协议测试数据为虚构样例，不是可连接的服务。
- 1.1.7 目前为测试版本，不保证所有设备、协议和网络场景均已通过真机验证。

## 构建

使用 JDK 17、Go 1.25.6、Android SDK 35/build-tools 35.0.1。内核依赖的固定提交位于 [buildScript/lib/core/get_source_env.sh](buildScript/lib/core/get_source_env.sh)，构建过程参考 [.github/workflows/nemubox.yml](.github/workflows/nemubox.yml)。自行构建时需要自己的签名配置；仓库不含签名私钥、密码或个人配置。

## 来源与许可证

- 基于 NekoBox for Android 1.4.2；早期开发基础亦来自 [OwnBoxForAndroid](https://github.com/Own716/OwnBoxForAndroid)。保留上游作者及版权声明，项目代码按 [GPL-3.0](LICENSE) 发布。
- 使用 [sing-box 修改版](https://github.com/MatsuriDayo/sing-box/tree/aed32ee3066cdbc7d471e3e0415c5134088962df)、[libneko](https://github.com/MatsuriDayo/libneko/tree/1c47a3af71990a7b2192e03292b4d246c308ef0b) 和相应依赖。请参阅 [内核依赖说明](libcore/DEPENDENCIES.md) 以及各上游项目的许可。
- 其他第三方资源许可证保留于 [应用内许可文件](app/src/main/assets/licenses)、[地球素材来源](app/src/main/assets/globe/CREDITS.txt)。
- 本仓库为 1.1.7 的独立源码快照，不包含个人节点数据、订阅、签名私钥或本地开发配置。
