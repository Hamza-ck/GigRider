package com.example.riderqueue.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DirectionsBike
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.TwoWheeler
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.riderqueue.Config
import com.example.riderqueue.data.AppSettings
import com.example.riderqueue.data.QueueUiState
import com.example.riderqueue.domain.GeoUtils
import com.example.riderqueue.domain.QrPayloadParser
import com.example.riderqueue.model.ConnectionState
import com.example.riderqueue.model.ReturningRiderItem
import com.example.riderqueue.model.RiderStatus
import com.example.riderqueue.model.StoreConfig
import com.example.riderqueue.model.WaitingRiderItem
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LeaderboardScreen(
    uiState: QueueUiState,
    hasLocationPermission: Boolean,
    hasOverlayPermission: Boolean,
    onRequestLocationAndStart: () -> Unit,
    onStopTracking: () -> Unit,
    onScanQr: () -> Unit,
    onTapCheckIn: () -> Unit,
    onTapHeadingBack: () -> Unit,
    onTapOutOnDelivery: () -> Unit,
    onTapLeaveQueue: () -> Unit,
    onManualQrCheckIn: (String) -> Unit,
    onRefresh: () -> Unit,
    onSaveSettings: (
        riderName: String,
        bikeTag: String,
        store: StoreConfig,
        supabaseUrl: String,
        supabaseAnonKey: String,
        floatingOverlayEnabled: Boolean
    ) -> Unit,
    onRequestOverlayPermission: () -> Unit,
    onDismissBanner: () -> Unit
) {
    var showQrDialog by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }

    val snapshot = uiState.leaderboard
    val settings = uiState.settings

    Scaffold(
        containerColor = RiderColors.Background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = RiderColors.Charcoal,
                    titleContentColor = Color.White,
                    actionIconContentColor = Color.White
                ),
                title = {
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Store Queue Live",
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp
                            )
                            ConnectionBadge(state = uiState.connectionState)
                        }
                        Text(
                            text = "${settings.store.storeName} · ${settings.store.storeId}",
                            color = Color(0xFFCBD5E1),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { showQrDialog = true }) {
                        Icon(Icons.Rounded.QrCode2, contentDescription = "Store QR")
                    }
                    IconButton(onClick = onRefresh) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh queue")
                    }
                    IconButton(onClick = { showSettingsDialog = true }) {
                        Icon(Icons.Rounded.Settings, contentDescription = "Settings")
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!uiState.statusBanner.isNullOrBlank()) {
                item {
                    BannerCard(
                        message = uiState.statusBanner,
                        isError = false,
                        onDismiss = onDismissBanner
                    )
                }
            }

            if (!uiState.syncError.isNullOrBlank()) {
                item {
                    BannerCard(
                        message = uiState.syncError,
                        isError = true,
                        onDismiss = null
                    )
                }
            }

            if (uiState.connectionState == ConnectionState.UNCONFIGURED) {
                item {
                    SetupRequiredCard(onOpenSettings = { showSettingsDialog = true })
                }
            }

            item {
                HeroStatusCard(
                    uiState = uiState,
                    hasLocationPermission = hasLocationPermission,
                    onEditProfile = { showSettingsDialog = true },
                    onStartOrStopGps = {
                        if (uiState.isTrackingServiceRunning) onStopTracking() else onRequestLocationAndStart()
                    },
                    onScanQr = onScanQr,
                    onTapCheckIn = onTapCheckIn,
                    onTapHeadingBack = onTapHeadingBack,
                    onTapOutOnDelivery = onTapOutOnDelivery,
                    onTapLeaveQueue = onTapLeaveQueue
                )
            }

            item {
                QueueCountersRow(
                    waitingCount = snapshot.waiting.size,
                    returningCount = snapshot.returning.size,
                    onDeliveryCount = snapshot.onDeliveryCount
                )
            }

            item {
                SectionHeader(
                    icon = Icons.Rounded.Storefront,
                    title = "AT STORE · WAITING LINE",
                    count = snapshot.waiting.size,
                    accent = RiderColors.WaitingGreen,
                    subtitle = "Ordered by arrival"
                )
            }

            if (snapshot.waiting.isEmpty()) {
                item {
                    EmptySectionCard("No riders waiting at the store right now.")
                }
            } else {
                items(
                    items = snapshot.waiting,
                    key = { "wait_${it.entry.riderId}" }
                ) { item ->
                    WaitingRiderCard(item = item, nowMs = snapshot.generatedAtMs)
                }
            }

            item {
                Spacer(modifier = Modifier.height(4.dp))
                SectionHeader(
                    icon = Icons.Rounded.TwoWheeler,
                    title = "RETURNING TO STORE · LIVE ETA",
                    count = snapshot.returning.size,
                    accent = RiderColors.ReturningAmber,
                    subtitle = "Ranked fastest to store (<200m)"
                )
            }

            if (snapshot.returning.isEmpty()) {
                item {
                    EmptySectionCard("No riders currently heading back to the store.")
                }
            } else {
                items(
                    items = snapshot.returning,
                    key = { "ret_${it.entry.riderId}" }
                ) { item ->
                    ReturningRiderCard(item = item, nowMs = snapshot.generatedAtMs)
                }
            }

            item {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (showQrDialog) {
        StoreQrDialog(
            store = settings.store,
            onScanQr = {
                showQrDialog = false
                onScanQr()
            },
            onManualCodeCheckIn = { code ->
                showQrDialog = false
                onManualQrCheckIn(code)
            },
            onDismiss = { showQrDialog = false }
        )
    }

    if (showSettingsDialog) {
        SettingsDialog(
            settings = settings,
            hasOverlayPermission = hasOverlayPermission,
            onRequestOverlayPermission = onRequestOverlayPermission,
            onSave = { name, bike, store, url, key, overlay ->
                showSettingsDialog = false
                onSaveSettings(name, bike, store, url, key, overlay)
            },
            onDismiss = { showSettingsDialog = false }
        )
    }
}

