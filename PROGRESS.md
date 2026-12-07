# NFC 万能工具箱 (NFCToolbox) — 研发进度追踪 (`PROGRESS.md`)

- **更新时间**：`2026-12-08`
- **当前阶段**：**阶段八（全量 Jetpack Compose + Material 3 正式 UI 与真机/外设全链路交互）100% 完工**
- **代码规模**：`61` 个 Kotlin 源文件（`app/src/main` 60 个业务与 Compose UI 源文件 + `app/src/test` 1 个全链路测试套件），合计 **`26,054` 行代码**
- **编译与单测状态**：`Kotlin 2.0.21` + Compose Compiler **0 错误 / 0 警告**，`JUnit 4` **37 组全链路单元测试 `100% PASS (OK 37 tests)`**，`assembleDebug` **完整可安装 APK 打包通过**，全库通过 **零内置密钥/默认密码** 严格审计

---

## 一、核心架构准则（已全库落地校验）

1. **零内置密钥铁律（`0` 条内置密钥 / 默认密码）**：
   - `DumpAndKeyCodec.STANDARD_PUBLIC_KEYS = emptyList()`；
   - `app/src/main/assets/default_public_keys.keys` 为纯注释说明头（解析结果 = **`0` 条**）；
   - 全库源码不包含任何硬编码扇区密钥（连 `FFFFFFFFFFFF`、`A0A1A2A3A4A5`、`D3F7D3F7D3F7`、`000000000000` 或默认 NTAG 密码均不内置），100% 由用户自主配置导入，条数与体积不设上限。
2. **不内置、不参与，但绝不封锁（零功能阉割）**：
   - 不内置离线密码学破解算法，但开放全部底层硬件原始指令码直通（`executeRawCustomCommand` 覆盖 `0..65535` 全范围指令）、原始字节流收发（`transceiveRawWireBytes`）、标准 `.mfkey32.log` / JSON 侦测日志导出、用户自备外部算密 HTTP/插件回填桥接（`ExternalKeyRecoveryBridge`）、无上限自定义外接机组（`UserCustomReaderProfile`）及专家无限制模式开关（`globalUnrestrictedExpertMode`）。
3. **100% 真机硬件级射频读写（严禁任何 Web NFC / 网页演示逻辑）**：
   - 全链路基于 Android 原生 `android.nfc.tech.*`（`Ndef`、`NdefFormatable`、`MifareUltralight`、`MifareClassic`、`IsoDep`、`NfcA/B/F/V`）与外接硬件真实串口/CCID/BLE GATT 帧协议实现，每次写卡执行底层字节级回读一致性校验。

---

## 二、已完成模块清单 (`100% Done`)

### [x] 1. 多协议射频抽象与卡片全维鉴伪 (`cn.nfctoolbox.nfc` / `cn.nfctoolbox.protocol`)
- [x] `TagHandle` 统一硬件抽象端口（同时适配手机内置 `AndroidTagHandle`、外接读卡器 `ExternalReaderTagHandle` 与单测内存仿真卡）
- [x] 本机 NFC 控制器芯片厂商与型号自动探测（`DeviceNfcChipDetector`：NXP `PN553/557/SN100x/SN220x`、ST `ST21NFC/ST54J/L`、Samsung、Broadcom 等）
- [x] 全协议识别：`ISO 14443-3A/4`、`ISO 14443-3B`、`JIS X 6319-4 (FeliCa)`、`ISO 15693 (NfcV)`、`Mifare Classic Mini/1K/4K`、`Ultralight / C / EV1 / NTAG210~216 / NTAG424 DNA`、`DESFire EV1/EV2/EV3`
- [x] 正反向 Hex UID、BCC 校验、韦根 26/34 与门禁白卡 8H10D 喷码双向反推（`AccessCardNumberCodec`）
- [x] NXP `secp128r1` 原厂 ECDSA 32B 签名离线验真（`SignatureVerifier`）、NTAG 424 DNA `AES-128-CMAC (RFC 4493)` 动态验签、Ultralight C 双倍长 `3DES` 双向认证

