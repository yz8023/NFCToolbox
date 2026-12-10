# NFC 万能工具箱 (NFCToolbox) — Android 全能 NFC 读写 · 协议分析 · 跨硬件生态 · Root 模拟引擎

> **当前工程进度说明（最新正式版：`v1.4.0`）**：本项目已完成底层全栈射频协议引擎与正式版 **NEW-UI (`com.zeroui.kit` · Miuix / Material 3 / Liquid Glass 液态玻璃三主题体系)** 多页中文 UI 研发！严格遵循「**0 条内置密钥 + 0 功能封锁（不内置、不参与，但绝不封锁）**」的核心架构铁律，涵盖 **内置 1,058 款离线全量 Amiibo 图鉴与跨硬件一键秒刷/白卡制卡专区**、全协议读卡鉴伪、跨硬件格式互通、交通/金融全字段只读解析、`PixelCardEmulator` 同款 Android 15+ 免 Root / Root 四级实时卡片模拟、12 大预设外接专业硬件（含 Flipper Zero USB-OTG CLI 直传）+ 无上限用户自定义机组、四代魔术卡 `Gen4 (0xCF GTU)` 全量 GUI、本机免卡自刷回环测试、支付宝「碰一下 / 小蓝环」6 大场景制作台、宽敞双列「创意标签工坊」与独立底部制作抽屉、动态按需 12 大卡品卡包、多条件自动化工作流与 `.nfcbak` v4 加密保险箱，并通过 **62 组全链路 JUnit 单元测试 `100% PASS`** 与 **v2 签名 Release APK 完整打包校验**。

---

## 版本更新记录（Changelog）

### `v1.4.0` (`versionCode = 8`, 2026-12-08)
- **新增「Amiibo 全量离线图鉴与模拟/制卡专区」（`SubToolRoute.AMIIBO_VAULT`）**：
  - 聚合去重并全网查漏补缺 9 大主流开源仓库（`Gioman101/FlipperAmiibo`、`miffycs/Animal-Crossing-Amiibo`、`neverfa11ing/FlipperAmiibosNFC`、`Gutierre0x80/FlipperAmiiboCollection`、`Svantie/AllAmiiboCollection`、`fetchamiibo`、`AmiiboDB`、`AmiiboFiles`、`AmiiboAPI`），离线内置 **`1,058` 款**（`1,051` 枚 540B NTAG215 镜像 + `7` 款新一代 v3 2K 芯片目录条目，GZIP 压缩仅 ~`560 KB`），涵盖 27 大中英文系列（含王国之泪四贤者、街霸 6 全 63 款、动森第 1~5 弹 + 房车 + 三丽鸥 + 快乐家设计师 91 张特典家具卡、20 心狼林克等）。
  - **100% 协议级纠错**：彻底修复早期开源仓库将 `BCC0` 混入 7B UID 导致 Flipper `UID:` 头与 `Page 133 (PWD)` 错位的历史通病，全部内置镜像通过 `BCC0 / BCC1 / CC / PWD / PACK` 严格单测核验。
  - **跨端模拟器免密钥一键秒刷**：支持一键将选中角色刷入 **Chameleon Ultra / 熊猫 Gen3 Pro & Ultra**（`CMD 4022` 分帧灌入 135 页 + 无限刷自动换号）、**Pixl.js / Allmiibo / AmiiboLink**（自动限长 `<=63B` VFS 路径与无线秒刷）及新增的 **Flipper Zero USB-OTG CDC CLI 驱动**（`230400bps` 免拔卡直传 `/ext/nfc/Amiibo/` 并远程开启射频模拟）。
  - **双模式实体卡烧录与零密钥合规重签引擎**：支持 **四代 Gen4 GTU 魔术卡免密钥 1:1 原厂 UID 直克隆（可无限次重刷）**，以及兼容 MIT `amiitool` 规范的 **普通空白 NTAG215 实体白卡制卡**（0 内置密钥，支持用户本地导入 `key_retail.bin` 按真卡物理 7B UID 实时重算 `AES-128-CTR` 与双重 `HMAC-SHA256` 并按防变砖顺序烧录）。
  - **批量导出与存档修复**：支持单款/按系列一键打包导出 Flipper `.nfc` 或 `540B .bin` `.zip` 卡包，支持外部满级存档导入自动修复。

