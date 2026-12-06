package tv.cleanyour.app

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.view.HapticFeedbackConstants
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tv.cleanyour.core.flows.AccessResult
import tv.cleanyour.core.model.RawShell
import tv.cleanyour.core.model.Sha256
import tv.cleanyour.core.model.ShellLine
import tv.cleanyour.core.model.TvId
import tv.cleanyour.core.session.ExecSpec
import tv.cleanyour.core.session.InstallOutcome
import tv.cleanyour.core.session.TvSession
import tv.cleanyour.ui.design.component.CytTopBar
import tv.cleanyour.ui.design.component.Gap
import tv.cleanyour.ui.design.component.PrimaryButton
import tv.cleanyour.ui.design.component.ScreenScaffold
import tv.cleanyour.ui.design.component.ScreenTitle
import tv.cleanyour.ui.design.component.SecondaryButton
import tv.cleanyour.ui.design.component.Spinner
import tv.cleanyour.ui.design.component.TvStatus
import tv.cleanyour.ui.design.component.TvStatusChip
import tv.cleanyour.ui.design.theme.CytTheme
import tv.cleanyour.ui.design.theme.Glow
import tv.cleanyour.ui.design.theme.glass

private enum class StatusTone { NEUTRAL, ACTIVE, SUCCESS, WARNING, DANGER }

private data class TvHealthSnapshot(
    val ramUsedMb: Int = 0,
    val ramTotalMb: Int = 0,
    val storageFree: String = "--",
    val storageTotal: String = "--",
    val foregroundApp: String = "--",
)

private data class DriftCheckSnapshot(
    val disabledCount: Int,
    val enabledCount: Int,
    val reEnabledBloat: List<String>,
)

private val DriftBloatWatchlist = listOf(
    "com.google.android.tvlauncher",
    "com.google.android.apps.tv.launcherx",
    "com.google.android.tvrecommendations",
    "com.google.android.partnersetup",
    "com.amazon.tv.launcher",
    "com.mitv.tvhome",
    "com.xiaomi.mitv.tvmanager",
    "com.sony.dtv.osat.video",
)

@OptIn(RawShell::class)
private suspend fun execRaw(session: TvSession, cmd: String, timeoutMs: Long = 15_000L) =
    session.exec(ShellLine(cmd), ExecSpec(timeoutMs = timeoutMs, idleTimeoutMs = 8_000L))

private fun sanitizeForInputText(raw: String): String {
    // Keep printable ASCII only; Android `input text` treats `%s` as space and requires POSIX single-quote escaping.
    val cleaned = buildString(raw.length) {
        for (ch in raw) {
            if (ch.code in 32..126) append(ch)
        }
    }.trim()
    val withSpaces = cleaned.replace(" ", "%s")
    return "'" + withSpaces.replace("'", "'\\''") + "'"
}

private fun queryDisplayName(context: Context, uri: Uri): String {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) {
            val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0) return c.getString(idx) ?: "app.apk"
        }
    }
    return uri.lastPathSegment?.substringAfterLast('/') ?: "app.apk"
}

private fun parseHealth(meminfo: String, dfOut: String, focusOut: String): TvHealthSnapshot {
    var memTotalKb = 0L
    var memAvailKb = 0L
    for (line in meminfo.lineSequence()) {
        val parts = line.trim().split(Regex("\\s+"))
        if (parts.size >= 2) {
            when (parts[0]) {
                "MemTotal:" -> memTotalKb = parts[1].toLongOrNull() ?: 0L
                "MemAvailable:" -> memAvailKb = parts[1].toLongOrNull() ?: 0L
            }
        }
    }
    val totalMb = (memTotalKb / 1024L).toInt()
    val usedMb = ((memTotalKb - memAvailKb).coerceAtLeast(0L) / 1024L).toInt()

    var storageFree = "--"
    var storageTotal = "--"
    val dfLines = dfOut.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
    val dataRow = dfLines.lastOrNull { it.endsWith("/data") || it.contains("/data") } ?: dfLines.lastOrNull()
    if (dataRow != null) {
        val cols = dataRow.split(Regex("\\s+"))
        if (cols.size >= 4) {
            storageTotal = cols[1]
            storageFree = cols[3]
        }
    }

    val focusPkg = Regex("([a-zA-Z0-9_]+(?:\\.[a-zA-Z0-9_]+)+)/")
        .find(focusOut)?.groupValues?.getOrNull(1) ?: "Home / Idle"

    return TvHealthSnapshot(
        ramUsedMb = usedMb,
        ramTotalMb = totalMb,
        storageFree = storageFree,
        storageTotal = storageTotal,
        foregroundApp = focusPkg,
    )
}