### [x] 2. Mifare Classic (M1) & NTAG 深度读写与跨硬件生态互导 (`cn.nfctoolbox.cardops`)
- [x] 用户自定义密钥本多线程流式解析与设备温控/内存负压调度器（`DeviceLoadAndConcurrencyGovernor`，并发线程与射频间隔无窄限锁死）
- [x] M1 全扇区 / 多扇区勾选按需读写（`selectedSectors`）、MRU 命中密钥缓存、实时进度流与随时取消
- [x] 全代系魔术白卡无损探测与 0 块改号：一代 UID（`0x40/0x43` 7-bit 后门）、二代 CUID/UFUID（含 `0xE100` 封卡）、三代 Gen3 APDU 魔术卡
- [x] 真机未格式化空白 M1 卡单次射频会话原子初始化 `MAD1`（标准 `CRC-8 0x1D`）+ 多扇区连续 NDEF TLV 直写与扇区级直接回读比对
- [x] NTAG213/215/216 标准 Type-2 TLV 页级状态机读写（精确识别第 3 页 `CC` 用户区上限、完整跳过原厂 `01 03` Lock Control TLV、防越界误写尾部动态锁定位）、`.bin` 防变砖时序烧录、24-bit 硬件计数器读取与 `ASCII Mirror` 动态镜像
- [x] M1 标准值块（`Value Block`）硬件充扣与落盘、门禁滚动码/动态计次刷前刷后双快照防刷死审计（`RollingCodeAuditor`）
- [x] 跨硬件无损互导：Flipper Zero `.nfc` (v4)、Proxmark3 / ChameleonUltra `.json` (`mfcard`)、MCT `.mct`、`.eml`、`.mfd/.bin` 双向转换与逐块 Diff 对比

### [x] 3. 交通一卡通与金融卡深度只读解析 (`cn.nfctoolbox.protocol`)
- [x] 全国交通一卡通（`T-Union` 50+ 城市代码表）、深圳通、岭南通/羊城通、上海公共交通卡、北京市政一卡通及 FeliCa（八达通/Suica）余额、卡号、有效期、进出站闸机与最近交易明细只读提取
- [x] 国际 EMV / 银联 PBOC 非接金融卡递归 `BER-TLV` + 动态零金额安全 `PDOL` 只读解析（卡号 PAN 自动脱敏掩码）
- [x] `TransitWriteSafetyGuard` 默认防误写保护 + 用户可自主切换的专家无限制模式（`globalUnrestrictedExpertMode`）

### [x] 4. 支付宝「碰一碰 / 小蓝环」真机硬件级引擎与国内高频生态 (`cn.nfctoolbox.domain`)
- [x] **支付宝碰一碰精准三步引擎（`AlipayTouchAndRingEngine`）**：
  1. 支持离线识别收款码图片（含反色/带边框海报多通道解码）或粘贴链接（如 `https://qr.alipay.com/fkx...?t=...`），精准提取纯收款码参数 `fkx...`；
  2. 无实体蓝环默认拼接至标准 `https://render.alipay.com/p/s/ulink/sn?s=dc&scheme=alipay%3A%2F%2Fnfc%2Fapp%3Fid%3D10000007%26actionType%3Droute%26codeContent%3Dhttps%253A%252F%252Fqr.alipay.com%252F` 模板；有蓝环商家支持手动自定义模板/内层双转义参数，或**直接用真机 NFC / 外接读卡器贴实体蓝环无损读取提取商家前缀与尾部参数并一键补充/替换收款码**（同时兼容半成品裸收款码旧卡自动补齐双记录）；
  3. 严格锁定两步 NDEF 记录顺序（**① `Record[0]` 完整 `render.alipay.com` 链接 URL -> ② `Record[1]` 打开应用 `com.eg.android.AlipayGphone` AAR**，构建期与写入期双重强制校验，颠倒即拦截，写后强制字节级回读比对）。
- [x] 本机免卡「自刷回环测试器」（`SelfTapLoopbackEngine`）、碰一碰音乐黑胶唱片墙、36+ 国内主流 App Scheme 直达与远程热更新、小米妙享碰一碰 / 华为鸿蒙一碰连、`AES-256-GCM` 私密加密胶囊、挪车贴矢量二维码/条形码生成、多条件自动化工作流（时间段/Wi-Fi/电量/TTS/Webhook）

