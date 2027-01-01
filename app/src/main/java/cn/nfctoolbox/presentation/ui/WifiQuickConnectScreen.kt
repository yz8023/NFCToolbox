package cn.nfctoolbox.presentation.ui

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import cn.nfctoolbox.model.WifiAuthType
import cn.nfctoolbox.presentation.NfcToolboxViewModel
import cn.nfctoolbox.presentation.ToolboxUiState
import cn.nfctoolbox.root.NearbyWifiItem
import cn.nfctoolbox.root.SavedWifiCredential
import com.zeroui.kit.components.AccentBanner
import com.zeroui.kit.components.Button
import com.zeroui.kit.components.ButtonVariant
import com.zeroui.kit.components.Card
import com.zeroui.kit.components.DialogButtons
import com.zeroui.kit.components.EmptyState
import com.zeroui.kit.components.Icon
import com.zeroui.kit.components.IconButton
import com.zeroui.kit.components.LoadingIndicator
import com.zeroui.kit.components.ManagedDialog
import com.zeroui.kit.components.SegmentedTabs
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.TextButton
import com.zeroui.kit.components.TextField
import com.zeroui.kit.theme.ZeroTheme

@Composable
fun WifiQuickConnectScreen(
    viewModel: NfcToolboxViewModel,
    uiState: ToolboxUiState
) {
    val context = LocalContext.current
    val colors = ZeroTheme.colors
    var selectedTab by remember { mutableIntStateOf(0) }
    var searchFilter by remember { mutableStateOf("") }

    var passwordDialogTarget by remember { mutableStateOf<Triple<String, String, Boolean>?>(null) }
    var showManualAddDialog by remember { mutableStateOf(false) }
    var revealPasswords by remember { mutableStateOf(false) }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshLocalAndNearbyWifi(context)
    }

    LaunchedEffect(Unit) {
        val hasLoc = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasLoc) {
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        } else {
            viewModel.refreshLocalAndNearbyWifi(context)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Outlined.Wifi,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "标准 WPS 一碰连 Wi-Fi（免装 App 贴卡即连）",
                            style = ZeroTheme.typography.label,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = uiState.wifiScanStatusZh,
                            style = ZeroTheme.typography.caption,
                            color = colors.contentMuted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Button(
                        onClick = { viewModel.refreshLocalAndNearbyWifi(context) },
                        enabled = !uiState.wifiScanning,
                        minHeight = 32.dp,
                        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        if (uiState.wifiScanning) {
                            LoadingIndicator(size = 14.dp, strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(4.dp))
                        Text("刷新", fontSize = 12.sp)
                    }
                }

                SegmentedTabs(
                    labels = listOf(
                        "周围可用 Wi-Fi (${uiState.nearbyWifiNetworks.size})",
                        "本机已存密码 (${uiState.savedWifiCredentials.size})"
                    ),
                    selectedIndex = selectedTab,
                    onSelected = { selectedTab = it },
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TextField(
                        value = searchFilter,
                        onValueChange = { searchFilter = it },
                        label = "搜索 Wi-Fi 名称 (SSID)...",
                        useLabelAsPlaceholder = true,
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(17.dp)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { revealPasswords = !revealPasswords }) {
                        Icon(
                            if (revealPasswords) Icons.Outlined.LockOpen else Icons.Outlined.Lock,
                            contentDescription = "显示或隐藏密码"
                        )
                    }
                    IconButton(
                        onClick = { showManualAddDialog = true },
                        backgroundColor = colors.accentContainer
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = "手动输入隐藏Wi-Fi", tint = colors.onAccentContainer)
                    }
                }
            }
        }

        if (selectedTab == 0) {
            val filteredNearby = remember(uiState.nearbyWifiNetworks, searchFilter) {
                if (searchFilter.isBlank()) uiState.nearbyWifiNetworks
                else uiState.nearbyWifiNetworks.filter { it.ssid.contains(searchFilter, ignoreCase = true) }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    AccentBanner(
                        text = "操作提示：已存密码/已连接的 Wi-Fi 单击即可一键写卡，长按可重写修改密码；未存密码的 Wi-Fi 单击即可输入并保存密码。",
                        compact = true
                    )
                }

                if (filteredNearby.isEmpty()) {
                    item {
                        EmptyState(
                            title = "暂未发现周围 Wi-Fi 热点",
                            message = "请确认系统 Wi-Fi 开关与定位权限已开启，或点击右上角「+」直接手动输入热点。"
                        )
                    }
                } else {
                    items(filteredNearby, key = { it.ssid }) { item ->
                        NearbyWifiCardItem(
                            item = item,
                            revealPassword = revealPasswords,
                            onShortClick = {
                                if (item.hasKnownPassword) {
                                    viewModel.saveAndPrepareWifiTagWrite(
                                        context = context,
                                        ssid = item.ssid,
                                        password = item.savedPassword.orEmpty(),
                                        authType = item.authType,
                                        persistToUserCache = false
                                    )
                                } else {
                                    passwordDialogTarget = Triple(item.ssid, "", false)
                                }
                            },
                            onLongClick = {
                                passwordDialogTarget = Triple(
                                    item.ssid,
                                    item.savedPassword.orEmpty(),
                                    item.hasKnownPassword || item.isConnected
                                )
                            }
                        )
                    }
                }
            }
        } else {
            val filteredSaved = remember(uiState.savedWifiCredentials, searchFilter) {
                if (searchFilter.isBlank()) uiState.savedWifiCredentials
                else uiState.savedWifiCredentials.filter { it.ssid.contains(searchFilter, ignoreCase = true) }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (filteredSaved.isEmpty()) {
                    item {
                        EmptyState(
                            title = "暂未读取到本机已保存密码",
                            message = "授予 Root 权限后可自动提取系统 WifiConfigStore.xml 内的全部历史 Wi-Fi 密码；无 Root 机型在左侧点击周围热点输入一次密码后也会永久保存在此处。"
                        )
                    }
                } else {
                    items(filteredSaved, key = { it.ssid }) { cred ->
                        SavedWifiCredentialCardItem(
                            cred = cred,
                            revealPassword = revealPasswords,
                            onOneTapUse = {
                                viewModel.saveAndPrepareWifiTagWrite(
                                    context = context,
                                    ssid = cred.ssid,
                                    password = cred.password,
                                    authType = cred.authType,
                                    isHidden = cred.isHidden,
                                    persistToUserCache = false
                                )
                            },
                            onEditPassword = {
                                passwordDialogTarget = Triple(cred.ssid, cred.password, true)
                            },
                            onCopyPassword = {
                                copyTextToClipboard(context, "${cred.ssid} 密码", cred.password)
                            }
                        )
                    }
                }
            }
        }
    }

    passwordDialogTarget?.let { (targetSsid, initialPwd, isRewrite) ->
        var pwdInput by remember(targetSsid, initialPwd) { mutableStateOf(initialPwd) }
        var isOpenNet by remember(targetSsid, initialPwd) { mutableStateOf(false) }

        ManagedDialog(
            onDismiss = { passwordDialogTarget = null },
            title = if (isRewrite) "重写「$targetSsid」的密码" else "录入「$targetSsid」的密码"
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isRewrite) "修改后将覆盖该热点保存的密码，并立即生成待写入 NFC 标签配置。"
                    else "保存后该 Wi-Fi 将标记为已记录密码，并立即进入贴卡即写状态。",
                    style = ZeroTheme.typography.caption,
                    color = colors.contentMuted
                )
                TextField(
                    value = pwdInput,
                    onValueChange = { pwdInput = it },
                    enabled = !isOpenNet,
                    label = "Wi-Fi 密码 (WPA2/WPA3)",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ZeroBoolCheckbox(checked = isOpenNet, onCheckedChange = { isOpenNet = it })
                    Text("此热点为免密开放网络 (OPEN)", style = ZeroTheme.typography.caption)
                }
                DialogButtons(
                    confirmText = "保存并准备贴卡写入",
                    cancelText = "取消",
                    onConfirm = {
                        val finalPwd = if (isOpenNet) "" else pwdInput
                        if (!isOpenNet && finalPwd.isBlank()) {
                            Toast.makeText(context, "请输入密码或勾选免密开放网络", Toast.LENGTH_SHORT).show()
                        } else {
                            close {
                                viewModel.saveAndPrepareWifiTagWrite(
                                    context = context,
                                    ssid = targetSsid,
                                    password = finalPwd,
                                    authType = if (isOpenNet) WifiAuthType.OPEN else WifiAuthType.WPA2_PSK,
                                    persistToUserCache = true
                                )
                                passwordDialogTarget = null
                            }
                        }
                    },
                    onCancel = { close { passwordDialogTarget = null } }
                )
            }
        }
    }

    if (showManualAddDialog) {
        var manualSsid by remember { mutableStateOf("") }
        var manualPwd by remember { mutableStateOf("") }
        var manualHidden by remember { mutableStateOf(false) }
        ManagedDialog(
            onDismiss = { showManualAddDialog = false },
            title = "手动添加 Wi-Fi 热点"
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TextField(
                    value = manualSsid,
                    onValueChange = { manualSsid = it },
                    label = "Wi-Fi 名称 (SSID)",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                TextField(
                    value = manualPwd,
                    onValueChange = { manualPwd = it },
                    label = "Wi-Fi 密码（留空视为开放网络）",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ZeroBoolCheckbox(checked = manualHidden, onCheckedChange = { manualHidden = it })
                    Text("隐藏 SSID 网络", style = ZeroTheme.typography.caption)
                }
                DialogButtons(
                    confirmText = "保存并写卡",
                    cancelText = "取消",
                    onConfirm = {
                        if (manualSsid.isNotBlank()) {
                            close {
                                viewModel.saveAndPrepareWifiTagWrite(
                                    context = context,
                                    ssid = manualSsid,
                                    password = manualPwd,
                                    authType = if (manualPwd.isBlank()) WifiAuthType.OPEN else WifiAuthType.WPA2_PSK,
                                    isHidden = manualHidden,
                                    persistToUserCache = true
                                )
                                showManualAddDialog = false
                            }
                        }
                    },
                    onCancel = { close { showManualAddDialog = false } }
                )
            }
        }
    }
}

