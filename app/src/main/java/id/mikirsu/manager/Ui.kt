package id.mikirsu.manager

import android.graphics.BitmapFactory
import android.util.LruCache
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ---------- Tema ----------
val ACCENTS = listOf("Dinamis" to -1f, "Biru" to 220f, "Ungu" to 265f, "Hijau" to 140f, "Merah" to 5f, "Oranye" to 28f, "Pink" to 330f)

private fun schemeFromHue(h: Float, dark: Boolean) = if (dark) darkColorScheme(
    primary = Color.hsl(h, 0.75f, 0.78f), onPrimary = Color.hsl(h, 0.6f, 0.17f),
    primaryContainer = Color.hsl(h, 0.42f, 0.30f), onPrimaryContainer = Color.hsl(h, 0.9f, 0.9f),
    secondaryContainer = Color.hsl((h + 12) % 360, 0.25f, 0.28f), onSecondaryContainer = Color.hsl(h, 0.5f, 0.9f),
    tertiaryContainer = Color.hsl((h + 60) % 360, 0.32f, 0.30f), onTertiaryContainer = Color.hsl((h + 60) % 360, 0.8f, 0.9f),
    background = Color.hsl(h, 0.12f, 0.09f), onBackground = Color.hsl(h, 0.1f, 0.9f),
    surface = Color.hsl(h, 0.12f, 0.09f), onSurface = Color.hsl(h, 0.1f, 0.9f), onSurfaceVariant = Color.hsl(h, 0.08f, 0.72f),
    surfaceContainer = Color.hsl(h, 0.12f, 0.135f), surfaceContainerHigh = Color.hsl(h, 0.12f, 0.175f),
    surfaceContainerHighest = Color.hsl(h, 0.12f, 0.215f), outline = Color.hsl(h, 0.08f, 0.55f)
) else lightColorScheme(
    primary = Color.hsl(h, 0.55f, 0.40f), onPrimary = Color.White,
    primaryContainer = Color.hsl(h, 0.85f, 0.90f), onPrimaryContainer = Color.hsl(h, 0.7f, 0.16f),
    secondaryContainer = Color.hsl((h + 12) % 360, 0.45f, 0.89f), onSecondaryContainer = Color.hsl(h, 0.5f, 0.14f),
    tertiaryContainer = Color.hsl((h + 60) % 360, 0.6f, 0.88f), onTertiaryContainer = Color.hsl((h + 60) % 360, 0.6f, 0.14f),
    background = Color.hsl(h, 0.35f, 0.98f), onBackground = Color.hsl(h, 0.15f, 0.1f),
    surface = Color.hsl(h, 0.35f, 0.98f), onSurface = Color.hsl(h, 0.15f, 0.1f), onSurfaceVariant = Color.hsl(h, 0.1f, 0.36f),
    surfaceContainer = Color.hsl(h, 0.28f, 0.94f), surfaceContainerHigh = Color.hsl(h, 0.25f, 0.91f),
    surfaceContainerHighest = Color.hsl(h, 0.22f, 0.88f), outline = Color.hsl(h, 0.08f, 0.5f)
)

@Composable
fun MikirTheme(dark: Boolean, accent: Int, amoled: Boolean, content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    var cs = when {
        accent == 0 && Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        else -> schemeFromHue(ACCENTS.getOrNull(accent)?.second?.takeIf { it >= 0 } ?: 220f, dark)
    }
    if (dark && amoled) cs = cs.copy(
        background = Color.Black, surface = Color.Black, surfaceContainer = Color(0xFF111114),
        surfaceContainerHigh = Color(0xFF1A1A1F), surfaceContainerHighest = Color(0xFF24242A)
    )
    MaterialTheme(colorScheme = cs, content = content)
}

fun rs(a: Int, b: Int, c: Int, d: Int) = RoundedCornerShape(a.dp, b.dp, c.dp, d.dp)

