package cn.nfctoolbox.presentation.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import cn.nfctoolbox.domain.AlipayTagLockPolicy
import cn.nfctoolbox.domain.AlipayTouchAndRingEngine
import cn.nfctoolbox.domain.AlipayTouchSceneType
import cn.nfctoolbox.domain.DeviceLocationFetcher
import cn.nfctoolbox.domain.MiniProgramPlatformType
import cn.nfctoolbox.domain.ParkingMoveCardConfig
import cn.nfctoolbox.domain.QrBarcodeGenerator
import cn.nfctoolbox.domain.SocialCardPlatform
import cn.nfctoolbox.domain.VinylWriteStyle
import cn.nfctoolbox.model.*
import cn.nfctoolbox.presentation.ActiveTagMode
import cn.nfctoolbox.presentation.NfcToolboxViewModel
import cn.nfctoolbox.presentation.PendingNtagPasswordRequest
import cn.nfctoolbox.presentation.ToolboxUiState
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.zeroui.kit.components.AccentBanner
import com.zeroui.kit.components.Button
import com.zeroui.kit.components.ButtonVariant
import com.zeroui.kit.components.Card
import com.zeroui.kit.components.HorizontalDivider
import com.zeroui.kit.components.Icon
import com.zeroui.kit.components.IconButton
import com.zeroui.kit.components.LoadingIndicator
import com.zeroui.kit.components.ManagedBottomSheet
import com.zeroui.kit.components.ManagedDialog
import com.zeroui.kit.components.SegmentedTabs
import com.zeroui.kit.components.SwitchPreference
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.TextButton
import com.zeroui.kit.components.TextField
import com.zeroui.kit.theme.ZeroTheme

