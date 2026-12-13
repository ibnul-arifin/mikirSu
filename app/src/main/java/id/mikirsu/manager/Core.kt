package id.mikirsu.manager

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class Out(val code: Int, val text: String) { val ok get() = code == 0 }

data class Mod(
    val id: String, val name: String, val version: String, val author: String, val desc: String,
    val enabled: Boolean, val removing: Boolean, val action: Boolean, val web: Boolean,
    val banner: String?, val zygisk: Boolean = false
)

data class AppRow(
    val pkg: String, val label: String, val uid: Int,
    val allowed: Boolean, val custom: Boolean, val exp: Long
)

/** mode: 0 bawaan, 1 templat, 2 kustom. ns: 0 warisan, 1 global, 2 individu */
data class Prof(val mode: Int = 0, val tmpl: String = "Default", val exp: Long = 0, val umount: Boolean = true, val ns: Int = 0)

data class Tripped(val at: Long, val mods: List<String>)

data class Info(
    val kernel: String, val selinux: String, val fingerprint: String, val manager: String, val ksud: String,
    val root: Boolean, val guard: Boolean, val keys: Boolean, val tripped: Tripped?
)

fun q(s: String) = "'" + s.replace("'", "'\\''") + "'"

/** Eksekusi shell. Root lewat `su`; tanpa root dijalankan sebagai shell biasa. */
object Sh {
    lateinit var app: Context
    @Volatile var rootOk = false

    fun init(c: Context) { app = c.applicationContext }

    val ksud: String? get() = File(app.applicationInfo.nativeLibraryDir, "libksud.so").takeIf { it.exists() }?.absolutePath

    fun exec(cmd: String, root: Boolean = rootOk, onLine: ((String) -> Unit)? = null): Out = try {
        val p = ProcessBuilder(if (root) "su" else "sh").redirectErrorStream(true).start()
        p.outputStream.bufferedWriter().use { it.write(cmd + "\nexit\n") }
        val sb = StringBuilder()
        p.inputStream.bufferedReader().forEachLine { sb.appendLine(it); onLine?.invoke(it) }
        Out(p.waitFor(), sb.toString().trim())
    } catch (e: Exception) {
        Out(127, e.message ?: "error")
    }

    suspend fun io(cmd: String, root: Boolean = rootOk, onLine: ((String) -> Unit)? = null) =
        withContext(Dispatchers.IO) { exec(cmd, root, onLine) }

    suspend fun detect(): Boolean {
        val o = io("id -u", root = true)
        rootOk = o.ok && o.text.trim().lines().last() == "0"
        return rootOk
    }
}

object Store {
    private lateinit var sp: android.content.SharedPreferences
    private lateinit var dir: File

    fun init(c: Context) { sp = c.getSharedPreferences("mikirsu", 0); dir = c.filesDir }
    fun b(k: String, d: Boolean) = sp.getBoolean(k, d)
    fun setB(k: String, v: Boolean) = sp.edit().putBoolean(k, v).apply()
    fun s(k: String, d: String) = sp.getString(k, d) ?: d
    fun setS(k: String, v: String) = sp.edit().putString(k, v).apply()
    fun allow(): Set<String> = sp.getStringSet("allow", emptySet())!!.toSet()
    fun setAllow(s: Set<String>) = sp.edit().putStringSet("allow", s).apply()

    fun hasProf(pkg: String) = s("prof:$pkg", "").isNotEmpty()
    fun prof(pkg: String): Prof {
        val p = s("prof:$pkg", "").split(",")
        return if (p.size < 5) Prof() else Prof(p[0].toInt(), p[1], p[2].toLong(), p[3] == "1", p[4].toInt())
    }
    fun setProf(pkg: String, p: Prof) = setS("prof:$pkg", "${p.mode},${p.tmpl},${p.exp},${if (p.umount) 1 else 0},${p.ns}")

    // profil modul
    fun profiles(): List<String> = s("mprofs", "").split("|").filter { it.isNotBlank() }
    fun profileIds(n: String): List<String> = s("mp:$n", "").split(",").filter { it.isNotBlank() }
    fun saveProfile(n: String, ids: List<String>) {
        setS("mp:$n", ids.joinToString(","))
        setS("mprofs", (profiles() + n).distinct().joinToString("|"))
    }
    fun delProfile(n: String) {
        setS("mprofs", profiles().filter { it != n }.joinToString("|"))
        sp.edit().remove("mp:$n").apply()
    }