### `v1.3.2` (`versionCode = 7`, 2026-12-08)
- **「创意标签工坊」网格化重构**：将原先挤在一起的内联折叠条升级为宽敞 2×4 双列功能卡片网格，点选打开独立底部制作抽屉（`ManagedBottomSheet`），彻底消除底色过小挤成一团的问题。
- **壁纸与毛玻璃可读性护眼增强**：全面提高壁纸模式下的卡片底色浓度（`LiquidTintAlpha = 0.72f`、`BlurTintAlpha = 0.84f`、默认暗角遮罩 `52%`）并去除刺眼色散边缘，通过 `migratedLegibility()` 自动升级旧版过透默认参数，久看清晰不累眼。
- **柔和色彩层次与自然按钮排布**：消除深蓝/浅蓝高反差色块混排，统一采用低饱和柔光表面 + `1dp` 细腻描边；每组表单最多保留单一主按钮（`Primary`），辅助操作统一归位柔和次级样式（`Secondary`）。
- **全面精简冗长文案与标签名称**：将 `"访客 Wi-Fi / 电子名片 / 挪车贴"` 等冗长分类全面精简为 4～6 字短名（如 `"配网与名片贴"`、`"高频门禁卡"`、`"低频ID门禁"`），移除页面大段说明文字堆砌，顶部射频提示条与待写栏收敛为紧凑单行轻量状态条。

### `v1.3.1` (`versionCode = 6`, 2026-12-08)
- 修复老版本升级至 Room v4 数据库时 `emulation_card_slots` 表结构 `defaultValue` 校验不一致导致的启动闪退。
- 修复 `NdefRecordModel.ExternalType` 字段名与 `kotlinx.serialization` 多态鉴别器 `"type"` 冲突导致的序列化崩溃。

---

## 一、全量已实现核心能力矩阵

### 1. 全维度卡片读取与硬件级鉴伪（A1 ~ A20 + 深度扩展）
- **物理与协议识别**：完整识别 ISO 14443-3A/4 (`NfcA` / `IsoDep`)、ISO 14443-3B (`NfcB`)、JIS X 6319-4 (`NfcF` / Sony FeliCa)、ISO 15693 (`NfcV` / ICODE SLIX / ST25TV)、`MifareClassic` (Mini/1K/4K)、`MifareUltralight` (C / EV1 / NTAG210~216 / NTAG424 DNA)、`MIFARE DESFire` (EV1/EV2/EV3 硬件版本、剩余容量与 AID 枚举) 及 `NfcBarcode`。
- **卡号与门禁编码换算**：自动输出正向/反向 Hex UID、冒号分隔 UID、BCC 异或校验位、**韦根 26 / 韦根 34 正反向 10 位门禁十进制卡号**、厂商 IC 代码库匹配、ATQA / SAK / ATS 历史字节解析。
- **NXP 原厂真伪椭圆曲线验签**：内置 NXP `secp128r1` 公钥曲线，支持 `READ_SIG (0x3C)` 32 字节 ECDSA 原厂签名离线验真（精准区分正品 NTAG 与国产兼容卡/克隆卡）。
- **NTAG21x 硬件计数器读取**：原生发送 `READ_CNT (0x39 0x02)` 读取 24-bit 单调刷卡计数值。
- **全国交通一卡通与银联闪付 CPU 卡只读解析**（对齐 `NFSee` / `farebot`）：
  - 支持 **全国交通一卡通 (T-Union，内置 50+ 城市代码表)**、**深圳通**、**岭南通/羊城通**、**上海公共交通卡**、**北京市政一卡通** 及 **银联闪付电子现金 (PBOC/QuickPass)**；
  - 免密只读提取：**卡片品牌与发卡城市、卡号、当前精确余额（元/分）、发卡日期与有效期、最近 10 笔地铁/公交/充值消费明细（时间、金额、类型、终端机号）**。
- **读取历史全生命周期**：自动归档 Room 数据库、支持单条备注编辑、全字段手动修正及一键导出 **JSON / CSV / 纯文本报告**。

