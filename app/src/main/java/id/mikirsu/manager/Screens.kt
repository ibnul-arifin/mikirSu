@file:OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)

package id.mikirsu.manager

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

@Composable
private fun Pane(shape: Shape, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.surfaceContainer, content: @Composable () -> Unit) =
    Box(modifier.fillMaxWidth().clip(shape).background(color)) { content() }

@Composable
private fun Chip(text: String, sel: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Box(
        Modifier.press(RoundedCornerShape(20.dp), onClick).background(if (sel) cs.onSurface else Color.Transparent)
            .border(1.5.dp, if (sel) cs.onSurface else cs.surfaceContainerHigh, RoundedCornerShape(20.dp))
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) { Text(text, color = if (sel) cs.surface else cs.onSurface, fontWeight = FontWeight.SemiBold, fontSize = 14.sp) }
}

@Composable
private fun SearchBox(v: String, hint: String, on: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().height(52.dp).clip(CircleShape).background(cs.surfaceContainer).padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Ic("search", tint = cs.onSurfaceVariant)
        Spacer(Modifier.width(10.dp))
        Box {
            if (v.isEmpty()) Text(hint, color = cs.onSurfaceVariant)
            BasicTextField(
                v, on, singleLine = true, modifier = Modifier.fillMaxWidth(),
                textStyle = TextStyle(color = cs.onSurface, fontSize = 16.sp), cursorBrush = SolidColor(cs.primary)
            )
        }
    }
}

@Composable
private fun NeedInstall(vm: VM) {
    val cs = MaterialTheme.colorScheme
    Pane(RoundedCornerShape(28.dp), Modifier.padding(top = 8.dp), cs.tertiaryContainer) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Manager belum terpasang", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = cs.onTertiaryContainer)
            Text("Patch dulu image boot di Beranda agar root aktif, lalu halaman ini bisa dipakai.", color = cs.onTertiaryContainer, fontSize = 14.sp)
            PillBtn("patch", "Buka Patch") { vm.tab = 0; vm.showPatch = true }
        }
    }
}