// ---------- Ikon buatan sendiri ----------
private val P = mapOf(
    "home" to "M3 11l9-7.5 9 7.5v9a1 1 0 0 1-1 1h-5v-6H9v6H4a1 1 0 0 1-1-1z",
    "shield" to "M12 3l8 3v5.5c0 4.8-3.3 8.2-8 9.5-4.7-1.3-8-4.7-8-9.5V6z",
    "mod" to "M10 3.5a2 2 0 0 1 4 0V6h4a1 1 0 0 1 1 1v4h-2.5a2 2 0 0 0 0 4H19v4a1 1 0 0 1-1 1h-4v-2.5a2 2 0 0 0-4 0V20H6a1 1 0 0 1-1-1v-4h2.5a2 2 0 0 0 0-4H5V7a1 1 0 0 1 1-1h4z",
    "patch" to "M5 9.5L9.5 5a3 3 0 0 1 4.2 0l5.3 5.3a3 3 0 0 1 0 4.2L14.5 19a3 3 0 0 1-4.2 0L5 13.7a3 3 0 0 1 0-4.2zM10 10l4 4",
    "gear" to "M9 12a3 3 0 1 0 6 0a3 3 0 1 0-6 0M12 2.5v3M12 18.5v3M2.5 12h3M18.5 12h3M5.3 5.3l2.1 2.1M16.6 16.6l2.1 2.1M5.3 18.7l2.1-2.1M16.6 7.4l2.1-2.1",
    "power" to "M12 3v9M7 6.5a8 8 0 1 0 10 0",
    "search" to "M4.5 11a6.5 6.5 0 1 0 13 0a6.5 6.5 0 1 0-13 0M16 16l4.5 4.5",
    "log" to "M7 3.5h10a2.5 2.5 0 0 1 2.5 2.5v12a2.5 2.5 0 0 1-2.5 2.5H7A2.5 2.5 0 0 1 4.5 18V6A2.5 2.5 0 0 1 7 3.5zM8 8.5h8M8 12h8M8 15.5h5",
    "sort" to "M4 7h16M4 12h11M4 17h6",
    "back" to "M19 12H5M11 6l-6 6 6 6",
    "plus" to "M12 5v14M5 12h14",
    "code" to "M8.5 7L4 12l4.5 5M15.5 7L20 12l-4.5 5",
    "trash" to "M4.5 7h15M9 7V4h6v3M6.5 7l1 13h9l1-13",
    "play" to "M8 5l11 7-11 7z",
    "check" to "M5 12.5l4.5 4.5L19 7.5",
    "x" to "M6 6l12 12M18 6L6 18",
    "timer" to "M4.5 13.5a7.5 7.5 0 1 0 15 0a7.5 7.5 0 1 0-15 0M12 9.5v4l2.5 1.5M9.5 3h5",
    "info" to "M3 12a9 9 0 1 0 18 0a9 9 0 1 0-18 0M12 11v5.5M12 7.7v.01",
    "layers" to "M12 3.5l9 5-9 5-9-5zM3 12.5l9 5 9-5M3 16.5l9 5 9-5",
    "eye" to "M3 12s3.5-6 9-6 9 6 9 6-3.5 6-9 6-9-6-9-6zM9.5 12a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0-5 0",
    "lock" to "M8 10.5h8a3 3 0 0 1 3 3v4a3 3 0 0 1-3 3H8a3 3 0 0 1-3-3v-4a3 3 0 0 1 3-3zM8.5 10.5V8a3.5 3.5 0 0 1 7 0v2.5",
    "image" to "M6 4h12a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2zM4 16l5-5 4 4 2-2 5 5M15 8.5v.01",
    "refresh" to "M20 12a8 8 0 1 1-2.5-5.8M20 4v4.5h-4.5",
    "chip" to "M9 6.5h6a2.500 2.500 0 0 1 2.500 2.500v6a2.500 2.500 0 0 1-2.500 2.500H9A2.500 2.500 0 0 1 6.500 15V9A2.500 2.500 0 0 1 9 6.500zM10 3v3.500M14 3v3.500M10 17.500V21M14 17.500V21M3 10h3.500M3 14h3.500M17.500 10H21M17.500 14H21",
    "wand" to "M5 19l9-9M14 6l4 4M16 3v3M14.5 4.5h3M19.5 13v3M18 14.5h3M7 5v2M6 6h2",
    "file" to "M6 3.5h8l4 4V19a1.500 1.500 0 0 1-1.500 1.500h-10.500A1.500 1.500 0 0 1 4.500 19V5A1.500 1.500 0 0 1 6 3.500zM13.500 3.500V8h4.500"
)
private val cache = HashMap<String, ImageVector>()

