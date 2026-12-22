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
import java.security.MessageDigest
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
    val root: Boolean, val guard: Boolean, val keys: Boolean, val tripped: Tripped?,
    // Modul kernel (LKM) kita terdeteksi aktif oleh kernel, independen dari status "su".
    val lkmActive: Boolean = false,
    // Guard LKM SusFS (KernelSU Next) termuat: /sys/module/susfs_guard_lkm ada (root-only).
    val susfs: Boolean = false,
    // Nama fitur `ksud feature` yang benar-benar didukung kernel yang sedang berjalan.
    val features: Set<String> = emptySet()
)

data class SetDef(val icon: String, val title: String, val desc: String, val key: String, val def: Boolean, val feature: String? = null)

/** Fitur KernelSU bawaan (ksud feature). key = nama fitur, def = nilai default mikirSU. */
val KSU_FEATURES = listOf(
    SetDef("shield", "Perintah klasik SU", "Izinkan akses Root lewat /system/bin/su pada proses baru", "su_compat", true, "su_compat"),
    SetDef("layers", "Umount kernel", "Unmount modul dari kernel pada Profil Aplikasi", "kernel_umount", true, "kernel_umount"),
    SetDef("eye", "Sembunyikan modifikasi SELinux", "Saring hasil /sys/fs/selinux untuk UID aplikasi", "selinux_hide", true, "selinux_hide"),
    SetDef("log", "Log Su", "Catat permintaan root di kernel dan perubahan izin di aplikasi", "sulog", true, "sulog"),
    SetDef("power", "Root ADB", "Jalankan adbd sebagai root (butuh libadbroot dari daemon ksud)", "adb_root", false, "adb_root"),
    SetDef("lock", "SU shell hanya dari ADB", "Batasi root untuk UID shell hanya dari sesi adb atau proses root", "shell_su_adb_only", false, "shell_su_adb_only")
)

fun q(s: String) = "'" + s.replace("'", "'\\''") + "'"

/** Eksekusi shell. Root lewat libksud.so (`debug su`) bila tersedia, lalu `su`; tanpa root dijalankan sebagai shell biasa. */
object Sh {
    lateinit var app: Context
    @Volatile var rootOk = false
    @Volatile private var rootShell: List<String>? = null
    private const val UP_MARK = "@@MIKIRSU_UP@@"
    private const val RC_MARK = "@@MIKIRSU_RC@@"

    fun init(c: Context) { app = c.applicationContext }

    val ksud: String? get() = File(app.applicationInfo.nativeLibraryDir, "libksud.so").takeIf { it.exists() }?.absolutePath

    // Manager TIDAK bisa mengandalkan `su` di boot pertama: shim su KernelSU menunjuk ke
    // /data/adb/ksud, file yang justru baru bisa dipasang setelah punya root. libksud.so yang
    // ikut di APK bisa dipanggil langsung sebagai `libksud.so debug su`: ia meminta root ke
    // kernel lewat ioctl KSU_IOCTL_GRANT_ROOT. Kernel mengizinkan itu selama APK ini sudah
    // dikenali sebagai manager (paket + tanda tangan cocok), tanpa perlu daemon atau root lain.
    private fun rootCandidates(): List<List<String>> = buildList {
        ksud?.let { add(listOf(it, "debug", "su")) }
        add(listOf("su"))
    }

    private data class Run(val out: Out, val shellRan: Boolean)

    private fun run(cand: List<String>, cmd: String, marker: Boolean, onLine: ((String) -> Unit)?): Run {
        val script = if (marker) {
            "printf '\\n$UP_MARK\\n'\n" + cmd +
                "\n__mikirsu_rc=\$?\nprintf '\\n$RC_MARK%s\\n' \"\$__mikirsu_rc\"\nexit \"\$__mikirsu_rc\"\n"
        } else cmd + "\nexit\n"
        var p: Process? = null
        return try {
            val proc = ProcessBuilder(cand).redirectErrorStream(true).start()
            p = proc
            // Proses bisa saja sudah keluar (mis. ditolak kernel) saat kita menulis stdin.
            try { proc.outputStream.bufferedWriter().use { it.write(script) } } catch (_: Exception) {}
            val sb = StringBuilder()
            var up = false
            var rc: Int? = null
            proc.inputStream.bufferedReader().forEachLine { ln ->
                val t = if (marker) ln.trim() else ""
                if (marker && t == UP_MARK) up = true
                else if (marker && ln.contains(RC_MARK)) {
                    rc = ln.substringAfter(RC_MARK).trim().toIntOrNull()
                } else { sb.appendLine(ln); onLine?.invoke(ln) }
            }
            val exit = proc.waitFor()
            if (marker) Run(Out(rc ?: exit, sb.toString().trim()), up || rc != null)
            else Run(Out(exit, sb.toString().trim()), true)
        } catch (e: Exception) {
            Run(Out(127, e.message ?: "error"), false)
        } finally {
            runCatching { p?.destroy() }
        }
    }