@Composable
fun AlipayBlueRingScreen(
    viewModel: NfcToolboxViewModel,
    uiState: ToolboxUiState
) {
    val context = LocalContext.current
    val colors = ZeroTheme.colors
    var sceneType by remember {
        mutableStateOf(uiState.latestAlipayRingBuild?.sceneType ?: AlipayTouchSceneType.TAP_PAYMENT)
    }
    var rawQrInput by remember {
        mutableStateOf(uiState.latestAlipayRingBuild?.rawQrInput.orEmpty())
    }
    var includeNotTagForPay by remember { mutableStateOf(true) }
    var directUserId2088 by remember { mutableStateOf("") }
    var directLoginAccount by remember { mutableStateOf("") }
    var tableNumberRemark by remember { mutableStateOf("") }
    var miniPlatform by remember { mutableStateOf(MiniProgramPlatformType.ALIPAY_MINI_APP) }
    var miniAppIdOrScheme by remember { mutableStateOf("") }
    var miniPagePath by remember { mutableStateOf("") }
    var miniQueryParams by remember { mutableStateOf("") }
    var miniCustomPackage by remember { mutableStateOf("") }

    var showCustomTemplatePanel by remember { mutableStateOf(false) }
    var customPrefix by remember(uiState.alipayBlueRingTemplate.prefixTemplateUrl) {
        mutableStateOf(uiState.alipayBlueRingTemplate.prefixTemplateUrl)
    }
    var merchantParam by remember(uiState.alipayBlueRingTemplate.blueRingMerchantParam) {
        mutableStateOf(uiState.alipayBlueRingTemplate.blueRingMerchantParam)
    }
    var lockPolicy by remember { mutableStateOf(uiState.pendingAlipayLockPolicy) }
    var pwd4Hex by remember { mutableStateOf(uiState.pendingAlipayPassword4Hex) }

    val triggerBuildByCurrentScene: (String) -> Unit = { scannedOrTyped ->
        val res = when (sceneType) {
            AlipayTouchSceneType.TAP_PAYMENT -> {
                if (showCustomTemplatePanel || uiState.alipayBlueRingTemplate.blueRingMerchantParam.isNotBlank()) {
                    AlipayTouchAndRingEngine.buildAlipayRingFromInput(
                        rawQrUrlOrCode = scannedOrTyped,
                        templateConfig = uiState.alipayBlueRingTemplate
                    )
                } else {
                    AlipayTouchAndRingEngine.buildTapPaymentWithOption(
                        rawPaymentQrOrCode = scannedOrTyped,
                        includeNotTag = includeNotTagForPay
                    )
                }
            }
            AlipayTouchSceneType.RED_PACKET ->
                AlipayTouchAndRingEngine.buildRedPacketRingFromInput(scannedOrTyped)
            AlipayTouchSceneType.ACCOUNT_QR_OR_ADD_FRIEND ->
                AlipayTouchAndRingEngine.buildAccountOrAddFriendRing(
                    qrOrProfileLink = scannedOrTyped,
                    directUserId2088 = directUserId2088,
                    directLoginId = directLoginAccount
                )
            AlipayTouchSceneType.EXPRESS_PICKUP ->
                AlipayTouchAndRingEngine.buildExpressPickupRing(scannedOrTyped)
            AlipayTouchSceneType.FOOD_ORDERING ->
                AlipayTouchAndRingEngine.buildFoodOrderingRing(scannedOrTyped, tableNumberRemark)
            AlipayTouchSceneType.MINI_PROGRAM ->
                AlipayTouchAndRingEngine.buildMiniProgramTag(
                    platform = miniPlatform,
                    appIdOrRawScheme = miniAppIdOrScheme.ifBlank { scannedOrTyped },
                    pagePath = miniPagePath,
                    queryParams = miniQueryParams,
                    customPackageOverride = miniCustomPackage
                )
        }
        viewModel.applyAlipaySceneBuildResult(res, lockPolicy, pwd4Hex)
    }

    val qrCameraScannerLauncher = rememberLauncherForActivityResult(
        contract = ScanContract()
    ) { result ->
        val contents = result.contents?.trim()
        if (!contents.isNullOrBlank()) {
            rawQrInput = contents
            if (sceneType == AlipayTouchSceneType.MINI_PROGRAM) miniAppIdOrScheme = contents
            triggerBuildByCurrentScene(contents)
            Toast.makeText(context, "已扫码识别「${sceneType.titleZh}」并自动生成待写标签！请贴空白卡写入", Toast.LENGTH_LONG).show()
        }
    }

    val launchCameraQrScan = {
        val options = ScanOptions().apply {
            setCaptureActivity(cn.nfctoolbox.presentation.PortraitToggleCaptureActivity::class.java)
            setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            setPrompt("请将「${sceneType.titleZh}」二维码对准取景框（右上角可切换横竖屏与补光灯）")
            setBeepEnabled(true)
            setOrientationLocked(true)
        }
        qrCameraScannerLauncher.launch(options)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchCameraQrScan()
        } else {
            Toast.makeText(context, "需要相机权限以直接扫描二维码，您也可选择相册图片识别", Toast.LENGTH_SHORT).show()
        }
    }

    val pickImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                }
            }.getOrNull()?.let { bmp ->
                AlipayTouchAndRingEngine.decodeQrFromBitmap(bmp).onSuccess { decoded ->
                    rawQrInput = decoded
                    if (sceneType == AlipayTouchSceneType.MINI_PROGRAM) {
                        miniAppIdOrScheme = decoded
                    }
                    triggerBuildByCurrentScene(decoded)
                }.onFailure { e ->
                    Toast.makeText(context, "图片二维码解析失败：${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SkeuomorphicNfcCard(
                title = "支付宝碰一下 · 全场景全能制作台",
                uidFormatted = uiState.latestAlipayRingBuild?.extractedCodeToken?.ifBlank { "收钱码 · 红包码 · 加好友 · 取快递 · 点餐 · 小程序" }
                    ?: "收钱码 · 红包码 · 加好友 · 取快递 · 点餐 · 小程序",
                categoryCode = "ALIPAY_TOUCH",
                subtitle = "当前模式：${sceneType.titleZh} (${sceneType.badgeZh})\n双记录保序锁定：① render.alipay.com/ulink 或直达协议 -> ② 目标客户端包名 AAR",
                extraBadgeRight = if (uiState.activeMode == ActiveTagMode.WRITE_ALIPAY_TOUCH_TAG) "贴卡即写!" else "离线本地处理"
            )
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(
                        title = "选择「碰一下」业务场景",
                        subtitle = sceneType.descriptionZh,
                        icon = Icons.Outlined.Payments
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AlipayTouchSceneType.entries.forEach { sc ->
                            ZeroSelectableChip(
                                label = sc.titleZh,
                                selected = sceneType == sc,
                                onClick = { sceneType = sc }
                            )
                        }
                    }

                    HorizontalDivider()

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                                    launchCameraQrScan()
                                } else {
                                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                }
                            },
                            variant = ButtonVariant.Primary,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("相机扫码识别", fontWeight = FontWeight.Bold)
                        }
                        Button(
                            onClick = { pickImageLauncher.launch("image/*") },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("相册选二维码")
                        }
                    }

                    when (sceneType) {
                        AlipayTouchSceneType.TAP_PAYMENT -> {
                            TextField(
                                value = rawQrInput,
                                onValueChange = { rawQrInput = it },
                                label = "支付宝收钱码链接 (https://qr.alipay.com/fkx...) 或纯码值",
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            ZeroBoolCheckbox(
                                checked = includeNotTagForPay,
                                onCheckedChange = { includeNotTagForPay = it },
                                label = "附带碰一下专属标识 (?noT=ntagtqp) — 未开通官方碰一下若报错请取消勾选"
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { viewModel.startReadPhysicalBlueRingMode() },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Outlined.Nfc, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("贴实体蓝环取参")
                                }
                                TextButton(
                                    text = if (showCustomTemplatePanel) "收起商家参数" else "商家蓝环参数",
                                    onClick = { showCustomTemplatePanel = !showCustomTemplatePanel }
                                )
                            }
                        }

                        AlipayTouchSceneType.RED_PACKET -> {
                            AccentBanner(
                                text = "红包码协议说明（对齐 AliPayNfcTagGenerator）：\n" +
                                    "• 路由通道：render.alipay.com/p/s/ulink/nrps + ?noT=ntagtqp\n" +
                                    "• 请扫描官方物料附赠的 23 位纸质红包码（qr.alipay.com/[23位小写字母数字]）；App 内保存的 30 位电子红包码不支持碰一下 nrps 通道。"
                            )
                            TextField(
                                value = rawQrInput,
                                onValueChange = { rawQrInput = it },
                                label = "纸质红包码链接 (https://qr.alipay.com/23位码) 或纯码值",
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        AlipayTouchSceneType.ACCOUNT_QR_OR_ADD_FRIEND -> {
                            Text(
                                text = "方式 A：直接用上方「相机扫码 / 相册选图」识别您的支付宝【个人名片二维码】，碰一下即打开您的主页加好友；\n方式 B：填写 2088 开头的 16 位 UserId，生成 appId=20000186 直接加好友协议！",
                                style = ZeroTheme.typography.caption,
                                color = colors.contentMuted
                            )
                            TextField(
                                value = rawQrInput,
                                onValueChange = { rawQrInput = it },
                                label = "方式 A：支付宝个人二维码链接 (如 https://qr.alipay.com/... 或 u.alipay.com/...)",
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextField(
                                    value = directUserId2088,
                                    onValueChange = { directUserId2088 = it },
                                    label = "方式 B：支付宝 2088 UserId (选填)",
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                TextField(
                                    value = directLoginAccount,
                                    onValueChange = { directLoginAccount = it },
                                    label = "支付宝手机号/邮箱 (选填)",
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        AlipayTouchSceneType.EXPRESS_PICKUP -> {
                            Text(
                                text = "• 留空直接点击生成：制作通用「碰一下打开菜鸟裹裹取件码/身份码」贴纸（可贴玄关或手机壳）；\n• 扫码或贴驿站蓝环：克隆特定菜鸟驿站 / 丰巢快递柜 / 兔喜驿站碰一下取快递链接。",
                                style = ZeroTheme.typography.caption,
                                color = colors.contentMuted
                            )
                            TextField(
                                value = rawQrInput,
                                onValueChange = { rawQrInput = it },
                                label = "驿站/快递柜取件链接或蓝环链接（留空则生成通用菜鸟取件身份码贴）",
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = { viewModel.startReadPhysicalBlueRingMode() },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Outlined.Nfc, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("NFC 贴驿站小蓝环直接提取克隆")
                            }
                        }

                        AlipayTouchSceneType.FOOD_ORDERING -> {
                            Text(
                                text = "扫描餐厅桌面上的点餐二维码（支持支付宝扫码点单、美团/饿了么/收银系统桌码），自动封装进官方 ulink/dc0 点餐通道：",
                                style = ZeroTheme.typography.caption,
                                color = colors.contentMuted
                            )
                            TextField(
                                value = rawQrInput,
                                onValueChange = { rawQrInput = it },
                                label = "餐桌点餐二维码解析出的完整 URL 链接",
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            TextField(
                                value = tableNumberRemark,
                                onValueChange = { tableNumberRemark = it },
                                label = "桌号备注（选填，如 A08 桌）",
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        AlipayTouchSceneType.MINI_PROGRAM -> {
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                MiniProgramPlatformType.entries.forEach { mp ->
                                    ZeroSelectableChip(
                                        label = mp.labelZh.substringBefore(" "),
                                        selected = miniPlatform == mp,
                                        onClick = { miniPlatform = mp }
                                    )
                                }
                            }
                            TextField(
                                value = miniAppIdOrScheme,
                                onValueChange = { miniAppIdOrScheme = it },
                                label = when (miniPlatform) {
                                    MiniProgramPlatformType.ALIPAY_MINI_APP -> "支付宝 16 位小程序 AppId (如 202100...) 或完整 alipays:// 链接"
                                    MiniProgramPlatformType.WECHAT_MINI_APP -> "微信小程序 Scheme (weixin://dl/business/?t=...) 或短链"
                                    MiniProgramPlatformType.CUSTOM_SCHEME_MINI_APP -> "任意小程序/App 完整 URL Scheme (如 snssdk1128://microapp?...)"
                                },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (miniPlatform == MiniProgramPlatformType.ALIPAY_MINI_APP && !miniAppIdOrScheme.startsWith("alipay", true)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextField(
                                        value = miniPagePath,
                                        onValueChange = { miniPagePath = it },
                                        label = "页面路径 page (选填，如 pages/index/index)",
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextField(
                                        value = miniQueryParams,
                                        onValueChange = { miniQueryParams = it },
                                        label = "启动参数 query (选填，如 storeId=1)",
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                            if (miniPlatform == MiniProgramPlatformType.CUSTOM_SCHEME_MINI_APP) {
                                TextField(
                                    value = miniCustomPackage,
                                    onValueChange = { miniCustomPackage = it },
                                    label = "宿主应用包名 AAR (选填，如 com.ss.android.ugc.aweme)",
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }

                    Button(
                        onClick = { triggerBuildByCurrentScene(rawQrInput) },
                        variant = ButtonVariant.Primary,
                        minHeight = 46.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("生成「${sceneType.titleZh}」待写标签", fontWeight = FontWeight.Bold)
                    }

                    if (showCustomTemplatePanel) {
                        HorizontalDivider()
                        Text(
                            "商家高级配置（无实体蓝环保持默认即可；若有实体蓝环，点击「贴实体蓝环取参」自动填入商家参数）：",
                            style = ZeroTheme.typography.caption,
                            color = colors.contentMuted
                        )
                        TextField(
                            value = customPrefix,
                            onValueChange = { customPrefix = it },
                            label = "蓝环基底前缀模板 (支持 {CODE} 占位符)",
                            maxLines = 3,
                            textStyle = ZeroTheme.typography.caption.copy(fontFamily = MonoFontFamily, fontSize = 11.sp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        TextField(
                            value = merchantParam,
                            onValueChange = { merchantParam = it },
                            label = "商家附加参数（如 noT=...）",
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(
                                text = "应用商家模板",
                                variant = ButtonVariant.Primary,
                                onClick = {
                                    viewModel.updateAlipayBlueRingTemplate(
                                        prefixTemplateUrl = customPrefix,
                                        blueRingMerchantParam = merchantParam
                                    )
                                }
                            )
                            TextButton(
                                text = "恢复默认无蓝环模板",
                                onClick = {
                                    viewModel.resetAlipayBlueRingTemplateToDefault()
                                    customPrefix = AlipayTouchAndRingEngine.DEFAULT_BLUE_RING_URL_PREFIX
                                    merchantParam = ""
                                }
                            )
                        }
                    }
                }
            }
        }

        uiState.latestAlipayRingBuild?.let { buildRes ->
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionHeader(
                            title = "已生成「${buildRes.sceneType.titleZh}」载荷（直接贴空白卡写入！）",
                            subtitle = "总占用 ${buildRes.totalType2Bytes} 字节 · NTAG215=${if (buildRes.fitsNtag215) "完美支持✓" else "超限"} · NTAG213=${if (buildRes.fitsNtag213) "可装入✓" else "推荐 NTAG215/M1"}",
                            icon = Icons.AutoMirrored.Outlined.FactCheck
                        )
                        buildRes.validationWarningZh?.let { warn ->
                            AccentBanner(text = warn)
                        }
                        CopyableParamRow("① 场景标识 / 提取参数", buildRes.extractedCodeToken)
                        CopyableParamRow("② 内部目标链接 / Scheme", buildRes.extractedQrUrl)
                        CopyableParamRow("③ 第 1 步写入外层 URI (Record #0, MB=1)", buildRes.generatedOuterUrlOrScheme)
                        CopyableParamRow("④ 第 2 步写入目标包名 AAR (Record #1, ME=1)", buildRes.targetAppPackage)

                        AccentBanner(text = buildRes.securityReminderZh)

                        Text("可选写后防篡改策略：", style = ZeroTheme.typography.label, fontWeight = FontWeight.Bold)
                        AlipayTagLockPolicy.entries.forEach { policy ->
                            ZeroRadioOptionRow(
                                label = policy.labelZh,
                                selected = lockPolicy == policy,
                                onClick = {
                                    lockPolicy = policy
                                    viewModel.applyAlipaySceneBuildResult(Result.success(buildRes), policy, pwd4Hex)
                                }
                            )
                        }
                        if (lockPolicy == AlipayTagLockPolicy.PASSWORD_WRITE_LOCK) {
                            TextField(
                                value = pwd4Hex,
                                onValueChange = {
                                    pwd4Hex = it
                                    viewModel.applyAlipaySceneBuildResult(Result.success(buildRes), lockPolicy, it)
                                },
                                label = "自定义 8 位十六进制保护密码（0 内置默认密码）",
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { viewModel.switchMode(ActiveTagMode.WRITE_ALIPAY_TOUCH_TAG) },
                                variant = ButtonVariant.Primary,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.Nfc, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("立即贴空白卡烧录")
                            }
                            TextButton(
                                text = "本机自刷实测",
                                onClick = { viewModel.executeSelfTapOnThisPhone(context, buildRes.records) }
                            )
                            TextButton(
                                text = "复制PRO配置",
                                onClick = {
                                    val jsonStr = AlipayTouchAndRingEngine.exportNfcToolsProProfileJson(listOf(buildRes))
                                    copyTextToClipboard(context, "NFC Tools PRO JSON", jsonStr, "已复制兼容 NFC Tools PRO 的 JSON 配置")
                                }
                            )
                        }
                    }
                }
            }
        }

        if (uiState.alipayRingHistory.isNotEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionHeader(
                            title = "近期收款码记录 (${uiState.alipayRingHistory.size})",
                            icon = Icons.Outlined.History,
                            trailing = {
                                ZeroActionChip(label = "清空", onClick = { viewModel.clearAlipayRingHistory() })
                            }
                        )
                        uiState.alipayRingHistory.take(8).forEach { hist ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.outline.copy(alpha = 0.22f))
                                    .padding(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "参数: ${hist.extractedCodeToken}",
                                            style = ZeroTheme.typography.body.copy(fontFamily = MonoFontFamily),
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp
                                        )
                                        Text(
                                            text = hist.generatedFullUrl,
                                            style = ZeroTheme.typography.caption,
                                            color = colors.contentMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    ZeroActionChip(
                                        label = "重用",
                                        onClick = {
                                            rawQrInput = hist.rawQrInput
                                            viewModel.buildAlipayRingFromInput(hist.rawQrInput)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class CreativeWorkshopToolSpec(
    val id: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector
)

private val CreativeWorkshopTools = listOf(
    CreativeWorkshopToolSpec("SOCIAL_CARD", "社交名片", "9大社交与音乐主页", Icons.Outlined.FolderShared),
    CreativeWorkshopToolSpec("LAUNCH_APP_PRO", "应用直达", "本机选应用·备用下载", Icons.Outlined.Apps),
    CreativeWorkshopToolSpec("MINI_PROGRAM_QUICK", "小程序贴", "支付宝·微信·Scheme", Icons.Outlined.IntegrationInstructions),
    CreativeWorkshopToolSpec("NFC_TEXT_NOTE", "留言便签", "实时测算芯片可写字数", Icons.Outlined.EditNote),
    CreativeWorkshopToolSpec("MUSIC_SCHEME", "音乐唱片", "歌单口令转一碰即播", Icons.Outlined.Album),
    CreativeWorkshopToolSpec("PARKING", "挪车电话贴", "一碰拨号·双保险二维码", Icons.Outlined.DirectionsCar),
    CreativeWorkshopToolSpec("XIAOMI_HUAWEI", "跨端协同", "小米妙享·鸿蒙一碰连", Icons.Outlined.DevicesOther),
    CreativeWorkshopToolSpec("CAPSULE", "私密胶囊", "AES-256 离线口令加密", Icons.Outlined.EnhancedEncryption)
)

@Composable
fun WriteEcosystemScreen(
    viewModel: NfcToolboxViewModel,
    uiState: ToolboxUiState,
    onOpenSubTool: (SubToolRoute) -> Unit
) {
    val context = LocalContext.current
    val colors = ZeroTheme.colors
    val templates by viewModel.templates.collectAsState()
    val batchState by viewModel.batchState.collectAsState()

    var subTab by remember { mutableIntStateOf(0) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
        ) {
            SegmentedTabs(
                labels = listOf("场景快写", "记录编排", "维护批量"),
                selectedIndex = subTab,
                onSelected = { subTab = it },
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (uiState.pendingWriteRecords.isNotEmpty()) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                cornerRadius = 14.dp,
                insideMargin = PaddingValues(horizontal = 14.dp, vertical = 9.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(colors.accent)
                    )
                    Text(
                        text = "待写 ${uiState.pendingWriteRecords.size} 条 (${uiState.pendingWriteBudget?.type2TlvTotalBytes ?: 0}B)",
                        style = ZeroTheme.typography.caption,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.content
                    )
                    Text(
                        text = uiState.pendingWriteRecords.joinToString(" + ") { it.categoryTitleZh },
                        style = ZeroTheme.typography.caption,
                        color = colors.contentMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    ZeroActionChip(
                        label = "自刷",
                        onClick = { viewModel.executeSelfTapOnThisPhone(context, uiState.pendingWriteRecords) }
                    )
                    ZeroActionChip(
                        label = "发卡",
                        onClick = { viewModel.shareRecordsViaPhoneHce(uiState.pendingWriteRecords) }
                    )
                }
            }
        }

        when (subTab) {
            0 -> CleanCategorizedEcosystemSubScreen(viewModel, uiState, onOpenSubTool)
            1 -> StandardNdefComposerSubScreen(viewModel, uiState)
            2 -> TagMaintenanceAndBatchSubScreen(viewModel, uiState, templates, batchState)
        }
    }
}

@Composable
private fun CleanCategorizedEcosystemSubScreen(
    viewModel: NfcToolboxViewModel,
    uiState: ToolboxUiState,
    onOpenSubTool: (SubToolRoute) -> Unit
) {
    val context = LocalContext.current
    val colors = ZeroTheme.colors
    var activeWorkshopToolId by remember { mutableStateOf<String?>(null) }
    var showLocationFineTune by remember { mutableStateOf(false) }
    var showScenePrincipleDialog by remember { mutableStateOf(false) }

    var shareInput by remember { mutableStateOf("") }
    var vinylStyle by remember { mutableStateOf(VinylWriteStyle.SCHEME_PLUS_AAR) }

    var homeName by remember { mutableStateOf("当前位置") }
    var homeLat by remember { mutableStateOf("31.2304") }
    var homeLon by remember { mutableStateOf("121.4737") }
    var mapVendor by remember { mutableStateOf(MapVendor.AMAP) }
    var pendingLocationAction by remember { mutableStateOf<NfcToolboxViewModel.CurrentLocationWriteKind?>(null) }

    val locPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants.values.any { it }) {
            viewModel.fetchCurrentDeviceLocation(
                context = context,
                autoPrepareTagMode = pendingLocationAction,
                customPlaceLabel = homeName,
                mapVendor = mapVendor
            ) { snap ->
                homeLat = snap.formattedLat
                homeLon = snap.formattedLon
                if (snap.resolvedPlaceLabel.isNotBlank() && (homeName == "当前位置" || homeName == "家")) {
                    homeName = snap.resolvedPlaceLabel
                }
            }
        } else {
            Toast.makeText(context, "请授予位置权限以获取当前坐标", Toast.LENGTH_SHORT).show()
        }
    }

    val requestOrFetchCurrentLocation: (NfcToolboxViewModel.CurrentLocationWriteKind?) -> Unit = { autoMode ->
        pendingLocationAction = autoMode
        if (DeviceLocationFetcher.hasLocationPermission(context)) {
            viewModel.fetchCurrentDeviceLocation(
                context = context,
                autoPrepareTagMode = autoMode,
                customPlaceLabel = homeName,
                mapVendor = mapVendor
            ) { snap ->
                homeLat = snap.formattedLat
                homeLon = snap.formattedLon
                if (snap.resolvedPlaceLabel.isNotBlank() && (homeName == "当前位置" || homeName == "家")) {
                    homeName = snap.resolvedPlaceLabel
                }
            }
        } else {
            locPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    var xmDeviceName by remember { mutableStateOf("客厅小米电视") }
    var xmDeviceType by remember { mutableStateOf(XiaomiDeviceType.TV) }
    var xmBtMac by remember { mutableStateOf("AA:BB:CC:11:22:33") }
    var isHuaweiMode by remember { mutableStateOf(false) }

    var plateNumber by remember { mutableStateOf("沪A·88888") }
    var ownerPhone by remember { mutableStateOf("13800138000") }

    var capsulePlain by remember { mutableStateOf("") }
    var capsulePwd by remember { mutableStateOf("") }
    var capsuleHint by remember { mutableStateOf("应急备忘") }

    var nfcNoteText by remember { mutableStateOf("") }

    var selectedSocialPlatform by remember { mutableStateOf(SocialCardPlatform.XIAOHONGSHU_HOME) }
    var socialInput by remember { mutableStateOf("") }
    var socialPreferScheme by remember { mutableStateOf(true) }

    var appPkgInput by remember { mutableStateOf("") }
    var appDisplayNameInput by remember { mutableStateOf("") }
    var appFallbackDownloadUrl by remember { mutableStateOf("") }
    var appOptionalScheme by remember { mutableStateOf("") }
    var showInstalledAppPicker by remember { mutableStateOf(false) }

    var quickMiniPlatform by remember { mutableStateOf(MiniProgramPlatformType.ALIPAY_MINI_APP) }
    var quickMiniAppIdOrScheme by remember { mutableStateOf("") }
    var quickMiniPage by remember { mutableStateOf("") }
    var quickMiniQuery by remember { mutableStateOf("") }

    val presetsByCategory = remember(viewModel.chinaLifestylePresets) {
        viewModel.chinaLifestylePresets.groupBy { it.categoryZh }
    }
    var selectedPresetCat by remember(presetsByCategory) {
        mutableStateOf(presetsByCategory.keys.firstOrNull().orEmpty())
    }

    if (showInstalledAppPicker) {
        InstalledAppPickerDialog(
            onDismiss = { showInstalledAppPicker = false },
            onAppSelected = { picked ->
                appPkgInput = picked.packageName
                appDisplayNameInput = picked.appName
                showInstalledAppPicker = false
                Toast.makeText(context, "已选应用：${picked.appName}", Toast.LENGTH_SHORT).show()
            }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                HeroWorkbenchCard(
                    modifier = Modifier.weight(1f),
                    title = "支付宝碰一下",
                    subtitle = "收款 · 红包 · 小程序",
                    badge = "六合一",
                    icon = Icons.Outlined.Payments,
                    onClick = { onOpenSubTool(SubToolRoute.ALIPAY_BLUE_RING) }
                )
                HeroWorkbenchCard(
                    modifier = Modifier.weight(1f),
                    title = "Wi-Fi 一碰连",
                    subtitle = "扫热点 · 免密即连",
                    badge = "免装即连",
                    icon = Icons.Outlined.Wifi,
                    onClick = { onOpenSubTool(SubToolRoute.WIFI_QUICK_CONNECT) }
                )
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(18.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    SectionHeader(
                        title = "定位与导航贴",
                        subtitle = uiState.latestDeviceLocation?.let { loc ->
                            "${loc.formattedLat}, ${loc.formattedLon}" +
                                (if (loc.resolvedPlaceLabel.isNotBlank()) " · ${loc.resolvedPlaceLabel}" else "")
                        } ?: "获取当前经纬度，一键生成坐标点或路线导航贴",
                        icon = Icons.Outlined.Place,
                        trailing = {
                            ZeroActionChip(
                                label = if (showLocationFineTune) "收起精调" else "手动调坐标",
                                onClick = { showLocationFineTune = !showLocationFineTune }
                            )
                        }
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { requestOrFetchCurrentLocation(NfcToolboxViewModel.CurrentLocationWriteKind.STANDARD_GEO_POINT) },
                            enabled = !uiState.locationFetching,
                            variant = ButtonVariant.Primary,
                            modifier = Modifier.weight(1f)
                        ) {
                            if (uiState.locationFetching) {
                                LoadingIndicator(size = 15.dp, strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Outlined.Place, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.width(5.dp))
                            Text("写入当前坐标")
                        }
                        Button(
                            onClick = { requestOrFetchCurrentLocation(NfcToolboxViewModel.CurrentLocationWriteKind.MAP_NAVIGATION_DEST) },
                            enabled = !uiState.locationFetching,
                            variant = ButtonVariant.Secondary,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Radar, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("设为导航终点")
                        }
                    }

                    if (showLocationFineTune) {
                        HorizontalDivider()
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MapVendor.entries.forEach { v ->
                                ZeroSelectableChip(
                                    label = v.labelZh,
                                    selected = mapVendor == v,
                                    onClick = { mapVendor = v }
                                )
                            }
                            ZeroActionChip(
                                label = "填入定位",
                                onClick = { requestOrFetchCurrentLocation(null) }
                            )
                        }
                        TextField(
                            value = homeName,
                            onValueChange = { homeName = it },
                            label = "地点备注（如：家 / 车位 B2-08）",
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            TextField(
                                value = homeLat,
                                onValueChange = { homeLat = it },
                                label = "纬度",
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            TextField(
                                value = homeLon,
                                onValueChange = { homeLon = it },
                                label = "经度",
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            TextButton(
                                text = "生成坐标贴",
                                onClick = {
                                    val lat = homeLat.toDoubleOrNull() ?: 31.2304
                                    val lon = homeLon.toDoubleOrNull() ?: 121.4737
                                    viewModel.prepareWriteRecords(
                                        listOf(NdefRecordModel.GeoLocation(lat, lon, homeName.ifBlank { "标注位置" }))
                                    )
                                },
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                text = "生成${mapVendor.labelZh}导航",
                                variant = ButtonVariant.Primary,
                                onClick = {
                                    val lat = homeLat.toDoubleOrNull() ?: 31.2304
                                    val lon = homeLon.toDoubleOrNull() ?: 121.4737
                                    viewModel.prepareWriteRecords(
                                        buildList {
                                            add(NdefRecordModel.MapNavigation(homeName.ifBlank { "家" }, lat, lon, mapVendor))
                                            if (mapVendor == MapVendor.AMAP) {
                                                add(NdefRecordModel.AppLaunch("com.autonavi.minimap", includeAar = true))
                                            }
                                        }
                                    )
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(18.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    SectionHeader(
                        title = "常用快捷预设",
                        subtitle = "免装本工具，装有对应 App 一碰即开",
                        icon = Icons.Outlined.FlashOn
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        presetsByCategory.keys.forEach { cat ->
                            ZeroSelectableChip(
                                label = cat,
                                selected = selectedPresetCat == cat,
                                onClick = { selectedPresetCat = cat }
                            )
                        }
                    }
                    val currentList = presetsByCategory[selectedPresetCat].orEmpty()
                    currentList.chunked(2).forEach { pair ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            pair.forEach { preset ->
                                PresetActionTile(
                                    title = preset.titleZh,
                                    subtitle = preset.descriptionZh,
                                    onClick = { viewModel.prepareChinaLifestylePreset(preset) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (pair.size == 1) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "创意标签工坊",
                            style = ZeroTheme.typography.title,
                            fontWeight = FontWeight.Bold,
                            color = colors.content
                        )
                        Text(
                            text = "点选任意工具打开独立制作面板",
                            style = ZeroTheme.typography.caption,
                            color = colors.contentMuted
                        )
                    }
                    ZeroActionChip(
                        label = "免装规则",
                        leadingIcon = Icons.AutoMirrored.Outlined.HelpOutline,
                        onClick = { showScenePrincipleDialog = true }
                    )
                }

                CreativeWorkshopTools.chunked(2).forEach { rowTools ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        rowTools.forEach { spec ->
                            WorkshopGridTileCard(
                                spec = spec,
                                onClick = { activeWorkshopToolId = spec.id },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (rowTools.size == 1) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(horizontal = 18.dp, vertical = 15.dp),
                onClick = { onOpenSubTool(SubToolRoute.AUTOMATION_WORKFLOW) }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.outline.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.Bolt, contentDescription = null, tint = colors.accent, modifier = Modifier.size(20.dp))
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("自动化场景工作流", style = ZeroTheme.typography.label, fontWeight = FontWeight.Bold)
                        Text(
                            text = "刷卡联动静音、手电筒、播报与 Webhook（需装本工具）",
                            style = ZeroTheme.typography.caption,
                            color = colors.contentMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = colors.contentMuted)
                }
            }
        }
    }

    val activeWorkshopSpec = CreativeWorkshopTools.firstOrNull { it.id == activeWorkshopToolId }
    if (activeWorkshopSpec != null) {
        ManagedBottomSheet(
            onDismiss = { activeWorkshopToolId = null },
            title = activeWorkshopSpec.title
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = activeWorkshopSpec.subtitle,
                    style = ZeroTheme.typography.caption,
                    color = colors.contentMuted
                )

                when (activeWorkshopSpec.id) {
                    "SOCIAL_CARD" -> {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SocialCardPlatform.entries.forEach { pf ->
                                ZeroSelectableChip(
                                    label = pf.titleZh.removeSuffix("主页"),
                                    selected = selectedSocialPlatform == pf,
                                    onClick = { selectedSocialPlatform = pf }
                                )
                            }
                        }
                        TextField(
                            value = socialInput,
                            onValueChange = { socialInput = it },
                            label = selectedSocialPlatform.idLabelZh,
                            maxLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )
                        ZeroBoolCheckbox(
                            checked = socialPreferScheme,
                            onCheckedChange = { socialPreferScheme = it },
                            label = "优先转换 App 原生直达链接"
                        )
                        Button(
                            onClick = {
                                viewModel.prepareSocialHomepageBusinessCard(
                                    platform = selectedSocialPlatform,
                                    rawUrlOrIdInput = socialInput,
                                    preferDirectScheme = socialPreferScheme,
                                    includeTargetAppAar = true
                                )
                                close { activeWorkshopToolId = null }
                            },
                            variant = ButtonVariant.Primary,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Outlined.Nfc, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("生成名片并准备贴卡")
                        }
                    }

                    "LAUNCH_APP_PRO" -> {
                        Button(
                            onClick = { showInstalledAppPicker = true },
                            variant = ButtonVariant.Secondary,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Outlined.Apps, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (appDisplayNameInput.isNotBlank()) "已选：$appDisplayNameInput（点击重选）"
                                else "选择本机已安装应用"
                            )
                        }
                        TextField(
                            value = appPkgInput,
                            onValueChange = { appPkgInput = it },
                            label = "应用包名（如 com.tencent.mm）",
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        TextField(
                            value = appFallbackDownloadUrl,
                            onValueChange = { appFallbackDownloadUrl = it },
                            label = "未安装时备用下载链接（选填）",
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        TextField(
                            value = appOptionalScheme,
                            onValueChange = { appOptionalScheme = it },
                            label = "指定页面 Scheme（选填）",
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                val pkg = appPkgInput.trim()
                                if (pkg.isBlank()) {
                                    Toast.makeText(context, "请先选择应用或输入包名", Toast.LENGTH_SHORT).show()
                                } else {
                                    viewModel.prepareWriteRecords(
                                        listOf(
                                            NdefRecordModel.AppLaunch(
                                                packageName = pkg,
                                                customSchemeUri = appOptionalScheme.trim().ifBlank { null },
                                                includeAar = true,
                                                fallbackDownloadUrl = appFallbackDownloadUrl.trim().ifBlank { null },
                                                appDisplayName = appDisplayNameInput
                                            )
                                        )
                                    )
                                    close { activeWorkshopToolId = null }
                                }
                            },
                            variant = ButtonVariant.Primary,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Outlined.Nfc, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("生成应用直达贴")
                        }
                    }

                    "MINI_PROGRAM_QUICK" -> {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MiniProgramPlatformType.entries.forEach { mp ->
                                ZeroSelectableChip(
                                    label = mp.labelZh.substringBefore(" "),
                                    selected = quickMiniPlatform == mp,
                                    onClick = { quickMiniPlatform = mp }
                                )
                            }
                        }
                        TextField(
                            value = quickMiniAppIdOrScheme,
                            onValueChange = { quickMiniAppIdOrScheme = it },
                            label = when (quickMiniPlatform) {
                                MiniProgramPlatformType.ALIPAY_MINI_APP -> "支付宝小程序 16 位 AppId 或链接"
                                MiniProgramPlatformType.WECHAT_MINI_APP -> "微信小程序 Scheme 或短链"
                                MiniProgramPlatformType.CUSTOM_SCHEME_MINI_APP -> "完整小程序 URL Scheme"
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (quickMiniPlatform == MiniProgramPlatformType.ALIPAY_MINI_APP && !quickMiniAppIdOrScheme.startsWith("alipay", true)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                TextField(
                                    value = quickMiniPage,
                                    onValueChange = { quickMiniPage = it },
                                    label = "页面路径（选填）",
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                TextField(
                                    value = quickMiniQuery,
                                    onValueChange = { quickMiniQuery = it },
                                    label = "启动参数（选填）",
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        Button(
                            onClick = {
                                val res = AlipayTouchAndRingEngine.buildMiniProgramTag(
                                    platform = quickMiniPlatform,
                                    appIdOrRawScheme = quickMiniAppIdOrScheme,
                                    pagePath = quickMiniPage,
                                    queryParams = quickMiniQuery
                                )
                                viewModel.applyAlipaySceneBuildResult(res)
                                close { activeWorkshopToolId = null }
                            },
                            variant = ButtonVariant.Primary,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Outlined.Nfc, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("生成小程序标签")
                        }
                    }

                    "NFC_TEXT_NOTE" -> {
                        TextField(
                            value = nfcNoteText,
                            onValueChange = { nfcNoteText = it },
                            label = "输入留言、祝福语或备忘内容",
                            maxLines = 6,
                            modifier = Modifier.fillMaxWidth()
                        )
                        NfcTextMessageCapacityBar(
                            text = nfcNoteText,
                            latestReport = uiState.latestReport
                        )
                        Button(
                            onClick = {
                                if (nfcNoteText.isBlank()) {
                                    Toast.makeText(context, "请输入留言内容", Toast.LENGTH_SHORT).show()
                                } else {
                                    viewModel.prepareWriteRecords(listOf(NdefRecordModel.PlainText(nfcNoteText)))
                                    close { activeWorkshopToolId = null }
                                }
                            },
                            variant = ButtonVariant.Primary,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Outlined.Nfc, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("生成留言贴")
                        }
                    }

                    "MUSIC_SCHEME" -> {
                        TextField(
                            value = shareInput,
                            onValueChange = { shareInput = it },
                            label = "粘贴歌曲、歌单或视频分享链接/口令",
                            maxLines = 3,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            VinylWriteStyle.entries.forEach { st ->
                                val styleLabel = when (st) {
                                    VinylWriteStyle.SCHEME_PLUS_AAR -> "直达+包名"
                                    VinylWriteStyle.SCHEME_ONLY -> "纯直达链接"
                                    VinylWriteStyle.WEB_FALLBACK_URL -> "通用网页链"
                                }
                                ZeroSelectableChip(
                                    label = styleLabel,
                                    selected = vinylStyle == st,
                                    onClick = { vinylStyle = st }
                                )
                            }
                        }
                        uiState.latestParsedScheme?.let { parsed ->
                            CopyableParamRow(
                                label = "已匹配：${parsed.matchedRule.platformName}",
                                value = parsed.generatedSchemeUri
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            TextButton(
                                text = "展开短链",
                                onClick = { viewModel.expandShortUrlAndPrepareScheme(shareInput, includeAar = true) },
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                text = "口令转直达",
                                onClick = {
                                    viewModel.parseAndPrepareAppScheme(shareInput, includeAar = true)
                                    close { activeWorkshopToolId = null }
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Button(
                            onClick = {
                                viewModel.parseAndPrepareMusicVinyl(shareInput, vinylStyle)
                                close { activeWorkshopToolId = null }
                            },
                            variant = ButtonVariant.Primary,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Outlined.Album, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("制作音乐唱片贴")
                        }
                    }

                    "PARKING" -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            TextField(plateNumber, { plateNumber = it }, label = "车牌号", singleLine = true, modifier = Modifier.weight(1f))
                            TextField(ownerPhone, { ownerPhone = it }, label = "联系电话 / 隐私号", singleLine = true, modifier = Modifier.weight(1f))
                        }
                        Button(
                            onClick = {
                                viewModel.prepareParkingMoveCard(
                                    ParkingMoveCardConfig(plateNumber = plateNumber, ownerPhoneOrVirtual = ownerPhone)
                                )
                                close { activeWorkshopToolId = null }
                            },
                            variant = ButtonVariant.Primary,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Outlined.DirectionsCar, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("生成挪车贴与二维码")
                        }
                    }

                    "XIAOMI_HUAWEI" -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ZeroSelectableChip(label = "小米妙享", selected = !isHuaweiMode, onClick = { isHuaweiMode = false })
                            ZeroSelectableChip(label = "鸿蒙一碰连", selected = isHuaweiMode, onClick = { isHuaweiMode = true })
                        }
                        if (!isHuaweiMode) {
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                XiaomiDeviceType.entries.forEach { dt ->
                                    ZeroSelectableChip(
                                        label = dt.labelZh,
                                        selected = xmDeviceType == dt,
                                        onClick = { xmDeviceType = dt }
                                    )
                                }
                            }
                            TextField(xmDeviceName, { xmDeviceName = it }, label = "设备名称", singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                        TextField(xmBtMac, { xmBtMac = it }, label = "蓝牙 MAC 地址 (AA:BB:CC:11:22:33)", singleLine = true, modifier = Modifier.fillMaxWidth())
                        Button(
                            onClick = {
                                if (isHuaweiMode) {
                                    viewModel.prepareHuaweiOneHopWrite(xmBtMac)
                                } else {
                                    viewModel.prepareXiaomiTapWrite(
                                        XiaomiTapConfig(deviceName = xmDeviceName, deviceType = xmDeviceType, bluetoothMac = xmBtMac)
                                    )
                                }
                                close { activeWorkshopToolId = null }
                            },
                            variant = ButtonVariant.Primary,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Outlined.DevicesOther, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isHuaweiMode) "生成鸿蒙一碰连贴" else "生成小米妙享贴")
                        }
                    }

                    "CAPSULE" -> {
                        TextField(capsuleHint, { capsuleHint = it }, label = "公开提示语（不含机密）", singleLine = true, modifier = Modifier.fillMaxWidth())
                        TextField(capsulePlain, { capsulePlain = it }, label = "私密正文", maxLines = 3, modifier = Modifier.fillMaxWidth())
                        TextField(capsulePwd, { capsulePwd = it }, label = "解密口令", singleLine = true, modifier = Modifier.fillMaxWidth())
                        Button(
                            onClick = {
                                viewModel.prepareEncryptedSecretCapsuleWrite(
                                    secretPlainText = capsulePlain,
                                    password = capsulePwd,
                                    publicHintZh = capsuleHint
                                ) { toastMsg ->
                                    Toast.makeText(context, toastMsg, Toast.LENGTH_SHORT).show()
                                }
                                close { activeWorkshopToolId = null }
                            },
                            enabled = !uiState.busy,
                            variant = ButtonVariant.Primary,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Outlined.EnhancedEncryption, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (uiState.busy) "加密封装中..." else "加密并准备写卡")
                        }
                    }
                }
            }
        }
    }

    if (showScenePrincipleDialog) {
        ManagedDialog(
            onDismiss = { showScenePrincipleDialog = false },
            title = "免装触发与本机自动化说明"
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "• 标准协议标签（Wi-Fi、支付宝、定位导航、拨号、应用直达）：任何开启 NFC 的手机解锁一碰即可直接响应，无需安装本工具。",
                    style = ZeroTheme.typography.caption,
                    color = colors.content
                )
                Text(
                    "• 多步自动化工作流（调静音、开手电、语音播报、Webhook）：受 Android 安全沙箱限制，需在安装了本工具的手机上刷卡自动执行。",
                    style = ZeroTheme.typography.caption,
                    color = colors.contentMuted
                )
                TextButton(
                    text = "知道了",
                    variant = ButtonVariant.Primary,
                    onClick = { close { showScenePrincipleDialog = false } },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun HeroWorkbenchCard(
    modifier: Modifier = Modifier,
    title: String,
    subtitle: String,
    badge: String,
    icon: ImageVector,
    onClick: () -> Unit
) {
    val colors = ZeroTheme.colors
    Card(
        modifier = modifier,
        insideMargin = PaddingValues(18.dp),
        onClick = onClick
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.accent.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(Modifier.weight(1f))
                StatusPillBadge(text = badge, active = false)
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = title,
                    style = ZeroTheme.typography.title,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = ZeroTheme.typography.caption,
                    color = colors.contentMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun PresetActionTile(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ZeroTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(colors.outline.copy(alpha = 0.11f))
            .border(1.dp, colors.outline.copy(alpha = 0.20f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = title,
                style = ZeroTheme.typography.label,
                fontWeight = FontWeight.SemiBold,
                color = colors.content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = ZeroTheme.typography.caption,
                color = colors.contentMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun WorkshopGridTileCard(
    spec: CreativeWorkshopToolSpec,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ZeroTheme.colors
    Card(
        modifier = modifier,
        cornerRadius = 18.dp,
        insideMargin = PaddingValues(16.dp),
        onClick = onClick
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.outline.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = spec.icon,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(Modifier.weight(1f))
                Icon(
                    imageVector = Icons.Outlined.ChevronRight,
                    contentDescription = null,
                    tint = colors.contentMuted.copy(alpha = 0.65f),
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = spec.title,
                    style = ZeroTheme.typography.label,
                    fontWeight = FontWeight.Bold,
                    color = colors.content,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = spec.subtitle,
                    style = ZeroTheme.typography.caption,
                    color = colors.contentMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun StandardNdefComposerSubScreen(
    viewModel: NfcToolboxViewModel,
    uiState: ToolboxUiState
) {
    val context = LocalContext.current
    val colors = ZeroTheme.colors
    var recordTypeIdx by remember { mutableIntStateOf(0) }
    val recordTypeNames = listOf(
        "纯文本", "网址", "Wi-Fi", "电子名片",
        "打开应用", "拨号", "发短信", "定位导航", "蓝牙配对"
    )

    var f1 by remember { mutableStateOf("") }
    var f2 by remember { mutableStateOf("") }
    var f3 by remember { mutableStateOf("") }
    var f4 by remember { mutableStateOf("") }
    var showComposerAppPicker by remember { mutableStateOf(false) }
    var locationUseGeoStandard by remember { mutableStateOf(true) }
    var draftRecords by remember { mutableStateOf(uiState.pendingWriteRecords) }
    var templateSaveName by remember { mutableStateOf("") }
    var composerAutoWriteOnFetch by remember { mutableStateOf(false) }

    if (showComposerAppPicker) {
        InstalledAppPickerDialog(
            onDismiss = { showComposerAppPicker = false },
            onAppSelected = { picked ->
                f1 = picked.packageName
                f4 = picked.appName
                showComposerAppPicker = false
                Toast.makeText(context, "已填入应用：${picked.appName}", Toast.LENGTH_SHORT).show()
            }
        )
    }

    val composerLocPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants.values.any { it }) {
            viewModel.fetchCurrentDeviceLocation(
                context = context,
                autoPrepareTagMode = if (composerAutoWriteOnFetch) {
                    if (locationUseGeoStandard) NfcToolboxViewModel.CurrentLocationWriteKind.STANDARD_GEO_POINT
                    else NfcToolboxViewModel.CurrentLocationWriteKind.MAP_NAVIGATION_DEST
                } else null,
                customPlaceLabel = f1
            ) { snap ->
                f2 = snap.formattedLat
                f3 = snap.formattedLon
                if (f1.isBlank()) f1 = snap.resolvedPlaceLabel.ifBlank { "当前位置" }
            }
        } else {
            Toast.makeText(context, "请先开启位置权限后再一键获取当前坐标", Toast.LENGTH_SHORT).show()
        }
    }

    val triggerComposerLocation: (Boolean) -> Unit = { directWrite ->
        composerAutoWriteOnFetch = directWrite
        if (DeviceLocationFetcher.hasLocationPermission(context)) {
            viewModel.fetchCurrentDeviceLocation(
                context = context,
                autoPrepareTagMode = if (directWrite) {
                    if (locationUseGeoStandard) NfcToolboxViewModel.CurrentLocationWriteKind.STANDARD_GEO_POINT
                    else NfcToolboxViewModel.CurrentLocationWriteKind.MAP_NAVIGATION_DEST
                } else null,
                customPlaceLabel = f1
            ) { snap ->
                f2 = snap.formattedLat
                f3 = snap.formattedLon
                if (f1.isBlank()) f1 = snap.resolvedPlaceLabel.ifBlank { "当前位置" }
            }
        } else {
            composerLocPermLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(18.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeader(
                        title = "多记录自由编排",
                        subtitle = "单卡叠加多条记录，实时计算芯片剩余容量",
                        icon = Icons.Outlined.PostAdd
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        recordTypeNames.forEachIndexed { idx, name ->
                            ZeroSelectableChip(
                                label = name,
                                selected = recordTypeIdx == idx,
                                onClick = {
                                    recordTypeIdx = idx
                                    f1 = ""; f2 = ""; f3 = ""; f4 = ""
                                }
                            )
                        }
                    }

                    when (recordTypeIdx) {
                        0 -> {
                            TextField(f1, { f1 = it }, label = "文本 / NFC 留言内容 (UTF-8)", maxLines = 5, modifier = Modifier.fillMaxWidth())
                            NfcTextMessageCapacityBar(text = f1, latestReport = uiState.latestReport)
                        }
                        1 -> {
                            TextField(f1, { f1 = it }, label = "完整 URL (如 https://...)", singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                        2 -> {
                            TextField(f1, { f1 = it }, label = "Wi-Fi 名称 (SSID)", singleLine = true, modifier = Modifier.fillMaxWidth())
                            TextField(f2, { f2 = it }, label = "Wi-Fi 密码 (WPA2/AES)", singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                        3 -> {
                            TextField(f1, { f1 = it }, label = "姓名", singleLine = true, modifier = Modifier.fillMaxWidth())
                            TextField(f2, { f2 = it }, label = "手机号", singleLine = true, modifier = Modifier.fillMaxWidth())
                            TextField(f3, { f3 = it }, label = "公司/组织 (选填)", singleLine = true, modifier = Modifier.fillMaxWidth())
                            TextField(f4, { f4 = it }, label = "职位/邮箱 (选填)", singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                        4 -> {
                            Button(
                                onClick = { showComposerAppPicker = true },
                                variant = ButtonVariant.Secondary,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Outlined.Apps, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (f4.isNotBlank()) "已选应用：$f4（点击重选本机应用）" else "浏览并选择本机已安装应用（显示图标）")
                            }
                            TextField(f1, { f1 = it }, label = "Android 应用包名 (如 com.tencent.tmgp.sgame)", singleLine = true, modifier = Modifier.fillMaxWidth())
                            TextField(f3, { f3 = it }, label = "未安装时跳转的补充下载链接 (选填，如 https://...)", singleLine = true, modifier = Modifier.fillMaxWidth())
                            TextField(f2, { f2 = it }, label = "自定义 DeepLink Scheme (选填)", singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                        5 -> {
                            TextField(f1, { f1 = it }, label = "电话号码", singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                        6 -> {
                            TextField(f1, { f1 = it }, label = "收信人手机号", singleLine = true, modifier = Modifier.fillMaxWidth())
                            TextField(f2, { f2 = it }, label = "短信预设正文", modifier = Modifier.fillMaxWidth())
                        }
                        7 -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ZeroSelectableChip(
                                    label = "标准 geo: 坐标点",
                                    selected = locationUseGeoStandard,
                                    onClick = { locationUseGeoStandard = true }
                                )
                                ZeroSelectableChip(
                                    label = "高德地图路线导航",
                                    selected = !locationUseGeoStandard,
                                    onClick = { locationUseGeoStandard = false }
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { triggerComposerLocation(false) },
                                    enabled = !uiState.locationFetching,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    if (uiState.locationFetching) {
                                        LoadingIndicator(size = 15.dp, strokeWidth = 2.dp)
                                    } else {
                                        Icon(Icons.Outlined.Place, contentDescription = null, modifier = Modifier.size(16.dp))
                                    }
                                    Spacer(Modifier.width(4.dp))
                                    Text("一键填入当前定位")
                                }
                                Button(
                                    onClick = { triggerComposerLocation(true) },
                                    enabled = !uiState.locationFetching,
                                    variant = ButtonVariant.Primary,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Outlined.Nfc, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("定位并直接写卡")
                                }
                            }
                            TextField(f1, { f1 = it }, label = "位置备注 / 目的地名称 (如 上海虹桥站)", singleLine = true, modifier = Modifier.fillMaxWidth())
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextField(f2, { f2 = it }, label = "纬度 (如 31.194)", singleLine = true, modifier = Modifier.weight(1f))
                                TextField(f3, { f3 = it }, label = "经度 (如 121.320)", singleLine = true, modifier = Modifier.weight(1f))
                            }
                        }
                        8 -> {
                            TextField(f1, { f1 = it }, label = "蓝牙 MAC 地址 (AA:BB:CC:11:22:33)", singleLine = true, modifier = Modifier.fillMaxWidth())
                            TextField(f2, { f2 = it }, label = "蓝牙设备名称", singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                val built: NdefRecordModel? = when (recordTypeIdx) {
                                    0 -> f1.takeIf { it.isNotBlank() }?.let { NdefRecordModel.PlainText(it) }
                                    1 -> f1.takeIf { it.isNotBlank() }?.let { NdefRecordModel.Url(it.trim()) }
                                    2 -> f1.takeIf { it.isNotBlank() }?.let { NdefRecordModel.WifiNetwork(it.trim(), f2) }
                                    3 -> f1.takeIf { it.isNotBlank() }?.let {
                                        NdefRecordModel.ContactVCard(fullName = it, phone = f2, organization = f3, title = f4, isBusinessCard = true)
                                    }
                                    4 -> f1.takeIf { it.isNotBlank() }?.let {
                                        NdefRecordModel.AppLaunch(
                                            packageName = it.trim(),
                                            customSchemeUri = f2.trim().ifBlank { null },
                                            includeAar = true,
                                            fallbackDownloadUrl = f3.trim().ifBlank { null },
                                            appDisplayName = f4
                                        )
                                    }
                                    5 -> f1.takeIf { it.isNotBlank() }?.let { NdefRecordModel.PhoneCall(it.trim()) }
                                    6 -> f1.takeIf { it.isNotBlank() }?.let { NdefRecordModel.Sms(it.trim(), f2) }
                                    7 -> {
                                        val lat = f2.toDoubleOrNull() ?: 31.2304
                                        val lon = f3.toDoubleOrNull() ?: 121.4737
                                        if (locationUseGeoStandard) {
                                            NdefRecordModel.GeoLocation(lat, lon, f1.trim())
                                        } else {
                                            NdefRecordModel.MapNavigation(f1.ifBlank { "导航目的地" }, lat, lon, MapVendor.AMAP)
                                        }
                                    }
                                    8 -> f1.takeIf { it.isNotBlank() }?.let { NdefRecordModel.BluetoothPairing(it.trim(), f2.trim()) }
                                    else -> null
                                }
                                if (built != null) {
                                    draftRecords = draftRecords + built
                                    viewModel.prepareWriteRecords(draftRecords)
                                }
                            },
                            variant = ButtonVariant.Primary,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("追加至待写队列")
                        }
                        if (draftRecords.isNotEmpty()) {
                            TextButton(
                                text = "清空",
                                onClick = {
                                    draftRecords = emptyList()
                                    viewModel.prepareWriteRecords(emptyList(), alsoGenerateQrBackup = false)
                                }
                            )
                        }
                    }
                }
            }
        }

        if (draftRecords.isNotEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SectionHeader(title = "当前组合记录顺序 (${draftRecords.size} 条)", icon = Icons.Outlined.FormatListNumbered)
                        draftRecords.forEachIndexed { idx, rec ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "#${idx + 1} [${rec.categoryTitleZh}] ${rec.summaryZh}",
                                    style = ZeroTheme.typography.caption,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                IconButton(
                                    onClick = {
                                        draftRecords = draftRecords.filterIndexed { i, _ -> i != idx }
                                        viewModel.prepareWriteRecords(draftRecords)
                                    },
                                    minHeight = 28.dp,
                                    minWidth = 28.dp
                                ) {
                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "移除", modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            TextField(
                                value = templateSaveName,
                                onValueChange = { templateSaveName = it },
                                label = "存为常用模板名",
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                text = "保存模板",
                                onClick = {
                                    if (templateSaveName.isNotBlank()) {
                                        viewModel.saveWriteTemplate(templateSaveName.trim(), "自定义组合", draftRecords, pinned = true)
                                        templateSaveName = ""
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }

        uiState.pendingWriteBudget?.let { budget ->
            if (budget.recordCount > 0) {
                item { ChipCapacityBudgetCard(budget) }
            }
        }

        val firstRecord = uiState.pendingWriteRecords.firstOrNull()
        if (firstRecord != null) {
            item {
                QrPreviewCard(
                    payloadContent = QrBarcodeGenerator.ndefModelToQrPayload(firstRecord),
                    titleZh = "配套扫码备份二维码预览",
                    showBarcodeAlso = false
                )
            }
        }
    }
}

@Composable
private fun TagMaintenanceAndBatchSubScreen(
    viewModel: NfcToolboxViewModel,
    uiState: ToolboxUiState,
    templates: List<cn.nfctoolbox.data.WriteTemplateEntity>,
    batchState: cn.nfctoolbox.domain.BatchWriteSessionState
) {
    val colors = ZeroTheme.colors
    var mirrorUrl by remember { mutableStateOf(uiState.pendingAsciiMirrorReq.baseUrlWithQueryKey) }
    var ntagPwd4Hex by remember { mutableStateOf("") }
    var ntagPack2Hex by remember { mutableStateOf("0000") }
    var batchTargetCount by remember { mutableStateOf("10") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(18.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeader(
                        title = "批量连续写卡",
                        subtitle = batchState.lastMessageZh,
                        icon = Icons.Outlined.DynamicFeed
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextField(
                            value = batchTargetCount,
                            onValueChange = { batchTargetCount = it },
                            label = "目标张数 (0=不限)",
                            singleLine = true,
                            modifier = Modifier.width(150.dp)
                        )
                        if (!batchState.active) {
                            TextButton(
                                text = "启动批量写卡",
                                variant = ButtonVariant.Primary,
                                onClick = {
                                    val cnt = batchTargetCount.toIntOrNull() ?: 0
                                    viewModel.startBatchWrite(uiState.pendingWriteRecords, cnt, skipDuplicateUid = true)
                                },
                                enabled = uiState.pendingWriteRecords.isNotEmpty(),
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                            TextButton(
                                text = "停止 (${batchState.successCount}成/${batchState.failureCount}败)",
                                onClick = { viewModel.stopBatchWrite() },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(18.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeader(
                        title = "芯片维护与保护",
                        subtitle = "NTAG21x 与通用 NDEF 标签操作",
                        icon = Icons.Outlined.Build
                    )
                    SwitchPreference(
                        title = "写卡后自动回读校验",
                        checked = uiState.verifyAfterWrite,
                        onCheckedChange = { viewModel.setVerifyAfterWrite(it) },
                        insideMargin = PaddingValues(vertical = 4.dp)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            text = "初始化",
                            onClick = { viewModel.switchMode(ActiveTagMode.FORMAT_BLANK_NDEF) },
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            text = "清空数据",
                            onClick = { viewModel.switchMode(ActiveTagMode.ERASE_TAG_DATA) },
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            text = "锁只读",
                            onClick = { viewModel.switchMode(ActiveTagMode.LOCK_READ_ONLY) },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    HorizontalDivider()
                    Text("NTAG 动态防伪镜像", style = ZeroTheme.typography.label, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextField(
                            value = mirrorUrl,
                            onValueChange = { mirrorUrl = it },
                            label = "基底验证 URL",
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            text = "烧录镜像",
                            onClick = { viewModel.prepareAsciiMirrorUrlWrite(mirrorUrl) }
                        )
                    }

                    HorizontalDivider()
                    Text("NTAG 4 字节密码保护", style = ZeroTheme.typography.label, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TextField(
                            value = ntagPwd4Hex,
                            onValueChange = { ntagPwd4Hex = it },
                            label = "密码 (8位Hex)",
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        TextField(
                            value = ntagPack2Hex,
                            onValueChange = { ntagPack2Hex = it },
                            label = "PACK(4位)",
                            singleLine = true,
                            modifier = Modifier.width(120.dp)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TextButton(
                            text = "设置密码",
                            variant = ButtonVariant.Primary,
                            onClick = {
                                viewModel.configurePendingNtagPassword(
                                    PendingNtagPasswordRequest(password4Hex = ntagPwd4Hex, pack2Hex = ntagPack2Hex),
                                    clearPasswordMode = false
                                )
                            },
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            text = "解除密码",
                            onClick = {
                                viewModel.configurePendingNtagPassword(
                                    PendingNtagPasswordRequest(password4Hex = ntagPwd4Hex, pack2Hex = ntagPack2Hex),
                                    clearPasswordMode = true
                                )
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        item {
            SectionHeader(title = "保存的模板 (${templates.size})", icon = Icons.Outlined.Bookmarks)
        }
        items(templates, key = { it.id }) { tpl ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(tpl.name, style = ZeroTheme.typography.label, fontWeight = FontWeight.SemiBold)
                        Text(tpl.categoryZh, style = ZeroTheme.typography.caption, color = colors.contentMuted)
                    }
                    TextButton(
                        text = "装载",
                        minHeight = 32.dp,
                        onClick = { viewModel.applyTemplateToWriteQueue(tpl) }
                    )
                    IconButton(onClick = { viewModel.deleteWriteTemplate(tpl.id) }) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "删除")
                    }
                }
            }
        }
    }
}