fun ico(n: String): ImageVector = cache.getOrPut(n) {
    ImageVector.Builder(n, 24.dp, 24.dp, 24f, 24f).addPath(
        pathData = PathParser().parsePathString(P[n] ?: P["info"]!!).toNodes(),
        fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 2f,
        strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
    ).build()
}

@Composable
fun Ic(n: String, m: Modifier = Modifier, tint: Color = LocalContentColor.current, size: Dp = 22.dp) =
    Icon(ico(n), null, m.size(size), tint)

// ---------- Komponen ----------
/** Tekan: mengecil dengan pegas, ripple terpotong sesuai bentuk. Pasang .background() setelahnya. */
fun Modifier.press(shape: Shape = RoundedCornerShape(0.dp), onClick: () -> Unit): Modifier = composed {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val s by animateFloatAsState(
        if (pressed) 0.93f else 1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium), label = "press"
    )
    this.graphicsLayer { scaleX = s; scaleY = s }.clip(shape)
        .clickable(interactionSource = src, indication = ripple(), onClick = onClick)
}

@Composable
fun MSwitch(on: Boolean, onChange: (Boolean) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val x by animateDpAsState(if (on) 23.dp else 6.dp, spring(0.55f, 500f), label = "x")
    val sz by animateDpAsState(if (on) 24.dp else 18.dp, spring(0.55f, 500f), label = "sz")
    val track by animateColorAsState(if (on) cs.primary else cs.surfaceContainerHighest, label = "tr")
    val thumb by animateColorAsState(if (on) cs.onPrimary else cs.outline, label = "th")
    Box(
        Modifier.size(54.dp, 32.dp).clip(CircleShape).background(track)
            .border(2.dp, if (on) cs.primary else cs.outline, CircleShape)
            .clickable { onChange(!on) }
    ) {
        Box(
            Modifier.offset(x).align(Alignment.CenterStart).size(sz).clip(CircleShape).background(thumb),
            Alignment.Center
        ) { Ic(if (on) "check" else "x", tint = if (on) cs.primary else cs.surfaceContainerHighest, size = 14.dp) }
    }
}

@Composable
fun PillBtn(icon: String, text: String, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.press(RoundedCornerShape(50), onClick).background(cs.surfaceContainerHighest).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) { Ic(icon, size = 18.dp); Text(text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp) }
}

@Composable
fun IconBtn(icon: String, onClick: () -> Unit) =
    Box(Modifier.size(44.dp).press(CircleShape, onClick), Alignment.Center) { Ic(icon) }

@Composable
fun TopBar(left: @Composable () -> Unit = {}, right: @Composable RowScope.() -> Unit = {}) =
    Row(Modifier.fillMaxWidth().statusBarsPadding().height(56.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        left(); Row(content = right)
    }

@Composable
fun Title(t: String, size: Int = 34) =
    Text(t, fontSize = size.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp, bottom = 12.dp))

@Composable
fun BannerImg(src: String, mod: Modifier) {
    val bmp by produceState<ImageBitmap?>(null, src) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                if (src.startsWith("http")) decodeSampled(java.net.URL(src).openStream().use { it.readBytes() }, null)
                else decodeSampled(null, src)
            }.getOrNull()
        }
    }
    // Banner ditampilkan apa adanya (rasio asli), hanya dibatasi agar tidak terlalu tinggi/pipih.
    bmp?.let {
        val r = (it.width.toFloat() / it.height).coerceIn(1.4f, 3.4f)
        Image(it, null, mod.fillMaxWidth().aspectRatio(r), contentScale = ContentScale.Crop)
    }
}

private fun decodeSampled(bytes: ByteArray?, path: String?): ImageBitmap? {
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    if (bytes != null) BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o) else BitmapFactory.decodeFile(path, o)
    var s = 1
    while (o.outWidth / (s * 2) >= 1080) s *= 2
    val o2 = BitmapFactory.Options().apply { inSampleSize = s }
    val b = if (bytes != null) BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o2) else BitmapFactory.decodeFile(path, o2)
    return b?.asImageBitmap()
}

