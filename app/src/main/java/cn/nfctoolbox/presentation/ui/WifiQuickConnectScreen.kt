package cn.nfctoolbox.presentation.ui

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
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
import cn.nfctoolbox.presentation.ActiveTagMode
import cn.nfctoolbox.presentation.NfcToolboxViewModel
import cn.nfctoolbox.presentation.ToolboxUiState
import cn.nfctoolbox.root.NearbyWifiItem
import cn.nfctoolbox.root.SavedWifiCredential
import com.zeroui.kit.components.Card as ZeroCard
import com.zeroui.kit.components.SegmentedTabs

/**
 * Root & 周围热点双栏 Wi-Fi 一碰连工作台：
 * - 左侧标签页：「周围可用 Wi-Fi」
 *   • 自动标记当前已连接、本机已记录密码的热点（单击即可一键生成待写卡数据）
 *   • 长按已连接/已保存密码的热点 -> 弹出修改密码弹窗并持久化更新
 *   • 单击未连接且未记录密码的热点 -> 弹出输入密码弹窗，自动记录密码并直接生成待写 NFC 载荷
 * - 右侧标签页：「本机已存密码」
 *   • 采用 2 次通用 Root 探测器 + 2 次 WifiConfigStore.xml 兜底脚本提取本机历史保存过的 Wi-Fi 密码
 *   • 支持一键「使用写入」或修改密码
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WifiQuickConnectScreen(
    viewModel: NfcToolboxViewModel,
    uiState: ToolboxUiState
) {
    val context = LocalContext.current
    var selectedTab by remember { mutableIntStateOf(0) } // 0=周围可用Wi-Fi(左), 1=本机已存密码(右)
    var searchFilter by remember { mutableStateOf("") }

    // 密码录入 / 重写弹窗状态：(ssid, existingPassword, isRewrite)
    var passwordDialogTarget by remember { mutableStateOf<Triple<String, String, Boolean>?>(null) }
    var showManualAddDialog by remember { mutableStateOf(false) }
    var revealPasswords by remember { mutableStateOf(false) }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshLocalAndNearbyWifi(context)
    }

    // 首次打开时自动触发一次扫描与 Root 提取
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
        // 顶部说明与刷新控制卡
        ZeroCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Outlined.Wifi,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "标准 WPS 一碰连 Wi-Fi（免装 App 贴卡即连）",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = uiState.wifiScanStatusZh,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    FilledTonalButton(
                        onClick = { viewModel.refreshLocalAndNearbyWifi(context) },
                        enabled = !uiState.wifiScanning,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        if (uiState.wifiScanning) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(4.dp))
                        Text("刷新", fontSize = 12.sp)
                    }
                }

                // 左右双栏切换器（左：周围可用 Wi-Fi | 右：本机已存密码）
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
                    OutlinedTextField(
                        value = searchFilter,
                        onValueChange = { searchFilter = it },
                        placeholder = { Text("搜索 Wi-Fi 名称 (SSID)...", fontSize = 12.sp) },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(17.dp)) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { revealPasswords = !revealPasswords }) {
                        Icon(
                            if (revealPasswords) Icons.Outlined.LockOpen else Icons.Outlined.Lock,
                            contentDescription = "显示或隐藏密码"
                        )
                    }
                    FilledTonalIconButton(onClick = { showManualAddDialog = true }) {
                        Icon(Icons.Outlined.Add, contentDescription = "手动输入隐藏Wi-Fi")
                    }
                }
            }
        }

        if (selectedTab == 0) {
            // 左侧栏：当前范围内可用 Wi-Fi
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
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "操作提示：已存密码/已连接的 Wi-Fi 单击即可一键写卡，长按可重写修改密码；未存密码的 Wi-Fi 单击即可输入并保存密码。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }

                if (filteredNearby.isEmpty()) {
                    item {
                        ZeroCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Outlined.Radar, contentDescription = null, modifier = Modifier.size(36.dp), tint = MaterialTheme.colorScheme.primary)
                                Text("暂未发现周围 Wi-Fi 热点", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(
                                    "请确认系统 Wi-Fi 开关与定位权限已开启，或点击右上角「+」直接手动输入热点。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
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
            // 右侧栏：本机已保存的 Wi-Fi 密码列表（Root 双通道提取 + App 本地记录）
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
                        ZeroCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Outlined.Key, contentDescription = null, modifier = Modifier.size(36.dp), tint = MaterialTheme.colorScheme.primary)
                                Text("暂未读取到本机已保存密码", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(
                                    "授予 Root 权限后可自动提取系统 WifiConfigStore.xml 内的全部历史 Wi-Fi 密码；无 Root 机型在左侧点击周围热点输入一次密码后也会永久保存在此处。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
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

    // 输入密码 / 长按重写密码弹窗
    passwordDialogTarget?.let { (targetSsid, initialPwd, isRewrite) ->
        var pwdInput by remember(targetSsid, initialPwd) { mutableStateOf(initialPwd) }
        var isOpenNet by remember(targetSsid, initialPwd) { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { passwordDialogTarget = null },
            title = {
                Text(if (isRewrite) "重写「$targetSsid」的密码" else "录入「$targetSsid」的密码")
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (isRewrite) "修改后将覆盖该热点保存的密码，并立即生成待写入 NFC 标签配置。"
                        else "保存后该 Wi-Fi 将标记为已记录密码，并立即进入贴卡即写状态。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = pwdInput,
                        onValueChange = { pwdInput = it },
                        enabled = !isOpenNet,
                        label = { Text("Wi-Fi 密码 (WPA2/WPA3)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = isOpenNet, onCheckedChange = { isOpenNet = it })
                        Text("此热点为免密开放网络 (OPEN)", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val finalPwd = if (isOpenNet) "" else pwdInput
                    if (!isOpenNet && finalPwd.isBlank()) {
                        Toast.makeText(context, "请输入密码或勾选免密开放网络", Toast.LENGTH_SHORT).show()
                    } else {
                        viewModel.saveAndPrepareWifiTagWrite(
                            context = context,
                            ssid = targetSsid,
                            password = finalPwd,
                            authType = if (isOpenNet) WifiAuthType.OPEN else WifiAuthType.WPA2_PSK,
                            persistToUserCache = true
                        )
                        passwordDialogTarget = null
                    }
                }) {
                    Text("保存并准备贴卡写入")
                }
            },
            dismissButton = {
                TextButton(onClick = { passwordDialogTarget = null }) { Text("取消") }
            }
        )
    }

    // 手动输入隐藏 Wi-Fi 弹窗
    if (showManualAddDialog) {
        var manualSsid by remember { mutableStateOf("") }
        var manualPwd by remember { mutableStateOf("") }
        var manualHidden by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showManualAddDialog = false },
            title = { Text("手动添加 Wi-Fi 热点") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = manualSsid,
                        onValueChange = { manualSsid = it },
                        label = { Text("Wi-Fi 名称 (SSID)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = manualPwd,
                        onValueChange = { manualPwd = it },
                        label = { Text("Wi-Fi 密码（留空视为开放网络）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = manualHidden, onCheckedChange = { manualHidden = it })
                        Text("隐藏 SSID 网络", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (manualSsid.isNotBlank()) {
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
                }) { Text("保存并写卡") }
            },
            dismissButton = {
                TextButton(onClick = { showManualAddDialog = false }) { Text("取消") }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NearbyWifiCardItem(
    item: NearbyWifiItem,
    revealPassword: Boolean,
    onShortClick: () -> Unit,
    onLongClick: () -> Unit
) {
    ZeroCard(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onShortClick,
                onLongClick = onLongClick
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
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
                tint = if (item.isConnected || item.hasKnownPassword) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = item.ssid,
                        style = MaterialTheme.typography.titleSmall,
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
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            FilledTonalButton(
                onClick = onShortClick,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                modifier = Modifier.height(32.dp)
            ) {
                Text(if (item.hasKnownPassword) "一键写卡" else "设密写卡", fontSize = 12.sp)
            }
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
    ZeroCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Key,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = cred.ssid,
                        style = MaterialTheme.typography.titleSmall,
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
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = MonoFontFamily,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (cred.password.isNotEmpty()) {
                IconButton(onClick = onCopyPassword, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = "复制密码", modifier = Modifier.size(16.dp))
                }
            }
            IconButton(onClick = onEditPassword, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Outlined.Edit, contentDescription = "修改密码", modifier = Modifier.size(16.dp))
            }
            Button(
                onClick = onOneTapUse,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp),
                modifier = Modifier.height(32.dp)
            ) {
                Text("一键使用", fontSize = 12.sp)
            }
        }
    }
}
