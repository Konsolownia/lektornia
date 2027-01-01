package pl.lektornia.app.psn

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.util.Log
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import java.io.IOException
import kotlinx.coroutines.launch
import pl.lektornia.app.App
import pl.lektornia.app.BuildConfig
import pl.lektornia.app.TAG
import pl.lektornia.app.ui.AppButton
import pl.lektornia.app.ui.IconAction
import pl.lektornia.app.ui.Icons
import pl.lektornia.app.ui.InputField
import pl.lektornia.app.ui.LektorniaTheme
import pl.lektornia.app.ui.Look
import pl.lektornia.app.ui.Palette
import pl.lektornia.app.ui.Type

/** Shows Sony's own sign-in page and waits for the code it returns. */
class LoginActivity : ComponentActivity() {
    private val account get() = (application as App).account
    private var busy by mutableStateOf(false)
    private var loading by mutableStateOf(true)
    private var problem by mutableStateOf<String?>(null)
    private var web: WebView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(Color.Transparent.toArgb()), SystemBarStyle.dark(Color.Transparent.toArgb()))
        val url = account.loginUrl()
        setContent { LektorniaTheme { Screen(url) } }
    }

    private fun finishWith(code: String) {
        if (busy) return
        busy = true
        problem = null
        lifecycleScope.launch {
            try {
                account.signIn(code)
                CookieManager.getInstance().removeAllCookies(null)
                WebStorage.getInstance().deleteAllData()
                finish()
            } catch (_: IOException) {
                busy = false
                problem = "Sony nie potwierdziło logowania. Spróbuj jeszcze raz."
            }
        }
    }

    @Composable
    private fun Screen(url: String) {
        var viaBrowser by rememberSaveable { mutableStateOf(false) }
        BackHandler(!viaBrowser && web?.canGoBack() == true) { web?.goBack() }
        Column(Modifier.fillMaxSize().background(Palette.Ground).statusBarsPadding().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconAction(Icons.Close, "Zamknij", ::finish)
                Text("Drugie konto PlayStation", Modifier.weight(1f).padding(start = 4.dp), style = Type.Heading)
            }
            when {
                busy -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator(Modifier.size(36.dp), Palette.Accent, trackColor = Palette.Raised) }
                problem != null -> Column(Modifier.padding(20.dp)) {
                    Text(problem!!, style = Type.Title)
                    Spacer(Modifier.height(20.dp))
                    AppButton("Zaloguj się ponownie", { problem = null }, Modifier.fillMaxWidth())
                }
                viaBrowser -> Browser(url) { viaBrowser = false }
                else -> {
                    Box(Modifier.weight(1f)) {
                        AndroidView({ page(url) }, Modifier.fillMaxSize())
                        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth(), Palette.Accent, Palette.Raised)
                    }
                    Column(Modifier.background(Palette.Surface).navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp)) {
                        Text("Zaloguj drugie konto, nie to, na którym grasz. To strona Sony, Lektornia nie widzi hasła.", color = Palette.Muted, style = Type.Small)
                        Spacer(Modifier.height(10.dp))
                        AppButton("Strona nie działa? Użyj przeglądarki", { viaBrowser = true }, Modifier.fillMaxWidth(), Look.QUIET)
                    }
                }
            }
        }
    }

    /** For when Sony's page refuses to open inside an app. */
    @Composable
    private fun Browser(url: String, onBack: () -> Unit) {
        val uri = LocalUriHandler.current
        var pasted by rememberSaveable { mutableStateOf("") }
        Column(Modifier.padding(20.dp)) {
            Text("Logowanie w\u00A0przeglądarce", style = Type.Title)
            Spacer(Modifier.height(8.dp))
            Text(
                "Zaloguj się w\u00A0przeglądarce. Na końcu zobaczysz stronę z\u00A0napisem „redirect”. Skopiuj jej adres, wróć tutaj i\u00A0wklej go poniżej.",
                color = Palette.Muted,
            )
            Spacer(Modifier.height(20.dp))
            AppButton("Otwórz stronę logowania", { uri.openUri(url) }, Modifier.fillMaxWidth(), Look.QUIET)
            Spacer(Modifier.height(20.dp))
            InputField(pasted, "Wklej adres strony", KeyboardType.Uri) { pasted = it }
            val code = account.codeFrom(pasted)
            if (pasted.isNotBlank() && code == null) {
                Spacer(Modifier.height(8.dp))
                Text("To nie jest adres strony po zalogowaniu.", color = Palette.Danger, style = Type.Small)
            }
            Spacer(Modifier.height(12.dp))
            AppButton("Zakończ logowanie", { code?.let(::finishWith) }, Modifier.fillMaxWidth(), enabled = code != null)
            Spacer(Modifier.height(12.dp))
            AppButton("Wróć do logowania w\u00A0aplikacji", onBack, Modifier.fillMaxWidth(), Look.QUIET)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun page(url: String) = WebView(this).apply {
        web = this
        // Without this the page is laid out as if the screen had no height.
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        if (BuildConfig.DEBUG) webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(m: ConsoleMessage): Boolean {
                if (m.messageLevel() == ConsoleMessage.MessageLevel.ERROR) Log.w(TAG, "Login page: ${m.message().take(200)}")
                return true
            }
        }
        setBackgroundColor(android.graphics.Color.WHITE)
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        settings.allowFileAccess = false
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val target = request.url.toString()
                account.codeFrom(target)?.let { finishWith(it); return true }
                if (request.url.scheme == "https") return false
                // Anything else (mail, market) belongs to other apps.
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, request.url)) }
                return true
            }
            override fun onPageStarted(view: WebView, address: String, icon: Bitmap?) {
                loading = true
                account.codeFrom(address)?.let { view.stopLoading(); finishWith(it) }
            }
            override fun onPageFinished(view: WebView, address: String) { loading = false }
        }
        loadUrl(url)
    }

    override fun onDestroy() {
        web?.destroy()
        super.onDestroy()
    }
}