### [x] 5. Android 15+ 免 Root & Root 四级实时卡片模拟 (`cn.nfctoolbox.root`)
- [x] 融合 `PixelCardEmulator` 双免 Root 后端（`NfcOemExtension` + `VendorNci CORE_SET_CONFIG` 7 项原厂参数快照与无损恢复）
- [x] Magisk / KernelSU / APatch Root 下 `libnfc-nci.conf` / `libnfc-nxp.conf` 动态绑定与 Systemless 模块持久化
- [x] 双模 HCE 服务（Type-4 隔空分享兼容 iOS/Android + `00 D6` 虚拟空白靶卡抓包接收）、下拉控制中心快捷切卡磁贴与桌面小组件

### [x] 6. 十大预设外接硬件 + 第三方 `GP3` 全系 + 无上限自定义机组 (`cn.nfctoolbox.external`)
- [x] 10 大预设机型即插即用驱动：`532 (PCR532)`、`532Pro (PCR532 Pro)`、`熊猫青春版`、`熊猫2代`、`熊猫3代Pro`、`熊猫3代Ultra`、`654`、`122 (ACR122U)`、`变色龙经典版 (ChameleonMini)`、`Chameleon Ultra / Lite`
- [x] 独立第三方国产 `GP3` 全系（`GP3 / GP3.0 / GP3-Lite / GP3-Pro / GP3-Ultra`）蓝牙广播自动识别 + 握手期 `CMD 1019` 自动区分 8 槽与 16 槽硬件
- [x] 物理通道全覆盖：USB OTG 串口（`CH340/CP210x/FTDI/PL2303/CDC-ACM`）+ USB `CCID` + 经典蓝牙 `SPP` + 低功耗 `BLE GATT`（支持用户自定义 UUID 最高优先级匹配、`6E400001`、`FFE0`、`FF00`、`FFF0`、`00001101` 及通用特征自动发现、`247B` MTU 协商与 CCCD 描述符写入同步门闩）
- [x] `PCR532 / 532Pro` 认证失败 `HALT` 自动重选卡恢复 + 一代 UID `0x40/0x43` 硬件寄存器级直写 0 块 + 手机/手环门禁三步法复制引导
- [x] `OpenHardwareAndSolverBridge`：无上限 `UserCustomReaderProfile` 自定义机组、零封锁原始指令直通、`.mfkey32.log` 导出与用户自备算密引擎桥接

### [x] 7. 本地持久化、12 大卡品智能分类与全量/部分选择性加密保险箱 (`cn.nfctoolbox.data` / `presentation`)
- [x] Room v3 十表本地数据库 + 6 层标准决策树 12 大卡品自动分类器（`CardProductClassifier.STANDARD_RULEBOOK`，附带命中规则 ID 与行业标准依据）
- [x] `PBKDF2-HMAC-SHA256` + `AES-256-GCM` 本地离线加密备份包（`.nfcbak` v4）与可移植明文 JSON 双格式导入导出，**全面支持全量备份与「细粒度部分数据备份 / 选择性恢复」**（可按 13 大模块自由勾选，更支持按单个分类、指定密钥分组或指定几张卡片 ID 精准挑拣导出，并支持免导入清单预览、`MERGE_UPSERT` 增量合并与 `REPLACE_SELECTED_MODULES` 按勾选模块覆盖恢复）
- [x] `NfcToolboxViewModel` 全量 `StateFlow<ToolboxUiState>` 与全部读写/模拟/外设/自定义机组/支付宝蓝环/Gen4/MTools/Pixl.js/选择性备份操作方法 100% 暴露就绪