### 2. 全类型 NDEF 编解码、高阶写卡与芯片级操作（B1 ~ B30 + 深度扩展）
- **B1 ~ B19 全类型记录读写**：纯文本（UTF-8/UTF-16 多语言）、URI/URL、6 大搜索引擎、视频/音频链接、Android 应用包名启动 (`AAR`)、自定义 URI Scheme、邮件、vCard 3.0 电子名片、拨号、短信、GPS 经纬度、高德/百度/腾讯/Google 导航、自定义协议位置、**WPS 标准二进制 Wi-Fi 一碰连 (`application/vnd.wfa.wsc`)**、**蓝牙经典 OOB / BLE 快速配对**、Smart Poster 智能海报、自定义 MIME 与 NFC Forum External 扩展类型。
- **回读强校验与连续批量写卡**：每次写入支持字节级回读比对；支持带防重复刷卡过滤（按 UID 去重）与目标数量自动停机的流水线批量写卡器。
- **NTAG213/215/216 硬件动态防伪镜像 (`ASCII Mirror`)**：支持在 NDEF URL 中自动定位占位符并配置 `CFG0` / `CFG1` 寄存器，使芯片每次被手机碰触时硬件自动拼接实时 `14位UID + x + 6位刷卡次数`。
- **NTAG 密码保护与永久只读锁**：支持 `PWD` / `PACK` / `AUTH0` 读写保护配置、原密码验证解绑以及 Lock Bytes 永久锁只读。
- **Mifare Classic (M1) 全功能工作台**：
  - **MRU 命中密钥优先缓存 + 实时进度流 (`StateFlow<KeyScanProgress>`) + 协程随时取消**（多扇区同密钥卡提速 5~10 倍）；
  - **M1 标准值块 (`Value Block`) 引擎**：16 字节正反码+地址校验编解码，支持硬件级 `increment`（充值）、`decrement`（扣减）与 `transfer` 落盘；
  - **全代系魔术门禁白卡无损探测与改号**：自动识别 **一代 UID (`0x40/0x43` 后门)**、**二代 CUID / UFUID（普通认证直写 0 块）**、**三代 Gen3 (`90F0CCCC10` 免密 APDU 改号)** 与原厂锁死卡，并支持 **UFUID `0xE100` 写后永久封卡过门禁防火墙**；
  - **Access Bits 控制位合法性防锁死校验** 与 **NXP AN10787 标准 MAD1/MAD2 多项式 CRC-8 (`0x1D`) 计算**。
- **门禁滚动码 / 动态计次防刷死智能审计器 (`RollingCodeAuditor`)**：
  - 支持单卡静态特征审计（识别值块、BCD 有效期时间戳、末尾校验和）；
  - 支持 **「母卡刷门禁前 vs 刷门禁后」双快照实测比对**，精准拦截动态回写滚动码门禁，防止复制子卡把原母卡刷失效！

### 3. 跨硬件折腾生态无损互导（Flipper Zero / Proxmark3 / ChameleonUltra / MCT）
- **Flipper Zero `.nfc` (Version 4)**：Mifare Classic (Mini/1K/4K) 与 NTAG213/215/216（含 32B 签名）双向无损导入导出；
- **Proxmark3 / 变色龙 ChameleonUltra `.json`**：标准 `mfcard` JSON 块镜像双向导入导出；
- **MCT `.mct` / `.eml` / 原始二进制 `.mfd (.bin)`**：全格式自动嗅探一键导入与逐块高亮差异对比 (`BlockDiffItem`)。

