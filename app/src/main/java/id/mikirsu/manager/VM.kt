package id.mikirsu.manager

import android.app.Application
import android.content.pm.ApplicationInfo
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class VM(app: Application) : AndroidViewModel(app) {
    var tab by mutableIntStateOf(0)
    var info by mutableStateOf<Info?>(null)
    var scanning by mutableStateOf(false)
    var mods by mutableStateOf<List<Mod>>(emptyList())
    var apps by mutableStateOf<List<AppRow>>(emptyList())
    var msg by mutableStateOf<String?>(null)
    var profPkg by mutableStateOf<String?>(null)
    var showLogs by mutableStateOf(false)
    var showPatch by mutableStateOf(false)
    var themeMode by mutableIntStateOf(Store.s("theme", "0").toInt())
    var sortAllowed by mutableStateOf(true)
    var accent by mutableIntStateOf(Store.s("accent", "0").toInt())
    var amoled by mutableStateOf(Store.b("amoled", false))
    var pfBlock by mutableStateOf<List<String>>(emptyList())
    var pfWarn by mutableStateOf<List<String>>(emptyList())
    var locked by mutableStateOf(Store.b("locked", false))
    val profiles = mutableStateListOf<String>().apply { addAll(Store.profiles()) }
    private val flags = mutableStateMapOf<String, Boolean>()
    private val nums = mutableStateMapOf<String, Int>()
    private val labels = HashMap<String, String>()
    private var daemonAutoTried = false
    private var featuresSynced = false
    private var susfsSynced = false

    // dialog keluaran (aksi modul / pasang zip)
    var outTitle by mutableStateOf<String?>(null)
    val outLines = mutableStateListOf<String>()
    var running by mutableStateOf(false)

    // patch
    var patchSrc by mutableStateOf<Uri?>(null)
    var patchName by mutableStateOf("")
    var kmi by mutableStateOf(Backend.guessKmi().ifEmpty { "android13-5.15" })
    var patchFlash by mutableStateOf(false)
    var patchOk by mutableStateOf<Boolean?>(null)
    val plog = mutableStateListOf<String>()
    var patching by mutableStateOf(false)

    val installed get() = info?.root == true

    init {
        refresh()
        // cabut otomatis root sementara yang kedaluwarsa
        viewModelScope.launch {
            while (true) {
                delay(15000)
                val now = System.currentTimeMillis()
                apps.filter { it.exp in 1..now }.forEach { a ->
                    commitAllow(a.pkg, false)
                    Store.setProf(a.pkg, Store.prof(a.pkg).copy(exp = 0))
                    Store.log("Root sementara habis: ${a.label}")
                    loadApps()
                }
            }
        }
    }

    fun toast(s: String) { msg = s }
    fun flag(k: String, d: Boolean) = flags[k] ?: Store.b(k, d)
    fun setFlag(k: String, v: Boolean) { Store.setB(k, v); flags[k] = v }
    fun num(k: String, d: Int) = nums[k] ?: Store.s(k, d.toString()).toInt()
    fun setTheme(m: Int) { themeMode = m; Store.setS("theme", m.toString()) }

    fun refresh() {
        viewModelScope.launch {
            scanning = true
            var i = Backend.info()
            if (i.root) {
                // Pelindung bootloop + tombol darurat selalu aktif; perbarui skrip saat versi baru.
                if (!i.guard || Store.s("scripts_ver", "") != BuildConfig.VERSION_CODE.toString()) {
                    Backend.installScripts(); Backend.keysApply(); i = Backend.info()
                }
                // Root manager sudah didapat lewat `libksud.so debug su`; pasang daemon
                // /data/adb/ksud sekali saja supaya skrip post-fs-data/services/modul ikut jalan.
                if (!daemonAutoTried) {
                    daemonAutoTried = true
                    if (!Backend.daemonInstalled()) {
                        val lines = mutableListOf<String>()
                        if (Backend.installDaemon { lines.add(it) }) Store.log("Daemon /data/adb/ksud terpasang otomatis")
                        else Store.log("Pasang daemon otomatis gagal: ${lines.lastOrNull() ?: "-"}")
                    }
                }
                // Terapkan fitur KernelSU pilihan (termasuk selinux_hide & kernel_umount) lalu simpan
                // supaya ksud memuatnya lagi saat boot.
                if (!featuresSynced && i.features.isNotEmpty()) {
                    // Lewati fitur yang tidak didukung kernel (mis. shell_su_adb_only di kernel tertentu)
                    // supaya tidak ada toggle mati dan `feature save` tetap bersih.
                    val states = KSU_FEATURES.filter { it.key in i.features }.map { it.key to Store.b(it.key, it.def) }
                    featuresSynced = Backend.syncFeatures(states)
                    if (!featuresSynced) Store.log("Sinkronisasi fitur KernelSU gagal")
                }
                // Muat/lepas guard LKM SusFS sesuai pilihan.
                if (!susfsSynced) {
                    val want = Store.b("susfs", true)
                    val ok = Backend.susfsApply(want)
                    susfsSynced = ok || !want
                    if (want && !ok) Store.log("SusFS gagal dimuat (modul/KMI tidak tersedia)")
                    i = Backend.info()
                }
            }
            info = i
            mods = Backend.modules()
            loadApps()
            delay(400)
            scanning = false
        }
    }

    suspend fun loadApps() {
        val ctx = getApplication<Application>()
        apps = withContext(Dispatchers.IO) {
            val pm = ctx.packageManager
            val al = Store.allow()
            pm.getInstalledApplications(0)
                .filter { it.packageName != ctx.packageName && (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 }
                .map { ai ->
                    val p = Store.prof(ai.packageName)
                    AppRow(
                        ai.packageName, labels.getOrPut(ai.packageName) { ai.loadLabel(pm).toString() }, ai.uid,
                        ai.packageName in al, Store.hasProf(ai.packageName), p.exp
                    )
                }.sortedWith(compareByDescending<AppRow> { it.allowed }.thenBy { it.label.lowercase() })
        }
    }

    private suspend fun commitAllow(pkg: String, on: Boolean) {
        val s = Store.allow().toMutableSet()
        if (on) s += pkg else s -= pkg
        Store.setAllow(s)
        Backend.syncAllow(apps.filter { it.pkg in s }.map { it.uid })
    }

    fun setAllow(a: AppRow, on: Boolean) = viewModelScope.launch {
        if (locked) { toast("Kunci darurat aktif. Buka kunci dulu"); return@launch }
        if (!installed) { toast("Manager belum terpasang. Patch dulu di Beranda"); return@launch }
        commitAllow(a.pkg, on)
        if (!on) { val p = Store.prof(a.pkg); if (p.exp > 0) Store.setProf(a.pkg, p.copy(exp = 0)) }
        Store.log("${if (on) "Izin diberikan" else "Izin dicabut"}: ${a.label} (uid ${a.uid})")
        loadApps()
        toast("${a.label} ${if (on) "diizinkan" else "dicabut"}")
    }

    fun tempRoot(a: AppRow, minutes: Int) = viewModelScope.launch {
        if (locked || !installed) { toast("Tidak bisa saat ini"); return@launch }
        Store.setProf(a.pkg, Store.prof(a.pkg).copy(exp = System.currentTimeMillis() + minutes * 60_000L))
        commitAllow(a.pkg, true)
        Store.log("Root sementara $minutes menit: ${a.label}")
        loadApps()
        toast("Root sementara aktif")
    }

    fun setProf(pkg: String, p: Prof) = viewModelScope.launch { Store.setProf(pkg, p); loadApps() }

    /** Kunci darurat: cabut semua izin root sekaligus, bisa dipulihkan. */
    fun lockdown() = viewModelScope.launch {
        if (!locked) {
            Store.setS("allow_backup", Store.allow().joinToString(","))
            Store.setAllow(emptySet()); Backend.syncAllow(emptyList())
            locked = true; Store.setB("locked", true)
            Store.log("KUNCI DARURAT: semua izin root dicabut")
            toast("Semua izin root dicabut")
        } else {
            val s = Store.s("allow_backup", "").split(",").filter { it.isNotBlank() }.toSet()
            Store.setAllow(s)
            loadApps()
            Backend.syncAllow(apps.filter { it.pkg in s }.map { it.uid })
            locked = false; Store.setB("locked", false)
            Store.log("Kunci darurat dibuka: izin dipulihkan")
            toast("Izin root dipulihkan")
        }
        loadApps()
    }

    fun toggleMod(m: Mod) = viewModelScope.launch {
        Backend.setEnabled(m.id, !m.enabled)
        mods = Backend.modules()
        toast("${m.name} ${if (!m.enabled) "diaktifkan" else "dimatikan"}. Reboot untuk menerapkan")
    }

    fun toggleRemove(m: Mod) = viewModelScope.launch {
        Backend.setRemove(m.id, !m.removing)
        mods = Backend.modules()
        toast(if (!m.removing) "${m.name} akan dicopot saat reboot" else "Pencopotan dibatalkan")
    }

    fun saveProfile(n: String) {
        Store.saveProfile(n, mods.filter { it.enabled }.map { it.id })
        if (n !in profiles) profiles.add(n)
        toast("Profil \"$n\" disimpan")
    }

    fun deleteProfile(n: String) { Store.delProfile(n); profiles.remove(n); toast("Profil \"$n\" dihapus") }

    fun applyProfile(n: String) = viewModelScope.launch {
        Backend.applyEnabledSet(Store.profileIds(n).toSet(), mods)
        mods = Backend.modules()
        toast("Profil \"$n\" diterapkan. Reboot untuk menerapkan")
    }

    fun restoreTripped(ids: List<String>) = viewModelScope.launch {
        val all = info?.tripped?.mods ?: return@launch
        Backend.restoreTripped(ids, all)
        refresh()
        toast("${ids.size} modul diaktifkan lagi. Reboot untuk menerapkan")
    }

    fun dismissTripped() = viewModelScope.launch { Backend.clearTripped(); refresh() }

    fun runAction(m: Mod) {
        outLines.clear(); outTitle = "Aksi: ${m.name}"; running = true
        viewModelScope.launch {
            outLines.addAll(Backend.runAction(m.id).lines())
            running = false
        }
    }

    fun install(u: Uri) {
        outLines.clear(); outTitle = "Memasang modul"; running = true
        viewModelScope.launch {
            val ok = Backend.installZip(u) { outLines.add(it) }
            outLines.add(if (ok) "Berhasil." else "Gagal memasang.")
            running = false
            mods = Backend.modules()
        }
    }

    fun reboot(mode: String, label: String) = viewModelScope.launch {
        toast(label)
        delay(300)
        Backend.reboot(mode)
    }

    fun setFeature(key: String, feature: String?, on: Boolean) = viewModelScope.launch {
        if (!installed) { toast("Butuh root. Patch dulu di Beranda"); return@launch }
        setFlag(key, on)
        if (feature != null) {
            val ok = Backend.feature(feature, on)
            toast(if (ok) "Fitur $feature diperbarui" else "Fitur $feature gagal diterapkan")
        }
    }

    fun setSusfs(on: Boolean) = viewModelScope.launch {
        if (!installed) { toast("Butuh root. Patch dulu di Beranda"); return@launch }
        setFlag("susfs", on)
        val ok = Backend.susfsApply(on)
        if (on && !ok) { toast("SusFS gagal dimuat untuk perangkat ini"); return@launch }
        toast(if (on) "SusFS aktif" else "SusFS dimatikan")
        refresh()
    }

    fun pickAccent(i: Int) { accent = i; Store.setS("accent", i.toString()) }
    fun pickAmoled(b: Boolean) { amoled = b; Store.setB("amoled", b) }

    fun runPreflight() {
        viewModelScope.launch { val (b, w) = Backend.preflight(patchSrc, kmi); pfBlock = b; pfWarn = w }
    }

    fun pickKmi(k: String) { kmi = k; runPreflight() }

    fun pickPatch(u: Uri?, name: String) { patchSrc = u; patchName = name; if (u != null) patchFlash = false; runPreflight() }

    fun startPatch() {
        if (!installed && patchSrc == null) { toast("Pilih file boot.img dulu"); return }
        if (pfBlock.isNotEmpty()) { toast("Perbaiki dulu peringatan merah"); return }
        plog.clear(); patching = true; patchOk = null
        viewModelScope.launch {
            val ok = Backend.patch(patchSrc, kmi, patchFlash) { plog.add(it) }
            patching = false; patchOk = ok
            toast(if (ok) "Patch berhasil" else "Patch gagal")
        }
    }

    fun installDaemon() {
        plog.clear(); patching = true
        viewModelScope.launch {
            val ok = Backend.installDaemon { plog.add(it) }
            patching = false
            toast(if (ok) "Daemon terpasang" else "Gagal, lihat log")
        }
    }

    fun startRestore() {
        plog.clear(); patching = true; patchOk = null
        viewModelScope.launch {
            val ok = Backend.restore { plog.add(it) }
            patching = false
            toast(if (ok) "Boot dipulihkan" else "Pemulihan gagal")
        }
    }
}
