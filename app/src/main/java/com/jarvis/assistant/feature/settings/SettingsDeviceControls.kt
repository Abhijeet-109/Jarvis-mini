package com.jarvis.assistant.feature.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.jarvis.assistant.brain.BlockedAppsStore
import com.jarvis.assistant.calls.FavoritesStore
import com.jarvis.assistant.control.JarvisAccessibilityService
import com.jarvis.assistant.control.UnlockSecretStore
import com.jarvis.assistant.ui.theme.AlabasterBone
import com.jarvis.assistant.ui.theme.BurnishedAmber
import com.jarvis.assistant.ui.theme.DimSlate
import com.jarvis.assistant.ui.theme.GraphiteElevated
import com.jarvis.assistant.ui.theme.HairlineRule
import com.jarvis.assistant.ui.theme.MutedAsh
import com.jarvis.assistant.ui.theme.MutedSage
import com.jarvis.assistant.ui.theme.MutedSignalRed
import com.jarvis.assistant.ui.theme.ObsidianCanvas

@Composable
fun BlockedAppsSubPage() {
    val context = LocalContext.current
    val store = remember(context) { BlockedAppsStore(context) }
    var search by remember { mutableStateOf("") }
    var apps by remember { mutableStateOf<List<com.jarvis.assistant.brain.InstalledAppItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }

    LaunchedEffect(store) {
        apps = withContext(Dispatchers.IO) { store.listInstalledApps() }
        isLoading = false
    }

    val filtered = remember(apps, search) {
        val q = search.trim().lowercase()
        if (q.isEmpty()) apps else apps.filter {
            it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Toggle which apps Jarvis is allowed to open. Payment & banking apps start blocked by default.",
            style = MaterialTheme.typography.bodySmall,
            color = MutedAsh,
        )
        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            singleLine = true,
            placeholder = { Text("Search installed apps...", color = DimSlate) },
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = BurnishedAmber,
                unfocusedBorderColor = HairlineRule,
                focusedTextColor = AlabasterBone,
                unfocusedTextColor = AlabasterBone,
                focusedContainerColor = GraphiteElevated,
                unfocusedContainerColor = GraphiteElevated,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        if (isLoading) {
            Box(
                modifier = Modifier.fillMaxWidth().padding(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = BurnishedAmber, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(GraphiteElevated)
                    .border(1.dp, HairlineRule, RoundedCornerShape(16.dp)),
            ) {
                if (filtered.isEmpty()) {
                    item {
                        Text(
                            text = "No apps found.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MutedAsh,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                } else {
                    items(items = filtered, key = { it.packageName }) { app ->
                        BlockedAppRow(
                            app = app,
                            onToggle = { allowed ->
                                store.setAppAllowed(app.packageName, allowed)
                                apps = apps.map {
                                    if (it.packageName == app.packageName) it.copy(isAllowed = allowed) else it
                                }
                            },
                        )
                        HorizontalDivider(color = HairlineRule, thickness = 0.6.dp)
                    }
                }
            }
        }
    }
}

@Composable
private fun BlockedAppRow(
    app: com.jarvis.assistant.brain.InstalledAppItem,
    onToggle: (Boolean) -> Unit,
) {
    val switchColors = SwitchDefaults.colors(
        checkedThumbColor = ObsidianCanvas,
        checkedTrackColor = BurnishedAmber,
        uncheckedThumbColor = MutedAsh,
        uncheckedTrackColor = ObsidianCanvas,
        uncheckedBorderColor = HairlineRule,
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = app.label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = AlabasterBone,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (app.isPaymentOrBank) {
                    Text(
                        text = "PAY / BANK",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                        color = MutedSignalRed,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(MutedSignalRed.copy(alpha = 0.14f))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            Text(
                text = if (app.isAllowed) "Allowed" else "Blocked",
                style = MaterialTheme.typography.bodySmall,
                color = if (app.isAllowed) MutedSage else MutedAsh,
            )
        }
        Switch(
            checked = app.isAllowed,
            onCheckedChange = onToggle,
            colors = switchColors,
        )
    }
}

@Composable
fun FavoritesSubPage() {
    val context = LocalContext.current
    val store = remember { FavoritesStore(context) }
    var items by remember { mutableStateOf(store.loadAll()) }
    var showAdd by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = "Pin exact contact aliases on-device (for example \"Mom\" → her exact number). Stored locally only, never sent to n8n or Cartesia.",
            style = MaterialTheme.typography.bodySmall,
            color = MutedAsh,
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(BurnishedAmber)
                .clickable { showAdd = true },
            contentAlignment = Alignment.Center,
        ) {
            Text("+ Add Favourite Contact", style = MaterialTheme.typography.labelLarge, color = ObsidianCanvas)
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(GraphiteElevated)
                .border(1.dp, HairlineRule, RoundedCornerShape(16.dp)),
        ) {
            if (items.isEmpty()) {
                Text(
                    text = "No favourites saved yet. Tap \"+ Add Favourite Contact\" above.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedAsh,
                    modifier = Modifier.padding(16.dp),
                )
            } else {
                items.forEachIndexed { idx, fav ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 58.dp)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${fav.alias}  ·  ${fav.label}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = AlabasterBone,
                            )
                            Text(
                                text = fav.normalizedNumber,
                                style = MaterialTheme.typography.bodySmall,
                                color = MutedSage,
                            )
                        }
                        TextButton(onClick = {
                            store.remove(fav.alias)
                            items = store.loadAll()
                        }) {
                            Text("Remove", color = MutedSignalRed)
                        }
                    }
                    if (idx < items.lastIndex) {
                        HorizontalDivider(color = HairlineRule, thickness = 0.8.dp)
                    }
                }
            }
        }
    }

    if (showAdd) {
        val contactsLoader = remember { com.jarvis.assistant.calls.LocalContactsLoader(context) }
        val deviceContacts = remember {
            if (contactsLoader.hasPermission()) contactsLoader.loadAll().sortedBy { it.displayName.lowercase() } else emptyList()
        }
        var showPicker by remember { mutableStateOf(false) }
        var alias by remember { mutableStateOf("") }
        var number by remember { mutableStateOf("") }
        var pickedLabel by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showAdd = false },
            containerColor = GraphiteElevated,
            title = { Text("Add Favourite Contact", color = AlabasterBone) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Pick a contact below, then give a nickname you say by voice (e.g. \"Friend\" calls Abhishek).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedAsh,
                    )
                    if (deviceContacts.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(ObsidianCanvas)
                                .border(1.dp, BurnishedAmber, RoundedCornerShape(10.dp))
                                .clickable { showPicker = true }
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                        ) {
                            Text(
                                text = if (pickedLabel.isBlank()) "Pick from Phone Contacts..." else "Selected: $pickedLabel",
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (pickedLabel.isBlank()) BurnishedAmber else AlabasterBone,
                            )
                        }
                    }
                    OutlinedTextField(
                        value = alias,
                        onValueChange = { alias = it },
                        singleLine = true,
                        label = { Text("Voice nickname (e.g. Mom, Friend)") },
                    )
                    OutlinedTextField(
                        value = number,
                        onValueChange = { number = it },
                        singleLine = true,
                        label = { Text("Phone number") },
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = alias.isNotBlank() && number.filter { it.isDigit() }.length >= 7,
                    onClick = {
                        store.upsert(alias, pickedLabel.ifBlank { alias }, number)
                        items = store.loadAll()
                        showAdd = false
                    },
                ) { Text("Save", color = BurnishedAmber) }
            },
            dismissButton = {
                TextButton(onClick = { showAdd = false }) { Text("Cancel", color = MutedAsh) }
            },
        )

        if (showPicker) {
            var q by remember { mutableStateOf("") }
            val filteredContacts = remember(q, deviceContacts) {
                val needle = q.trim().lowercase()
                if (needle.isEmpty()) deviceContacts.take(40)
                else deviceContacts.filter {
                    it.displayName.lowercase().contains(needle) || it.phoneNumber.contains(needle)
                }.take(40)
            }
            AlertDialog(
                onDismissRequest = { showPicker = false },
                containerColor = GraphiteElevated,
                title = { Text("Select Contact", color = AlabasterBone) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = q,
                            onValueChange = { q = it },
                            singleLine = true,
                            placeholder = { Text("Search name or number...") },
                        )
                        filteredContacts.take(10).forEach { c ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        pickedLabel = c.displayName
                                        number = c.phoneNumber
                                        if (alias.isBlank()) alias = c.displayName
                                        showPicker = false
                                    }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(c.displayName, style = MaterialTheme.typography.bodyMedium, color = AlabasterBone)
                                    Text(c.phoneNumber, style = MaterialTheme.typography.bodySmall, color = MutedAsh)
                                }
                            }
                            HorizontalDivider(color = HairlineRule, thickness = 0.6.dp)
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showPicker = false }) { Text("Close", color = MutedAsh) }
                },
            )
        }
    }
}

