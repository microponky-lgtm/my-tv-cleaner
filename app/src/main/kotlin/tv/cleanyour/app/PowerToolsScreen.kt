package tv.cleanyour.app

import android.content.ContentValues
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.view.HapticFeedbackConstants
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tv.cleanyour.core.flows.AccessResult
import tv.cleanyour.core.model.RawShell
import tv.cleanyour.core.model.RemoteDir
import tv.cleanyour.core.model.RemotePath
import tv.cleanyour.core.model.Sha256
import tv.cleanyour.core.model.ShellLine
import tv.cleanyour.core.model.TvId
import tv.cleanyour.core.session.ExecSpec
import tv.cleanyour.core.session.InstallOutcome
import tv.cleanyour.core.session.SessionHold
import tv.cleanyour.core.session.TvSession
import tv.cleanyour.core.trust.PinnedLauncher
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

private enum class PowerTab(val label: String) {
    REMOTE("Remote"),
    SPEED("Speed"),
    APPS("Apps"),
    SIDELOAD("Sideload"),
}

private enum class AnimationPreset(val label: String, val scaleLabel: String, val scaleValue: String) {
    INSTANT("Instant", "0x", "0"),
    SNAPPY("Snappy", "0.5x", "0.5"),
    STOCK("Stock", "1.0x", "1.0"),
}

private enum class FireGlassWallpaper(
    val id: String,
    val label: String,
    val swatchPrimary: Color,
    val swatchAccent: Color,
) {
    MIDNIGHT_GLASS("midnight_glass", "Midnight Glass", Color(0xFF0C1738), Color(0xFF38BDF8)),
    TWILIGHT_MIST("twilight_mist", "Twilight Mist", Color(0xFF3B2E66), Color(0xFFB8747E)),
    AURORA_RIBBON("aurora_ribbon", "Aurora Ribbon", Color(0xFF0B223C), Color(0xFF34D399)),
    EMBER_DUSK("ember_dusk", "Ember Dusk", Color(0xFF331B26), Color(0xFFF59E0B)),
    OCEAN_DEPTH("ocean_depth", "Ocean Depth", Color(0xFF063042), Color(0xFF22D3EE)),
    PURE_OLED("pure_oled", "Pure OLED", Color(0xFF050814), Color(0xFF4F46E5)),
}

private data class TvHealthSnapshot(
    val ramUsedMb: Int = 0,
    val ramTotalMb: Int = 0,
    val storageFree: String = "--",
    val storageTotal: String = "--",
    val foregroundApp: String = "--",
    val launcherName: String? = null,
    val launcherCode: Long? = null,
)

private data class AnimationScalesSnapshot(
    val window: String = "--",
    val transition: String = "--",
    val animator: String = "--",
) {
    fun matchingPreset(): AnimationPreset? {
        val w = window.toFloatOrNull() ?: return null
        val t = transition.toFloatOrNull() ?: return null
        val a = animator.toFloatOrNull() ?: return null
        return when {
            w == 0f && t == 0f && a == 0f -> AnimationPreset.INSTANT
            w == 0.5f && t == 0.5f && a == 0.5f -> AnimationPreset.SNAPPY
            w == 1f && t == 1f && a == 1f -> AnimationPreset.STOCK
            else -> null
        }
    }
}

private data class DriftCheckSnapshot(
    val disabledCount: Int,
    val enabledCount: Int,
    val reEnabledBloat: List<String>,
)

private val SAFE_PACKAGE_RE = Regex("^[A-Za-z0-9_.]+$")
private val SAFE_CONFIG_VALUE_RE = Regex("^[A-Za-z0-9_.,]+$")

private val FireGlassAmazonBloat = listOf(
    "com.amazon.alexashopping",
    "com.amazon.ags.app",
    "com.amazon.tahoe",
    "com.amazon.amazonlive",
    "com.amazon.tv.livetv",
    "com.amazon.minitv.android.app",
    "com.amazon.bueller.music",
    "com.amazon.bueller.photos",
    "com.amazon.imdb.tv.android.app",
    "com.amazon.hedwig",
    "com.amazon.tv.csapp",
    "com.amazon.tv.support",
    "com.amazon.tv.feedback",
    "com.amazon.shoptv.client",
    "com.amazon.diode",
    "com.amazon.ftv.screensaver",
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

private fun parseHealth(freeOut: String, meminfo: String, dfOut: String, focusOut: String, launcherOut: String): TvHealthSnapshot {
    var memTotalKb = 0L
    var memAvailKb = 0L
    var memFreeKb = 0L
    var buffersKb = 0L
    var cachedKb = 0L
    for (line in meminfo.lineSequence()) {
        val parts = line.trim().split(Regex("\\s+"))
        if (parts.size >= 2) {
            when (parts[0]) {
                "MemTotal:" -> memTotalKb = parts[1].toLongOrNull() ?: 0L
                "MemAvailable:" -> memAvailKb = parts[1].toLongOrNull() ?: 0L
                "MemFree:" -> memFreeKb = parts[1].toLongOrNull() ?: 0L
                "Buffers:" -> buffersKb = parts[1].toLongOrNull() ?: 0L
                "Cached:" -> cachedKb = parts[1].toLongOrNull() ?: 0L
            }
        }
    }
    var totalMb = (memTotalKb / 1024L).toInt()
    var usedMb = 0
    val memRow = freeOut.lineSequence().map { it.trim() }.firstOrNull { it.startsWith("Mem:") }
    if (memRow != null) {
        val cols = memRow.split(Regex("\\s+"))
        val t = cols.getOrNull(1)?.toIntOrNull() ?: 0
        val u = cols.getOrNull(2)?.toIntOrNull() ?: 0
        if (t > 0) {
            totalMb = t
            usedMb = u.coerceIn(0, t)
        }
    }
    if (usedMb <= 0 && memTotalKb > 0L) {
        val avail = if (memAvailKb in 1L until memTotalKb) memAvailKb else (memFreeKb + buffersKb + cachedKb).coerceIn(0L, memTotalKb)
        usedMb = ((memTotalKb - avail).coerceAtLeast(0L) / 1024L).toInt()
    }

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

    val lCode = Regex("versionCode=(\\d+)").find(launcherOut)?.groupValues?.getOrNull(1)?.toLongOrNull()
    val lName = Regex("versionName=([^\\s]+)").find(launcherOut)?.groupValues?.getOrNull(1)
    return TvHealthSnapshot(
        ramUsedMb = usedMb,
        ramTotalMb = totalMb,
        storageFree = storageFree,
        storageTotal = storageTotal,
        foregroundApp = focusPkg,
        launcherName = lName,
        launcherCode = lCode,
    )
}

private fun parsePackageList(output: String): List<String> =
    output.lineSequence()
        .map { it.trim() }
        .filter { it.startsWith("package:") }
        .map { it.removePrefix("package:").trim() }
        .filter { it.isNotEmpty() }
        .toList()

private fun normalizeScaleValue(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty() || trimmed.equals("null", ignoreCase = true)) return "1.0"
    val parsed = trimmed.toFloatOrNull() ?: return trimmed
    return when (parsed) {
        0f -> "0"
        0.5f -> "0.5"
        1f -> "1.0"
        else -> trimmed
    }
}

private fun friendlyAppLabel(pkg: String): String {
    when (pkg) {
        "com.amazon.avod", "com.amazon.avod.thirdpartyclient", "com.amazon.firebat" -> return "Prime Video"
        "com.amazon.venezia" -> return "Amazon Appstore"
        "com.amazon.cloud9" -> return "Silk Browser"
        "com.netflix.ninja" -> return "Netflix"
        "com.google.android.youtube.tv", "com.amazon.firetv.youtube" -> return "YouTube"
        "in.startv.hotstar", "in.startv.hotstaronly" -> return "JioHotstar"
        "com.sonyliv", "com.jiotv.sonyliv" -> return "SonyLIV"
        "com.teamsmart.videomanager.tv", "com.liskovsoft.smarttubetv", "com.liskovsoft.smarttubetv.beta" -> return "SmartTube"
    }
    val parts = pkg.split('.').filter { it.isNotBlank() }
    val raw = when {
        parts.isEmpty() -> pkg
        parts.size >= 2 && parts.last().lowercase() in setOf("android", "tv", "app", "mobile", "atv", "leanback") ->
            parts[parts.lastIndex - 1]
        else -> parts.last()
    }
    return raw.replace('_', ' ').replaceFirstChar { ch ->
        if (ch.isLowerCase()) ch.titlecase() else ch.toString()
    }
}