### [x] 8. MTools BLE 全套工具链 + `Gen4 GUI — Ultimate Magic Card` + `Pixl.js` 蓝牙驱动 (`cn.nfctoolbox.cardops` / `domain` / `external`)
- [x] **四代魔术卡 `Gen4 — Ultimate Magic Card` (`Gen4UltimateMagicEngine`, `0xCF` GTU 协议)**：100% 对齐 `Classic / Ultralight / DESFire`、`4B / 7B / 10B UID`、`UL EV1 / NTAG / UL-C / UL`、`Shadow (OFF / ON / Ignore / Disabled)`、`UID / SAK / ATQA / ATS / Factory Info / Block 0 Writable / Password / Blocks Count`，内置 `SAK=0x04` 级联陷阱拦截、`ATQA=4000` 失联拦截、`SAK=0x20/0x28` 强制非空 `ATS` 保护、原卡一键提取回填、后门改密 (`CF..FE`) 及跨手机内置 NFC 与全部外接读卡器统一执行（**严守 0 内置密码红线**）
- [x] **`Pixl.js / Allmiibo / AmiiboLink` 第 11 大预设外接设备驱动 (`PixlJsDriver`)**：完整实现官方 BLE NUS VFS 二进制协议（`0x01` 版本、`0x02` 进入 DFU、`0x10/0x11` 磁盘列表与格式化、`0x12~0x15` 按 242B 批次上传与 `0x8000` 多包重组下载 `.bin`、`0x16~0x1A` 目录树浏览/新建/删除/重命名/备注与隐藏元数据）及 `AmiiboLink` (`A1 B1` 随机无限刷/顺序/读写模式 + `DD AA` 540B 无线快刷)
- [x] **MTools BLE 专版工作台全家桶 (`MToolsProSuiteEngine`)**：
  - `HexAndCrcCalculatorEngine`：XOR、8/16/32-bit SUM、2's Complement LRC、CRC-8（标准 / NXP MAD `0x1D` / MAXIM）、CRC-16（`ISO14443-A` / `ISO14443-B` / `CCITT-FALSE` / `MODBUS` / `XMODEM`）、CRC-32、大小端数值/ASCII/UTF-8/二进制位图互转、M1 值块与 Access Bits 即时解码
  - `DumpByteSyntaxHighlighter`：M1 扇区（Block 0 UID/BCC正误告警/SAK/ATQA/厂商区、尾块 KeyA/控制位合法性告警/GPB/KeyB、值块、MAD、NDEF TLV、双快照字节差异）与 Ultralight/NTAG 页字节级语义染色标注
  - `CliTerminalAndSnippetEngine`：交互式终端 CLI 解析执行器（`hf 14a raw`、`apdu`、`hf mf rdbl/wrbl`、`hf mfu rdbl/wrbl`、`gen4`、`cu cmd`、`pixl`、`raw`）与 `CLI <-> GUI` 双向同步预览 + 支持 `${UID}`/`${PWD}`/`${KEY}` 变量的指令片段库（`CommandSnippet`）
  - `ContinuousTagScannerSession`：连续标签扫描盘点器（支持自动去重计数、8H10D/韦根 26/34 自动换算与 CSV/TXT 批量导出）
  - `MifareKeyIntelligence`：`Dump -> Keys` 从用户自有转储一键提取去重密钥 + 按卡 UID 历史命中密钥记忆（`CardHistoryKeyRecord`，同卡重刷 0 秒优先认证，依旧保持 `0` 内置密钥）
  - `QuickConnectDeviceRecord` + ChameleonUltra/GP3 高级特性：历史/置顶外设蓝牙 MAC 秒连免扫描、物理 A/B 按键短按/长按功能配置、硬件端卡槽昵称持久化读写、PRNG 检测与 DFU 升级入口

---

## 三、阶段八：正式版 Jetpack Compose + Material 3 全量 UI 界面 (`100% Done`)