    private val logFile get() = File(dir, "su.log")
    fun log(msg: String) {
        if (!b("sulog", true)) return
        logFile.appendText("${SimpleDateFormat("dd/MM HH:mm:ss", Locale.US).format(Date())}  $msg\n")
    }
    fun logs(): List<String> = if (logFile.exists()) logFile.readLines().takeLast(300).reversed() else emptyList()
    fun clearLogs() { logFile.delete() }
}

object Backend {
    const val BASE = "/data/adb/modules"
    const val MD = "/data/adb/mikirsu"
    const val PFD = "/data/adb/post-fs-data.d/mikirsu_bootguard.sh"
    const val SVD = "/data/adb/service.d/mikirsu_service.sh"

    val KMIS = listOf("android12-5.10", "android13-5.10", "android13-5.15", "android14-5.15", "android14-6.1", "android15-6.6", "android16-6.12", "android17-6.18")

    fun guessKmi(): String {
        val v = System.getProperty("os.version") ?: ""
        val m = Regex("(\\d+\\.\\d+)\\.\\d+.*?android(\\d+)").find(v)
        return if (m != null) "android${m.groupValues[2]}-${m.groupValues[1]}" else ""
    }

    suspend fun info(): Info {
        val root = Sh.detect()
        val se = Sh.io("getenforce", root = false).text.ifBlank { "-" }
        val k = Sh.ksud
        val kv = when {
            k == null -> "tidak ada di APK"
            !root -> "-"
            else -> Sh.io("$k debug version").text.lines().lastOrNull().orEmpty().ifBlank { "-" }
        }
        var guard = false; var keys = false; var tr: Tripped? = null
        if (root) {
            guard = Sh.io("[ -f $PFD ]").ok
            keys = Sh.io("[ -f $MD/keyguard.pid ] && kill -0 \$(cat $MD/keyguard.pid)").ok
            val parts = Sh.io("cat $MD/tripped_list 2>/dev/null; echo @@; cat $MD/tripped_at 2>/dev/null").text.split("@@")
            val mods = parts[0].lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (mods.isNotEmpty()) tr = Tripped(parts.getOrNull(1)?.trim()?.toLongOrNull() ?: 0L, mods)
        }
        return Info(System.getProperty("os.version") ?: "-", se, Build.FINGERPRINT, BuildConfig.VERSION_NAME, kv, root, guard, keys, tr)
    }

    suspend fun modules(): List<Mod> = withContext(Dispatchers.IO) {
        if (!Sh.rootOk) return@withContext emptyList()
        val cache = File(Sh.app.cacheDir, "banners").apply { mkdirs() }
        val sc = """
for d in $BASE/*/; do
 [ -f "§{d}module.prop" ] || continue
 id=§(basename "§d")
 echo "@@MOD|§id|§([ -f "§{d}disable" ] && echo 0 || echo 1)|§([ -f "§{d}remove" ] && echo 1 || echo 0)|§([ -f "§{d}action.sh" ] && echo 1 || echo 0)|§([ -d "§{d}webroot" ] && echo 1 || echo 0)"
 cat "§{d}module.prop"; echo
 for b in banner.png banner.jpg banner.jpeg banner.webp; do [ -f "§{d}§b" ] && { echo "banner_auto=§b"; break; }; done
 echo "@@END"
done
""".replace('§', '$')
        val res = mutableListOf<Mod>()
        var hdr: List<String>? = null
        val props = mutableMapOf<String, String>()
        for (ln in Sh.exec(sc).text.lines()) {
            when {
                ln.startsWith("@@MOD|") -> { hdr = ln.split("|"); props.clear() }
                ln == "@@END" -> {
                    val h = hdr ?: continue
                    val id = h[1]
                    var banner = (props["banner"] ?: props["banner_auto"])?.trim()?.takeIf { it.isNotEmpty() }
                    if (banner != null && !banner.startsWith("http")) {
                        val dst = "${cache.absolutePath}/$id.img"
                        val r = Sh.exec("cat ${q("$BASE/$id/${banner.trimStart('/')}")} > ${q(dst)} && chmod 666 ${q(dst)}")
                        banner = if (r.ok) dst else null
                    }
                    res += Mod(
                        id, props["name"] ?: id, props["version"] ?: "", props["author"] ?: "", props["description"] ?: "",
                        h[2] == "1", h[3] == "1", h[4] == "1", h[5] == "1", banner, id.contains("zygisk")
                    )
                    hdr = null
                }
                hdr != null && "=" in ln -> props[ln.substringBefore("=").trim()] = ln.substringAfter("=").trim()
            }
        }
        res.sortedBy { it.name.lowercase() }
    }