@Composable
private fun ConnectionBadge(state: ConnectionState) {
    val (label, bg, fg) = when (state) {
        ConnectionState.UNCONFIGURED ->
            Triple("SETUP", RiderColors.BlinkitYellow, RiderColors.Charcoal)
        ConnectionState.CONNECTING ->
            Triple("CONNECTING", RiderColors.DeliveryBlue, Color.White)
        ConnectionState.LIVE_REALTIME ->
            Triple("LIVE · RT", RiderColors.WaitingGreen, Color.White)
        ConnectionState.POLLING_FALLBACK ->
            Triple("LIVE · SYNC", RiderColors.DeliveryBlue, Color.White)
    }
    Surface(
        color = bg,
        shape = RoundedCornerShape(999.dp)
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = 10.sp,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun SetupRequiredCard(onOpenSettings: () -> Unit) {
    Surface(
        color = Color(0xFFFFFBEB),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, Color(0xFFFDE68A)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = "Connect Live Shared Queue",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = RiderColors.Charcoal
                )
                Text(
                    text = "Add your Supabase Project URL and Anon Key in Settings to sync waiting and returning riders live across phones.",
                    fontSize = 12.sp,
                    color = RiderColors.Slate
                )
            }
            Button(
                onClick = onOpenSettings,
                colors = ButtonDefaults.buttonColors(
                    containerColor = RiderColors.Charcoal,
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text("Setup", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun BannerCard(message: String, isError: Boolean, onDismiss: (() -> Unit)?) {
    Surface(
        color = if (isError) Color(0xFFFEE2E2) else RiderColors.BlinkitYellowSoft,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, if (isError) RiderColors.DangerRed else RiderColors.BlinkitYellow),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = message,
                color = if (isError) RiderColors.DangerRed else RiderColors.Charcoal,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            if (onDismiss != null) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "Dismiss",
                        tint = RiderColors.Charcoal,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroStatusCard(
    uiState: QueueUiState,
    hasLocationPermission: Boolean,
    onEditProfile: () -> Unit,
    onStartOrStopGps: () -> Unit,
    onScanQr: () -> Unit,
    onTapCheckIn: () -> Unit,
    onTapHeadingBack: () -> Unit,
    onTapOutOnDelivery: () -> Unit,
    onTapLeaveQueue: () -> Unit
) {
    val selfPos = uiState.leaderboard.selfPosition
    val settings = uiState.settings

    val (accentColor, badgeBg, statusLabel) = when (selfPos.status) {
        RiderStatus.WAITING -> Triple(RiderColors.WaitingGreen, RiderColors.WaitingGreenBg, "AT STORE")
        RiderStatus.RETURNING -> Triple(RiderColors.ReturningAmber, RiderColors.ReturningAmberBg, "RETURNING")
        RiderStatus.ON_DELIVERY -> Triple(RiderColors.DeliveryBlue, RiderColors.DeliveryBlueBg, "ON DELIVERY")
        RiderStatus.OFFLINE -> Triple(RiderColors.Slate, Color(0xFFE2E8F0), "OFFLINE")
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, RiderColors.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onEditProfile() }
                ) {
                    Surface(
                        color = badgeBg,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = statusLabel,
                            color = accentColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    Text(
                        text = buildString {
                            append(settings.riderName)
                            if (settings.bikeTag.isNotBlank()) append(" · ${settings.bikeTag}")
                        },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = RiderColors.Slate,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                FilledTonalButton(
                    onClick = onStartOrStopGps,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = if (uiState.isTrackingServiceRunning) {
                            RiderColors.WaitingGreenBg
                        } else {
                            Color(0xFFF1F5F9)
                        },
                        contentColor = if (uiState.isTrackingServiceRunning) {
                            RiderColors.WaitingGreen
                        } else {
                            RiderColors.Charcoal
                        }
                    )
                ) {
                    Icon(
                        imageVector = if (uiState.isTrackingServiceRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = when {
                            uiState.isTrackingServiceRunning -> "GPS Live"
                            hasLocationPermission -> "Start GPS"
                            else -> "Enable GPS"
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = selfPos.headline,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = RiderColors.Charcoal
                )
                Text(
                    text = selfPos.subline,
                    fontSize = 13.sp,
                    color = RiderColors.Slate
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onScanQr,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = RiderColors.Charcoal,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Scan QR", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }

                Button(
                    onClick = onTapCheckIn,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = RiderColors.WaitingGreen,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("At Store", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onTapHeadingBack,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        Icons.Rounded.DirectionsBike,
                        contentDescription = null,
                        tint = RiderColors.ReturningAmber,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text("Heading Back", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }

                OutlinedButton(
                    onClick = onTapOutOnDelivery,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        Icons.Rounded.TwoWheeler,
                        contentDescription = null,
                        tint = RiderColors.DeliveryBlue,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text("On Delivery", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }

                if (selfPos.status != RiderStatus.OFFLINE) {
                    TextButton(
                        onClick = onTapLeaveQueue,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                    ) {
                        Text("Leave", fontSize = 12.sp, color = RiderColors.Muted)
                    }
                }
            }
        }
    }
}

@Composable
private fun QueueCountersRow(
    waitingCount: Int,
    returningCount: Int,
    onDeliveryCount: Int
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        CounterTile(
            label = "Waiting",
            value = waitingCount.toString(),
            accent = RiderColors.WaitingGreen,
            bg = RiderColors.WaitingGreenBg,
            modifier = Modifier.weight(1f)
        )
        CounterTile(
            label = "Returning",
            value = returningCount.toString(),
            accent = RiderColors.ReturningAmber,
            bg = RiderColors.ReturningAmberBg,
            modifier = Modifier.weight(1f)
        )
        CounterTile(
            label = "Out",
            value = onDeliveryCount.toString(),
            accent = RiderColors.DeliveryBlue,
            bg = RiderColors.DeliveryBlueBg,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun CounterTile(
    label: String,
    value: String,
    accent: Color,
    bg: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = Color.White,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, RiderColors.Border),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = RiderColors.Slate
            )
            Surface(color = bg, shape = RoundedCornerShape(8.dp)) {
                Text(
                    text = value,
                    color = accent,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    count: Int,
    accent: Color,
    subtitle: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
            Text(
                text = "$title ($count)",
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                color = RiderColors.Charcoal,
                letterSpacing = 0.5.sp
            )
        }
        Text(
            text = subtitle,
            fontSize = 11.sp,
            color = RiderColors.Muted
        )
    }
}

@Composable
private fun EmptySectionCard(message: String) {
    Surface(
        color = Color.White,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, RiderColors.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = message,
            fontSize = 13.sp,
            color = RiderColors.Muted,
            modifier = Modifier.padding(16.dp)
        )
    }
}

@Composable
private fun WaitingRiderCard(item: WaitingRiderItem, nowMs: Long) {
    val entry = item.entry
    val isFirst = item.waitPosition == 1
    Surface(
        color = if (item.isSelf) RiderColors.SelfHighlightBg else Color.White,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            width = if (item.isSelf) 2.dp else 1.dp,
            color = if (item.isSelf) RiderColors.SelfHighlightBorder else RiderColors.Border
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (isFirst) RiderColors.WaitingGreen else RiderColors.WaitingGreenBg)
            ) {
                Text(
                    text = "#${item.waitPosition}",
                    color = if (isFirst) Color.White else RiderColors.WaitingGreen,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 15.sp
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = entry.riderName,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = RiderColors.Charcoal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (item.isSelf) {
                        TagChip("YOU", RiderColors.Charcoal, Color.White)
                    }
                    if (isFirst) {
                        TagChip("NEXT UP", RiderColors.WaitingGreen, Color.White)
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (entry.bikeTag.isNotBlank()) {
                        Text(
                            text = entry.bikeTag,
                            fontSize = 11.sp,
                            color = RiderColors.Slate,
                            fontWeight = FontWeight.Medium
                        )
                        Text("·", fontSize = 11.sp, color = RiderColors.Muted)
                    }
                    TagChip(
                        text = entry.checkInSource.label,
                        bg = Color(0xFFF1F5F9),
                        fg = RiderColors.Slate
                    )
                    Text(
                        text = GeoUtils.formatDistance(entry.distanceMeters),
                        fontSize = 11.sp,
                        color = RiderColors.Muted
                    )
                    Text(
                        text = "· ${GeoUtils.formatFreshness(entry.updatedAtMs, nowMs)}",
                        fontSize = 11.sp,
                        color = if (item.isStale) RiderColors.DangerRed else RiderColors.Muted
                    )
                }
            }

            Column(horizontalAlignment = Alignment.End) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        Icons.Rounded.Timer,
                        contentDescription = null,
                        tint = RiderColors.WaitingGreen,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = GeoUtils.formatDuration(item.waitingDurationMs),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = RiderColors.Charcoal
                    )
                }
                Text(
                    text = "waiting",
                    fontSize = 11.sp,
                    color = RiderColors.Muted
                )
            }
        }
    }
}

@Composable
private fun ReturningRiderCard(item: ReturningRiderItem, nowMs: Long) {
    val entry = item.entry
    Surface(
        color = if (item.isSelf) RiderColors.SelfHighlightBg else Color.White,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            width = if (item.isSelf) 2.dp else 1.dp,
            color = if (item.isSelf) RiderColors.SelfHighlightBorder else RiderColors.Border
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.width(44.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(RiderColors.ReturningAmberBg)
                    ) {
                        Text(
                            text = "#${item.projectedOverallPosition}",
                            color = RiderColors.ReturningAmber,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 14.sp
                        )
                    }
                    Text(
                        text = "Est",
                        fontSize = 10.sp,
                        color = RiderColors.Muted,
                        fontWeight = FontWeight.Medium
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = entry.riderName,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = RiderColors.Charcoal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (item.isSelf) {
                            TagChip("YOU", RiderColors.Charcoal, Color.White)
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (entry.bikeTag.isNotBlank()) {
                            Text(
                                text = entry.bikeTag,
                                fontSize = 11.sp,
                                color = RiderColors.Slate,
                                fontWeight = FontWeight.Medium
                            )
                            Text("·", fontSize = 11.sp, color = RiderColors.Muted)
                        }
                        Text(
                            text = GeoUtils.formatSpeedKmh(entry.speedMs),
                            fontSize = 11.sp,
                            color = RiderColors.Slate,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "· ${GeoUtils.formatFreshness(entry.updatedAtMs, nowMs)}",
                            fontSize = 11.sp,
                            color = if (item.isStale) RiderColors.DangerRed else RiderColors.Muted
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = GeoUtils.formatEta(entry.etaSeconds),
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = RiderColors.ReturningAmber
                    )
                    Text(
                        text = GeoUtils.formatDistance(entry.distanceMeters),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = RiderColors.Charcoal
                    )
                }
            }

            LinearProgressIndicator(
                progress = { item.progressToStore },
                color = if (item.isSelf) RiderColors.Charcoal else RiderColors.ReturningAmber,
                trackColor = Color(0xFFF1F5F9),
                strokeCap = StrokeCap.Round,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (item.etaGapFromAheadSec == null) {
                        "Leading return race"
                    } else {
                        GeoUtils.formatGapSeconds(item.etaGapFromAheadSec)
                    },
                    fontSize = 11.sp,
                    color = RiderColors.Slate,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "Return #${item.returningRank}",
                    fontSize = 11.sp,
                    color = RiderColors.Muted
                )
            }
        }
    }
}

@Composable
private fun TagChip(text: String, bg: Color, fg: Color) {
    Surface(
        color = bg,
        shape = RoundedCornerShape(6.dp)
    ) {
        Text(
            text = text,
            color = fg,
            fontSize = 10.sp,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun StoreQrDialog(
    store: StoreConfig,
    onScanQr: () -> Unit,
    onManualCodeCheckIn: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val qrUri = remember(store) { QrPayloadParser.buildStoreQrUri(store) }
    val qrBitmap = remember(qrUri) { QrBitmapGenerator.generate(qrUri, 520) }
    var manualCode by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Store Queue QR",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "${store.storeName} (${store.storeId})",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = RiderColors.Slate
                )
                Text(
                    text = String.format(Locale.US, "%.6f, %.6f", store.lat, store.lng),
                    fontSize = 11.sp,
                    color = RiderColors.Muted
                )
                if (qrBitmap != null) {
                    Surface(
                        color = Color.White,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, RiderColors.Border)
                    ) {
                        Image(
                            bitmap = qrBitmap,
                            contentDescription = "Store Check-in QR Code",
                            modifier = Modifier
                                .size(210.dp)
                                .padding(10.dp)
                        )
                    }
                }
                Button(
                    onClick = onScanQr,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Scan Store QR to Join")
                }
                OutlinedTextField(
                    value = manualCode,
                    onValueChange = { manualCode = it },
                    label = { Text("Or enter store code / QR payload") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (manualCode.isNotBlank()) {
                    FilledTonalButton(
                        onClick = { onManualCodeCheckIn(manualCode) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Check In with Code")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

@Composable
private fun SettingsDialog(
    settings: AppSettings,
    hasOverlayPermission: Boolean,
    onRequestOverlayPermission: () -> Unit,
    onSave: (
        riderName: String,
        bikeTag: String,
        store: StoreConfig,
        supabaseUrl: String,
        supabaseAnonKey: String,
        floatingOverlayEnabled: Boolean
    ) -> Unit,
    onDismiss: () -> Unit
) {
    var riderName by remember { mutableStateOf(settings.riderName) }
    var bikeTag by remember { mutableStateOf(settings.bikeTag) }
    var storeId by remember { mutableStateOf(settings.store.storeId) }
    var storeName by remember { mutableStateOf(settings.store.storeName) }
    var storeLat by remember { mutableStateOf(settings.store.lat.toString()) }
    var storeLng by remember { mutableStateOf(settings.store.lng.toString()) }
    var supabaseUrl by remember { mutableStateOf(settings.supabaseUrl) }
    var supabaseKey by remember { mutableStateOf(settings.supabaseAnonKey) }
    var floatingOverlay by remember { mutableStateOf(settings.floatingOverlayEnabled) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("Rider & Store Settings", fontWeight = FontWeight.Bold)
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                OutlinedTextField(
                    value = riderName,
                    onValueChange = { riderName = it },
                    label = { Text("Rider Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = bikeTag,
                    onValueChange = { bikeTag = it },
                    label = { Text("Bike / Tag (optional, e.g. WB-02)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = "Store Geofence (200m Waiting Zone)",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
                OutlinedTextField(
                    value = storeName,
                    onValueChange = { storeName = it },
                    label = { Text("Store Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = storeId,
                    onValueChange = { storeId = it },
                    label = { Text("Store ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = storeLat,
                        onValueChange = { storeLat = it },
                        label = { Text("Lat") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = storeLng,
                        onValueChange = { storeLng = it },
                        label = { Text("Lng") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Text(
                    text = "Live Shared Sync (Supabase)",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
                OutlinedTextField(
                    value = supabaseUrl,
                    onValueChange = { supabaseUrl = it },
                    label = { Text("Supabase Project URL") },
                    placeholder = { Text("https://xxxx.supabase.co") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = supabaseKey,
                    onValueChange = { supabaseKey = it },
                    label = { Text("Supabase Publishable / Anon Key") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Floating Queue Pill", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = if (hasOverlayPermission) {
                                "Show live queue rank pill over other apps"
                            } else {
                                "Requires Display Over Other Apps permission"
                            },
                            fontSize = 11.sp,
                            color = RiderColors.Muted
                        )
                    }
                    Switch(
                        checked = floatingOverlay,
                        onCheckedChange = { want ->
                            floatingOverlay = want
                            if (want && !hasOverlayPermission) {
                                onRequestOverlayPermission()
                            }
                        }
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val lat = storeLat.toDoubleOrNull()?.takeIf { it in -90.0..90.0 }
                        ?: Config.DEFAULT_STORE_LAT
                    val lng = storeLng.toDoubleOrNull()?.takeIf { it in -180.0..180.0 }
                        ?: Config.DEFAULT_STORE_LNG
                    val cleanStore = StoreConfig(
                        storeId = storeId.trim().ifBlank { Config.DEFAULT_STORE_ID },
                        storeName = storeName.trim().ifBlank { Config.DEFAULT_STORE_NAME },
                        lat = lat,
                        lng = lng,
                        enterRadiusMeters = Config.ENTER_RADIUS_METERS,
                        exitRadiusMeters = Config.EXIT_RADIUS_METERS
                    )
                    onSave(
                        riderName.trim().ifBlank { settings.riderName },
                        bikeTag.trim(),
                        cleanStore,
                        supabaseUrl.trim(),
                        supabaseKey.trim(),
                        floatingOverlay
                    )
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
