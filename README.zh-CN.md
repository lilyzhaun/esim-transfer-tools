# eSIM Transfer Tools

**Android 实体 SIM 转 eSIM · LSPosed 换机转移 · USB 读卡器离线检测**

换了新手机，想把原来的号码转成 eSIM？在插有实体 SIM 卡的 Android 手机上打开 **eSIM Transfer**，就能通过 Google Play 服务（GMS）向运营商申请将这条线路转到新设备。能否办理取决于运营商和当前线路的资格。

[下载正式签名 APK](https://github.com/lilyzhaun/esim-transfer-tools/releases) · [从源码构建](#构建) · [English](README.md)

## 使用场景

- **换机时把实体 SIM 转成 eSIM。** 准备好接收设备的 EID 和 IMEI。如果运营商返回激活码，可用接收设备扫描二维码，也可手动输入激活码。
- **继续上次的转移。** 在「记录」里打开原任务，按页面提示选择「打开运营商网页」或「继续查询原请求」。如果结果还不明确，请先向运营商核实，避免重复申请。
- **没有 SIM 卡槽也能辨认卡片。** 用源码自编译版连接 USB CCID 读卡器，即可查看运营商信息和 ICCID 尾号。只读检测支持离线使用，无需 LSPosed。

## 工作原理

下图展示**正式签名 APK** 的转移流程。正式包提供额外的运营商支持，可从 USB 读卡器发起转移。**本仓库的源码自编译版**通过 GMS 转出本机 SIM，USB 读卡器仅用于只读诊断。

![正式安装包工作原理：从读取源 SIM、运营商认证到获取办理结果](media/transfer-workflow-zh-CN.png)

## 用 LSPosed 和 Google Play 服务转移本机 SIM

应用适用于 Android 13 及以上版本，界面为简体中文。

1. 在 LSPosed 中启用 **eSIM Transfer** 模块，作用域勾选 **Google Play 服务**，然后重新加载 Google Play 服务。
2. 打开应用，在「设置 → 连接状态」检查连接。连接服务后，进入「转移 → 从本机 SIM 转出」，选择源线路。
3. 选择已保存的目标设备，或填写接收设备的 EID、IMEI 和运营商要求的其他信息。**确认前请核对设备信息，运营商可能停用原 SIM 卡。**
4. 按系统提示验证源设备身份，完成运营商要求的验证，再根据任务记录中的指引，在接收设备上安装 eSIM。取得下载信息不代表安装已完成。

如果服务已连接但无法转移，请查看「连接状态」里的 Google Play 服务版本和提示。实际可用性还取决于 GMS 版本、设备及运营商账户。

## 用 USB CCID 读卡器离线读卡（源码自编译版）

在支持 USB Host（OTG）的 Android 设备上连接一个单槽 CCID 读卡器并插卡。打开「转移 → USB 读卡器 → 读取读卡器」，按 Android 提示授权。支持短 APDU 和 T=0 TPDU。此入口不向 SIM 发送鉴权或写入命令，也不会提交转移请求。

## 记录与隐私

在转移记录中打开「任务日志」，或进入「读卡器日志」查看本次及历史读卡过程。日志默认保存在应用私有目录，只有主动导出时才写到你选择的位置。**请勿公开分享详细日志**，其中可能包含完整 ICCID、IMSI、设备标识、鉴权凭据及卡片原始应答。

应用采用 miuix 界面，支持保存常用设备、自定义外观和悬浮导航。

## 源码与授权

除另有说明外，本仓库文件采用 Apache-2.0 许可。随应用分发的组件遵循各自许可，见 `NOTICE.md` 和应用内许可证声明。

## 构建

克隆本仓库，安装 JDK 21、Android SDK Platform 37 和 Build Tools 36.0.0，设置 `ANDROID_HOME` 或在 `local.properties` 配置 `sdk.dir`。Gradle Wrapper 会从 Google Maven 和 Maven Central 解析依赖。

```sh
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease
```

产物位于 `app/build/outputs/apk/`。调试包由本机调试密钥签名，发布构建需用自己的密钥签名后才能安装。签名不同的安装包不能覆盖升级。