    private fun runRoot(cmd: String, onLine: ((String) -> Unit)?): Out {
        val cached = rootShell
        val order = buildList {
            if (cached != null) add(cached)
            rootCandidates().forEach { if (it != cached) add(it) }
        }
        var last = Out(127, "tidak ada shell root")
        for (c in order) {
            val r = run(c, cmd, marker = true, onLine = onLine)
            if (r.shellRan) { rootShell = c; return r.out }
            last = r.out
        }
        if (cached != null) rootShell = null
        return Out(127, last.text.ifBlank { "gagal mendapatkan root" })
    }

    fun exec(cmd: String, root: Boolean = rootOk, onLine: ((String) -> Unit)? = null): Out =
        if (root) runRoot(cmd, onLine)
        else run(listOf("sh"), cmd, marker = false, onLine = onLine).out

    suspend fun io(cmd: String, root: Boolean = rootOk, onLine: ((String) -> Unit)? = null) =
        withContext(Dispatchers.IO) { exec(cmd, root, onLine) }

    fun detectSync(): Boolean {
        val o = exec("id -u", root = true)
        rootOk = o.ok && o.text.trim().lines().lastOrNull()?.trim() == "0"
        return rootOk
    }

    suspend fun detect(): Boolean = withContext(Dispatchers.IO) { detectSync() }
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
    // Harus sama persis dengan KSU_EXPECTED_SIZE/HASH di .github/workflows/build.yml dan
    // app/keystore/keystore.properties, dipakai untuk mendiagnosis kecocokan tanda tangan.
    const val EXPECTED_CERT_SIZE = 891
    const val EXPECTED_CERT_HASH = "9cd9e560ee1ab4497c35dbd7147d5c222f6e92a1eeea7c9a15e332dc722b9469"

    /** (ukuran, sha256) sertifikat tanda tangan APK yang SEDANG berjalan, dibaca langsung dari PackageManager. */
    fun apkCert(): Pair<Int, String>? = try {
        val pm = Sh.app.packageManager
        val pkg = Sh.app.packageName
        val der: ByteArray = if (Build.VERSION.SDK_INT >= 28) {
            val info = pm.getPackageInfo(pkg, android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES)
            val si = info.signingInfo!!
            (if (si.hasMultipleSigners()) si.apkContentsSigners else si.signingCertificateHistory)[0].toByteArray()
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(pkg, android.content.pm.PackageManager.GET_SIGNATURES).signatures!![0].toByteArray()
        }
        der.size to MessageDigest.getInstance("SHA-256").digest(der).joinToString("") { "%02x".format(it) }
    } catch (e: Exception) { null }

    /** null = cocok / tidak bisa dicek; string = alasan ketidakcocokan, untuk ditampilkan tegas ke pengguna. */
    fun certMismatch(): String? {
        val c = apkCert() ?: return null
        if (c.first == EXPECTED_CERT_SIZE && c.second == EXPECTED_CERT_HASH) return null
        return "Tanda tangan APK ini (${c.first} byte, ${c.second.take(12)}…) TIDAK COCOK dengan modul kernel " +
            "($EXPECTED_CERT_SIZE byte, ${EXPECTED_CERT_HASH.take(12)}…). Kernel tidak akan pernah mengenali APK ini " +
            "sebagai manager sampai keduanya cocok: build ulang APK dan modul kernel dari kunci yang sama."
    }

    const val MD = "/data/adb/mikirsu"
    const val PFD = "/data/adb/post-fs-data.d/mikirsu_bootguard.sh"
    const val SVD = "/data/adb/service.d/mikirsu_service.sh"