    suspend fun setEnabled(id: String, on: Boolean) {
        Sh.io(if (on) "rm -f ${q("$BASE/$id/disable")}" else "touch ${q("$BASE/$id/disable")}")
    }

    suspend fun setRemove(id: String, rm: Boolean) {
        Sh.io(if (rm) "touch ${q("$BASE/$id/remove")}" else "rm -f ${q("$BASE/$id/remove")}")
    }

    suspend fun applyEnabledSet(ids: Set<String>, all: List<Mod>) {
        all.forEach { setEnabled(it.id, it.id in ids) }
    }

    suspend fun runAction(id: String): String =
        Sh.io("cd ${q("$BASE/$id")} && ASH_STANDALONE=1 KSU=true sh ./action.sh 2>&1").text.ifBlank { "(tidak ada keluaran)" }

    suspend fun installZip(uri: Uri, onLine: (String) -> Unit): Boolean = withContext(Dispatchers.IO) {
        if (!Sh.rootOk) { onLine("! Butuh root"); return@withContext false }
        val f = File(Sh.app.cacheDir, "module.zip")
        onLine("- Menyalin zip")
        Sh.app.contentResolver.openInputStream(uri)?.use { i -> f.outputStream().use { i.copyTo(it) } }
            ?: return@withContext false
        val k = Sh.ksud
        val cmd = if (k != null) "$k module install ${q(f.absolutePath)} 2>&1" else """
Z=${q(f.absolutePath)}
id=§(unzip -p §Z module.prop | grep '^id=' | cut -d= -f2 | tr -d '\r')
[ -n "§id" ] || { echo 'module.prop tidak valid'; exit 1; }
mkdir -p $BASE/§id && unzip -o §Z -d $BASE/§id && echo "Terpasang: §id. Reboot untuk menerapkan."
""".replace('§', '$')
        Sh.exec(cmd, onLine = onLine).ok
    }

    suspend fun reboot(mode: String) {
        Sh.io(
            when (mode) {
                "force" -> "sync; reboot -f; sleep 3; echo 1 > /proc/sys/kernel/sysrq; echo b > /proc/sysrq-trigger"
                "soft" -> "setprop ctl.restart zygote"
                "" -> "svc power reboot || reboot"
                else -> "reboot $mode"
            }
        )
    }

    suspend fun syncAllow(uids: Collection<Int>) {
        if (!Sh.rootOk) return
        Sh.io("mkdir -p $MD && printf '%s\\n' ${uids.joinToString(" ")} > $MD/allow.list")
    }

    suspend fun feature(name: String, on: Boolean): Boolean {
        val k = Sh.ksud ?: return false
        if (!Sh.rootOk) return false
        return Sh.io("$k feature set $name ${if (on) 1 else 0}").ok
    }

    // ---------- Pelindung bootloop + tombol darurat ----------
    suspend fun writeConfig() {
        if (!Sh.rootOk) return
        val lines = listOf(
            "boot_guard=${if (Store.b("boot_guard", true)) 1 else 0}",
            "boot_limit=${Store.s("boot_limit", "3")}",
            "key_force=${if (Store.b("key_force", true)) 1 else 0}",
            "key_force_sec=${Store.s("key_force_sec", "8")}",
            "key_rec=${if (Store.b("key_rec", true)) 1 else 0}",
            "key_rec_sec=${Store.s("key_rec_sec", "5")}"
        )
        Sh.io("mkdir -p $MD && printf '%s\\n' ${lines.joinToString(" ") { q(it) }} > $MD/config")
    }

    private fun asset(name: String): File {
        val f = File(Sh.app.cacheDir, name)
        Sh.app.assets.open("scripts/$name").use { i -> f.outputStream().use { i.copyTo(it) } }
        return f
    }

    suspend fun installScripts(): Boolean = withContext(Dispatchers.IO) {
        if (!Sh.rootOk) return@withContext false
        val b = asset("bootguard.sh"); val s = asset("service.sh"); val k = asset("keyguard.sh")
        writeConfig()
        Sh.exec(
            "mkdir -p /data/adb/post-fs-data.d /data/adb/service.d $MD && " +
                "cp -f ${q(b.path)} $PFD && cp -f ${q(s.path)} $SVD && cp -f ${q(k.path)} $MD/keyguard.sh && " +
                "chmod 755 $PFD $SVD $MD/keyguard.sh"
        ).ok
    }

    suspend fun removeScripts() {
        Sh.io("sh $MD/keyguard.sh stop; rm -f $PFD $SVD")
    }

    suspend fun keysApply() {
        if (!Sh.rootOk) return
        val want = Store.b("key_force", true) || Store.b("key_rec", true)
        Sh.io("sh $MD/keyguard.sh stop; " + if (want) "sh $MD/keyguard.sh start" else "true")
    }