### 4. 国内生态特色功能：音乐唱片 · 36+ 全平台直达 · 小米/华为碰一碰 · 生活贴与挪车码
- **碰一碰音乐黑胶唱片墙（C1 ~ C5）**：支持网易云音乐、QQ 音乐、汽水音乐、酷狗、酷我、Apple Music、Spotify 的单曲/歌单/专辑/播客口令自动提取，提供「纯 Scheme 极速直达」「Scheme + AAR 双保险（推荐）」「HTTPS 通用链接」三种写卡策略。
- **36 条国内主流 App 细分场景直达 + 远程规则热更新（E1 ~ E6）**：覆盖音乐、哔哩哔哩（视频/番剧/直播间/UP主空间）、抖音（视频/直播间）、快手、小红书、知乎（回答/问题/专栏）、淘宝（商品/店铺）、京东、微博、高德/百度地图，支持短链在线 302 展开、用户自定义规则持久化与远程 URL JSON 热更新。
- **小米妙享碰一碰 (`XiaomiTapConnectEngine`) + 华为鸿蒙一碰连 (`HuaweiOneHop`)**：支持小米电视/平板/电脑/小米汽车 SU7/音箱的 `xiaomi.com:miconnect` TLV + `com.xiaomi.mi_connect_service` 唤醒记录构建，以及华为 OneHop 多屏协同实验记录构建。
- **14 项国内高频生活免抓包预设 + NFC 临时停车挪车牌**：内置支付宝付款码/收钱码/扫一扫/乘车码/蚂蚁森林、微信扫一扫、云闪付乘车码、哈啰/美团扫码骑行、滴滴一键叫车、京东查快递等；支持一键生成「NFC 一碰拨号+短信挪车贴」并同步输出高清可打印矢量二维码 SVG。

### 5. 条件自动化工作流 · 智能家居 Webhook · 离线加密保险箱 · 全套 Root 套件
- **条件自动化工作流 (`TaskOrchestrator`)**：支持按 **时间段分支（含跨零点窗口如 `22:00~06:30`）** 执行动作链：系统音量调节、静音/震动切换、手电筒开关、剪贴板写入、应用/Scheme 启动、**中文 TTS 语音播报** 及 **HomeAssistant / 米家局域网 HTTP Webhook 触发**。
- **全套 Root 增强 + 无 Root 自动无感降级 (`RootNfcSuite` + 多卡槽钱包)**：
  - 自动检测 Magisk / KernelSU / APatch / 通用 `su`，无 Root 设备不弹窗报错，平滑降级至标准 Android NFC 全读写与 HCE 模式；
  - Root 下支持自动修补 `libnfc-nci.conf` / `libnfc-nxp.conf` 中的 `LA_NFCID1` (4/7/10 字节 UID) 与 `LA_SEL_INFO` (SAK)，结合临时 `mount --bind` 即刻生效 + Systemless 模块持久化、NFC 服务软硬重启、NCI 底层调试日志抓取；
  - **下拉控制中心快捷磁贴 (`NfcSwitchTileService`) + 桌面小组件 (`NfcQuickAppWidget`)**：无需打开 App，下拉状态栏点一下即可在多张保存的门禁模拟卡槽之间循环切卡并震动反馈！
- **100% 本地隐私与 `NFCBAK01` 离线加密备份 (`EncryptedBackupManager`)**：
  - 不内置任何破解密码字典（仅含公开标准协议密钥，支持用户自主导入管理密钥本）；
  - 全库 9 张业务表 + 自定义规则支持通过用户口令派生（`PBKDF2WithHmacSHA256` 65,536 次迭代 + `AES-256-GCM` 128-bit 完整性认证标签）导出为单个离线 `.nfcbak` 加密文件，彻底杜绝云端隐私泄露。

### 6. 二轮深度审计新增「天花板级」协议与安全补完（共 8 项）
1. **EMV / PBOC / PPSE 国际非接金融卡 BER-TLV 深度只读解析器 (`EmvAndBerTlvParser.kt`)**：
   - 完整实现 ISO/IEC 8825-1 递归 **BER-TLV** 解码器与动态零金额安全 **PDOL (`Tag 9F38` -> `GPO 80A8`)** 构造器；
   - 支持 **银联借记/贷记/准贷记、Visa、Mastercard、JCB、Amex、Discover**，自动提取应用标签、有效期、累计刷卡次数 (`ATC 9F36`)、电子现金余额，并对主账号 `PAN` 强制执行隐私脱敏掩码（如 `6228 *********** 8901`）。