    val KMIS = listOf("android12-5.10", "android13-5.10", "android13-5.15", "android14-5.15", "android14-6.1", "android15-6.6", "android16-6.12", "android17-6.18")

    fun guessKmi(): String {
        val v = System.getProperty("os.version") ?: ""
        val m = Regex("(\\d+\\.\\d+)\\.\\d+.*?android(\\d+)").find(v)
        if (m != null) return "android${m.groupValues[2]}-${m.groupValues[1]}"
        // Kernel kustom kadang mengganti localversion GKI sehingga penanda androidNN hilang
        // dari uname (mis. 5.10.272-comagaytoze-...). Tanpa fallback ini KMI kosong dan
        // pemanggil jatuh ke android13-5.15 yang salah untuk kernel 5.10.
        val k = Regex("^(\\d+\\.\\d+)").find(v)?.groupValues?.get(1) ?: return ""
        return when (k) {
            "5.10" -> "android12-5.10"
            "5.15" -> "android13-5.15"
            "6.1" -> "android14-6.1"
            "6.6" -> "android15-6.6"
            "6.12" -> "android16-6.12"
            "6.18" -> "android17-6.18"
            else -> ""
        }
    }

    suspend fun info(): Info {
        val root = Sh.detect()
        // saat selinux_hide aktif, getenforce dari UID aplikasi ditolak; shell root tetap bisa membacanya.
        val seRaw = Sh.io("getenforce", root = root).text.lines().lastOrNull().orEmpty().trim()
        val se = if (seRaw.isNotEmpty() && !seRaw.contains("Permission denied", true) && !seRaw.contains("Couldn't", true)) seRaw
                 else Sh.io("getprop ro.boot.selinux", root = false).text.trim().ifBlank { "-" }
        val k = Sh.ksud
        // Query ini TIDAK butuh root: ia bertanya langsung ke kernel "versi KSU berapa", jadi
        // bisa dipakai untuk memastikan modul kernel benar-benar aktif, terlepas dari apakah
        // mikirSU sendiri sudah dikenali sebagai manager atau belum.
        val kv = when {
            k == null -> "tidak ada di APK"
            else -> Sh.io("$k debug version", root = false).text.lines().lastOrNull().orEmpty().ifBlank { "-" }
        }
        // `ksud debug version` mencetak "Kernel Version: 0" kalau driver tidak ada, jadi jangan
        // cuma cek ada angka; versi harus > 0 supaya benar-benar menandakan modul aktif.
        val ver = Regex("Kernel Version:\\s*(\\d+)").find(kv)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val lkmActive = ver > 0
        var guard = false; var keys = false; var tr: Tripped? = null; var susfs = false
        var feats: Set<String> = emptySet()
        if (root) {
            guard = Sh.io("[ -f $PFD ]").ok
            keys = Sh.io("[ -f $MD/keyguard.pid ] && kill -0 \$(cat $MD/keyguard.pid)").ok
            // Guard LKM melindungi dirinya dari pembacaan non-root, jadi cek lewat shell root.
            susfs = Sh.io("[ -d /sys/module/susfs_guard_lkm ]", root = true).ok
            // Hanya tampilkan/terapkan fitur yang benar-benar terdaftar di kernel (bukan NOT_SUPPORTED).
            if (k != null) {
                val fl = Sh.io("$k feature list 2>/dev/null", root = true).text
                feats = Regex("""^\[(?:ENABLED|DISABLED)[^\]]*\]\s+([A-Za-z0-9_]+)""", RegexOption.MULTILINE)
                    .findAll(fl).map { it.groupValues[1] }.toSet()
            }
            val parts = Sh.io("cat $MD/tripped_list 2>/dev/null; echo @@; cat $MD/tripped_at 2>/dev/null").text.split("@@")
            val mods = parts[0].lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (mods.isNotEmpty()) tr = Tripped(parts.getOrNull(1)?.trim()?.toLongOrNull() ?: 0L, mods)
        }
        return Info(System.getProperty("os.version") ?: "-", se, Build.FINGERPRINT, BuildConfig.VERSION_NAME, kv, root, guard, keys, tr, lkmActive, susfs, feats)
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
        // `feature set` hanya mengubah state kernel; `feature save` menulis /data/adb/ksu/.feature_config
        // agar ksud menerapkannya kembali saat post-fs-data (tanpa save, reboot mengembalikan default).
        return Sh.io("$k feature set $name ${if (on) 1 else 0} && $k feature save").ok
    }