// ================= BERANDA =================
@Composable
fun Home(vm: VM) {
    val cs = MaterialTheme.colorScheme
    var menu by remember { mutableStateOf(false) }
    val i = vm.info
    LazyColumn(
        Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 120.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(key = "top") {
            Column {
                TopBar(right = {
                    if (vm.installed) Box {
                        IconBtn("power") { menu = true }
                        DropdownMenu(menu, { menu = false }) {
                            listOf(
                                "Mulai ulang" to "", "Mulai ulang cepat" to "soft", "Reboot paksa" to "force",
                                "Mulai ulang ke Recovery" to "recovery", "Mulai ulang ke Bootloader" to "bootloader",
                                "Mulai ulang ke Download" to "download", "Mulai ulang ke EDL" to "edl"
                            ).forEach { (t, m) -> DropdownMenuItem(text = { Text(t) }, onClick = { menu = false; vm.reboot(m, t) }) }
                        }
                    }
                })
                Row(Modifier.padding(start = 4.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Image(painterResource(R.drawable.logo), null, Modifier.size(48.dp).clip(CircleShape), contentScale = ContentScale.Crop)
                    Text("mikirSU", fontSize = 34.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        item(key = "hero") { if (vm.installed) Hero(vm) else NotInstalledCard(vm) }
        if (!vm.installed) item(key = "lkm") { LkmDiag(vm) }
        if (vm.installed) {
            item(key = "stats") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatCard(vm.apps.count { it.allowed }, "Superuser", rs(28, 8, 28, 28), Modifier.weight(1f)) { vm.tab = 1 }
                    StatCard(vm.mods.size, "Modul", rs(8, 28, 28, 28), Modifier.weight(1f)) { vm.tab = 2 }
                }
            }
            item(key = "health") { Health(vm.health) }
            i?.tripped?.let { tr -> item(key = "trip") { TripCard(vm, tr) } }
        }
        item(key = "info") {
            Pane(RoundedCornerShape(28.dp)) {
                Column(Modifier.padding(horizontal = 18.dp, vertical = 6.dp)) {
                    val cert = remember { Backend.apkCert() }
                    val rows = (if (vm.installed) listOf(
                        "Versi manajer" to (i?.manager ?: "-"), "Versi kernel" to (i?.kernel ?: "-"),
                        "ksud" to (i?.ksud ?: "-"), "SELinux" to (i?.selinux ?: "-"),
                        "Pelindung bootloop" to if (i?.guard == true) "Terpasang" else "Belum",
                        "Tombol darurat" to if (i?.keys == true) "Aktif" else "Mati",
                        "Fingerprint" to (i?.fingerprint ?: "-")
                    ) else listOf("Versi manajer" to (i?.manager ?: BuildConfig.VERSION_NAME), "Versi kernel" to (i?.kernel ?: System.getProperty("os.version").orEmpty()))) +
                        listOf("Tanda tangan APK" to (cert?.let { "${it.second.take(16)}… (${if (Backend.certMismatch() == null) "cocok" else "TIDAK cocok"})" } ?: "-"))
                    rows.forEach { (k, v) ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 13.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(k, color = cs.onSurfaceVariant, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Spacer(Modifier.width(16.dp))
                            Text(v, Modifier.weight(1f), textAlign = TextAlign.End, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LkmDiag(vm: VM) {
    val cs = MaterialTheme.colorScheme
    val active = vm.info?.lkmActive == true
    Pane(RoundedCornerShape(24.dp), color = if (active) cs.secondaryContainer else cs.surfaceContainer) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Ic(if (active) "check" else "info", tint = if (active) cs.onSecondaryContainer else cs.onSurfaceVariant)
            Column(Modifier.weight(1f)) {
                Text(
                    if (active) "Modul kernel mikirSU aktif" else "Modul kernel belum terdeteksi aktif",
                    fontWeight = FontWeight.Bold, fontSize = 14.sp,
                    color = if (active) cs.onSecondaryContainer else cs.onSurfaceVariant
                )
                Text(
                    if (active) "Kernel mengenali modul ini (ksud: ${vm.info?.ksud}). Kalau status di atas masih \"Tidak terpasang\", tunggu beberapa saat lalu ketuk kartu status untuk memindai ulang."
                    else "Query ke kernel tidak menjawab (versi 0). Kalau kamu baru saja reboot pakai hasil patch baru, modulnya mungkin gagal termuat (bukan soal izin, murni soal kernel).",
                    fontSize = 12.sp, color = if (active) cs.onSecondaryContainer else cs.onSurfaceVariant
                )
            }
        }
    }
}

private fun cookiePath(size: Size): Path {
    val p = Path(); val n = 9; val steps = 220
    val cx = size.width / 2; val cy = size.height / 2
    val r0 = size.minDimension / 2 / 1.08f
    for (k in 0..steps) {
        val a = k * 2 * Math.PI / steps
        val rr = r0 * (1f + 0.08f * Math.cos(n * a).toFloat())
        val x = cx + rr * Math.cos(a).toFloat(); val y = cy + rr * Math.sin(a).toFloat()
        if (k == 0) p.moveTo(x, y) else p.lineTo(x, y)
    }
    p.close(); return p
}

@Composable
private fun NotInstalledCard(vm: VM) {
    val cs = MaterialTheme.colorScheme
    val src = remember { MutableInteractionSource() }
    val pr by src.collectIsPressedAsState()
    val r by animateDpAsState(if (pr) 44.dp else 32.dp, label = "r")
    val inf = rememberInfiniteTransition(label = "ni")
    val rot by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(16000, easing = LinearEasing)), label = "rot")
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(r)).background(cs.primaryContainer)
            .clickable(interactionSource = src, indication = ripple()) { vm.showPatch = true }.padding(24.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Box(Modifier.size(88.dp), Alignment.Center) {
            Canvas(Modifier.fillMaxSize().graphicsLayer { rotationZ = rot }) { drawPath(cookiePath(size), cs.primary) }
            Ic("wand", tint = cs.onPrimary, size = 36.dp)
        }
        Column {
            Text("Tidak terpasang", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = cs.onPrimaryContainer)
            Text("Ketuk untuk memasang", fontSize = 15.sp, color = cs.onPrimaryContainer.copy(alpha = 0.8f))
        }
    }
}

@Composable
private fun StatCard(n: Int, label: String, shape: Shape, mod: Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(mod.press(shape, onClick).background(cs.surfaceContainer).padding(18.dp)) {
        Text("$n", fontSize = 34.sp, fontWeight = FontWeight.Bold)
        Text(label, color = cs.onSurfaceVariant, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun Health(score: Int) {
    val cs = MaterialTheme.colorScheme
    val a by animateFloatAsState(score / 100f, tween(900), label = "health")
    Pane(RoundedCornerShape(28.dp)) {
        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(Modifier.size(72.dp), Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val st = Stroke(width = 11f, cap = StrokeCap.Round)
                    val tl = Offset(8f, 8f); val sz = Size(size.width - 16f, size.height - 16f)
                    drawArc(cs.surfaceContainerHighest, 0f, 360f, false, tl, sz, style = st)
                    drawArc(cs.primary, -90f, 360f * a, false, tl, sz, style = st)
                }
                Text("$score", fontWeight = FontWeight.Bold, fontSize = 20.sp)
            }
            Column {
                Text("Skor kesehatan", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text(
                    when { score >= 80 -> "Sistem sehat"; score >= 50 -> "Perlu perhatian"; else -> "Rentan" },
                    color = cs.onSurfaceVariant, fontSize = 13.sp
                )
            }
        }
    }
}

@Composable
private fun TripCard(vm: VM, tr: Tripped) {
    val cs = MaterialTheme.colorScheme
    Pane(RoundedCornerShape(28.dp), color = cs.tertiaryContainer) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Pelindung bootloop aktif", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = cs.onTertiaryContainer)
            Text(
                "${tr.mods.size} modul dimatikan otomatis setelah boot gagal berulang: ${tr.mods.joinToString(", ")}. " +
                    "Aktifkan separuh dulu; kalau macet lagi, pelakunya ada di separuh itu.",
                color = cs.onTertiaryContainer, fontSize = 13.sp
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PillBtn("refresh", "Pulihkan semua") { vm.restoreTripped(tr.mods) }
                if (tr.mods.size > 1) PillBtn("layers", "Pulihkan separuh") { vm.restoreTripped(tr.mods.take((tr.mods.size + 1) / 2)) }
                PillBtn("check", "Biarkan") { vm.dismissTripped() }
            }
        }
    }
}

@Composable
private fun Hero(vm: VM) {
    val cs = MaterialTheme.colorScheme
    val src = remember { MutableInteractionSource() }
    val pr by src.collectIsPressedAsState()
    val r by animateDpAsState(if (pr) 44.dp else 30.dp, label = "r")
    val inf = rememberInfiniteTransition(label = "hero")
    val rot by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(30000, easing = LinearEasing)), label = "rot")
    val pulse by inf.animateFloat(0.96f, 1.05f, infiniteRepeatable(tween(2500, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pu")
    val sweep by inf.animateFloat(-0.3f, 1.3f, infiniteRepeatable(tween(1000, easing = LinearEasing)), label = "sw")
    val ok = vm.installed
    Box(
        Modifier.fillMaxWidth().aspectRatio(1.6f).clip(RoundedCornerShape(r)).background(if (ok) cs.primary else cs.errorContainer)
            .clickable(interactionSource = src, indication = ripple()) { vm.showPatch = true }
    ) {
        val fg = if (ok) cs.onPrimary else cs.onErrorContainer
        val col = fg.copy(alpha = 0.22f)
        Canvas(Modifier.fillMaxSize()) {
            val c = Offset(size.width * 0.82f, size.height * 0.28f)
            drawCircle(col, size.height * 0.55f * pulse, c, style = Stroke(3f))
            rotate(rot, c) { drawCircle(col, size.height * 0.42f, c, style = Stroke(3f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(16f, 16f)))) }
            drawCircle(col, size.height * 0.17f, c)
        }
        if (vm.scanning) Box(Modifier.fillMaxSize().drawBehind {
            val x = size.width * sweep
            drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.5f), Color.Transparent), startX = x - 120f, endX = x + 120f))
        })
        Column(Modifier.fillMaxSize().padding(18.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Box(Modifier.clip(RoundedCornerShape(9.dp)).background(fg).padding(horizontal = 10.dp, vertical = 5.dp)) {
                Text(if (ok) "LKM" else "BELUM PATCH", color = if (ok) cs.primary else cs.errorContainer, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
            Column {
                Text(
                    when { vm.scanning -> "Memeriksa…"; ok -> "Berfungsi"; else -> "Tidak terpasang" },
                    fontSize = 34.sp, fontWeight = FontWeight.Bold, color = fg
                )
                Text(
                    if (ok) "Versi: ${vm.info?.manager}  ·  ketuk untuk patch" else "Ketuk untuk patch dan pasang",
                    fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = fg
                )
            }
        }
    }
}

// ================= SHEET PATCH =================
@Composable
fun PatchSheet(vm: VM) {
    val cs = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    val root = vm.installed
    val fromDevice = root && vm.patchSrc == null
    LaunchedEffect(Unit) { vm.runPreflight() }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) {
            val n = ctx.contentResolver.query(u, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(c.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)) else null
            } ?: "image.img"
            vm.pickPatch(u, n)
        }
    }
    ModalBottomSheet(onDismissRequest = { if (!vm.patching) vm.showPatch = false }, containerColor = cs.surface) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(if (root) "Patch" else "Pasang", fontSize = 28.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 6.dp))
            if (Sh.ksud == null) Pane(RoundedCornerShape(20.dp), color = cs.errorContainer) {
                Text("libksud.so tidak ada di APK ini. Build lewat GitHub Actions.", Modifier.padding(14.dp), color = cs.onErrorContainer, fontSize = 13.sp)
            }
            Pane(rs(26, 26, 8, 8)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Sumber", fontWeight = FontWeight.Bold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (root) Chip("Dari perangkat", vm.patchSrc == null) { vm.pickPatch(null, ""); vm.patchFlash = vm.patchFlash }
                        Chip(if (vm.patchSrc != null) vm.patchName else "Pilih boot.img / init_boot.img", vm.patchSrc != null) { pick.launch(arrayOf("*/*")) }
                    }
                }
            }
            Pane(if (fromDevice) rs(8, 8, 8, 8) else rs(8, 8, 26, 26)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("KMI", fontWeight = FontWeight.Bold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Backend.KMIS.forEach { k -> Chip(k, vm.kmi == k) { vm.pickKmi(k) } }
                    }
                }
            }
            if (fromDevice) Pane(rs(8, 8, 26, 26)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Hasil", fontWeight = FontWeight.Bold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Chip("Simpan ke Download", !vm.patchFlash) { vm.patchFlash = false }
                        Chip("Flash terverifikasi", vm.patchFlash) { vm.patchFlash = true }
                    }
                }
            }
            Spacer(Modifier.height(2.dp))
            vm.pfBlock.forEach { t -> Pane(RoundedCornerShape(18.dp), color = cs.errorContainer) { Text(t, Modifier.padding(14.dp), color = cs.onErrorContainer, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) } }
            vm.pfWarn.forEach { t -> Pane(RoundedCornerShape(18.dp), color = cs.tertiaryContainer) { Text(t, Modifier.padding(14.dp), color = cs.onTertiaryContainer, fontSize = 13.sp) } }
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                val can = !vm.patching && vm.pfBlock.isEmpty()
                Box(
                    Modifier.weight(1f).height(56.dp).press(RoundedCornerShape(28.dp)) { if (!vm.patching) vm.startPatch() }
                        .background(if (can) cs.primary else cs.surfaceContainerHighest), Alignment.Center
                ) { Text(if (vm.patching) "Memproses…" else "Mulai patch", fontWeight = FontWeight.Bold, color = if (can) cs.onPrimary else cs.onSurfaceVariant) }
                if (root) {
                    PillBtn("refresh", "Pindai") { vm.refresh() }
                    PillBtn("log", "Pulihkan") { if (!vm.patching) vm.startRestore() }
                }
            }
            PillBtn("gear", "Pasang daemon ksud") { if (!vm.patching) vm.installDaemon() }
            Text(
                "Akses root mikirSU diambil langsung lewat libksud.so (debug su), jadi tidak perlu daemon lebih dulu. " +
                    "Daemon /data/adb/ksud dipakai kernel saat boot untuk menjalankan skrip modul (post-fs-data/services); " +
                    "setelah root aktif aplikasi memasangnya otomatis. Tombol di atas untuk memasang manual.",
                color = cs.onSurfaceVariant, fontSize = 12.sp
            )
            if (vm.patching) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 6.dp))
            if (vm.plog.isNotEmpty()) Pane(RoundedCornerShape(22.dp), Modifier.padding(top = 6.dp), cs.surfaceContainerHigh) {
                Text(vm.plog.joinToString("\n"), Modifier.padding(14.dp), fontFamily = FontFamily.Monospace, fontSize = 11.sp)
            }
            if (vm.patchOk == true && !(fromDevice && vm.patchFlash)) Pane(RoundedCornerShape(22.dp), Modifier.padding(top = 6.dp), cs.secondaryContainer) {
                Text("Flash file hasil dari Download, mis. fastboot flash init_boot <file>.img", Modifier.padding(14.dp), color = cs.onSecondaryContainer, fontSize = 13.sp)
            }
        }
    }
}