2. **NTAG 424 DNA 金融级动态防伪验签 (`SUN` / `AES-128-CMAC`) + Ultralight C 双向 `3DES` 认证 (`Ntag424SdmAndUltralightCCrypto.kt`)**：
   - 标准实现 **RFC 4493 `AES-128-CMAC`**（通过 NIST SP 800-38B 官方测试向量全量验证）；
   - 支持 NXP AN12196 **NTAG 424 DNA** `SV2` 会话密钥派生、`PICCData` 解密提取真实 7 字节 UID + 24-bit 动态计数器以及 8 字节截断 `SDMMAC` 离线真伪校验；
   - 支持 **MIFARE Ultralight C** 双倍长 2-Key `3DES` (`0x1A -> 0xAF` 挑战应答) 硬件双向认证。
3. **门禁白卡卡面喷码 <-> 物理 4B UID 双向反推器 (`AccessCardNumberCodec`)**：
   - 即使原卡遗失、仅知晓物业登记号或白卡表面印刷的 **10 位十进制 (8H10D 正/反序)**、**8 位喷码** 或 **`区号,卡号` (韦根 26 `FC,PID`)**，均可一键反推出对应的 4 字节物理 Hex UID 与 BCC 校验位用于写 CUID 或 Root 模拟。
4. **NTAG213/215/216 原始 `.bin` 镜像防变砖烧录器 & 公开结构检测 (`NtagRawBinEngine`)**：
   - 支持 180B / 540B / 924B `.bin` 完整导出、公开头与 540B 游戏手办模型标识（第 21~22 页未加密公开区，不含任何版权密钥）识别，并严格按**先写用户页、最后可选写锁定位**的安全时序烧录以防提前锁卡变砖。
5. **写卡前全系芯片容量预算器 (`NdefCapacityEstimator`) & `AES-256-GCM` 私密加密胶囊 (`EncryptedNdefNoteCodec`)**：
   - 贴卡前实时计算多记录编码 + TLV 封装精确字节数，直观比对 Ultralight (48B) / NTAG213 (144B) / NTAG215 (504B) / M1 1K (716B) / NTAG216 (888B) 剩余空间；
   - 支持将应急密码/私密备忘用本地口令加密封装为 `nfctoolbox.cn:encnote` 标准记录存入贴纸，他人扫描仅见密文，本机输入口令离线解密。
6. **单次连续会话多步 APDU 脚本引擎 + 射频耦合压测仪 (`RawIoApduEngine`)**：
   - 修复单条发送中途断开导致卡片丢失应用选择态的痛点，支持在同一 `IsoDep` 射频连接内批量运行 APDU 脚本，并**自动处理 `6C XX` 期望长度修正重发与 `61 XX` (`GET RESPONSE 00C0`) 多包自动拼接**；
   - 新增 **天线甜区定位与射频延迟压测仪**（测量最小/平均/最大往返延迟 ms、丢包率与耦合评级）。
7. **M1 单块精准读写（含尾块防锁死守卫）与 MAD1/MAD2 应用目录解码器 (`MifareClassicEngine`)**：
   - 支持任意单块精细读取/修改（自动重算 Block 0 BCC，强拦截非法尾块 Access Bits 防止扇区报废），并支持解析扇区 0 的 MAD 目录分配表与 CRC-8 状态。
8. **免 Root 双模 HCE 引擎升级：隔空碰一碰分享 + 虚拟空白靶卡抓包接收 (`CardEmulationHceService`) & Wi-Fi/电量条件工作流**：
   - 修复 Type 4 `SELECT EF` 对 `P2=0x00 / 0x0C` 的双栈兼容性（iPhone CoreNFC 与全系安卓碰一碰即读）；
   - 新增 **`00 D6` (`UPDATE BINARY`) 虚拟空白靶卡模式**：无需实体白卡，直接把本机变成一张可无限擦写的虚拟 NFC 卡来接收并实时抓包解析另一台手机/写卡器发来的 NDEF 数据；
   - 工作流编排新增 **按当前连接 Wi-Fi SSID 分支**、**按手机剩余电量阈值分支** 与 **自定义震动反馈**。