    /** Terapkan semua fitur pilihan mikirSU ke kernel lalu simpan agar persisten setelah reboot. */
    suspend fun syncFeatures(states: List<Pair<String, Boolean>>): Boolean {
        val k = Sh.ksud ?: return false
        if (!Sh.rootOk) return false
        val cmds = states.joinToString("\n") { (n, on) -> "$k feature set $n ${if (on) 1 else 0} >/dev/null 2>&1 || true" }
        return Sh.io("$cmds\n$k feature save").ok
    }

    // ---------- SusFS guard LKM (KernelSU Next) ----------
    suspend fun susfsApply(on: Boolean): Boolean = withContext(Dispatchers.IO) {
        if (!Sh.rootOk) return@withContext false
        if (!on) {
            Sh.io(
                "/system/bin/rmmod susfs_guard_lkm 2>/dev/null || /data/adb/ksu/bin/busybox rmmod susfs_guard_lkm 2>/dev/null || true\n" +
                    "rm -f $MD/susfs_guard_lkm.ko\n" +
                    "[ ! -d /sys/module/susfs_guard_lkm ]",
                root = true
            ).ok
        } else {
            val k = Sh.ksud ?: return@withContext false
            val kmi = guessKmi()
            if (kmi.isEmpty()) return@withContext false
            val so = File(Sh.app.applicationInfo.nativeLibraryDir, "lib${kmi}_susfs.so")
            if (!so.exists()) return@withContext false
            Sh.io(
                "mkdir -p $MD\n" +
                    "cp -f ${q(so.absolutePath)} $MD/susfs_guard_lkm.ko && chmod 644 $MD/susfs_guard_lkm.ko\n" +
                    "if [ ! -d /sys/module/susfs_guard_lkm ]; then ${q(k)} insmod $MD/susfs_guard_lkm.ko >/dev/null 2>&1; fi\n" +
                    "sleep 1\n" +
                    "[ -d /sys/module/susfs_guard_lkm ]",
                root = true
            ).ok
        }
    }

    // ---------- Pelindung bootloop + tombol darurat (selalu aktif, tanpa opsi) ----------
    private fun asset(name: String): File {
        val f = File(Sh.app.cacheDir, name)
        Sh.app.assets.open("scripts/$name").use { i -> f.outputStream().use { i.copyTo(it) } }
        return f
    }

    suspend fun installScripts(): Boolean = withContext(Dispatchers.IO) {
        if (!Sh.rootOk) return@withContext false
        val b = asset("bootguard.sh"); val s = asset("service.sh"); val k = asset("keyguard.sh"); val u = asset("susfs.sh")
        val ok = Sh.exec(
            "mkdir -p /data/adb/post-fs-data.d /data/adb/service.d $MD && " +
                "cp -f ${q(b.path)} $PFD && cp -f ${q(s.path)} $SVD && cp -f ${q(k.path)} $MD/keyguard.sh && " +
                "cp -f ${q(u.path)} $MD/susfs.sh && chmod 755 $PFD $SVD $MD/keyguard.sh $MD/susfs.sh && " +
                "rm -f $MD/config"
        ).ok
        if (ok) Store.setS("scripts_ver", BuildConfig.VERSION_CODE.toString())
        ok
    }