// ================= SUPERUSER =================
@Composable
fun SuScreen(vm: VM) {
    val cs = MaterialTheme.colorScheme
    var q by remember { mutableStateOf("") }
    var f by remember { mutableIntStateOf(0) }
    val list = vm.apps.filter {
        (f == 0 || (f == 1 && it.allowed) || (f == 2 && it.custom)) &&
            (q.isBlank() || it.label.contains(q, true) || it.pkg.contains(q, true))
    }.let { l -> if (vm.sortAllowed) l else l.sortedBy { it.label.lowercase() } }
    LazyColumn(
        Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 120.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        item(key = "head") {
            Column {
                TopBar(
                    left = { IconBtn("log") { vm.showLogs = true } },
                    right = {
                        IconBtn("lock") { vm.lockdown() }
                        IconBtn("sort") { vm.sortAllowed = !vm.sortAllowed; vm.toast(if (vm.sortAllowed) "Urut: izin dulu" else "Urut: nama") }
                    }
                )
                Title("Superuser")
                if (!vm.installed) NeedInstall(vm) else {
                    if (vm.locked) Pane(RoundedCornerShape(22.dp), Modifier.padding(bottom = 8.dp), cs.errorContainer) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Kunci darurat aktif: semua izin root dicabut.", Modifier.weight(1f), color = cs.onErrorContainer, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            PillBtn("lock", "Buka") { vm.lockdown() }
                        }
                    }
                    SearchBox(q, "Cari aplikasi") { q = it }
                    Text(
                        "${vm.apps.count { it.allowed }} dari ${vm.apps.size} aplikasi diizinkan",
                        Modifier.padding(start = 6.dp, top = 12.dp, bottom = 10.dp), color = cs.onSurfaceVariant, fontWeight = FontWeight.SemiBold
                    )
                    LazyRow(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        itemsIndexed(listOf("All", "ROOT", "Kustom")) { i, t -> Chip(t, f == i) { f = i } }
                    }
                }
            }
        }
        if (vm.installed) itemsIndexed(list, key = { _, a -> a.pkg }) { idx, a ->
            val shape = when { idx == 0 -> rs(26, 26, 8, 8); idx == list.lastIndex -> rs(8, 8, 26, 26); else -> rs(8, 8, 8, 8) }
            Row(
                Modifier.fillMaxWidth().press(shape) { vm.profPkg = a.pkg }.background(cs.surfaceContainer).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AppIcon(a.pkg, 46.dp)
                Column(Modifier.weight(1f)) {
                    Text(a.label, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1)
                    Text(a.pkg, color = cs.onSurfaceVariant, fontSize = 12.sp, maxLines = 1)
                }
                if (a.allowed) Box(Modifier.clip(RoundedCornerShape(8.dp)).background(cs.secondaryContainer).padding(horizontal = 8.dp, vertical = 5.dp)) {
                    Text(if (a.exp > 0) "SEMENTARA" else "ROOT", fontWeight = FontWeight.ExtraBold, fontSize = 11.sp, color = cs.onSecondaryContainer)
                }
            }
        }
    }
}