@Composable
private fun NearbyWifiCardItem(
    item: NearbyWifiItem,
    revealPassword: Boolean,
    onShortClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val colors = ZeroTheme.colors
    Card(
        modifier = Modifier.fillMaxWidth(),
        onClick = onShortClick,
        onLongPress = onLongClick,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = when {
                    item.isConnected -> Icons.Outlined.CheckCircle
                    item.hasKnownPassword -> Icons.Outlined.Wifi
                    else -> Icons.Outlined.Lock
                },
                contentDescription = null,
                tint = if (item.isConnected || item.hasKnownPassword) colors.accent else colors.contentMuted,
                modifier = Modifier.size(24.dp)
            )

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = item.ssid,
                        style = ZeroTheme.typography.label,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (item.isConnected) {
                        StatusPillBadge(text = "当前已连", active = true)
                    }
                    if (item.hasKnownPassword) {
                        StatusPillBadge(
                            text = if (item.authType == WifiAuthType.OPEN) "免密开放" else "已存密码",
                            active = true
                        )
                    }
                }

                val pwdHint = when {
                    item.authType == WifiAuthType.OPEN -> "开放网络 · 点击直接写入"
                    !item.savedPassword.isNullOrEmpty() -> {
                        val shown = if (revealPassword) item.savedPassword else "•".repeat(item.savedPassword.length.coerceIn(6, 12))
                        "密码: $shown · 单击写卡 / 长按重写密码"
                    }
                    item.isConnected -> "当前已连接但未提取到密码 · 单击或长按录入密码"
                    else -> "未记录密码 (${item.rssiDbm}dBm · ${item.frequencyBandZh}) · 单击录入密码"
                }
                Text(
                    text = pwdHint,
                    style = ZeroTheme.typography.caption,
                    color = colors.contentMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            TextButton(
                text = if (item.hasKnownPassword) "一键写卡" else "设密写卡",
                onClick = onShortClick,
                variant = if (item.hasKnownPassword) ButtonVariant.Primary else ButtonVariant.Secondary,
                minHeight = 32.dp,
                insideMargin = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                textStyle = ZeroTheme.typography.caption
            )
        }
    }
}