- [x] **正式版 Jetpack Compose + Material 3 全量 UI 界面设计与交互实现（`cn.nfctoolbox.presentation.ui`）**
  - [x] **全局导航与实时射频状态顶栏（`NfcToolboxMainApp` + `LiveRfStatusBanner`）**：五大底部核心分区（读卡与模拟 / 12类卡包 / 生态与写卡 / M1与魔术卡 / 外设与系统）+ 九大专业子工具直达栈，支持浅色/深色/跟随系统主题切换、USB OTG 外设热插拔自动跳转与桌面长按快捷方式（立即读卡 / 音乐唱片 / 小米碰一碰 / 支付宝小蓝环）直达路由。
  - [x] **首页仪表盘与快捷读卡 / 四级实时卡片模拟流视图（`DashboardReadEmulateScreen`）**：支持一键启动 Android 15+ 免 Root（`NfcOemExtension` / `VendorNci`）-> Root `libnfc` -> 标准 HCE 四级实时模拟、外部读卡器 RF 场强感应徽标、双模 HCE 隔空分享与 `00 D6` 虚拟空白靶卡实时抓包器、低频 125kHz ID 卡视图、门禁白卡卡面喷码 <-> 4B 物理 UID 双向反推器、NXP ECDSA / NTAG424 DNA 动态防伪验签及 `encnote` 私密胶囊离线解密。
  - [x] **12 大卡品拟物化卡包与历史归档页（`WalletCategoriesScreen`）**：按 6 层标准决策树（门禁 / 梯控 / 城市交通只读账单 / 金融闪付脱敏详情 / 支付宝碰一碰 / 音乐黑胶 / 小米妙享 / 华为一碰连 / 游戏与应用 / 智能自动化 / 挪车与社交 / 潮玩与加密胶囊）拟物渐变卡片展示，支持别名备注编辑、6 层分类规则字典查阅、门禁模拟卡槽切换与 JSON/CSV/TXT 报告导出。
  - [x] **支付宝「碰一碰 / 小蓝环」专属工作台（`AlipayBlueRingScreen`）**：支持相册收款码图片离线多通道解码、粘贴链接提取 `fkx...`、真机 NFC / 外设贴实体小蓝环无损提取商家 `noT%` 专属模板并一键替换收款码、四项核心参数一键复制、严格锁定两步写入顺序守卫（**① `Record[0]` `render.alipay.com` URL -> ② `Record[1]` `com.eg.android.AlipayGphone` AAR**）、写后可选防篡改锁卡策略、本机免卡自刷回环测试与历史记录一键重写。
  - [x] **生态写卡与全协议 NDEF 编排器（`WriteEcosystemScreen`）**：涵盖碰一碰音乐黑胶唱片墙、36+ 国内主流 App Scheme 直达与热更新、14 项高频生活预设、小米妙享 / 华为一碰连、临时停车挪车贴（含矢量二维码预览）、`AES-256-GCM` 私密胶囊、多记录标准 NDEF 编排器（含实时全系芯片容量预算条）以及防重刷流水线批量写卡器、NTAG21x `ASCII Mirror` 动态镜像与密码保护。
  - [x] **M1 扇区工作台 & `Gen4 Ultimate Magic Card` 全量 GUI（`MifareAndGen4Screen`）**：支持字节级语法染色十六进制块查看与 16B 单块编辑器（含尾块防锁死守卫）、多扇区按需勾选读写、Flipper `.nfc` / PM3 `.json` / `.mct` / `.eml` 互导、零内置密钥的用户密钥仓管理与 `Dump -> Keys` 一键提密、手机温控与并发线程调度器、滚动码刷前刷后双快照防刷死审计、M1 值块充扣、一代/CUID/UFUID/Gen3 改号，以及四代魔术卡 `Gen4 (0xCF GTU)` 全参数可视化配置面板。
  - [x] **外接专业硬件与开放算密/原始指令中心（`ExternalHardwareScreen`）**：覆盖 11 大预设机型（532 / 532Pro / 熊猫全系 / GP3 全系 / 654 / ACR122U / 变色龙经典版 & Ultra / `Pixl.js & Allmiibo`）+ 无上限 `UserCustomReaderProfile` 自定义机组、USB OTG 与 BLE 扫描及历史 MAC 秒连、8~16 硬件卡槽切换与上传、125kHz 低频扫描与 T5577 写卡、`Pixl.js` 蓝牙闪存目录树浏览器与 `.bin` 上传、`AmiiboLink` 切卡模式、`.mfkey32.log` 侦测日志导出与自备算密 HTTP/文本回填桥接、零封锁原始指令与字节流调试台。
  - [x] **MTools 专版子工具、自动化编排、芯片诊断与选择性加密保险箱（`MToolsWorkflowDiagAndVaultScreens`）**：涵盖全维 HEX/CRC/AccessBits/值块计算器、交互式终端 CLI 与连续射频会话 APDU 脚本台、连续门禁盘点扫描器（CSV 一键导出）、多条件自动化工作流编排中心、本机 NFC 芯片/Root/`PixelCardEmulator` 免 Root Shizuku 授权诊断页，以及 13 大数据模块细粒度勾选的 `.nfcbak` v4 离线加密备份与恢复中心。