@Composable
fun UnlockSecuritySubPage() {
    val context = LocalContext.current
    val store = remember { UnlockSecretStore(context) }
    var hasScreenPin by remember { mutableStateOf(store.hasPin) }
    var hasAppPin by remember { mutableStateOf(store.hasAppLockPin) }
    var hasPass by remember { mutableStateOf(store.hasPassphrase) }
    var enabled by remember { mutableStateOf(store.enabled) }
    var pinDialogMode by remember { mutableStateOf<String?>(null) } // "screen" | "app" | "pass"
    val a11yOn = JarvisAccessibilityService.instance != null

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(
            text = "All PINs are encrypted on-device with Android Keystore and excluded from cloud backups. Never sent to any server.",
            style = MaterialTheme.typography.bodySmall,
            color = MutedAsh,
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(GraphiteElevated)
                .border(1.dp, HairlineRule, RoundedCornerShape(16.dp)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 58.dp)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Voice unlock enabled", style = MaterialTheme.typography.bodyMedium, color = AlabasterBone)
                    Text("Stops after 2 failed attempts", style = MaterialTheme.typography.bodySmall, color = MutedAsh)
                }
                Switch(
                    checked = enabled,
                    onCheckedChange = {
                        enabled = it
                        store.enabled = it
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = ObsidianCanvas,
                        checkedTrackColor = BurnishedAmber,
                        uncheckedThumbColor = MutedAsh,
                        uncheckedTrackColor = ObsidianCanvas,
                        uncheckedBorderColor = HairlineRule,
                    ),
                )
            }
            HorizontalDivider(color = HairlineRule, thickness = 0.8.dp)
            SimpleActionRow(
                title = "Screen Lock PIN",
                subtitle = "Used when unlocking your phone by voice",
                value = if (hasScreenPin) "Saved" else "Not set",
                valueColor = if (hasScreenPin) MutedSage else BurnishedAmber,
                onClick = { pinDialogMode = "screen" },
            )
            HorizontalDivider(color = HairlineRule, thickness = 0.8.dp)
            SimpleActionRow(
                title = "App Lock PIN",
                subtitle = "Separate PIN for locked apps",
                value = if (hasAppPin) "Saved" else "Not set",
                valueColor = if (hasAppPin) MutedSage else MutedAsh,
                onClick = { pinDialogMode = "app" },
            )
            HorizontalDivider(color = HairlineRule, thickness = 0.8.dp)
            SimpleActionRow(
                title = "Voice Passphrase",
                subtitle = "A secret spoken phrase (e.g. \"Open Sesame\") Jarvis asks for before entering your PIN, so only you can unlock the phone.",
                value = if (hasPass) "Saved" else "Optional",
                valueColor = if (hasPass) MutedSage else MutedAsh,
                onClick = { pinDialogMode = "pass" },
            )
            HorizontalDivider(color = HairlineRule, thickness = 0.8.dp)
            SimpleActionRow(
                title = "Accessibility Service",
                subtitle = "Required to tap PIN digits & lock screen",
                value = if (a11yOn) "Enabled" else "Enable →",
                valueColor = if (a11yOn) MutedSage else MutedSignalRed,
                onClick = {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                },
            )
        }
    }

    pinDialogMode?.let { mode ->
        var secret by remember { mutableStateOf("") }
        var showText by remember { mutableStateOf(false) }
        val title = when (mode) {
            "screen" -> "Set Screen Lock PIN"
            "app" -> "Set App Lock PIN"
            else -> "Set Voice Passphrase"
        }
        AlertDialog(
            onDismissRequest = { pinDialogMode = null },
            containerColor = GraphiteElevated,
            title = { Text(title, color = AlabasterBone) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (mode == "pass") {
                        Text(
                            text = "Think of it like a spoken password: Jarvis asks you to say this phrase before typing your Screen Lock PIN.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MutedAsh,
                        )
                    }
                    OutlinedTextField(
                        value = secret,
                        onValueChange = { secret = it },
                        singleLine = true,
                        visualTransformation = if (showText) {
                            androidx.compose.ui.text.input.VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        label = { Text(if (mode == "pass") "Spoken passphrase" else "Digits only (4+ digits)") },
                        trailingIcon = {
                            TextButton(onClick = { showText = !showText }) {
                                Text(if (showText) "Hide" else "Show", color = BurnishedAmber, fontSize = 12.sp)
                            }
                        },
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = if (mode == "pass") secret.trim().length >= 3 else secret.filter { it.isDigit() }.length >= 4,
                    onClick = {
                        when (mode) {
                            "screen" -> { store.savePin(secret); hasScreenPin = store.hasPin }
                            "app" -> { store.saveAppLockPin(secret); hasAppPin = store.hasAppLockPin }
                            else -> { store.savePassphrase(secret); hasPass = store.hasPassphrase }
                        }
                        pinDialogMode = null
                    },
                ) { Text("Save", color = BurnishedAmber) }
            },
            dismissButton = {
                TextButton(onClick = { pinDialogMode = null }) { Text("Cancel", color = MutedAsh) }
            },
        )
    }
}