private val iconCache = LruCache<String, ImageBitmap>(96)

@Composable
fun AppIcon(pkg: String, size: Dp) {
    val ctx = LocalContext.current
    val bmp by produceState<ImageBitmap?>(iconCache.get(pkg), pkg) {
        if (value == null) value = withContext(Dispatchers.IO) {
            runCatching { ctx.packageManager.getApplicationIcon(pkg).toBitmap(112, 112).asImageBitmap() }.getOrNull()
                ?.also { iconCache.put(pkg, it) }
        }
    }
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.3f))) { bmp?.let { Image(it, null) } }
}

// ---------- Navigasi bawah dengan animasi kecil ----------
@Composable
fun NavBar(vm: VM, mod: Modifier) {
    val cs = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    // (ikon, label, lencana, indeks tab)
    val items = if (vm.installed) listOf(
        listOf("home", "Beranda", null as Int?, 0),
        listOf("shield", "Superuser", vm.apps.count { it.allowed }, 1),
        listOf("mod", "Modul", vm.mods.size, 2),
        listOf("gear", "Setelan", null as Int?, 3)
    ) else listOf(
        listOf("home", "Beranda", null as Int?, 0),
        listOf("gear", "Setelan", null as Int?, 3)
    )
    // Belum terpasang: pil ringkas di tengah. Sudah terpasang: melebar penuh.
    val wide = vm.installed
    Row(
        mod.then(if (wide) Modifier.fillMaxWidth().padding(horizontal = 12.dp) else Modifier)
            .height(64.dp).shadow(8.dp, RoundedCornerShape(32.dp)).clip(RoundedCornerShape(32.dp))
            .background(cs.surfaceContainer).padding(horizontal = if (wide) 6.dp else 8.dp)
            .animateContentSize(spring(0.8f, 400f)),
        if (wide) Arrangement.SpaceAround else Arrangement.spacedBy(6.dp), Alignment.CenterVertically
    ) {
        items.forEach { it ->
            val tabIdx = it[3] as Int
            NavItem(it[0] as String, it[1] as String, vm.tab == tabIdx, it[2] as Int?) {
                if (vm.flag("haptic", true)) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                vm.tab = tabIdx
            }
        }
    }
}

@Composable
private fun NavItem(icon: String, label: String, sel: Boolean, badge: Int?, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    var tap by remember { mutableIntStateOf(0) }
    val bg by animateColorAsState(if (sel) cs.secondaryContainer else Color.Transparent, label = "bg")
    val pop = remember { Animatable(1f) }
    val wob = remember { Animatable(0f) }
    LaunchedEffect(sel, tap) {
        if (sel) {
            launch { pop.snapTo(0.55f); pop.animateTo(1f, spring(Spring.DampingRatioHighBouncy, Spring.StiffnessMedium)) }
            wob.snapTo(-28f); wob.animateTo(0f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow))
        }
    }
    val tint = if (sel) cs.onSecondaryContainer else cs.onSurfaceVariant
    Row(
        Modifier.height(48.dp).press(RoundedCornerShape(24.dp)) { tap++; onClick() }.background(bg)
            .padding(horizontal = if (sel) 16.dp else 11.dp).animateContentSize(spring(0.7f, 400f)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(30.dp), Alignment.Center) {
            Ic(icon, Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value; rotationZ = wob.value }, tint, 24.dp)
            if (badge != null && badge > 0) Box(
                Modifier.align(Alignment.TopEnd).size(16.dp).clip(CircleShape).background(cs.primary),
                Alignment.Center
            ) { Text("$badge", fontSize = 9.sp, color = cs.onPrimary, fontWeight = FontWeight.Bold) }
        }
        AnimatedVisibility(sel, enter = expandHorizontally() + fadeIn(), exit = shrinkHorizontally() + fadeOut()) {
            Text(label, Modifier.padding(start = 8.dp), fontWeight = FontWeight.Bold, color = tint, maxLines = 1, fontSize = 14.sp)
        }
    }
}