    suspend fun restoreTripped(ids: List<String>, all: List<String>) {
        ids.forEach { Sh.io("rm -f ${q("$BASE/$it/disable")}") }
        val rest = all.filter { it !in ids }
        if (rest.isEmpty()) clearTripped()
        else Sh.io("printf '%s\\n' ${rest.joinToString(" ") { q(it) }} > $MD/tripped_list")
    }

    suspend fun clearTripped() { Sh.io("rm -f $MD/tripped_list $MD/tripped_at") }

    // ---------- Patch ----------
    private fun saveToDownloads(f: File, name: String): String? = try {
        if (Build.VERSION.SDK_INT >= 29) {
            val v = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
                put(MediaStore.Downloads.RELATIVE_PATH, "Download")
            }
            val u = Sh.app.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v)
            if (u == null) null else {
                Sh.app.contentResolver.openOutputStream(u)?.use { o -> f.inputStream().use { it.copyTo(o) } }
                "Download/$name"
            }
        } else {
            val d = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).apply { mkdirs() }
            f.copyTo(File(d, name), true); "Download/$name"
        }
    } catch (e: Exception) { null }

    /** Patch image boot/init_boot kernel vanilla (GKI), mode LKM, lewat ksud. Tidak butuh root bila sumbernya file. */
    suspend fun patch(src: Uri?, kmi: String, flash: Boolean, log: (String) -> Unit): Boolean = withContext(Dispatchers.IO) {
        val k = Sh.ksud ?: run { log("! libksud.so tidak ada di APK. Build ulang lewat workflow."); return@withContext false }
        val root = Sh.rootOk
        val work = File(Sh.app.cacheDir, "patch").apply { deleteRecursively(); mkdirs() }
        val img = File(work, "boot.img")
        if (src != null) {
            log("> Menyalin image pilihan")
            val ok = Sh.app.contentResolver.openInputStream(src)?.use { i -> img.outputStream().use { i.copyTo(it) }; true } ?: false
            if (!ok) { log("! Tidak bisa membuka file"); return@withContext false }
        } else {
            if (!root) { log("! Butuh root untuk mengambil dari perangkat. Pilih file boot.img."); return@withContext false }
            val slot = Sh.exec("getprop ro.boot.slot_suffix").text.trim()
            val part = if (Sh.exec("[ -e /dev/block/by-name/init_boot$slot ]").ok) "init_boot" else "boot"
            log("> Membaca partisi $part$slot")
            Sh.exec("chmod 777 ${q(work.absolutePath)}")
            val r = Sh.exec("dd if=/dev/block/by-name/$part$slot of=${q(img.absolutePath)} && chmod 666 ${q(img.absolutePath)}")
            if (!r.ok) { log("! Gagal membaca partisi"); return@withContext false }
        }
        val doFlash = flash && root
        log("> ksud boot-patch (KMI $kmi)")
        val r = Sh.exec(
            "cd ${q(work.absolutePath)} && $k boot-patch -b ${q(img.absolutePath)} --kmi $kmi -o ${q(work.absolutePath)}${if (doFlash) " --flash" else ""} 2>&1",
            root = root, onLine = log
        )
        if (!r.ok) { log("! boot-patch gagal (kode ${r.code})"); return@withContext false }
        if (doFlash) { log("> Selesai. Reboot untuk menerapkan."); return@withContext true }
        val name = "mikirsu_patched_${System.currentTimeMillis() / 1000}.img"
        if (root) {
            val c = Sh.exec("f=§(ls -t ${q(work.absolutePath)}/*patched*.img | head -1); cp \"§f\" /sdcard/Download/$name".replace('§', '$'))
            log(if (c.ok) "> Disimpan: Download/$name" else "! Gagal menyalin hasil")
            return@withContext c.ok
        }
        val out = work.listFiles()?.filter { it.name.contains("patched") && it.name.endsWith(".img") }?.maxByOrNull { it.lastModified() }
        if (out == null) { log("! File hasil tidak ditemukan"); return@withContext false }
        val saved = saveToDownloads(out, name)
        log(if (saved != null) "> Disimpan: $saved" else "! Gagal menyimpan ke Download")
        saved != null
    }

    suspend fun restore(log: (String) -> Unit): Boolean = withContext(Dispatchers.IO) {
        val k = Sh.ksud
        if (k == null || !Sh.rootOk) { log("! Butuh root dan libksud.so"); return@withContext false }
        Sh.exec("$k boot-restore --flash 2>&1", onLine = log).ok
    }
}