// ================= PROFIL APLIKASI =================
@Composable
fun Profile(vm: VM, pkg: String) {
    val cs = MaterialTheme.colorScheme
    val a = vm.apps.firstOrNull { it.pkg == pkg } ?: return
    val p = Store.prof(pkg)
    var dlg by remember { mutableStateOf(false) }
    val now by produceState(System.currentTimeMillis()) { while (true) { delay(1000); value = System.currentTimeMillis() } }
    val left = ((p.exp - now) / 60000).coerceAtLeast(0)
    Column(Modifier.fillMaxSize().background(cs.surface).verticalScroll(rememberScrollState()).padding(16.dp)) {
        TopBar(left = { Box(Modifier.size(44.dp).press(CircleShape) { vm.profPkg = null }.background(cs.surfaceContainerHigh), Alignment.Center) { Ic("back") } })
        Title("Profil Aplikasi", 30)
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            AppIcon(a.pkg, 64.dp)
            Column(Modifier.weight(1f)) {
                Text(a.label, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                Text(a.pkg, color = cs.onSurfaceVariant, fontSize = 13.sp)
            }
            Box(Modifier.clip(RoundedCornerShape(8.dp)).background(cs.tertiaryContainer).padding(horizontal = 8.dp, vertical = 5.dp)) {
                Text("UID ${a.uid}", fontWeight = FontWeight.ExtraBold, fontSize = 12.sp, color = cs.onTertiaryContainer)
            }
        }
        Spacer(Modifier.height(10.dp))
        val on = a.allowed
        Row(
            Modifier.fillMaxWidth().press(RoundedCornerShape(36.dp)) { vm.setAllow(a, !on) }
                .background(if (on) cs.primary else cs.surfaceContainer).padding(horizontal = 24.dp, vertical = 22.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("Superuser", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = if (on) cs.onPrimary else cs.onSurface)
                Text(
                    if (!on) "Tidak diizinkan" else when (p.mode) { 1 -> "Templat: ${p.tmpl}"; 2 -> "Kustom"; else -> "Bawaan" },
                    fontWeight = FontWeight.SemiBold, color = (if (on) cs.onPrimary else cs.onSurfaceVariant).copy(alpha = 0.8f)
                )
            }
            if (on) Box(Modifier.size(40.dp).clip(CircleShape).background(cs.onPrimary), Alignment.Center) { Ic("check", tint = cs.primary) }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(cs.surfaceContainer).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(15.dp)).background(cs.surfaceContainerHigh), Alignment.Center) { Ic("timer") }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text("Root Sementara", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text(
                    if (p.exp > 0) "Sisa $left menit. Matikan untuk mencabut." else "Tidak bersamaan dengan Root permanen. Aktifkan untuk memilih durasi.",
                    color = cs.onSurfaceVariant, fontSize = 12.sp, fontWeight = FontWeight.SemiBold
                )
            }
            MSwitch(p.exp > 0) { v -> if (v) dlg = true else vm.setAllow(a, false) }
        }
        Row(Modifier.padding(horizontal = 6.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Ic("info", tint = cs.onSurfaceVariant)
            Text("Masa berlaku hanya memblokir elevasi baru; proses yang sudah punya Root tetap memilikinya.", color = cs.onSurfaceVariant, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            listOf("Bawaan", "Templat", "Kustom").forEachIndexed { i, t ->
                val sel = p.mode == i
                val sh = if (sel) RoundedCornerShape(27.dp) else when (i) { 0 -> rs(27, 10, 10, 27); 1 -> rs(10, 10, 10, 10); else -> rs(10, 27, 27, 10) }
                Box(
                    Modifier.weight(1f).height(54.dp).press(sh) { vm.setProf(pkg, p.copy(mode = i)) }.background(if (sel) cs.primary else cs.surfaceContainer),
                    Alignment.Center
                ) { Text(t, fontWeight = FontWeight.Bold, color = if (sel) cs.onPrimary else cs.onSurface) }
            }
        }
        Spacer(Modifier.height(16.dp))
        if (p.mode == 1) {
            Text("Pilih templat", fontWeight = FontWeight.Bold, modifier = Modifier.padding(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Default", "Root penuh", "Terbatas").forEach { t -> Chip(t, p.tmpl == t) { vm.setProf(pkg, p.copy(tmpl = t)) } }
            }
        }
        if (p.mode == 2) Pane(RoundedCornerShape(26.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Umount modul untuk aplikasi ini", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                    MSwitch(p.umount) { vm.setProf(pkg, p.copy(umount = it)) }
                }
                Text("Namespace mount", fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Warisan", "Global", "Individu").forEachIndexed { i, t -> Chip(t, p.ns == i) { vm.setProf(pkg, p.copy(ns = i)) } }
                }
            }
        }
    }
    if (dlg) AlertDialog(
        onDismissRequest = { dlg = false }, confirmButton = {}, title = { Text("Durasi root sementara") },
        text = {
            Column {
                listOf("15 menit" to 15, "1 jam" to 60, "6 jam" to 360, "24 jam" to 1440).forEach { (t, m) ->
                    Text(t, Modifier.fillMaxWidth().press(RoundedCornerShape(14.dp)) { dlg = false; vm.tempRoot(a, m) }.padding(14.dp), fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                }
            }
        }
    )
}

// ================= MODUL =================
@Composable
fun Modules(vm: VM) {
    val cs = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    var q by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var pname by remember { mutableStateOf("") }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::install) }
    val list = vm.mods.filter { q.isBlank() || it.name.contains(q, true) || it.id.contains(q, true) }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 120.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item(key = "head") {
                Column {
                    TopBar(); Title("Modul", 30)
                    if (!vm.installed) NeedInstall(vm) else {
                        SearchBox(q, "Cari modul") { q = it }
                        Text("Profil modul (ketuk terapkan, tahan hapus)", Modifier.padding(start = 6.dp, top = 12.dp, bottom = 8.dp), color = cs.onSurfaceVariant, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 4.dp)) {
                            itemsIndexed(vm.profiles.toList()) { _, n ->
                                Box(
                                    Modifier.clip(RoundedCornerShape(20.dp)).background(cs.secondaryContainer)
                                        .combinedClickable(onClick = { vm.applyProfile(n) }, onLongClick = { vm.deleteProfile(n) })
                                        .padding(horizontal = 16.dp, vertical = 8.dp)
                                ) { Text(n, color = cs.onSecondaryContainer, fontWeight = FontWeight.SemiBold, fontSize = 14.sp) }
                            }
                            item { PillBtn("plus", "Simpan profil") { saving = true } }
                        }
                    }
                }
            }
            if (vm.installed && list.isEmpty()) item { Text("Belum ada modul. Tekan + untuk memasang zip.", color = cs.onSurfaceVariant, modifier = Modifier.padding(20.dp)) }
            if (vm.installed) itemsIndexed(list, key = { _, m -> m.id }) { idx, m ->
                val shape = if (idx % 2 == 0) RoundedCornerShape(28.dp) else rs(28, 10, 28, 28)
                Column(Modifier.fillMaxWidth().clip(shape).background(cs.surfaceContainer).alpha(if (m.removing) 0.55f else 1f).animateContentSize()) {
                    if (m.banner != null) BannerImg(m.banner, Modifier)
                    Row(Modifier.fillMaxWidth().padding(16.dp, 16.dp, 16.dp, 0.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(m.name, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                            val sub = listOf(m.version, m.author).filter { it.isNotBlank() }.joinToString(", ")
                            if (sub.isNotEmpty()) Text(sub, color = cs.onSurfaceVariant, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                        MSwitch(m.enabled) { vm.toggleMod(m) }
                    }
                    Column(Modifier.padding(16.dp)) {
                        if (m.desc.isNotBlank()) Text(m.desc, fontSize = 14.sp)
                        if (m.zygisk) Box(Modifier.padding(top = 8.dp).clip(RoundedCornerShape(7.dp)).background(cs.tertiaryContainer).padding(horizontal = 8.dp, vertical = 3.dp)) {
                            Text("ZYGISK", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, color = cs.onTertiaryContainer)
                        }
                        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            if (m.action) PillBtn("play", "Aksi") { vm.runAction(m) }
                            if (m.web) PillBtn("code", "Buka") {
                                ctx.startActivity(Intent(ctx, WebUiActivity::class.java).putExtra("id", m.id).putExtra("name", m.name))
                            }
                            Spacer(Modifier.weight(1f))
                            PillBtn("trash", if (m.removing) "Batal" else "Copot") { vm.toggleRemove(m) }
                        }
                    }
                }
            }
        }
        if (vm.installed) Box(
            Modifier.align(Alignment.BottomEnd).padding(end = 20.dp, bottom = 100.dp).size(60.dp)
                .press(RoundedCornerShape(20.dp)) { pick.launch(arrayOf("application/zip", "application/octet-stream")) }.background(cs.primary),
            Alignment.Center
        ) { Ic("plus", tint = cs.onPrimary, size = 28.dp) }
    }
    if (saving) AlertDialog(
        onDismissRequest = { saving = false }, title = { Text("Simpan profil modul") },
        text = {
            BasicTextField(
                pname, { pname = it }, singleLine = true,
                textStyle = TextStyle(color = cs.onSurface, fontSize = 16.sp), cursorBrush = SolidColor(cs.primary),
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cs.surfaceContainerHigh).padding(14.dp)
            )
        },
        confirmButton = { TextButton({ if (pname.isNotBlank()) { vm.saveProfile(pname.trim()); saving = false; pname = "" } }) { Text("Simpan") } },
        dismissButton = { TextButton({ saving = false }) { Text("Batal") } }
    )
    vm.outTitle?.let { t ->
        AlertDialog(
            onDismissRequest = { if (!vm.running) vm.outTitle = null },
            confirmButton = { TextButton(onClick = { vm.outTitle = null }, enabled = !vm.running) { Text("Tutup") } },
            title = { Text(t) },
            text = {
                Column {
                    if (vm.running) LinearProgressIndicator(Modifier.fillMaxWidth().padding(bottom = 10.dp))
                    Column(Modifier.height(240.dp).verticalScroll(rememberScrollState())) {
                        Text(vm.outLines.joinToString("\n"), fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                    }
                }
            }
        )
    }
}