### 7. 三轮用户定制增强（`PixelCardEmulator` 融合 + 8 大实战能力拉满）
1. **读完即刻实时模拟 (`NoRootNciAndOemUidEmulator.kt` + `RootNfcSuite.kt`)**：
   - 深度参考并融合 `realtvop/PixelCardEmulator` (Apache-2.0)：支持 **Android 15+ 免 Root 双后端门禁 UID 实时模拟**（只需通过 Shizuku / 无线调试 / ADB 一次性授权 `WRITE_SECURE_SETTINGS`）：首选 `NfcOemExtension.emulateNfcTechnologyATag`，自动回退原始 `VendorNci` `CORE_SET_CONFIG (0x02)` 寄存器直写，并在修改前自动快照备份 7 项控制器原厂参数，停用时 100% 无损恢复（不影响银联云闪付 / Google Wallet）；
   - 构建「**免 Root OEM 扩展 -> 免 Root 原始 NCI -> Root `libnfc` -> 标准 HCE**」四级渐进式一键读后实时模拟 (`instantEmulateLatestReadCard`)，并监听 `RF_FIELD_ON_DETECTED` 外部读卡器场强广播。
2. **本机免卡「自刷卡测试器」 (`SelfTapLoopbackEngine`)**：
   - 针对单台手机制作/复制功能卡（如打开王者荣耀、音乐唱片、支付宝碰一下、自动化指令）无第二台手机测试的场景，支持本机 `PackageManager` 预检诊断 + 震动反馈真实拉起本机目标 App / Scheme + 内存虚拟 NTAG215 标签全链路回环自检。
3. **无内置破解词库 · 外部密钥多线程导入 + 手机温控/负压节流调度 (`DeviceLoadGovernorAndMultiSectorOps.kt`)**：
   - **严守合规底线：绝不内置任何破解密码字典**，提供纯粹的用户外部合法密钥导入接口；
   - 实时监测本机 CPU 核心数、剩余内存、`PowerManager` 系统温控等级 (`ThermalStatus`) 与省电状态，动态调节或由用户手动设置并发工作线程数 (`workerThreads`) 与射频认证冷却间隔 (`rfAttemptCooldownMs`)，避免高频认证打挂系统 NFC 守护进程。
4. **本机 NFC 控制芯片厂商/型号探测与权限能力矩阵 (`DeviceNfcChipDetector.kt`)**：
   - 自动识别手机自身搭载的 NFC 控制器（NXP `PN553/557/SN100x/SN220x`、意法半导体 `ST21NFC/ST54J/L`、三星 `SEC`、博通 `Broadcom` 等），精准判定是否具备硬件 M1 Crypto1 读写能力与 Android 15+ 免 Root 模拟接口。
5. **Mifare Classic 多扇区按需选择读写 & 多扇区模拟能力评估 (`MifareClassicEngine` + `DeviceLoadAndConcurrencyGovernor`)**：
   - 支持勾选任意指定扇区集合 (`selectedSectors`) 进行按需读取与按需写入，并自动评估纯 UID 多空扇区门禁卡 vs 含加密业务扇区 M1 卡的模拟与写卡方案。
6. **交通卡全字段深度读取 + 高危防篡改硬拦截守卫 (`TransitAndFinanceCardReader.kt` + `TransitWriteSafetyGuard`)**：
   - 完整提取：**精确余额、卡号、地铁/公交闸机进出站记录 (`0x17/0x1E`)、最近交易时间与金额明细 (`0x18`)、城市代码、发卡启用日期、截止有效期、发卡方、运营方、应用 `AID` 以及 Sony FeliCa (八达通/Suica) `IDm`/`PMm`/`0x090F` 历史**；
   - 附带醒目高危不可修改警告，并在写卡引擎底层植入 `TransitWriteSafetyGuard` 硬拦截，彻底杜绝误写报废交通卡或银行卡。
7. **卡品智能分类系统 (`CardProductClassifier` + `CardCategoryDao`)**：
   - 内置 11 大标准卡品自动归类（门禁卡、电梯梯控卡、城市交通卡、金融银行卡、支付宝碰一下收钱贴、音乐黑胶唱片贴、游戏与应用直达贴、小米碰一碰生态贴、智能家居自动化贴、社交名片与Wi-Fi贴、潮玩手办与加密胶囊），并支持用户自定义增删分类与按分类筛选。