    suspend fun keysApply() {
        if (!Sh.rootOk) return
        // Tombol darurat selalu aktif; restart agar skrip terbaru yang berjalan.
        Sh.io("sh $MD/keyguard.sh stop; sh $MD/keyguard.sh start")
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

    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { i -> val b = ByteArray(1 shl 16); while (true) { val n = i.read(b); if (n < 0) break; md.update(b, 0, n) } }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun magicOk(f: File): Boolean = f.inputStream().use { i ->
        val h = ByteArray(8); i.read(h) == 8 && String(h, Charsets.US_ASCII) == "ANDROID!"
    }

    // ---------- Pemeriksaan keselamatan sebelum patch (anti-brick) ----------
    /** Mengembalikan (pemblokir, peringatan). Pemblokir menghentikan patch. */
    suspend fun preflight(src: Uri?, kmi: String): Pair<List<String>, List<String>> = withContext(Dispatchers.IO) {
        val block = mutableListOf<String>(); val warn = mutableListOf<String>()
        fun prop(k: String) = Sh.exec("getprop $k", root = false).text.trim()
        val kv = Regex("^(\\d+)\\.(\\d+)").find(System.getProperty("os.version") ?: "")
        if (kv != null) {
            val maj = kv.groupValues[1].toInt(); val min = kv.groupValues[2].toInt()
            if (maj < 5 || (maj == 5 && min < 10)) block += "Kernel $maj.$min bukan GKI (butuh 5.10+): mode LKM tidak didukung."
        }
        val g = guessKmi()
        if (g.isNotEmpty() && g != kmi) warn += "KMI dipilih ($kmi) beda dengan kernel terdeteksi ($g)."
        if (!File(Sh.app.applicationInfo.nativeLibraryDir, "lib${kmi}_kernelsu.so").exists())
            block += "Modul kernel mikirSU untuk $kmi tidak ada di APK ini. Build ulang lewat workflow GitHub Actions."
        certMismatch()?.let { block += it }

        // Kernel yang SUDAH berisi implementasi root lain (KernelSU/KernelSU-Next/APatch/Magisk/SukiSU)
        // akan bentrok dengan modul mikirSU yang disuntikkan di atasnya: dua-duanya tidak akan berfungsi.
        // Image yang dipatch harus berasal dari boot/init_boot STOCK (belum pernah dipatch root apa pun).
        val osv = System.getProperty("os.version") ?: ""
        val marker = Regex("(?i)kernelsu|ksu|apatch|sukisu|magisk").find(osv)?.value
        // Ini hanya mencerminkan kernel yang SEDANG berjalan sekarang (belum tentu sama dengan
        // file yang mau dipatch, apalagi kalau belum reboot setelah percobaan sebelumnya),
        // jadi sekadar peringatan, bukan pemblokir.
        if (marker != null) warn += "Kernel yang sedang aktif sekarang menyebut \"$marker\". Pastikan FILE yang kamu " +
            "pilih untuk dipatch benar-benar stock (bukan dump dari kernel yang aktif ini)."
        if (prop("ro.product.manufacturer").equals("samsung", true)) warn += "Samsung: flash lewat Odin, dan vbmeta perlu dinonaktifkan."
        if (src == null) {
            if (!Sh.rootOk) block += "Tanpa root, pilih file boot.img atau init_boot.img."
        } else try {
            val cr = Sh.app.contentResolver
            val h = ByteArray(64)
            cr.openInputStream(src)?.use { i -> var off = 0; while (off < 64) { val n = i.read(h, off, 64 - off); if (n < 0) break; off += n } }
            val magic = String(h, 0, 8, Charsets.US_ASCII)
            when {
                magic == "VNDRBOOT" -> block += "Ini vendor_boot, bukan boot atau init_boot."
                magic != "ANDROID!" -> block += "Bukan image boot Android (header ANDROID! tidak ada)."
                else -> { val hv = h[40].toInt() and 0xFF; if (hv < 3) warn += "Header boot v$hv: perangkat non-GKI 2.0, pastikan cocok." }
            }
            val len = cr.openAssetFileDescriptor(src, "r")?.use { it.length } ?: -1L
            if (len in 0 until (2L shl 20)) block += "Ukuran image terlalu kecil (${len / 1024} KB). Kemungkinan file rusak."
        } catch (e: Exception) { block += "File tidak bisa dibaca." }
        block to warn
    }

    /** Patch image boot/init_boot kernel vanilla (GKI), mode LKM, lewat ksud. Tidak butuh root bila sumbernya file. */
    suspend fun patch(src: Uri?, kmi: String, flash: Boolean, log: (String) -> Unit): Boolean = withContext(Dispatchers.IO) {
        val (blocks, _) = preflight(src, kmi)
        if (blocks.isNotEmpty()) { blocks.forEach { log("! $it") }; return@withContext false }
        val k = Sh.ksud ?: run { log("! libksud.so tidak ada di APK. Build lewat workflow."); return@withContext false }
        val root = Sh.rootOk
        val ts = System.currentTimeMillis() / 1000
        val work = File(Sh.app.cacheDir, "patch").apply { deleteRecursively(); mkdirs() }
        val img = File(work, "boot.img")
        var part = ""; var slot = ""
        if (src != null) {
            log("> Menyalin image pilihan")
            val ok = Sh.app.contentResolver.openInputStream(src)?.use { i -> img.outputStream().use { i.copyTo(it) }; true } ?: false
            if (!ok) { log("! Tidak bisa membuka file"); return@withContext false }
            saveToDownloads(img, "mikirsu_original_$ts.img")?.let { log("> Salinan asli disimpan: $it (simpan baik-baik)") }
        } else {
            slot = Sh.exec("getprop ro.boot.slot_suffix").text.trim()
            part = if (Sh.exec("[ -e /dev/block/by-name/init_boot$slot ]").ok) "init_boot" else "boot"
            val bk = "/sdcard/Download/mikirsu_backup_${part}${slot}_$ts.img"
            log("> Mencadangkan $part$slot ke $bk")
            val b = Sh.exec("dd if=/dev/block/by-name/$part$slot of=${q(bk)} && sync")
            if (!b.ok) { log("! Cadangan gagal. Patch dibatalkan demi keamanan."); return@withContext false }
            Store.setS("bk_path", bk); Store.setS("bk_part", "$part$slot")
            Sh.exec("cp ${q(bk)} ${q(img.absolutePath)} && chmod 666 ${q(img.absolutePath)}")
            if (!img.exists() || !magicOk(img)) { log("! Dump partisi tidak valid. Dibatalkan."); return@withContext false }
        }
        // Modul kernel (.ko) khusus mikirSU, dibangun dengan tanda tangan kita sendiri (lihat .github/workflows/build.yml)
        // dan diikutkan di APK sebagai lib<KMI>_kernelsu.so. Tanpa ini, ksud memakai modul bawaan yang
        // hanya mengenali KernelSU Manager resmi, sehingga mikirSU tidak pernah mendapat akses root.
        val nl = Sh.app.applicationInfo.nativeLibraryDir
        val moduleSo = File(nl, "lib${kmi}_kernelsu.so")
        if (!moduleSo.exists()) { log("! Modul kernel untuk $kmi tidak ada di APK ini. Build ulang lewat workflow."); return@withContext false }
        val ko = File(work, "kernelsu.ko"); moduleSo.copyTo(ko, overwrite = true)
        log("> ksud boot-patch (KMI $kmi, modul mikirSU)")
        val r = Sh.exec("cd ${q(work.absolutePath)} && $k boot-patch -b ${q(img.absolutePath)} -m ${q(ko.absolutePath)} --kmi $kmi -o ${q(work.absolutePath)} 2>&1", root = false, onLine = log)
        if (!r.ok) { log("! boot-patch gagal (kode ${r.code})"); return@withContext false }
        val out = work.listFiles()?.filter { it.name.contains("patched") && it.name.endsWith(".img") }?.maxByOrNull { it.lastModified() }
        if (out == null) { log("! File hasil tidak ditemukan"); return@withContext false }
        // validasi hasil
        if (!magicOk(out) || out.length() < (2L shl 20) || out.length() < img.length() / 2) {
            log("! Hasil patch tidak valid (header/ukuran). Tidak disimpan."); return@withContext false
        }
        log("> Hasil valid: ${out.length() / 1024} KB")
        log("> Pengenalan manager dilakukan kernel sendiri saat boot, tidak perlu daemon untuk itu.")
        if (Sh.rootOk) installDaemon(log) // best effort, cuma untuk fitur modul & perkakas tambahan
        if (flash && src == null && root) {
            val dev = "/dev/block/by-name/$part$slot"
            val psz = Sh.exec("blockdev --getsize64 $dev").text.trim().toLongOrNull()
            if (psz != null && out.length() > psz) { log("! Hasil lebih besar dari partisi. Dibatalkan."); return@withContext false }
            val sha = sha256(out)
            log("> Flash ke $part$slot")
            val w = Sh.exec("dd if=${q(out.absolutePath)} of=$dev && sync")
            val chk = Sh.exec("head -c ${out.length()} $dev | sha256sum").text.trim().substringBefore(' ')
            if (!w.ok || chk != sha) {
                log("! Verifikasi gagal. Mengembalikan cadangan…")
                Sh.exec("dd if=${q(Store.s("bk_path", ""))} of=$dev && sync")
                log("! Cadangan dikembalikan. Tidak ada perubahan pada boot.")
                return@withContext false
            }
            log("> Terverifikasi (SHA-256 cocok)")
            log("> Selesai. Reboot untuk menerapkan.")
            return@withContext true
        }
        val saved = saveToDownloads(out, "mikirsu_patched_$ts.img")
        log(if (saved != null) "> Disimpan: $saved" else "! Gagal menyimpan ke Download")
        saved != null
    }

    /**
     * Daemon userspace di /data/adb/ksud dipakai kernel saat boot untuk menjalankan skrip
     * post-fs-data/services (modul, dsb). Ini BUKAN syarat pengenalan manager: root untuk
     * mikirSU sendiri diambil lewat `libksud.so debug su` (lihat Sh). Setelah root pertama
     * aktif, VM.refresh memasang daemon ini otomatis; tombol manual tetap tersedia.
     */
    /**
     * Daemon /data/adb/ksud harus berasal dari libksud.so bawaan APK ini. Manager lain
     * (mis. KernelSU Next) bisa meninggalkan ksud dengan path sama tetapi UAPI berbeda,
     * jadi keberadaan file saja tidak cukup: hash-nya harus sama dengan libksud.so APK.
     */
    suspend fun daemonInstalled(): Boolean {
        if (!Sh.rootOk) return false
        val k = Sh.ksud ?: return false
        val want = sha256(File(k))
        val got = Sh.io("sha256sum /data/adb/ksud 2>/dev/null", root = true).text
            .trim().substringBefore(' ').trim().lowercase()
        return got == want
    }

    suspend fun installDaemon(log: (String) -> Unit): Boolean = withContext(Dispatchers.IO) {
        val k = Sh.ksud ?: run { log("! libksud.so tidak ada di APK."); return@withContext false }
        if (!Sh.rootOk) {
            log("! Belum ada akses root. Modul kernel harus aktif dan APK ini dikenali sebagai manager (reboot setelah flash).")
            log("  Manual dari shell root lain: $k install")
            return@withContext false
        }
        if (daemonInstalled()) {
            log("> Daemon /data/adb/ksud sudah terpasang dan cocok dengan libksud.so APK ini.")
            return@withContext true
        }
        log("> Memasang daemon /data/adb/ksud dari libksud.so bawaan APK")
        val r = Sh.exec("${q(k)} install 2>&1", root = true, onLine = log)
        val ok = r.ok && daemonInstalled()
        log(if (ok) "> Daemon terpasang dan terverifikasi (hash cocok). Reboot agar skrip modul ikut berjalan saat boot."
            else "! Gagal memasang daemon (kode ${r.code}).")
        ok
    }

    suspend fun restore(log: (String) -> Unit): Boolean = withContext(Dispatchers.IO) {
        if (!Sh.rootOk) { log("! Butuh root. Tanpa root, flash file mikirsu_original dari Download lewat fastboot."); return@withContext false }
        val bk = Store.s("bk_path", ""); val part = Store.s("bk_part", "")
        if (bk.isNotEmpty() && part.isNotEmpty() && Sh.exec("[ -f ${q(bk)} ]").ok) {
            val dev = "/dev/block/by-name/$part"
            log("> Memulihkan $part dari cadangan")
            val sz = Sh.exec("wc -c < ${q(bk)}").text.trim().toLongOrNull()
            val w = Sh.exec("dd if=${q(bk)} of=$dev && sync")
            val want = Sh.exec("sha256sum ${q(bk)}").text.substringBefore(' ').trim()
            val got = if (sz != null) Sh.exec("head -c $sz $dev | sha256sum").text.substringBefore(' ').trim() else ""
            val ok = w.ok && want.isNotEmpty() && want == got
            log(if (ok) "> Boot asli dipulihkan dan terverifikasi. Reboot." else "! Verifikasi gagal")
            return@withContext ok
        }
        val k = Sh.ksud
        if (k == null) { log("! Tidak ada cadangan dan libksud.so"); return@withContext false }
        Sh.exec("$k boot-restore --flash 2>&1", onLine = log).ok
    }
}