// ================= SETELAN =================
private data class SetDef(val icon: String, val title: String, val desc: String, val key: String, val def: Boolean, val feature: String? = null)

@Composable
fun SettingsScreen(vm: VM) {
    val cs = MaterialTheme.colorScheme
    val feats = listOf(
        SetDef("shield", "Perintah klasik SU", "Izinkan akses Root lewat /system/bin/su pada proses baru", "su_compat", true, "su_compat"),
        SetDef("layers", "Umount kernel", "Unmount modul dari kernel pada Profil Aplikasi", "kernel_umount", true, "kernel_umount"),
        SetDef("eye", "Sembunyikan modifikasi SELinux", "Saring hasil /sys/fs/selinux untuk UID aplikasi", "selinux_hide", false, "selinux_hide"),
        SetDef("log", "Log Su", "Catat permintaan root di kernel dan perubahan izin di aplikasi", "sulog", true, "sulog")
    )
    @Composable
    fun Row1(d: SetDef, shape: Shape, onChange: (Boolean) -> Unit) {
        Row(
            Modifier.fillMaxWidth().clip(shape).background(cs.surfaceContainer).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(Modifier.size(46.dp).clip(RoundedCornerShape(15.dp)).background(cs.surfaceContainerHigh), Alignment.Center) { Ic(d.icon) }
            Column(Modifier.weight(1f)) {
                Text(d.title, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text(d.desc, color = cs.onSurfaceVariant, fontSize = 12.sp)
            }
            MSwitch(vm.flag(d.key, d.def), onChange)
        }
    }
    @Composable
    fun Nums(label: String, key: String, def: Int, opts: List<Int>, unit: String) {
        Pane(rs(8, 8, 8, 8), color = cs.surfaceContainerHigh) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(label, Modifier.weight(1f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                opts.forEach { n -> Chip("$n$unit", vm.num(key, def) == n) { vm.setGuardNum(key, n) } }
            }
        }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 120.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item(key = "head") { Column { TopBar(); Title("Setelan", 30) } }
        if (vm.installed) itemsIndexed(feats, key = { _, d -> d.key }) { i, d ->
            Row1(d, if (i == 0) rs(28, 28, 8, 8) else if (i == feats.lastIndex) rs(8, 8, 28, 28) else rs(8, 8, 8, 8)) { v -> vm.setFeature(d.key, d.feature, v) }
        }
        if (vm.installed) item(key = "t1") { Text("Keselamatan", Modifier.padding(start = 8.dp, top = 16.dp, bottom = 6.dp), color = cs.primary, fontWeight = FontWeight.Bold) }
        if (vm.installed) item(key = "g1") {
            Row1(SetDef("shield", "Pelindung bootloop", "Boot gagal berulang: semua modul dimatikan otomatis", "boot_guard", true), rs(28, 28, 8, 8)) { vm.setGuardFlag("boot_guard", it) }
        }
        if (vm.installed) item(key = "g1n") { Nums("Batas boot gagal", "boot_limit", 3, listOf(2, 3, 5), "x") }
        if (vm.installed) item(key = "g2") {
            Row1(SetDef("power", "Reboot paksa tombol Power", "Tahan Power untuk reboot paksa saat UI hang atau crash", "key_force", true), rs(8, 8, 8, 8)) { vm.setGuardFlag("key_force", it) }
        }
        if (vm.installed) item(key = "g2n") { Nums("Lama menahan", "key_force_sec", 8, listOf(5, 8, 12), " dtk") }
        if (vm.installed) item(key = "g3") {
            Row1(SetDef("refresh", "Recovery paksa", "Tahan Vol Atas + Vol Bawah, atau Vol Atas + Power, untuk reboot ke recovery", "key_rec", true), rs(8, 8, 8, 8)) { vm.setGuardFlag("key_rec", it) }
        }
        if (vm.installed) item(key = "g3n") { Nums("Lama menahan", "key_rec_sec", 5, listOf(3, 5, 8), " dtk") }
        if (vm.installed) item(key = "g4") {
            Pane(rs(8, 8, 28, 28), color = cs.surfaceContainerHigh) {
                Text(
                    "Tombol darurat dijalankan oleh penjaga di sisi sistem (bukan oleh aplikasi), jadi tetap bekerja walau layar membeku. " +
                        "Tidak bisa menolong bila kernel sendiri macet total.",
                    Modifier.padding(16.dp), color = cs.onSurfaceVariant, fontSize = 12.sp
                )
            }
        }
        item(key = "t2") { Text("Tampilan", Modifier.padding(start = 8.dp, top = 16.dp, bottom = 6.dp), color = cs.primary, fontWeight = FontWeight.Bold) }
        item(key = "acc") {
            Pane(rs(28, 28, 8, 8)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Warna", fontWeight = FontWeight.Bold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ACCENTS.forEachIndexed { i, (n, h) ->
                            val fill = if (h < 0) Brush.sweepGradient(listOf(Color(0xFFEF5350), Color(0xFFFFCA28), Color(0xFF66BB6A), Color(0xFF29B6F6), Color(0xFF7E57C2), Color(0xFFEF5350)))
                            else SolidColor(Color.hsl(h, 0.6f, 0.55f))
                            Box(
                                Modifier.size(50.dp).press(CircleShape) { vm.pickAccent(i) }.background(fill)
                                    .border(if (vm.accent == i) 3.dp else 0.dp, cs.onSurface, CircleShape),
                                Alignment.Center
                            ) { if (vm.accent == i) Ic("check", tint = Color.White) }
                        }
                    }
                }
            }
        }
        item(key = "amoled") {
            Row1(SetDef("gear", "AMOLED hitam", "Latar hitam murni di mode gelap", "amoled", false), rs(8, 8, 8, 8)) { vm.setFlag("amoled", it); vm.pickAmoled(it) }
        }
        item(key = "haptic") {
            Row1(SetDef("power", "Getar saat ketuk", "Umpan getar halus pada navigasi bawah", "haptic", true), rs(8, 8, 8, 8)) { vm.setFlag("haptic", it) }
        }
        item(key = "theme") {
            Pane(rs(8, 8, 28, 28)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Tema", fontWeight = FontWeight.Bold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Sistem", "Terang", "Gelap").forEachIndexed { i, t -> Chip(t, vm.themeMode == i) { vm.setTheme(i) } }
                    }
                }
            }
        }
        item(key = "ver") { Text("mikirSU ${BuildConfig.VERSION_NAME}", Modifier.padding(12.dp), color = cs.onSurfaceVariant, fontSize = 12.sp) }
    }
}

// ================= LOG =================
@Composable
fun LogScreen(vm: VM) {
    val cs = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    var lines by remember { mutableStateOf(Store.logs()) }
    Column(Modifier.fillMaxSize().background(cs.surface).padding(16.dp)) {
        TopBar(
            left = { Box(Modifier.size(44.dp).press(CircleShape) { vm.showLogs = false }.background(cs.surfaceContainerHigh), Alignment.Center) { Ic("back") } },
            right = {
                IconBtn("file") {
                    (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("log", lines.joinToString("\n")))
                    vm.toast("Log disalin")
                }
                IconBtn("trash") { Store.clearLogs(); lines = emptyList(); vm.toast("Log dihapus") }
            }
        )
        Title("Log Su", 30)
        Pane(RoundedCornerShape(26.dp), Modifier.weight(1f)) {
            if (lines.isEmpty()) Text("Belum ada catatan.", Modifier.padding(20.dp), color = cs.onSurfaceVariant)
            else LazyColumn(contentPadding = PaddingValues(16.dp)) {
                itemsIndexed(lines) { _, l -> Text(l, fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.padding(vertical = 4.dp)) }
            }
        }
    }
}