@Composable
private fun SavedWifiCredentialCardItem(
    cred: SavedWifiCredential,
    revealPassword: Boolean,
    onOneTapUse: () -> Unit,
    onEditPassword: () -> Unit,
    onCopyPassword: () -> Unit
) {
    val colors = ZeroTheme.colors
    Card(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Key,
                contentDescription = null,
                tint = colors.accent,
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = cred.ssid,
                        style = ZeroTheme.typography.label,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    StatusPillBadge(text = cred.sourceZh.take(8), active = true)
                }
                val displayPwd = when {
                    cred.password.isEmpty() -> "(免密开放网络)"
                    revealPassword -> cred.password
                    else -> "•".repeat(cred.password.length.coerceIn(6, 12))
                }
                Text(
                    text = "密码: $displayPwd  ·  ${cred.authType.name}",
                    style = ZeroTheme.typography.caption.copy(fontFamily = MonoFontFamily),
                    color = colors.contentMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (cred.password.isNotEmpty()) {
                IconButton(onClick = onCopyPassword, minHeight = 30.dp, minWidth = 30.dp) {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = "复制密码", modifier = Modifier.size(16.dp))
                }
            }
            IconButton(onClick = onEditPassword, minHeight = 30.dp, minWidth = 30.dp) {
                Icon(Icons.Outlined.Edit, contentDescription = "修改密码", modifier = Modifier.size(16.dp))
            }
            TextButton(
                text = "一键使用",
                onClick = onOneTapUse,
                variant = ButtonVariant.Primary,
                minHeight = 32.dp,
                insideMargin = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                textStyle = ZeroTheme.typography.caption
            )
        }
    }
}