8. **支付宝「碰一碰 / 小蓝环收款贴」精准解析 · 蓝环参数自定义 / NFC实卡读取补充 · 严格两步写入 (`AlipayTouchAndRingEngine`)**：
   - **步骤 1 提取参数**：支持直接选择相册收款码图片（离线识别）或粘贴收款码链接（如 `https://qr.alipay.com/fkx14683e6wzxxymurum0eb?t=1796448538698`），精准提取出 `fkx14683e6wzxxymurum0eb`；
   - **步骤 2 默认模板 + 商家蓝环自定义 / NFC 读取补充**：无蓝环时默认填入 `https://render.alipay.com/p/s/ulink/sn?s=dc&scheme=alipay%3A%2F%2Fnfc%2Fapp%3Fid%3D10000007%26actionType%3Droute%26codeContent%3Dhttps%253A%252F%252Fqr.alipay.com%252F` 末尾；有实体蓝环的商家既可手动自定义模板或粘贴 `noT%` 商家参数，也可直接用 NFC 贴实体蓝环无损读取提取商家前缀与尾部参数并自动补充收款码；
   - **步骤 3 严格锁定两步写入顺序（绝不可颠倒）**：强制校验并按 **① 完整 `https://render.alipay.com/p/s/ulink/sn?...` URL 记录（`Record[0]`） -> ② 打开应用 `com.eg.android.AlipayGphone` AAR 记录（`Record[1]`）** 的顺序写入卡片（若顺序颠倒则在构建与写入期双重拦截）。

### 8. 十大预设外接硬件 + 第三方 GP3 全系 + 无上限用户自定义机组 (`cn.nfctoolbox.external.*`)
严格遵循「**0 条内置密钥 + 0 功能封锁（不内置、不参与，但绝不封锁）**」原则：
- **零内置密钥（`0` 条）**：源码（`DumpAndKeyCodec.STANDARD_PUBLIC_KEYS = emptyList()`）与 `assets/default_public_keys.keys` 中**不包含任何一条内置密钥或默认密码**（连 `FF..FF`、`A0..A5`、`D3..F7`、`00..00` 等也绝不内置）；用户可自由导入、粘贴或批量管理任意数量的自定义密钥，无条数与体积上限。
- **不内置算密、绝不封锁对接 (`OpenHardwareAndSolverBridge.kt`)**：
  1. **底层原始硬件指令码与字节流零封锁直通**：开放 `executeRawCustomCommand(opcodeOrCmd, payload, timeoutMs)` 与 `transceiveRawWireBytes(rawWireBytes, timeoutMs)`，用户或自定义脚本可直接调用外设固件自带的任意指令（如 `CMD 2002~2012`、PN532 底层寄存器或任意第三方扩展指令），无白名单阉割；
  2. **标准侦测日志导出与自备算密引擎桥接 (`ExternalKeyRecoveryBridge`)**：支持将变色龙 / GP3 / 熊猫采集的门禁头 `nt/nr/ar` 认证日志一键导出为 Flipper / PM3 通用 `.mfkey32.log` 文本或结构化 JSON，并支持对接用户自己配置的本地/局域网 HTTP 算密接口（默认留空）或 `ExternalKeySolverPlugin` 扩展回调，算回后自动提取 12 位 Hex 密钥回填本地密钥库；
  3. **无上限自定义外接机组 (`UserCustomReaderProfile`)**：除 10 大预设机型（`532`、`532Pro / PCR532 Pro`、`熊猫青春版`、`熊猫2代`、`熊猫3代Pro` + 独立第三方 `GP3 / GP3.0 / GP3-Lite / GP3-Pro / GP3-Ultra` 自动槽位探测、`熊猫3代Ultra`、`654`、`122`、`变色龙经典版`、`Chameleon Ultra`）外，允许用户自由新增任意 USB `VID:PID`、任意串口波特率、任意蓝牙 BLE Service/Write/Notify UUID、任意协议族、任意卡槽上限及自定义连接初始化 Hex 帧的专属机组；
  4. **专家无限制开关 (`globalUnrestrictedExpertMode`)**：默认提供尾块防锁死与高危卡误写保护提示，同时开放用户自主开启的专家无限制模式，不锁死任何卡片模拟、尾块自定义控制位烧录或底层指令收发。