private fun parsePackageList(output: String): List<String> =
    output.lineSequence()
        .map { it.trim() }
        .filter { it.startsWith("package:") }
        .map { it.removePrefix("package:").trim() }
        .filter { it.isNotEmpty() }
        .toList()

@Composable
fun PowerToolsScreen(
    graph: AppGraph,
    tvId: TvId,
    onBack: () -> Unit,
) {
    val c = CytTheme.colors
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val tv = remember(tvId) { graph.tvs.tvs.value.firstOrNull { it.id == tvId } }
    val tvTitle = tv?.nickname ?: "Your TV"

    var statusText by remember { mutableStateOf("Ready") }
    var statusTone by remember { mutableStateOf(StatusTone.NEUTRAL) }
    var busy by remember { mutableStateOf(false) }
    var health by remember { mutableStateOf<TvHealthSnapshot?>(null) }
    var driftReport by remember { mutableStateOf<DriftCheckSnapshot?>(null) }
    var keyboardText by remember { mutableStateOf("") }
    var sideloadProgress by remember { mutableFloatStateOf(0f) }
    var sideloadingName by remember { mutableStateOf<String?>(null) }
    var confirmReboot by remember { mutableStateOf(false) }

    val statusColor = when (statusTone) {
        StatusTone.NEUTRAL -> c.textSecondary
        StatusTone.ACTIVE -> c.accent
        StatusTone.SUCCESS -> c.success
        StatusTone.WARNING -> c.warning
        StatusTone.DANGER -> c.danger
    }

    fun tapHaptic() {
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    suspend fun withTvSession(block: suspend (TvSession) -> Unit) {
        when (val res = withContext(Dispatchers.IO) { graph.access.session(tvId) }) {
            is AccessResult.Ok -> {
                val hold = res.session.hold()
                try {
                    withContext(Dispatchers.IO) { block(res.session) }
                } finally {
                    runCatching { hold.close() }
                }
            }
            AccessResult.Cancelled -> {
                statusText = "Connection cancelled"
                statusTone = StatusTone.WARNING
            }
            is AccessResult.Failed -> {
                statusText = "Could not connect: ${res.error}"
                statusTone = StatusTone.DANGER
            }
            AccessResult.Unknown -> {
                statusText = "TV not found in saved list"
                statusTone = StatusTone.DANGER
            }
        }
    }

    fun refreshHealth() {
        if (busy) return
        busy = true
        statusText = "Reading TV health..."
        statusTone = StatusTone.ACTIVE
        scope.launch {
            try {
                withTvSession { s ->
                    val mem = execRaw(s, "cat /proc/meminfo").stdout
                    val df = execRaw(s, "df -h /data").stdout
                    val focus = execRaw(s, "dumpsys window | grep -E 'mCurrentFocus|mFocusedApp' | head -n 2").stdout
                    health = parseHealth(mem, df, focus)
                    statusText = "TV connected & synced"
                    statusTone = StatusTone.SUCCESS
                }
            } catch (t: Throwable) {
                statusText = "Health read failed: ${t.message ?: "error"}"
                statusTone = StatusTone.DANGER
            } finally {
                busy = false
            }
        }
    }

    fun sendKey(keycode: Int, label: String) {
        tapHaptic()
        scope.launch {
            try {
                withTvSession { s ->
                    execRaw(s, "input keyevent $keycode", timeoutMs = 8_000L)
                    statusText = "Sent $label"
                    statusTone = StatusTone.SUCCESS
                }
            } catch (t: Throwable) {
                statusText = "Key failed: ${t.message ?: "error"}"
                statusTone = StatusTone.DANGER
            }
        }
    }

    fun sendTypedText(pressEnter: Boolean) {
        val raw = keyboardText.trim()
        if (raw.isEmpty()) return
        tapHaptic()
        busy = true
        statusText = "Typing on TV..."
        statusTone = StatusTone.ACTIVE
        scope.launch {
            try {
                val escaped = sanitizeForInputText(raw)
                withTvSession { s ->
                    execRaw(s, "input text $escaped", timeoutMs = 10_000L)
                    if (pressEnter) execRaw(s, "input keyevent 66", timeoutMs = 8_000L)
                    keyboardText = ""
                    statusText = if (pressEnter) "Sent text + Enter" else "Sent text to TV"
                    statusTone = StatusTone.SUCCESS
                }
            } catch (t: Throwable) {
                statusText = "Text send failed: ${t.message ?: "error"}"
                statusTone = StatusTone.DANGER
            } finally {
                busy = false
            }
        }
    }

    fun boostRam() {
        if (busy) return
        tapHaptic()
        busy = true
        statusText = "Clearing background apps & cache..."
        statusTone = StatusTone.ACTIVE
        scope.launch {
            try {
                withTvSession { s ->
                    execRaw(s, "am kill-all", timeoutMs = 15_000L)
                    execRaw(s, "pm trim-caches 512M", timeoutMs = 20_000L)
                    val mem = execRaw(s, "cat /proc/meminfo").stdout
                    val df = execRaw(s, "df -h /data").stdout
                    val focus = execRaw(s, "dumpsys window | grep -E 'mCurrentFocus|mFocusedApp' | head -n 2").stdout
                    health = parseHealth(mem, df, focus)
                    statusText = "RAM & caches cleaned!"
                    statusTone = StatusTone.SUCCESS
                }
            } catch (t: Throwable) {
                statusText = "Clean failed: ${t.message ?: "error"}"
                statusTone = StatusTone.DANGER
            } finally {
                busy = false
            }
        }
    }

    fun runDriftCheck() {
        if (busy) return
        tapHaptic()
        busy = true
        statusText = "Checking packages for post-update drift..."
        statusTone = StatusTone.ACTIVE
        scope.launch {
            try {
                withTvSession { s ->
                    val disabledOut = execRaw(s, "pm list packages -d", timeoutMs = 15_000L).stdout
                    val enabledOut = execRaw(s, "pm list packages -e", timeoutMs = 15_000L).stdout
                    val disabledPkgs = parsePackageList(disabledOut)
                    val enabledPkgs = parsePackageList(enabledOut).toSet()
                    val reEnabled = DriftBloatWatchlist.filter { it in enabledPkgs }
                    driftReport = DriftCheckSnapshot(
                        disabledCount = disabledPkgs.size,
                        enabledCount = enabledPkgs.size,
                        reEnabledBloat = reEnabled,
                    )
                    if (reEnabled.isEmpty()) {
                        statusText = "Drift check clean (${disabledPkgs.size} disabled)"
                        statusTone = StatusTone.SUCCESS
                    } else {
                        statusText = "Drift check: ${reEnabled.size} stock package(s) active"
                        statusTone = StatusTone.WARNING
                    }
                }
            } catch (t: Throwable) {
                statusText = "Drift check failed: ${t.message ?: "error"}"
                statusTone = StatusTone.DANGER
            } finally {
                busy = false
            }
        }
    }

    fun sideloadApk(uri: Uri) {
        if (busy) return
        val fileName = queryDisplayName(context, uri)
        busy = true
        sideloadingName = fileName
        sideloadProgress = 0.05f
        statusText = "Preparing $fileName..."
        statusTone = StatusTone.ACTIVE
        scope.launch {
            var tempFile: File? = null
            var storedHash: Sha256? = null
            try {
                val (sha, size, file) = withContext(Dispatchers.IO) {
                    val f = File(context.cacheDir, "sideload-${System.currentTimeMillis()}.apk")
                    val digest = MessageDigest.getInstance("SHA-256")
                    var total = 0L
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        f.outputStream().use { out ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                val read = input.read(buf)
                                if (read <= 0) break
                                digest.update(buf, 0, read)
                                out.write(buf, 0, read)
                                total += read
                            }
                        }
                    } ?: error("Cannot read selected APK")
                    val hex = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
                    Triple(Sha256(hex), total, f)
                }
                tempFile = file
                storedHash = sha
                statusText = "Streaming $fileName to TV (${size / (1024 * 1024)} MB)..."
                val blob = withContext(Dispatchers.IO) {
                    file.inputStream().use { graph.blobs.put(sha, it, size) }
                }
                withTvSession { s ->
                    val outcome = s.installStream(blob, size) { sent ->
                        if (size > 0L) sideloadProgress = (sent.toFloat() / size.toFloat()).coerceIn(0.05f, 0.98f)
                    }
                    when (outcome) {
                        InstallOutcome.Installed -> {
                            sideloadProgress = 1f
                            statusText = "Installed $fileName on TV!"
                            statusTone = StatusTone.SUCCESS
                        }
                        is InstallOutcome.Failed -> {
                            statusText = "Install failed (${outcome.code}): ${outcome.detail}"
                            statusTone = StatusTone.DANGER
                        }
                    }
                }
            } catch (t: Throwable) {
                statusText = "Sideload failed: ${t.message ?: "error"}"
                statusTone = StatusTone.DANGER
            } finally {
                tempFile?.delete()
                storedHash?.let { runCatching { withContext(Dispatchers.IO) { graph.blobs.delete(it) } } }
                sideloadingName = null
                sideloadProgress = 0f
                busy = false
            }
        }
    }

    val apkPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) sideloadApk(uri)
    }

    LaunchedEffect(tvId) {
        refreshHealth()
    }

    if (confirmReboot) {
        AlertDialog(
            onDismissRequest = { confirmReboot = false },
            containerColor = c.surface2,
            titleContentColor = c.textPrimary,
            textContentColor = c.textSecondary,
            title = { Text("Reboot $tvTitle?", style = CytTheme.type.titleLarge) },
            text = {
                Text(
                    "Your TV will restart now. It takes about 30–60 seconds to come back online.",
                    style = CytTheme.type.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmReboot = false
                    busy = true
                    statusText = "Rebooting TV..."
                    statusTone = StatusTone.WARNING
                    scope.launch {
                        try {
                            withTvSession { it.reboot() }
                            statusText = "Reboot command sent"
                            statusTone = StatusTone.SUCCESS
                        } catch (t: Throwable) {
                            statusText = "Reboot failed: ${t.message ?: "error"}"
                            statusTone = StatusTone.DANGER
                        } finally {
                            busy = false
                        }
                    }
                }) { Text("Reboot", color = c.danger, style = CytTheme.type.labelLarge) }
            },
            dismissButton = {
                TextButton(onClick = { confirmReboot = false }) {
                    Text("Cancel", color = c.textSecondary, style = CytTheme.type.labelLarge)
                }
            },
        )
    }

    ScreenScaffold(
        glow = Glow.Tv,
        topBar = {
            CytTopBar(
                onBack = { tapHaptic(); onBack() },
                center = {
                    TvStatusChip(
                        tvName = tvTitle,
                        status = if (busy) TvStatus.WORKING else TvStatus.CONNECTED,
                    )
                },
                trailing = {
                    if (busy) Spinner(size = 20.dp, color = c.accent)
                },
            )
        },
    ) {
        ScreenTitle("Power Tools", Modifier.padding(top = 12.dp))
        Gap(16.dp)

        // Live status bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(CytTheme.shapes.row)
                .glass(CytTheme.shapes.row, CytTheme.glass)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(statusColor),
                )
                Text(
                    statusText,
                    color = statusColor,
                    style = CytTheme.type.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                "Refresh",
                color = if (busy) c.textTertiary else c.accent,
                style = CytTheme.type.labelMedium,
                modifier = Modifier
                    .clickable(enabled = !busy, role = Role.Button) { refreshHealth() }
                    .padding(start = 12.dp, top = 4.dp, bottom = 4.dp),
            )
        }

        Gap(16.dp)

        // 1. Live TV Health Card
        PowerCard(title = "TV Health") {
            val h = health
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                MetricBlock("RAM Used", if (h != null && h.ramTotalMb > 0) "${h.ramUsedMb} / ${h.ramTotalMb} MB" else "--")
                MetricBlock("Free Storage", if (h != null) "${h.storageFree} / ${h.storageTotal}" else "--")
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "Active app: ${h?.foregroundApp ?: "--"}",
                color = c.textTertiary,
                style = CytTheme.type.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Gap(16.dp)

        // 2. Tactile Wi-Fi Remote
        PowerCard(title = "Wi-Fi Remote") {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                RemoteCircleButton("▲", onClick = { sendKey(19, "Up") })
                Row(
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RemoteCircleButton("◀", onClick = { sendKey(21, "Left") })
                    RemoteCircleButton("OK", primary = true, onClick = { sendKey(23, "OK") })
                    RemoteCircleButton("▶", onClick = { sendKey(22, "Right") })
                }
                RemoteCircleButton("▼", onClick = { sendKey(20, "Down") })

                Spacer(Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RemotePillButton("Back", Modifier.weight(1f)) { sendKey(4, "Back") }
                    RemotePillButton("Home", Modifier.weight(1f)) { sendKey(3, "Home") }
                    RemotePillButton("Play/Pause", Modifier.weight(1f)) { sendKey(85, "Play/Pause") }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RemotePillButton("Vol -", Modifier.weight(1f)) { sendKey(25, "Vol -") }
                    RemotePillButton("Mute", Modifier.weight(1f)) { sendKey(164, "Mute") }
                    RemotePillButton("Vol +", Modifier.weight(1f)) { sendKey(24, "Vol +") }
                    RemotePillButton("Settings", Modifier.weight(1f)) { sendKey(176, "Settings") }
                }
            }
        }

        Gap(16.dp)

        // 3. Phone Keyboard -> TV
        PowerCard(title = "Phone Keyboard → TV") {
            OutlinedTextField(
                value = keyboardText,
                onValueChange = { keyboardText = it },
                placeholder = {
                    Text(
                        "Type search, email, or Wi-Fi password...",
                        color = c.textTertiary,
                        style = CytTheme.type.bodyMedium,
                    )
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = CytTheme.shapes.small,
                textStyle = CytTheme.type.bodyLarge,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = c.textPrimary,
                    unfocusedTextColor = c.textPrimary,
                    focusedContainerColor = c.surface1,
                    unfocusedContainerColor = c.surface1,
                    focusedBorderColor = c.accent,
                    unfocusedBorderColor = c.outlineStrong,
                    cursorColor = c.accent,
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { sendTypedText(pressEnter = true) }),
            )
            Spacer(Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton(
                    text = "Send Text",
                    onClick = { sendTypedText(pressEnter = false) },
                    modifier = Modifier.weight(1f),
                    enabled = !busy && keyboardText.isNotBlank(),
                )
                PrimaryButton(
                    text = "Send + Enter",
                    onClick = { sendTypedText(pressEnter = true) },
                    modifier = Modifier.weight(1f),
                    enabled = !busy && keyboardText.isNotBlank(),
                    guardObscured = false,
                )
            }
        }

        Gap(16.dp)

        // 4. 1-Tap APK Sideloader
        PowerCard(title = "1-Tap APK Sideloader") {
            Text(
                "Pick any .apk file on your phone and stream-install it straight to your TV over Wi-Fi.",
                color = c.textSecondary,
                style = CytTheme.type.bodyMedium,
            )
            if (sideloadingName != null) {
                Spacer(Modifier.height(10.dp))
                Text(
                    "Installing $sideloadingName (${(sideloadProgress * 100).toInt()}%)",
                    color = c.accent,
                    style = CytTheme.type.labelMedium,
                )
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { sideloadProgress },
                    modifier = Modifier.fillMaxWidth(),
                    color = c.accent,
                    trackColor = c.outline,
                )
            }
            Spacer(Modifier.height(14.dp))
            PrimaryButton(
                text = "Choose APK & Install on TV",
                onClick = { apkPicker.launch(arrayOf("application/vnd.android.package-archive", "*/*")) },
                enabled = !busy,
                guardObscured = false,
            )
        }

        Gap(16.dp)

        // 5. Maintenance, Post-Update Drift Check & Safe Reboot
        PowerCard(title = "Quick Maintenance") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassActionPill(
                        label = "Boost RAM & Cache",
                        tint = c.onSuccessContainer,
                        fill = c.successContainer,
                        borderColor = c.success.copy(alpha = 0.45f),
                        enabled = !busy,
                        modifier = Modifier.weight(1f),
                        onClick = { boostRam() },
                    )
                    GlassActionPill(
                        label = "Safe Reboot",
                        tint = c.onDangerContainer,
                        fill = c.dangerContainer,
                        borderColor = c.danger.copy(alpha = 0.45f),
                        enabled = !busy,
                        modifier = Modifier.weight(1f),
                        onClick = { confirmReboot = true },
                    )
                }

                SecondaryButton(
                    text = "Post-Update Drift Check",
                    onClick = { runDriftCheck() },
                    enabled = !busy,
                )

                driftReport?.let { report ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(CytTheme.shapes.small)
                            .background(c.surface1)
                            .border(1.dp, c.outline, CytTheme.shapes.small)
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            "Disabled: ${report.disabledCount} apps · Enabled: ${report.enabledCount} apps",
                            color = c.textPrimary,
                            style = CytTheme.type.labelMedium,
                        )
                        if (report.reEnabledBloat.isEmpty()) {
                            Text(
                                "No common stock launcher or bloat packages re-enabled.",
                                color = c.success,
                                style = CytTheme.type.bodySmall,
                            )
                        } else {
                            Text(
                                "Active stock packages (${report.reEnabledBloat.size}): ${report.reEnabledBloat.joinToString(", ")}",
                                color = c.warning,
                                style = CytTheme.type.bodySmall,
                            )
                        }
                    }
                }
            }
        }

        Gap(24.dp)
    }
}