@Composable
fun SetupChecklistSubPage() {
    val context = LocalContext.current
    val appInfoIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.parse("package:${context.packageName}")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val overlayOk = Settings.canDrawOverlays(context)
    val micOk = hasPerm(context, Manifest.permission.RECORD_AUDIO)
    val contactsOk = hasPerm(context, Manifest.permission.READ_CONTACTS)
    val phoneOk = hasPerm(context, Manifest.permission.CALL_PHONE)
    val a11yOk = JarvisAccessibilityService.instance != null
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    val batteryOk = pm?.isIgnoringBatteryOptimizations(context.packageName) == true

    val rows = listOf(
        Triple("Microphone", micOk, appInfoIntent),
        Triple("Contacts (local only)", contactsOk, appInfoIntent),
        Triple("Phone calls", phoneOk, appInfoIntent),
        Triple(
            "Display over other apps",
            overlayOk,
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        ),
        Triple(
            "Accessibility service",
            a11yOk,
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        ),
        Triple(
            "Battery unrestricted",
            batteryOk,
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        ),
    )

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = "Tap any row marked Fix to jump straight to that Android permission screen.",
            style = MaterialTheme.typography.bodySmall,
            color = MutedAsh,
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(GraphiteElevated)
                .border(1.dp, HairlineRule, RoundedCornerShape(16.dp)),
        ) {
            rows.forEachIndexed { idx, (label, ok, intent) ->
                SimpleActionRow(
                    title = label,
                    subtitle = if (ok) "Ready" else "Needed for full hands-free control",
                    value = if (ok) "Allowed" else "Fix →",
                    valueColor = if (ok) MutedSage else BurnishedAmber,
                    onClick = { runCatching { context.startActivity(intent) } },
                )
                if (idx < rows.lastIndex) {
                    HorizontalDivider(color = HairlineRule, thickness = 0.8.dp)
                }
            }
        }
    }
}

@Composable
private fun SimpleActionRow(
    title: String,
    subtitle: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium, color = AlabasterBone)
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MutedAsh)
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(text = value, style = MaterialTheme.typography.labelMedium, color = valueColor)
    }
}

private fun hasPerm(context: Context, permission: String): Boolean =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