- **无缝透明桥接架构 (`ExternalReaderTagHandle`)**：所有外接设备读到的卡片自动包装为统一 `TagHandle`（含 `PCR532 / 532Pro` 认证失败 `HALT` 自动重选卡片恢复与三步法手机/手环门禁复制流水线）并合流注入 `NfcToolboxViewModel`。

---

## 二、目录结构概览

```text
NFCToolbox/
├── gradlew / gradlew.bat / gradle/          # 完整 Gradle 8.10.2 Wrapper 与版本目录 (AGP 8.7.2, Kotlin 2.0.21)
└── app/
    ├── src/main/
    │   ├── AndroidManifest.xml              # 注册 Activity、USB OTG 外设自动发现、BLE 蓝牙权限、HCE 服务、控制中心磁贴、桌面小组件
    │   ├── assets/
    │   │   ├── default_public_keys.keys     # 纯注释说明头（0 条内置密钥，100% 由用户自主导入配置）
    │   │   └── scheme_rules.json            # 36 条国内主流 App 细分直达规则表
    │   ├── res/                             # 中英双语资源、NFC 过滤器、usb_device_filter.xml、HCE AID、小组件
    │   └── java/cn/nfctoolbox/
    │       ├── NfcToolboxApp.kt             # 全局轻量依赖注入容器 AppContainer（含 ExternalReaderHub）
    │       ├── core/HexAndCrcUtils.kt       # Hex、BCC、韦根 26/34 双向喷码反推器、ISO14443-A CRC_A
    │       ├── model/NfcDomainModels.kt     # 全领域可序列化数据模型
    │       ├── nfc/                         # 硬件抽象端口 TagHandle、本机 NFC 芯片探测、Android 真机适配器、4 类内存仿真卡片
    │       ├── external/                    # 十大外设 + GP3 全系 + OpenHardwareAndSolverBridge 自定义机组/原始指令直通/外部算密桥接
    │       ├── protocol/                    # 卡型分析器、secp128r1 验签、NTAG424 DNA / Ultralight C、EMV/PBOC、交通卡解析与可配置专家开关、NDEF
    │       ├── cardops/                     # 无上限参数调度器、零内置密钥 M1 多扇区按需读写、NTAG、Flipper/PM3 互导、连续会话 APDU
    │       ├── data/                        # Room v3 十表持久化数据库、6 层标准决策树 12 大卡品智能分类、DataStore、.nfcbak v3 加密备份
    │       ├── domain/                      # 本机免卡自刷回环、支付宝小蓝环/收钱码图片离线解码、音乐唱片与 36+ Scheme、小米/华为碰一碰、条件工作流
    │       ├── root/                        # PixelCardEmulator 同款 Android 15+ 免 Root 双后端 + Magisk/KSU Root 四级模拟、双模 HCE、快捷磁贴与小组件
    │       └── presentation/                # NfcToolboxViewModel + MainActivity + ui/ 全量 Compose + Material 3 正式界面
    │           └── ui/                      # 5 大主导航页 + 9 大专业子工具页（支付宝蓝环、Gen4 GUI、M1 工作台、外设与 Pixl.js、HEX/CRC、终端 CLI、连续盘点、自动化、加密保险箱）
    └── src/test/java/cn/nfctoolbox/
        └── NfcToolboxCoreTest.kt            # 覆盖零内置密钥校验、GP3/532Pro/Pixl.js/Gen4 协议、开放机组与算密桥接等全部核心能力的 37 组全链路单元测试
```

---

## 三、合规与安全声明

本软件及源代码**仅用于用户本人拥有合法所有权或已获明确授权的 NFC 标签/卡片学习、协议研究、数据备份与个人效率快捷指令制作**。严禁将本工具用于任何未经授权的门禁、考勤、消费储值卡复制或非法入侵行为。所有卡片读取历史、扇区镜像与密钥本均 **100% 存储于手机本地沙盒**，绝不向任何第三方服务器上传卡片数据。