@Composable
private fun PowerCard(title: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val c = CytTheme.colors
    val shape = CytTheme.shapes.medium
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .glass(shape, CytTheme.glass)
            .padding(16.dp),
    ) {
        Text(title, color = c.textPrimary, style = CytTheme.type.titleMedium)
        Spacer(Modifier.height(12.dp))
        content()
    }
}

@Composable
private fun MetricBlock(label: String, value: String) {
    val c = CytTheme.colors
    Column {
        Text(label, color = c.textTertiary, style = CytTheme.type.bodySmall)
        Spacer(Modifier.height(2.dp))
        Text(
            value,
            color = c.textPrimary,
            style = CytTheme.type.titleMedium.copy(fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum"),
        )
    }
}

@Composable
private fun RemoteCircleButton(label: String, primary: Boolean = false, onClick: () -> Unit) {
    val c = CytTheme.colors
    val sz = if (primary) 64.dp else 54.dp
    val style = if (primary) CytTheme.highlight else CytTheme.glass
    Box(
        modifier = Modifier
            .size(sz)
            .clip(CircleShape)
            .glass(CircleShape, style)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (primary) c.accent else c.textPrimary,
            style = CytTheme.type.titleMedium,
        )
    }
}

@Composable
private fun RemotePillButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = CytTheme.colors
    val shape = CytTheme.shapes.small
    Box(
        modifier = modifier
            .height(42.dp)
            .clip(shape)
            .glass(shape, CytTheme.glass)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = c.textPrimary,
            style = CytTheme.type.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun GlassActionPill(
    label: String,
    tint: Color,
    fill: Color,
    borderColor: Color,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val c = CytTheme.colors
    val shape = CytTheme.shapes.pill
    Box(
        modifier = modifier
            .height(48.dp)
            .clip(shape)
            .background(if (enabled) fill else c.surface3, shape)
            .border(1.dp, if (enabled) borderColor else c.outline, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (enabled) tint else c.textTertiary,
            style = CytTheme.type.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
