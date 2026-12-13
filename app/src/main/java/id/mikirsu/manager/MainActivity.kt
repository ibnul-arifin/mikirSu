package id.mikirsu.manager

import android.annotation.SuppressLint
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.webkit.WebViewAssetLoader
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Sh.init(this); Store.init(this)
        enableEdgeToEdge()
        setContent {
            val vm: VM = viewModel()
            val sys = isSystemInDarkTheme()
            val dark = when (vm.themeMode) { 1 -> false; 2 -> true; else -> sys }
            MikirTheme(dark, vm.accent, vm.amoled) { Root(vm) }
        }
    }
}

@Composable
fun Root(vm: VM) {
    val cs = MaterialTheme.colorScheme
    BackHandler(vm.tab != 0) { vm.tab = 0 }
    BackHandler(vm.profPkg != null || vm.showLogs) { if (vm.profPkg != null) vm.profPkg = null else vm.showLogs = false }
    LaunchedEffect(vm.installed) { if (!vm.installed && vm.tab in 1..2) vm.tab = 0 }
    LaunchedEffect(vm.msg) { if (vm.msg != null) { delay(1900); vm.msg = null } }

    Surface(Modifier.fillMaxSize(), color = cs.surface, contentColor = cs.onSurface) {
    Box(Modifier.fillMaxSize()) {
        AnimatedContent(
            vm.tab,
            transitionSpec = {
                val d = if (targetState > initialState) 1 else -1
                (slideInHorizontally(tween(240)) { it * d / 6 } + fadeIn(tween(240))) togetherWith
                    (slideOutHorizontally(tween(180)) { -it * d / 6 } + fadeOut(tween(140)))
            },
            label = "tabs"
        ) { t ->
            when (t) {
                0 -> Home(vm)
                1 -> SuScreen(vm)
                2 -> Modules(vm)
                else -> SettingsScreen(vm)
            }
        }
        NavBar(vm, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 12.dp))

        AnimatedVisibility(
            vm.showLogs, enter = slideInVertically { it / 3 } + fadeIn(), exit = slideOutVertically { it / 3 } + fadeOut()
        ) { LogScreen(vm) }
        AnimatedVisibility(
            vm.profPkg != null, enter = slideInHorizontally { it } + fadeIn(), exit = slideOutHorizontally { it } + fadeOut()
        ) { vm.profPkg?.let { Profile(vm, it) } }

        AnimatedVisibility(
            vm.msg != null, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 92.dp),
            enter = slideInVertically { it } + fadeIn(), exit = fadeOut()
        ) {
            Box(Modifier.clip(RoundedCornerShape(16.dp)).background(cs.onSurface).padding(horizontal = 18.dp, vertical = 11.dp)) {
                Text(vm.msg ?: "", color = cs.surface, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
    }
    if (vm.showPatch) PatchSheet(vm)
}

/** WebUI modul: salin webroot ke cache (butuh root), tampilkan di WebView, sediakan ksu.exec / ksu.toast. */
class WebUiActivity : ComponentActivity() {
    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Sh.init(this)
        val id = intent.getStringExtra("id") ?: return finish()
        val name = intent.getStringExtra("name") ?: id
        title = name
        val root = File(cacheDir, "webui/$id")
        val wv = WebView(this)
        setContentView(wv)
        Thread {
            Sh.rootOk = Sh.exec("id -u").text.trim().lines().last() == "0"
            if (Sh.rootOk) {
                Sh.exec("rm -rf ${q(root.absolutePath)}; mkdir -p ${q(root.parent!!)}; cp -r ${q("${Backend.BASE}/$id/webroot")} ${q(root.absolutePath)}; chmod -R 777 ${q(root.absolutePath)}")
            } else {
                root.mkdirs()
                File(root, "index.html").writeText("<meta name=viewport content='width=device-width'><body style='font-family:sans-serif;padding:24px'><h2>$name</h2><p>WebUI modul butuh root. Patch dan pasang mikirSU dulu.</p>")
            }
            runOnUiThread {
                val loader = WebViewAssetLoader.Builder()
                    .addPathHandler("/", WebViewAssetLoader.InternalStoragePathHandler(this, root)).build()
                wv.settings.javaScriptEnabled = true
                wv.settings.domStorageEnabled = true
                wv.webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                        loader.shouldInterceptRequest(request.url)
                }
                val br = Bridge(wv, id, name)
                wv.addJavascriptInterface(br, "ksu")
                wv.addJavascriptInterface(br, "mikirsu")
                wv.loadUrl("https://appassets.androidplatform.net/index.html")
            }
        }.start()
    }
}

class Bridge(private val wv: WebView, private val id: String, private val name: String) {
    @JavascriptInterface
    fun exec(cmd: String, opts: String?, cb: String) {
        if (!Regex("[\\w.]+").matches(cb)) return
        Thread {
            val o = Sh.exec("cd ${q("${Backend.BASE}/$id/webroot")} 2>/dev/null; $cmd")
            val js = "window.$cb(${o.code},${JSONObject.quote(o.text)},'')"
            wv.post { wv.evaluateJavascript(js, null) }
        }.start()
    }

    @JavascriptInterface
    fun toast(m: String) { wv.post { Toast.makeText(wv.context, m, Toast.LENGTH_SHORT).show() } }

    @JavascriptInterface
    fun moduleInfo(): String = JSONObject().put("moduleId", id).put("name", name).toString()

    @JavascriptInterface
    fun fullScreen(b: Boolean) {}
}