private fun saveScreenshotToGallery(context: Context, pngBytes: ByteArray): Result<String> = runCatching {
    val fileName = "MyTVCleaner_${System.currentTimeMillis()}.png"
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/MyTVCleaner")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("Could not create gallery entry")
        try {
            resolver.openOutputStream(uri)?.use { it.write(pngBytes) }
                ?: error("Could not write screenshot")
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw t
        }
        "Pictures/MyTVCleaner/$fileName"
    } else {
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: context.cacheDir
        val out = File(dir, fileName)
        out.writeBytes(pngBytes)
        out.name
    }
}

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

    var activeTab by remember { mutableStateOf(PowerTab.REMOTE) }
    var statusText by remember { mutableStateOf("Ready") }
    var statusTone by remember { mutableStateOf(StatusTone.NEUTRAL) }
    var busy by remember { mutableStateOf(false) }

    // Speed & Health state
    var health by remember { mutableStateOf<TvHealthSnapshot?>(null) }
    var animScales by remember { mutableStateOf<AnimationScalesSnapshot?>(null) }
    var driftReport by remember { mutableStateOf<DriftCheckSnapshot?>(null) }
    var screenshotBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var screenshotBytes by remember { mutableStateOf<ByteArray?>(null) }
    var confirmReboot by remember { mutableStateOf(false) }
    var confirmInstallFireGlass by remember { mutableStateOf(false) }
    var confirmRemoveFireGlass by remember { mutableStateOf(false) }
    var fireGlassInstalled by remember { mutableStateOf<Boolean?>(null) }
    val isFireOs5 = remember(tv, fireGlassInstalled) {
        val f = tv?.facts
        val detected = f != null &&
            (
                f.manufacturer.contains("amazon", ignoreCase = true) ||
                    f.brand.contains("amazon", ignoreCase = true) ||
                    f.model.startsWith("AFT", ignoreCase = true)
            )
        detected || fireGlassInstalled == true
    }
    var selectedWallpaper by remember { mutableStateOf(FireGlassWallpaper.MIDNIGHT_GLASS) }
    var widgetClockEnabled by remember { mutableStateOf(true) }
    var clock24hEnabled by remember { mutableStateOf(false) }
    var widgetWifiEnabled by remember { mutableStateOf(true) }
    var widgetRamEnabled by remember { mutableStateOf(true) }
    var widgetStorageEnabled by remember { mutableStateOf(true) }
    var fireGlassDockColumns by remember { mutableIntStateOf(5) }
    var showManageFireGlassApps by remember { mutableStateOf(false) }
    var fireGlassApps by remember { mutableStateOf<List<String>?>(null) }
    var fireGlassAppQuery by remember { mutableStateOf("") }
    var fireGlassHiddenPkgs by remember { mutableStateOf<Set<String>>(emptySet()) }
    var fireGlassPinnedPkgs by remember { mutableStateOf<List<String>>(emptyList()) }

    // Remote state
    var keyboardText by remember { mutableStateOf("") }

    // Apps manager state
    var userApps by remember { mutableStateOf<List<String>?>(null) }
    var appSearchQuery by remember { mutableStateOf("") }
    var confirmUninstallPkg by remember { mutableStateOf<String?>(null) }

    // Sideload state
    var sideloadProgress by remember { mutableFloatStateOf(0f) }
    var sideloadingName by remember { mutableStateOf<String?>(null) }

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

    var heldSession by remember(tvId) { mutableStateOf<TvSession?>(null) }
    var heldToken by remember(tvId) { mutableStateOf<SessionHold?>(null) }

    DisposableEffect(tvId) {
        onDispose {
            runCatching { heldToken?.close() }
            heldToken = null
            heldSession = null
        }
    }

    suspend fun ensureHeldSession(): TvSession? {
        val cached = heldSession
        if (cached != null) return cached
        return when (val res = withContext(Dispatchers.IO) { graph.access.session(tvId) }) {
            is AccessResult.Ok -> {
                heldSession = res.session
                heldToken = res.session.hold()
                res.session
            }
            AccessResult.Cancelled -> {
                statusText = "Connection cancelled"
                statusTone = StatusTone.WARNING
                null
            }
            is AccessResult.Failed -> {
                statusText = "Could not connect: ${res.error}"
                statusTone = StatusTone.DANGER
                null
            }
            AccessResult.Unknown -> {
                statusText = "TV not found in saved list"
                statusTone = StatusTone.DANGER
                null
            }
        }
    }

    suspend fun withTvSession(block: suspend (TvSession) -> Unit) {
        val s = ensureHeldSession() ?: return
        try {
            withContext(Dispatchers.IO) { block(s) }
        } catch (t: Throwable) {
            runCatching { heldToken?.close() }
            heldToken = null
            heldSession = null
            throw t
        }
    }

    suspend fun readAnimationScales(s: TvSession): AnimationScalesSnapshot {
        val w = execRaw(s, "settings get global window_animation_scale", timeoutMs = 8_000L).stdout
        val t = execRaw(s, "settings get global transition_animation_scale", timeoutMs = 8_000L).stdout
        val a = execRaw(s, "settings get global animator_duration_scale", timeoutMs = 8_000L).stdout
        return AnimationScalesSnapshot(
            window = normalizeScaleValue(w),
            transition = normalizeScaleValue(t),
            animator = normalizeScaleValue(a),
        )
    }

    fun refreshHealth() {
        if (busy) return
        busy = true
        statusText = "Syncing TV health..."
        statusTone = StatusTone.ACTIVE
        scope.launch {
            try {
                withTvSession { s ->
                    val freeOut = execRaw(s, "free -m").stdout
                    val mem = execRaw(s, "cat /proc/meminfo").stdout
                    val df = execRaw(s, "df -h /data").stdout
                    val focus = execRaw(s, "dumpsys window | grep -E 'mCurrentFocus|mFocusedApp' | head -n 2").stdout
                    val lOut = execRaw(s, "dumpsys package com.gathin.tvhome | grep -E 'versionCode=|versionName=' | head -n 4").stdout
                    health = parseHealth(freeOut, mem, df, focus, lOut)
                    fireGlassInstalled = execRaw(s, "pm path com.microponky.firehome", timeoutMs = 8_000L).stdout.contains("package:")
                    animScales = readAnimationScales(s)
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

    val keyQueue = remember(tvId) { Channel<Pair<Int, String>>(Channel.UNLIMITED) }
    LaunchedEffect(tvId) {
        for (first in keyQueue) {
            val batch = mutableListOf(first)
            delay(110L)
            while (batch.size < 8) {
                val next = keyQueue.tryReceive().getOrNull() ?: break
                batch += next
            }
            val codes = batch.joinToString(" ") { it.first.toString() }
            val summary = if (batch.size == 1) batch[0].second else "${batch.last().second} (×${batch.size})"
            try {
                withTvSession { s ->
                    execRaw(s, "input keyevent $codes", timeoutMs = 8_000L)
                    statusText = "Sent $summary"
                    statusTone = StatusTone.SUCCESS
                }
            } catch (t: Throwable) {
                statusText = "Key failed: ${t.message ?: "error"}"
                statusTone = StatusTone.DANGER
            }
        }
    }

    fun sendKey(keycode: Int, label: String) {
        tapHaptic()
        keyQueue.trySend(keycode to label)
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

    fun applyAnimationPreset(preset: AnimationPreset) {
        if (busy) return
        tapHaptic()
        busy = true
        statusText = "Setting animation speed to ${preset.label} (${preset.scaleLabel})..."
        statusTone = StatusTone.ACTIVE
        scope.launch {
            try {
                val v = preset.scaleValue
                withTvSession { s ->
                    execRaw(s, "settings put global window_animation_scale $v", timeoutMs = 8_000L)
                    execRaw(s, "settings put global transition_animation_scale $v", timeoutMs = 8_000L)
                    execRaw(s, "settings put global animator_duration_scale $v", timeoutMs = 8_000L)
                    animScales = readAnimationScales(s)
                    statusText = "Animation speed set to ${preset.label} (${preset.scaleLabel})"
                    statusTone = StatusTone.SUCCESS
                }
            } catch (t: Throwable) {
                statusText = "Speed update failed: ${t.message ?: "error"}"
                statusTone = StatusTone.DANGER
            } finally {
                busy = false
            }
        }
    }

    fun captureScreenshot() {
        if (busy) return
        tapHaptic()
        busy = true
        statusText = "Capturing TV screen..."
        statusTone = StatusTone.ACTIVE
        scope.launch {
            try {
                val snapPath = RemotePath(RemoteDir.TMP, listOf("cyt_snap.png"))
                withTvSession { s ->
                    execRaw(s, "mkdir -p ${RemoteDir.TMP.path}", timeoutMs = 8_000L)
                    try {
                        execRaw(s, "screencap -p ${snapPath.absolute}", timeoutMs = 15_000L)
                        val bytes = s.pull(snapPath, 12 * 1024 * 1024L)
                        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                            ?: error("Screenshot image could not be decoded")
                        screenshotBytes = bytes
                        screenshotBitmap = decoded
                        statusText = "TV screenshot captured (${bytes.size / 1024} KB)"
                        statusTone = StatusTone.SUCCESS
                    } finally {
                        runCatching { execRaw(s, "rm -f ${snapPath.absolute}", timeoutMs = 8_000L) }
                    }
                }
            } catch (t: Throwable) {
                statusText = "Screenshot failed: ${t.message ?: "error"}"
                statusTone = StatusTone.DANGER
            } finally {
                busy = false
            }
        }
    }

    fun saveCapturedScreenshot() {
        val bytes = screenshotBytes ?: return
        if (busy) return
        tapHaptic()
        busy = true
        statusText = "Saving screenshot to Photos..."
        statusTone = StatusTone.ACTIVE
        scope.launch {
            try {
                val savedPath = withContext(Dispatchers.IO) {
                    saveScreenshotToGallery(context, bytes).getOrThrow()
                }
                statusText = "Saved to $savedPath"
                statusTone = StatusTone.SUCCESS
            } catch (t: Throwable) {
                statusText = "Save failed: ${t.message ?: "error"}"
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
                    val freeOut = execRaw(s, "free -m").stdout
                    val mem = execRaw(s, "cat /proc/meminfo").stdout
                    val df = execRaw(s, "df -h /data").stdout
                    val focus = execRaw(s, "dumpsys window | grep -E 'mCurrentFocus|mFocusedApp' | head -n 2").stdout
                    val lOut = execRaw(s, "dumpsys package com.gathin.tvhome | grep -E 'versionCode=|versionName=' | head -n 4").stdout
                    health = parseHealth(freeOut, mem, df, focus, lOut)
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

    fun loadUserApps() {
        if (busy) return
        tapHaptic()
        busy = true
        statusText = "Loading installed TV apps..."
        statusTone = StatusTone.ACTIVE
        scope.launch {
            try {
                withTvSession { s ->
                    val out = execRaw(s, "pm list packages -3", timeoutMs = 15_000L).stdout
                    val list = parsePackageList(out)
                        .filter { SAFE_PACKAGE_RE.matches(it) }
                        .distinct()
                        .sortedBy { friendlyAppLabel(it).lowercase() }
                    userApps = list
                    statusText = "Loaded ${list.size} user-installed app(s)"
                    statusTone = StatusTone.SUCCESS
                }
            } catch (t: Throwable) {
                statusText = "App list failed: ${t.message ?: "error"}"
                statusTone = StatusTone.DANGER
            } finally {
                busy = false
            }
        }
    }

    fun openApp(pkg: String) {
        if (busy || !SAFE_PACKAGE_RE.matches(pkg)) return
        tapHaptic()
        busy = true
        statusText = "Opening $pkg..."
        statusTone = StatusTone.ACTIVE
        scope.launch {
            try {
                withTvSession { s ->
                    execRaw(s, "monkey -p $pkg -c android.intent.category.LAUNCHER 1", timeoutMs = 10_000L)
                    statusText = "Launched ${friendlyAppLabel(pkg)}"
                    statusTone = StatusTone.SUCCESS
                }
            } catch (t: Throwable) {
                statusText = "Open failed: ${t.message ?: "error"}"
                statusTone = StatusTone.DANGER
            } finally {
                busy = false
            }
        }
    }

    fun stopApp(pkg: String) {
        if (busy || !SAFE_PACKAGE_RE.matches(pkg)) return
        tapHaptic()
        busy = true
        statusText = "Stopping $pkg..."
        statusTone = StatusTone.ACTIVE
        scope.launch {
            try {
                withTvSession { s ->
                    execRaw(s, "am force-stop $pkg", timeoutMs = 10_000L)
                    statusText = "Stopped ${friendlyAppLabel(pkg)}"
                    statusTone = StatusTone.SUCCESS
                }
            } catch (t: Throwable) {
                statusText = "Force-stop failed: ${t.message ?: "error"}"
                statusTone = StatusTone.DANGER
            } finally {
                busy = false
            }
        }
    }

    fun uninstallApp(pkg: String) {
        if (busy || !SAFE_PACKAGE_RE.matches(pkg)) return
        tapHaptic()
        busy = true
        statusText = "Uninstalling $pkg..."
        statusTone = StatusTone.WARNING
        scope.launch {
            try {
                withTvSession { s ->
                    val res = execRaw(s, "pm uninstall $pkg", timeoutMs = 25_000L)
                    if (res.stdout.contains("Success", ignoreCase = true) || res.exit == 0) {
                        userApps = userApps?.filterNot { it == pkg }
                        statusText = "Uninstalled ${friendlyAppLabel(pkg)}"
                        statusTone = StatusTone.SUCCESS
                    } else {
                        statusText = "Uninstall failed: ${res.stdout.trim().ifEmpty { res.stderr.trim() }}"
                        statusTone = StatusTone.DANGER
                    }
                }
            } catch (t: Throwable) {
                statusText = "Uninstall failed: ${t.message ?: "error"}"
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

    fun installFireGlassSafe() {
        if (busy) return
        tapHaptic()
        busy = true
        statusText = "Backing up TV state before installing FireGlass Home..."
        statusTone = StatusTone.ACTIVE
        scope.launch {
            var tempApk: File? = null
            var storedHash: Sha256? = null
            var prevW = "1.0"
            var prevT = "1.0"
            var prevA = "1.0"
            try {
                withTvSession { s ->
                    prevW = execRaw(s, "settings get global window_animation_scale", timeoutMs = 8_000L).stdout.trim().ifEmpty { "1.0" }
                    prevT = execRaw(s, "settings get global transition_animation_scale", timeoutMs = 8_000L).stdout.trim().ifEmpty { "1.0" }
                    prevA = execRaw(s, "settings get global animator_duration_scale", timeoutMs = 8_000L).stdout.trim().ifEmpty { "1.0" }
                    val pkgs = execRaw(s, "pm list packages", timeoutMs = 15_000L).stdout
                    val backupFile = File(context.filesDir, "fireglass-backup-${tvId.value}.txt")
                    backupFile.writeText("window=$prevW\ntransition=$prevT\nanimator=$prevA\n---PACKAGES---\n$pkgs")
                }

                statusText = "Preparing FireGlass Home APK..."
                val (sha, size, file) = withContext(Dispatchers.IO) {
                    val f = File(context.cacheDir, "fireglass-install-${System.currentTimeMillis()}.apk")
                    val digest = MessageDigest.getInstance("SHA-256")
                    var total = 0L
                    context.assets.open("bundled/fireglass-home.apk").use { input ->
                        f.outputStream().use { out ->
                            val buf = ByteArray(32 * 1024)
                            while (true) {
                                val read = input.read(buf)
                                if (read <= 0) break
                                digest.update(buf, 0, read)
                                out.write(buf, 0, read)
                                total += read
                            }
                        }
                    }
                    val hex = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
                    Triple(Sha256(hex), total, f)
                }
                tempApk = file
                storedHash = sha
                val blob = withContext(Dispatchers.IO) { file.inputStream().use { graph.blobs.put(sha, it, size) } }

                statusText = "Installing FireGlass Home (Amazon stock home stays untouched)..."
                withTvSession { s ->
                    when (val outcome = s.installStream(blob, size)) {
                        InstallOutcome.Installed -> Unit
                        is InstallOutcome.Failed -> error("APK install failed (${outcome.code}): ${outcome.detail}")
                    }
                    val verifyPkg = execRaw(s, "pm path com.microponky.firehome", timeoutMs = 10_000L)
                    if (!verifyPkg.stdout.contains("package:")) error("Verification failed: package not found after install")

                    statusText = "Granting READ_LOGS permission..."
                    val grantRes = execRaw(s, "pm grant com.microponky.firehome android.permission.READ_LOGS", timeoutMs = 10_000L)
                    if (grantRes.exit != 0) error("READ_LOGS grant failed (exit ${grantRes.exit}): ${grantRes.stdout}")

                    runCatching {
                        execRaw(s, "pm grant com.microponky.firehome android.permission.PACKAGE_USAGE_STATS", timeoutMs = 8_000L)
                    }
                    runCatching {
                        execRaw(s, "appops set com.microponky.firehome SYSTEM_ALERT_WINDOW allow", timeoutMs = 8_000L)
                    }

                    statusText = "Applying 0.5x snappy speed & launching FireGlass Home..."
                    execRaw(s, "settings put global window_animation_scale 0.5", timeoutMs = 8_000L)
                    execRaw(s, "settings put global transition_animation_scale 0.5", timeoutMs = 8_000L)
                    execRaw(s, "settings put global animator_duration_scale 0.5", timeoutMs = 8_000L)
                    animScales = readAnimationScales(s)
                    execRaw(s, "am start -n com.microponky.firehome/.MainActivity", timeoutMs = 10_000L)
                    fireGlassInstalled = true
                    statusText = "FireGlass Home installed & active! (Stock Fire TV backup saved)"
                    statusTone = StatusTone.SUCCESS
                }
            } catch (t: Throwable) {
                statusText = "Step failed — rolling back automatically..."
                statusTone = StatusTone.WARNING
                runCatching {
                    withTvSession { s ->
                        execRaw(s, "pm uninstall com.microponky.firehome", timeoutMs = 15_000L)
                        execRaw(s, "settings put global window_animation_scale $prevW", timeoutMs = 8_000L)
                        execRaw(s, "settings put global transition_animation_scale $prevT", timeoutMs = 8_000L)
                        execRaw(s, "settings put global animator_duration_scale $prevA", timeoutMs = 8_000L)
                    }
                }
                fireGlassInstalled = false
                statusText = "Rolled back safely: ${t.message ?: "install error"}"
                statusTone = StatusTone.DANGER
            } finally {
                tempApk?.delete()
                storedHash?.let { runCatching { withContext(Dispatchers.IO) { graph.blobs.delete(it) } } }
                busy = false
            }
        }
    }

    fun removeFireGlassSafe() {
        if (busy) return
        tapHaptic()
        busy = true
        statusText = "Removing FireGlass Home & restoring stock Fire TV..."
        statusTone = StatusTone.WARNING
        scope.launch {
            try {
                val backupMap = runCatching {
                    File(context.filesDir, "fireglass-backup-${tvId.value}.txt")
                        .takeIf { it.exists() }
                        ?.readLines()
                        ?.takeWhile { !it.startsWith("---") }
                        ?.mapNotNull { line ->
                            val idx = line.indexOf('=')
                            if (idx > 0) line.substring(0, idx) to line.substring(idx + 1).trim() else null
                        }
                        ?.toMap()
                }.getOrNull().orEmpty()
                val restoreW = backupMap["window"]?.takeIf { it.toFloatOrNull() != null } ?: "1.0"
                val restoreT = backupMap["transition"]?.takeIf { it.toFloatOrNull() != null } ?: "1.0"
                val restoreA = backupMap["animator"]?.takeIf { it.toFloatOrNull() != null } ?: "1.0"
                withTvSession { s ->
                    execRaw(s, "pm uninstall com.microponky.firehome", timeoutMs = 15_000L)
                    execRaw(s, "settings put global window_animation_scale $restoreW", timeoutMs = 8_000L)
                    execRaw(s, "settings put global transition_animation_scale $restoreT", timeoutMs = 8_000L)
                    execRaw(s, "settings put global animator_duration_scale $restoreA", timeoutMs = 8_000L)
                    animScales = readAnimationScales(s)
                    execRaw(s, "am start -n com.amazon.tv.launcher/.ui.HomeActivity_vNext", timeoutMs = 10_000L)
                    fireGlassInstalled = false
                    statusText = "FireGlass removed & stock Fire TV restored!"
                    statusTone = StatusTone.SUCCESS
                }
            } catch (t: Throwable) {
                statusText = "Restore failed: ${t.message ?: "error"}"
                statusTone = StatusTone.DANGER
            } finally {
                busy = false
            }
        }
    }

    fun sendFireGlassConfig(
        extraKey: String,
        extraValue: String,
        progressMsg: String,
        successMsg: String,
        onSuccess: () -> Unit = {},
    ) {
        if (busy) return
        if (!SAFE_CONFIG_VALUE_RE.matches(extraKey) || !SAFE_CONFIG_VALUE_RE.matches(extraValue)) return
        tapHaptic()
        busy = true
        statusText = progressMsg
        statusTone = StatusTone.ACTIVE
        scope.launch {
            try {
                withTvSession { s ->
                    execRaw(
                        s,
                        "am broadcast -n com.microponky.firehome/.ConfigReceiver -a com.microponky.firehome.ACTION_UPDATE_CONFIG --es $extraKey \"$extraValue\"",
                        timeoutMs = 10_000L,
                    )
                    onSuccess()
                    statusText = successMsg
                    statusTone = StatusTone.SUCCESS
                }
            } catch (t: Throwable) {
                statusText = "FireGlass update failed: ${t.message ?: "error"}"
                statusTone = StatusTone.DANGER
            } finally {
                busy = false
            }
        }
    }

    fun applyFireGlassWallpaper(wallpaper: FireGlassWallpaper) {
        sendFireGlassConfig(
            extraKey = "wallpaper",
            extraValue = wallpaper.id,
            progressMsg = "Setting FireGlass wallpaper to ${wallpaper.label}...",
            successMsg = "FireGlass wallpaper set to ${wallpaper.label}",
        ) {
            selectedWallpaper = wallpaper
        }
    }

    fun toggleFireGlassWidget(
        key: String,
        label: String,
        currentlyEnabled: Boolean,
        onUpdate: (Boolean) -> Unit,
    ) {
        val next = !currentlyEnabled
        sendFireGlassConfig(
            extraKey = key,
            extraValue = if (next) "1" else "0",
            progressMsg = if (next) "Enabling FireGlass $label..." else "Hiding FireGlass $label...",
            successMsg = if (next) "$label enabled on FireGlass" else "$label hidden on FireGlass",
        ) {
            onUpdate(next)
        }
    }

    fun setFireGlassDockColumns(columns: Int) {
        if (columns !in 4..6) return
        sendFireGlassConfig(
            extraKey = "dock_columns",
            extraValue = columns.toString(),
            progressMsg = "Setting FireGlass dock to $columns columns...",
            successMsg = "FireGlass dock set to $columns columns",
        ) {
            fireGlassDockColumns = columns
        }
    }

    fun moveFireGlassPinned(index: Int, delta: Int) {
        val target = index + delta
        if (busy || index !in fireGlassPinnedPkgs.indices || target !in fireGlassPinnedPkgs.indices) return
        val nextPinned = fireGlassPinnedPkgs.toMutableList().apply {
            val item = removeAt(index)
            add(target, item)
        }
        val payload = nextPinned.joinToString(",")
        sendFireGlassConfig(
            extraKey = "pinned",
            extraValue = payload,
            progressMsg = "Moving ${friendlyAppLabel(nextPinned[target])} to dock slot #${target + 1}...",
            successMsg = "Moved ${friendlyAppLabel(nextPinned[target])} to dock slot #${target + 1}",
        ) {
            fireGlassPinnedPkgs = nextPinned
        }
    }

    fun hideAmazonBloatInFireGlass() {
        val csv = FireGlassAmazonBloat.joinToString(",")
        sendFireGlassConfig(
            extraKey = "add_hidden",
            extraValue = csv,
            progressMsg = "Hiding Amazon bloat in FireGlass Home...",
            successMsg = "Amazon bloat hidden in FireGlass Home",
        ) {
            fireGlassHiddenPkgs = fireGlassHiddenPkgs + FireGlassAmazonBloat
            fireGlassPinnedPkgs = fireGlassPinnedPkgs.filterNot { it in FireGlassAmazonBloat }
        }
    }

    fun showAllHiddenInFireGlass() {
        sendFireGlassConfig(
            extraKey = "hidden",
            extraValue = "__CLEAR__",
            progressMsg = "Showing all hidden apps in FireGlass Home...",
            successMsg = "All hidden apps restored in FireGlass Home",
        ) {
            fireGlassHiddenPkgs = emptySet()
        }
    }

    fun loadFireGlassApps() {
        if (busy) return
        tapHaptic()
        busy = true
        statusText = "Loading TV apps for FireGlass..."
        statusTone = StatusTone.ACTIVE
        scope.launch {
            try {
                withTvSession { s ->
                    val out = execRaw(s, "pm list packages", timeoutMs = 15_000L).stdout
                    val list = parsePackageList(out)
                        .filter { SAFE_PACKAGE_RE.matches(it) && it != "com.microponky.firehome" }
                        .distinct()
                        .sortedBy { friendlyAppLabel(it).lowercase() }
                    fireGlassApps = list
                    statusText = "Loaded ${list.size} TV package(s) for FireGlass"
                    statusTone = StatusTone.SUCCESS
                }
            } catch (t: Throwable) {
                statusText = "App list failed: ${t.message ?: "error"}"
                statusTone = StatusTone.DANGER
            } finally {
                busy = false
            }
        }
    }

    fun toggleFireGlassHide(pkg: String) {
        if (!SAFE_PACKAGE_RE.matches(pkg)) return
        val currentlyHidden = pkg in fireGlassHiddenPkgs
        if (currentlyHidden) {
            sendFireGlassConfig(
                extraKey = "remove_hidden",
                extraValue = pkg,
                progressMsg = "Showing ${friendlyAppLabel(pkg)} in FireGlass...",
                successMsg = "Shown ${friendlyAppLabel(pkg)} in FireGlass",
            ) {
                fireGlassHiddenPkgs = fireGlassHiddenPkgs - pkg
            }
        } else {
            sendFireGlassConfig(
                extraKey = "add_hidden",
                extraValue = pkg,
                progressMsg = "Hiding ${friendlyAppLabel(pkg)} in FireGlass...",
                successMsg = "Hidden ${friendlyAppLabel(pkg)} in FireGlass",
            ) {
                fireGlassHiddenPkgs = fireGlassHiddenPkgs + pkg
                fireGlassPinnedPkgs = fireGlassPinnedPkgs.filterNot { it == pkg }
            }
        }
    }

    fun toggleFireGlassPin(pkg: String) {
        if (busy || !SAFE_PACKAGE_RE.matches(pkg)) return
        val currentlyPinned = pkg in fireGlassPinnedPkgs
        val nextPinned = if (currentlyPinned) {
            fireGlassPinnedPkgs.filterNot { it == pkg }
        } else {
            (fireGlassPinnedPkgs + pkg).takeLast(6)
        }
        val payload = if (nextPinned.isEmpty()) "__CLEAR__" else nextPinned.joinToString(",")
        tapHaptic()
        busy = true
        statusText = if (currentlyPinned) "Unpinning ${friendlyAppLabel(pkg)}..." else "Pinning ${friendlyAppLabel(pkg)} to FireGlass dock..."
        statusTone = StatusTone.ACTIVE
        scope.launch {
            try {
                withTvSession { s ->
                    if (!currentlyPinned && pkg in fireGlassHiddenPkgs) {
                        execRaw(
                            s,
                            "am broadcast -n com.microponky.firehome/.ConfigReceiver -a com.microponky.firehome.ACTION_UPDATE_CONFIG --es remove_hidden \"$pkg\"",
                            timeoutMs = 10_000L,
                        )
                        fireGlassHiddenPkgs = fireGlassHiddenPkgs - pkg
                    }
                    execRaw(
                        s,
                        "am broadcast -n com.microponky.firehome/.ConfigReceiver -a com.microponky.firehome.ACTION_UPDATE_CONFIG --es pinned \"$payload\"",
                        timeoutMs = 10_000L,
                    )
                    fireGlassPinnedPkgs = nextPinned
                    statusText = if (currentlyPinned) "Unpinned ${friendlyAppLabel(pkg)}" else "Pinned ${friendlyAppLabel(pkg)} to FireGlass dock"
                    statusTone = StatusTone.SUCCESS
                }
            } catch (t: Throwable) {
                statusText = "Pin update failed: ${t.message ?: "error"}"
                statusTone = StatusTone.DANGER
            } finally {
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

    LaunchedEffect(activeTab) {
        if (activeTab == PowerTab.APPS && userApps == null && !busy) {
            loadUserApps()
        }
    }

    if (confirmInstallFireGlass) {
        AlertDialog(
            onDismissRequest = { confirmInstallFireGlass = false },
            containerColor = c.surface2,
            titleContentColor = c.textPrimary,
            textContentColor = c.textSecondary,
            title = { Text("Backup & Install FireGlass Home?", style = CytTheme.type.titleLarge) },
            text = {
                Text(
                    "Saves a backup first, installs FireGlass Home (<60 KB), grants READ_LOGS, and sets 0.5x snappy animations. Amazon's stock home screen is NEVER disabled or removed—if any step fails, it rolls back automatically.",
                    style = CytTheme.type.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmInstallFireGlass = false
                    installFireGlassSafe()
                }) { Text("Backup & Install", color = c.accent, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { confirmInstallFireGlass = false }) { Text("Cancel", color = c.textSecondary) }
            },
        )
    }

    if (confirmRemoveFireGlass) {
        AlertDialog(
            onDismissRequest = { confirmRemoveFireGlass = false },
            containerColor = c.surface2,
            titleContentColor = c.textPrimary,
            textContentColor = c.textSecondary,
            title = { Text("Remove FireGlass & Restore Stock?", style = CytTheme.type.titleLarge) },
            text = {
                Text(
                    "Uninstalls FireGlass Home, resets animation speed to 1.0x, and returns straight to Amazon's stock Fire TV home screen.",
                    style = CytTheme.type.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemoveFireGlass = false
                    removeFireGlassSafe()
                }) { Text("Remove & Restore", color = c.danger, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemoveFireGlass = false }) { Text("Cancel", color = c.textSecondary) }
            },
        )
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

    confirmUninstallPkg?.let { targetPkg ->
        AlertDialog(
            onDismissRequest = { confirmUninstallPkg = null },
            containerColor = c.surface2,
            titleContentColor = c.textPrimary,
            textContentColor = c.textSecondary,
            title = { Text("Uninstall ${friendlyAppLabel(targetPkg)}?", style = CytTheme.type.titleLarge) },
            text = {
                Text(
                    "This removes $targetPkg and its app data from $tvTitle. You can reinstall it later from the Play Store or Sideload tab.",
                    style = CytTheme.type.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmUninstallPkg = null
                    uninstallApp(targetPkg)
                }) { Text("Uninstall", color = c.danger, style = CytTheme.type.labelLarge) }
            },
            dismissButton = {
                TextButton(onClick = { confirmUninstallPkg = null }) {
                    Text("Cancel", color = c.textSecondary, style = CytTheme.type.labelLarge)
                }
            },
        )
    }

    if (showManageFireGlassApps) {
        val allPkgs = fireGlassApps
        val q = fireGlassAppQuery.trim().lowercase()
        val filteredPkgs = remember(allPkgs, q) {
            if (allPkgs == null) emptyList()
            else if (q.isEmpty()) allPkgs
            else allPkgs.filter { pkg ->
                pkg.lowercase().contains(q) || friendlyAppLabel(pkg).lowercase().contains(q)
            }
        }
        AlertDialog(
            onDismissRequest = { showManageFireGlassApps = false },
            containerColor = c.surface2,
            titleContentColor = c.textPrimary,
            textContentColor = c.textSecondary,
            title = { Text("Manage FireGlass Apps", style = CytTheme.type.titleLarge) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (allPkgs == null) "Loading installed TV apps..."
                            else "${filteredPkgs.size} app(s) · ${fireGlassPinnedPkgs.size}/6 pinned",
                            color = c.textTertiary,
                            style = CytTheme.type.bodySmall,
                        )
                        Text(
                            "↻ Refresh",
                            color = if (busy) c.textTertiary else c.accent,
                            style = CytTheme.type.labelMedium,
                            modifier = Modifier
                                .clickable(enabled = !busy, role = Role.Button) { loadFireGlassApps() }
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                        )
                    }
                    if (fireGlassPinnedPkgs.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(CytTheme.shapes.small)
                                .background(c.surface1, CytTheme.shapes.small)
                                .border(1.dp, c.outline, CytTheme.shapes.small)
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                "Pinned Dock Order (Slot 1–6)",
                                color = c.textPrimary,
                                style = CytTheme.type.labelMedium,
                            )
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 152.dp)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                fireGlassPinnedPkgs.forEachIndexed { idx, pinnedPkg ->
                                    PinnedDockOrderRow(
                                        slotNumber = idx + 1,
                                        pkg = pinnedPkg,
                                        canMoveLeft = !busy && idx > 0,
                                        canMoveRight = !busy && idx < fireGlassPinnedPkgs.lastIndex,
                                        enabled = !busy,
                                        onMoveLeft = { moveFireGlassPinned(idx, -1) },
                                        onMoveRight = { moveFireGlassPinned(idx, 1) },
                                        onUnpin = { toggleFireGlassPin(pinnedPkg) },
                                    )
                                }
                            }
                        }
                    }
                    OutlinedTextField(
                        value = fireGlassAppQuery,
                        onValueChange = { fireGlassAppQuery = it },
                        placeholder = {
                            Text(
                                "Filter packages (e.g. amazon, prime)...",
                                color = c.textTertiary,
                                style = CytTheme.type.bodySmall,
                            )
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = CytTheme.shapes.small,
                        textStyle = CytTheme.type.bodyMedium,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = c.textPrimary,
                            unfocusedTextColor = c.textPrimary,
                            focusedContainerColor = c.surface1,
                            unfocusedContainerColor = c.surface1,
                            focusedBorderColor = c.accent,
                            unfocusedBorderColor = c.outlineStrong,
                            cursorColor = c.accent,
                        ),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    )
                    when {
                        allPkgs == null -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(120.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Spinner(size = 24.dp, color = c.accent)
                            }
                        }
                        filteredPkgs.isEmpty() -> {
                            Text(
                                "No matching packages found.",
                                color = c.textTertiary,
                                style = CytTheme.type.bodyMedium,
                                modifier = Modifier.padding(vertical = 12.dp),
                            )
                        }
                        else -> {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 320.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(filteredPkgs, key = { it }) { pkg ->
                                    FireGlassAppRow(
                                        pkg = pkg,
                                        isHidden = pkg in fireGlassHiddenPkgs,
                                        isPinned = pkg in fireGlassPinnedPkgs,
                                        enabled = !busy,
                                        onToggleHide = { toggleFireGlassHide(pkg) },
                                        onTogglePin = { toggleFireGlassPin(pkg) },
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showManageFireGlassApps = false }) {
                    Text("Done", color = c.accent, style = CytTheme.type.labelLarge)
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
        Gap(14.dp)

        // Live status strip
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
                    .clickable(enabled = !busy, role = Role.Button) {
                        if (activeTab == PowerTab.APPS) loadUserApps() else refreshHealth()
                    }
                    .padding(start = 12.dp, top = 4.dp, bottom = 4.dp),
            )
        }

        Gap(12.dp)

        // 4-tab segmented bar
        PowerTabBar(
            selected = activeTab,
            onSelect = { tab ->
                tapHaptic()
                activeTab = tab
            },
        )

        Gap(16.dp)

        when (activeTab) {
            PowerTab.REMOTE -> {
                // Tactile Wi-Fi Remote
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
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            RemotePillButton("Settings", Modifier.weight(1f)) { sendKey(176, "Settings") }
                            RemotePillButton("Inputs", Modifier.weight(1f)) { sendKey(178, "Inputs") }
                        }
                    }
                }

                Gap(16.dp)

                // Phone Keyboard -> TV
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
            }

            PowerTab.SPEED -> {
                // Live TV Health
                PowerCard(title = "Live TV Health") {
                    val h = health
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        MetricBlock(
                            "RAM Used",
                            if (h != null && h.ramTotalMb > 0) "${h.ramUsedMb} / ${h.ramTotalMb} MB" else "--",
                        )
                        MetricBlock(
                            "Free Storage",
                            if (h != null) "${h.storageFree} / ${h.storageTotal}" else "--",
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Active app: ${h?.foregroundApp ?: "--"}",
                        color = c.textTertiary,
                        style = CytTheme.type.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    val lCode = h?.launcherCode
                    val lLabel = when {
                        isFireOs5 && fireGlassInstalled == true -> "FireGlass Home v1.3.1 (Active ✓)"
                        isFireOs5 -> "Fire OS · Stock Home"
                        lCode == null -> "TV Launcher: checking..."
                        lCode >= PinnedLauncher.VERSION_CODE -> "TV Launcher: v${h.launcherName ?: "?"} (latest ✓)"
                        else -> "TV Launcher: v${h.launcherName ?: "?"} (bundled latest: v${PinnedLauncher.VERSION_NAME})"
                    }
                    val lColor = when {
                        isFireOs5 && fireGlassInstalled == true -> c.success
                        isFireOs5 -> c.warning
                        lCode != null && lCode >= PinnedLauncher.VERSION_CODE -> c.success
                        else -> c.warning
                    }
                    Text(
                        lLabel,
                        color = lColor,
                        style = CytTheme.type.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(14.dp))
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
                                label = "Safe Reboot TV",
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

                if (isFireOs5) {
                    Gap(16.dp)

                    PowerCard(title = "FireGlass Home (Fire OS · Safe)") {
                    Text(
                        if (fireGlassInstalled == true)
                            "FireGlass Home is installed. Amazon's stock launcher stays untouched—tap Fire TV tile on screen or Remove below anytime."
                        else
                            "Ultra-light liquid glass home screen for Fire OS. Saves a backup first, verifies every step, and rolls back automatically on error.",
                        color = c.textSecondary,
                        style = CytTheme.type.bodySmall,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PrimaryButton(
                            text = if (fireGlassInstalled == true) "Reinstall / Update" else "Backup & Install",
                            enabled = !busy,
                            onClick = { confirmInstallFireGlass = true },
                            modifier = Modifier.weight(1f),
                        )
                        if (fireGlassInstalled == true) {
                            SecondaryButton(
                                text = "Restore Stock",
                                enabled = !busy,
                                onClick = { confirmRemoveFireGlass = true },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    if (fireGlassInstalled == true) {
                        Spacer(Modifier.height(14.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(c.outline),
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            "Customize FireGlass Home",
                            color = c.textPrimary,
                            style = CytTheme.type.labelLarge,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Wallpaper Theme",
                            color = c.textTertiary,
                            style = CytTheme.type.bodySmall,
                        )
                        Spacer(Modifier.height(8.dp))
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FireGlassWallpaper.entries.chunked(3).forEach { rowItems ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    rowItems.forEach { wallpaper ->
                                        val selected = selectedWallpaper == wallpaper
                                        val shape = CytTheme.shapes.small
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(shape)
                                                .glass(shape, if (selected) CytTheme.highlight else CytTheme.glass)
                                                .clickable(enabled = !busy, role = Role.Button) {
                                                    applyFireGlassWallpaper(wallpaper)
                                                }
                                                .padding(vertical = 10.dp, horizontal = 6.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(width = 28.dp, height = 12.dp)
                                                    .clip(CytTheme.shapes.pill)
                                                    .background(
                                                        Brush.linearGradient(
                                                            listOf(wallpaper.swatchPrimary, wallpaper.swatchAccent),
                                                        ),
                                                    )
                                                    .border(
                                                        1.dp,
                                                        if (selected) c.accent else c.outlineStrong,
                                                        CytTheme.shapes.pill,
                                                    ),
                                            )
                                            Text(
                                                wallpaper.label,
                                                color = if (selected) c.accent else c.textPrimary,
                                                style = CytTheme.type.labelMedium,
                                                textAlign = TextAlign.Center,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "Live Widgets",
                            color = c.textTertiary,
                            style = CytTheme.type.bodySmall,
                        )
                        Spacer(Modifier.height(8.dp))
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                FireGlassOptionChip(
                                    label = "Clock",
                                    selected = widgetClockEnabled,
                                    enabled = !busy,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        toggleFireGlassWidget("widget_clock", "Clock", widgetClockEnabled) {
                                            widgetClockEnabled = it
                                        }
                                    },
                                )
                                FireGlassOptionChip(
                                    label = "24h",
                                    selected = clock24hEnabled,
                                    enabled = !busy,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        toggleFireGlassWidget("clock_24h", "24h Clock", clock24hEnabled) {
                                            clock24hEnabled = it
                                        }
                                    },
                                )
                                FireGlassOptionChip(
                                    label = "Wi-Fi",
                                    selected = widgetWifiEnabled,
                                    enabled = !busy,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        toggleFireGlassWidget("widget_wifi", "Wi-Fi", widgetWifiEnabled) {
                                            widgetWifiEnabled = it
                                        }
                                    },
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                FireGlassOptionChip(
                                    label = "RAM",
                                    selected = widgetRamEnabled,
                                    enabled = !busy,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        toggleFireGlassWidget("widget_ram", "RAM", widgetRamEnabled) {
                                            widgetRamEnabled = it
                                        }
                                    },
                                )
                                FireGlassOptionChip(
                                    label = "Storage",
                                    selected = widgetStorageEnabled,
                                    enabled = !busy,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        toggleFireGlassWidget("widget_storage", "Storage", widgetStorageEnabled) {
                                            widgetStorageEnabled = it
                                        }
                                    },
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "Dock Columns",
                            color = c.textTertiary,
                            style = CytTheme.type.bodySmall,
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(4, 5, 6).forEach { cols ->
                                FireGlassOptionChip(
                                    label = "$cols Columns",
                                    selected = fireGlassDockColumns == cols,
                                    enabled = !busy,
                                    modifier = Modifier.weight(1f),
                                    onClick = { setFireGlassDockColumns(cols) },
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            GlassActionPill(
                                label = "Hide Amazon Bloat",
                                tint = c.onWarningContainer,
                                fill = c.warningContainer,
                                borderColor = c.warning.copy(alpha = 0.45f),
                                enabled = !busy,
                                modifier = Modifier.weight(1f),
                                onClick = { hideAmazonBloatInFireGlass() },
                            )
                            GlassActionPill(
                                label = "Show All Hidden",
                                tint = c.accent,
                                fill = c.surface2,
                                borderColor = c.accent.copy(alpha = 0.45f),
                                enabled = !busy,
                                modifier = Modifier.weight(1f),
                                onClick = { showAllHiddenInFireGlass() },
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        SecondaryButton(
                            text = "Manage FireGlass Apps & Dock",
                            enabled = !busy,
                            onClick = {
                                tapHaptic()
                                showManageFireGlassApps = true
                                if (fireGlassApps == null) loadFireGlassApps()
                            },
                        )
                    }
                }
                }

                Gap(16.dp)

                // TV Fluency & Animation Speed Tuner
                PowerCard(title = "TV Fluency & Animation Speed") {
                    val scales = animScales
                    val activePreset = scales?.matchingPreset()
                    Text(
                        "Make menus and app transitions feel snappier. Changes apply instantly and are 100% reversible.",
                        color = c.textSecondary,
                        style = CytTheme.type.bodyMedium,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (scales != null) {
                            "Current scales · Window ${scales.window}x · Transition ${scales.transition}x · Animator ${scales.animator}x"
                        } else {
                            "Current scales · Reading..."
                        },
                        color = c.textTertiary,
                        style = CytTheme.type.bodySmall,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AnimationPreset.entries.forEach { preset ->
                            val selected = activePreset == preset
                            val shape = CytTheme.shapes.small
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(shape)
                                    .glass(shape, if (selected) CytTheme.highlight else CytTheme.glass)
                                    .clickable(enabled = !busy, role = Role.Button) {
                                        applyAnimationPreset(preset)
                                    }
                                    .padding(vertical = 10.dp, horizontal = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    preset.label,
                                    color = if (selected) c.accent else c.textPrimary,
                                    style = CytTheme.type.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    preset.scaleLabel,
                                    color = if (selected) c.textPrimary else c.textTertiary,
                                    style = CytTheme.type.bodySmall,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                Gap(16.dp)

                // 1-Tap Live TV Screenshot
                PowerCard(title = "Live TV Screenshot") {
                    Text(
                        "Capture what is currently on your TV screen and save it straight to your phone's Photos.",
                        color = c.textSecondary,
                        style = CytTheme.type.bodyMedium,
                    )
                    Spacer(Modifier.height(12.dp))
                    val bmp = screenshotBitmap
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(CytTheme.shapes.small)
                            .background(c.surface1)
                            .border(1.dp, c.outlineStrong, CytTheme.shapes.small),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (bmp != null) {
                            Image(
                                bitmap = bmp,
                                contentDescription = "Live TV screenshot",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Fit,
                            )
                        } else {
                            Text(
                                "16:9 Live Preview · Tap Capture below",
                                color = c.textTertiary,
                                style = CytTheme.type.bodySmall,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PrimaryButton(
                            text = if (bmp == null) "Capture TV Screen" else "Recapture",
                            onClick = { captureScreenshot() },
                            modifier = Modifier.weight(1f),
                            enabled = !busy,
                            guardObscured = false,
                        )
                        if (screenshotBytes != null) {
                            SecondaryButton(
                                text = "Save to Photos",
                                onClick = { saveCapturedScreenshot() },
                                modifier = Modifier.weight(1f),
                                enabled = !busy,
                            )
                        }
                    }
                }
            }

            PowerTab.APPS -> {
                PowerCard(title = "Installed TV Apps") {
                    val apps = userApps
                    val query = appSearchQuery.trim().lowercase()
                    val filtered = remember(apps, query) {
                        if (apps == null) emptyList()
                        else if (query.isEmpty()) apps
                        else apps.filter { pkg ->
                            pkg.lowercase().contains(query) ||
                                friendlyAppLabel(pkg).lowercase().contains(query)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (apps == null) "Tap Refresh to load user apps"
                            else "${filtered.size} of ${apps.size} user-installed app(s)",
                            color = c.textSecondary,
                            style = CytTheme.type.bodySmall,
                        )
                        Text(
                            "↻ Refresh",
                            color = if (busy) c.textTertiary else c.accent,
                            style = CytTheme.type.labelMedium,
                            modifier = Modifier
                                .clickable(enabled = !busy, role = Role.Button) { loadUserApps() }
                                .padding(vertical = 4.dp, horizontal = 6.dp),
                        )
                    }

                    Spacer(Modifier.height(10.dp))

                    OutlinedTextField(
                        value = appSearchQuery,
                        onValueChange = { appSearchQuery = it },
                        placeholder = {
                            Text(
                                "Search installed packages...",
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
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    )

                    Spacer(Modifier.height(12.dp))

                    when {
                        apps == null -> {
                            SecondaryButton(
                                text = "Load Installed Apps",
                                onClick = { loadUserApps() },
                                enabled = !busy,
                            )
                        }
                        filtered.isEmpty() -> {
                            Text(
                                if (apps.isEmpty()) "No third-party apps found on $tvTitle."
                                else "No apps match \"$appSearchQuery\".",
                                color = c.textTertiary,
                                style = CytTheme.type.bodyMedium,
                                modifier = Modifier.padding(vertical = 8.dp),
                            )
                        }
                        else -> {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                filtered.forEach { pkg ->
                                    InstalledAppRow(
                                        pkg = pkg,
                                        enabled = !busy,
                                        onOpen = { openApp(pkg) },
                                        onStop = { stopApp(pkg) },
                                        onUninstall = {
                                            tapHaptic()
                                            confirmUninstallPkg = pkg
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            PowerTab.SIDELOAD -> {
                // 1-Tap APK Sideloader
                PowerCard(title = "1-Tap APK Sideloader") {
                    Text(
                        "Pick any .apk file on your phone and stream-install it straight to your TV over Wi-Fi. Temporary files are cleaned automatically.",
                        color = c.textSecondary,
                        style = CytTheme.type.bodyMedium,
                    )
                    if (sideloadingName != null) {
                        Spacer(Modifier.height(12.dp))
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
            }
        }

        Gap(24.dp)
    }
}

@Composable
private fun PowerTabBar(
    selected: PowerTab,
    onSelect: (PowerTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = CytTheme.colors
    val track = CytTheme.shapes.pill
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(c.surface1, track)
            .border(1.dp, c.outline, track)
            .padding(4.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        PowerTab.entries.forEach { tab ->
            val isSelected = tab == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 42.dp)
                    .clip(track)
                    .then(if (isSelected) Modifier.glass(track, CytTheme.highlight) else Modifier)
                    .selectable(
                        selected = isSelected,
                        role = Role.Tab,
                        onClick = { onSelect(tab) },
                    )
                    .padding(horizontal = 4.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = tab.label,
                    color = if (isSelected) c.primary else c.textSecondary,
                    style = CytTheme.type.labelMedium,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun InstalledAppRow(
    pkg: String,
    enabled: Boolean,
    onOpen: () -> Unit,
    onStop: () -> Unit,
    onUninstall: () -> Unit,
) {
    val c = CytTheme.colors
    val shape = CytTheme.shapes.row
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.surface1, shape)
            .border(1.dp, c.outline, shape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                friendlyAppLabel(pkg),
                color = c.textPrimary,
                style = CytTheme.type.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                pkg,
                color = c.textTertiary,
                style = CytTheme.type.mono,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CompactAppPill(
                label = "Open",
                tint = c.accent,
                fill = c.surface2,
                borderColor = c.accent.copy(alpha = 0.45f),
                enabled = enabled,
                modifier = Modifier.weight(1f),
                onClick = onOpen,
            )
            CompactAppPill(
                label = "Stop",
                tint = c.onWarningContainer,
                fill = c.warningContainer,
                borderColor = c.warning.copy(alpha = 0.45f),
                enabled = enabled,
                modifier = Modifier.weight(1f),
                onClick = onStop,
            )
            CompactAppPill(
                label = "Uninstall",
                tint = c.onDangerContainer,
                fill = c.dangerContainer,
                borderColor = c.danger.copy(alpha = 0.45f),
                enabled = enabled,
                modifier = Modifier.weight(1f),
                onClick = onUninstall,
            )
        }
    }
}

@Composable
private fun CompactAppPill(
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
            .height(34.dp)
            .clip(shape)
            .background(if (enabled) fill else c.surface3, shape)
            .border(1.dp, if (enabled) borderColor else c.outline, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp),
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

@Composable
private fun FireGlassAppRow(
    pkg: String,
    isHidden: Boolean,
    isPinned: Boolean,
    enabled: Boolean,
    onToggleHide: () -> Unit,
    onTogglePin: () -> Unit,
) {
    val c = CytTheme.colors
    val shape = CytTheme.shapes.row
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.surface1, shape)
            .border(1.dp, c.outline, shape)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                friendlyAppLabel(pkg),
                color = if (isHidden) c.textTertiary else c.textPrimary,
                style = CytTheme.type.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                pkg,
                color = c.textTertiary,
                style = CytTheme.type.mono,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CompactAppPill(
                label = if (isHidden) "Show" else "Hide",
                tint = if (isHidden) c.onSuccessContainer else c.onWarningContainer,
                fill = if (isHidden) c.successContainer else c.warningContainer,
                borderColor = (if (isHidden) c.success else c.warning).copy(alpha = 0.45f),
                enabled = enabled,
                modifier = Modifier.weight(1f),
                onClick = onToggleHide,
            )
            CompactAppPill(
                label = if (isPinned) "Pinned ✓" else "Pin",
                tint = if (isPinned) c.onSuccessContainer else c.accent,
                fill = if (isPinned) c.successContainer else c.surface2,
                borderColor = (if (isPinned) c.success else c.accent).copy(alpha = 0.45f),
                enabled = enabled,
                modifier = Modifier.weight(1f),
                onClick = onTogglePin,
            )
        }
    }
}

@Composable
private fun PinnedDockOrderRow(
    slotNumber: Int,
    pkg: String,
    canMoveLeft: Boolean,
    canMoveRight: Boolean,
    enabled: Boolean,
    onMoveLeft: () -> Unit,
    onMoveRight: () -> Unit,
    onUnpin: () -> Unit,
) {
    val c = CytTheme.colors
    val shape = CytTheme.shapes.small
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.surface2, shape)
            .border(1.dp, c.outline, shape)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            "#$slotNumber",
            color = c.accent,
            style = CytTheme.type.labelMedium,
            modifier = Modifier.width(24.dp),
        )
        Text(
            friendlyAppLabel(pkg),
            color = c.textPrimary,
            style = CytTheme.type.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        CompactAppPill(
            label = "◀",
            tint = c.textPrimary,
            fill = c.surface1,
            borderColor = c.outlineStrong,
            enabled = canMoveLeft,
            modifier = Modifier.width(34.dp),
            onClick = onMoveLeft,
        )
        CompactAppPill(
            label = "▶",
            tint = c.textPrimary,
            fill = c.surface1,
            borderColor = c.outlineStrong,
            enabled = canMoveRight,
            modifier = Modifier.width(34.dp),
            onClick = onMoveRight,
        )
        CompactAppPill(
            label = "✕",
            tint = c.onDangerContainer,
            fill = c.dangerContainer,
            borderColor = c.danger.copy(alpha = 0.45f),
            enabled = enabled,
            modifier = Modifier.width(34.dp),
            onClick = onUnpin,
        )
    }
}

@Composable
private fun FireGlassOptionChip(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val c = CytTheme.colors
    val shape = CytTheme.shapes.small
    Row(
        modifier = modifier
            .height(38.dp)
            .clip(shape)
            .glass(shape, if (selected) CytTheme.highlight else CytTheme.glass)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(
                    when {
                        !enabled -> c.textTertiary
                        selected -> c.success
                        else -> c.outlineStrong
                    },
                ),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            label,
            color = when {
                !enabled -> c.textTertiary
                selected -> c.accent
                else -> c.textPrimary
            },
            style = CytTheme.type.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
