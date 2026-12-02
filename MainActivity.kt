package com.tiger.browser

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.webkit.*
import android.widget.*
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject

class Tab(val web: WebView, val incognito: Boolean) { var title = "নতুন ট্যাব" }

class MainActivity : AppCompatActivity() {
    private val HOME = "file:///android_asset/home.html"
    private val tabs = mutableListOf<Tab>()
    private var cur: Tab? = null
    private var dark = false
    private val icons = mutableListOf<TextView>()
    private lateinit var root: LinearLayout
    private lateinit var tabScroll: HorizontalScrollView
    private lateinit var tabBar: LinearLayout
    private lateinit var toolbar: LinearLayout
    private lateinit var urlBox: EditText
    private lateinit var star: TextView
    private lateinit var holder: FrameLayout
    private val prefs by lazy { getSharedPreferences("tiger", MODE_PRIVATE) }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun bgC() = if (dark) 0xFF17110B.toInt() else 0xFFFFF7EC.toInt()
    private fun barC() = if (dark) 0xFF1F1710.toInt() else 0xFFF6E6D0.toInt()
    private fun fgC() = if (dark) 0xFFF7EAD8.toInt() else 0xFF241A10.toInt()
    private fun isHome(u: String?) = u == null || u.startsWith("file:///android_asset")

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        supportActionBar?.hide()
        dark = prefs.getBoolean("dark", false)

        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; fitsSystemWindows = true }
        tabBar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        tabScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(tabBar) }
        toolbar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(4), dp(4), dp(4), dp(4)) }
        urlBox = EditText(this).apply {
            hint = "সার্চ করুন বা URL লিখুন"; textSize = 14f; setSingleLine()
            inputType = android.text.InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO
            setPadding(dp(14), 0, dp(14), 0)
            setOnEditorActionListener { _, _, _ -> load(text.toString()); true }
        }
        star = btn("☆") { toggleBookmark() }
        toolbar.addView(btn("←") { cur?.web?.let { if (it.canGoBack()) it.goBack() } })
        toolbar.addView(btn("→") { cur?.web?.let { if (it.canGoForward()) it.goForward() } })
        toolbar.addView(btn("⟳") { cur?.web?.reload() })
        toolbar.addView(btn("⌂") { cur?.web?.loadUrl(HOME) })
        toolbar.addView(urlBox, LinearLayout.LayoutParams(0, dp(40), 1f))
        toolbar.addView(star)
        toolbar.addView(btn("▣") { showSwitcher() })
        val menuBtn = btn("⋮") { }
        menuBtn.setOnClickListener { showMenu(menuBtn) }
        toolbar.addView(menuBtn)
        holder = FrameLayout(this)
        root.addView(tabScroll)
        root.addView(toolbar)
        root.addView(holder, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val w = cur?.web
                if (w != null && w.canGoBack()) w.goBack()
                else if (tabs.size > 1) closeTab(cur!!)
                else { isEnabled = false; onBackPressedDispatcher.onBackPressed() }
            }
        })
        newTab(false)
    }

    private fun btn(label: String, onClick: () -> Unit): TextView {
        val t = TextView(this).apply {
            text = label; textSize = 18f; gravity = Gravity.CENTER
            minWidth = dp(40); minHeight = dp(40); setOnClickListener { onClick() }
        }
        icons.add(t); return t
    }

    private fun applyTheme() {
        root.setBackgroundColor(bgC()); tabScroll.setBackgroundColor(barC()); toolbar.setBackgroundColor(bgC())
        icons.forEach { it.setTextColor(fgC()) }
        urlBox.setTextColor(fgC()); urlBox.setHintTextColor(0xFF9A8870.toInt())
        urlBox.background = GradientDrawable().apply {
            cornerRadius = dp(20).toFloat(); setColor(if (dark) 0xFF241B12.toInt() else Color.WHITE); setStroke(dp(1), barC())
        }
        refreshTabs()
        tabs.forEach { injectDark(it.web) }
    }

    private fun injectDark(w: WebView) {
        if (isHome(w.url)) return
        val js = "(function(){var o=document.getElementById('tigerdark');if(o)o.remove();if($dark){var s=document.createElement('style');" +
            "s.id='tigerdark';s.textContent='html{filter:invert(1) hue-rotate(180deg)}img,video,canvas{filter:invert(1) hue-rotate(180deg)}';document.head.appendChild(s)}})()"
        w.evaluateJavascript(js, null)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun newTab(incognito: Boolean, url: String = HOME) {
        val w = WebView(this)
        val t = Tab(w, incognito)
        w.settings.apply {
            javaScriptEnabled = true; domStorageEnabled = true
            builtInZoomControls = true; displayZoomControls = false
            loadWithOverviewMode = true; useWideViewPort = true
            mediaPlaybackRequiresUserGesture = false
            if (incognito) cacheMode = WebSettings.LOAD_NO_CACHE
        }
        w.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                val sc = r.url.scheme
                if (sc == "http" || sc == "https" || sc == "file" || sc == "about") return false
                try { startActivity(Intent(Intent.ACTION_VIEW, r.url)) } catch (e: Exception) {}
                return true
            }
            override fun onPageStarted(v: WebView, u: String, f: Bitmap?) {
                if (t === cur) urlBox.setText(if (isHome(u)) "" else u)
                updateStar()
            }
            override fun onPageFinished(v: WebView, u: String) {
                t.title = if (isHome(u)) "নতুন ট্যাব" else (v.title ?: u)
                if (!incognito && !isHome(u)) addHistory(t.title, u)
                injectDark(v); refreshTabs(); updateStar()
            }
        }
        w.setDownloadListener { u, ua, cd, mime, _ ->
            val name = URLUtil.guessFileName(u, cd, mime)
            val req = DownloadManager.Request(Uri.parse(u)).setMimeType(mime)
                .addRequestHeader("User-Agent", ua)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
            CookieManager.getInstance().getCookie(u)?.let { req.addRequestHeader("Cookie", it) }
            (getSystemService(DOWNLOAD_SERVICE) as DownloadManager).enqueue(req)
            val l = getList("dl"); l.add(0, name to u); putList("dl", l.take(100))
            Toast.makeText(this, "ডাউনলোড শুরু: $name", Toast.LENGTH_SHORT).show()
        }
        tabs.add(t)
        selectTab(t)
        w.loadUrl(url)
    }

    private fun selectTab(t: Tab) {
        cur = t
        holder.removeAllViews(); holder.addView(t.web, FrameLayout.LayoutParams(-1, -1))
        urlBox.setText(if (isHome(t.web.url)) "" else t.web.url)
        applyTheme(); updateStar()
    }

    private fun closeTab(t: Tab) {
        val i = tabs.indexOf(t)
        tabs.remove(t); holder.removeView(t.web)
        if (t.incognito) { t.web.clearCache(true); t.web.clearHistory() }
        t.web.destroy()
        if (tabs.isEmpty()) newTab(false) else selectTab(tabs[maxOf(0, i - 1)])
    }

    private fun refreshTabs() {
        tabBar.removeAllViews()
        tabs.forEach { t ->
            val row = LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundColor(if (t === cur) bgC() else barC())
                setPadding(dp(12), 0, dp(4), 0)
            }
            val title = TextView(this).apply {
                text = (if (t.incognito) "🕶 " else "") + t.title
                maxWidth = dp(130); setSingleLine(); ellipsize = android.text.TextUtils.TruncateAt.END
                textSize = 13f; setTextColor(fgC()); setOnClickListener { selectTab(t) }
            }
            val x = TextView(this).apply {
                text = "✕"; textSize = 13f; setTextColor(fgC()); gravity = Gravity.CENTER
                setPadding(dp(10), dp(10), dp(10), dp(10)); setOnClickListener { closeTab(t) }
            }
            row.addView(title); row.addView(x)
            tabBar.addView(row, LinearLayout.LayoutParams(-2, dp(40)))
        }
    }

    private fun toUrl(s: String): String {
        val v = s.trim()
        if (v.isEmpty()) return HOME
        if (Regex("^https?://", RegexOption.IGNORE_CASE).containsMatchIn(v)) return v
        if (!v.contains(" ") && Regex("^[\\w-]+(\\.[\\w-]+)+(/\\S*)?$").matches(v)) return "https://$v"
        return "https://www.google.com/search?q=" + Uri.encode(v)
    }

    private fun load(s: String) {
        cur?.web?.loadUrl(toUrl(s))
        urlBox.clearFocus()
        (getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).hideSoftInputFromWindow(urlBox.windowToken, 0)
    }

    // ---- saved lists (bookmarks "bm", history "hi", downloads "dl") ----
    private fun getList(k: String): MutableList<Pair<String, String>> {
        val a = JSONArray(prefs.getString(k, "[]"))
        return MutableList(a.length()) { val o = a.getJSONObject(it); o.getString("t") to o.getString("u") }
    }
    private fun putList(k: String, l: List<Pair<String, String>>) {
        val a = JSONArray(); l.forEach { a.put(JSONObject().put("t", it.first).put("u", it.second)) }
        prefs.edit().putString(k, a.toString()).apply()
    }
    private fun addHistory(t: String, u: String) {
        val l = getList("hi"); if (l.firstOrNull()?.second == u) return
        l.add(0, t to u); putList("hi", l.take(200))
    }
    private fun toggleBookmark() {
        val u = cur?.web?.url ?: return
        if (isHome(u)) return
        val l = getList("bm")
        if (l.any { it.second == u }) l.removeAll { it.second == u } else l.add(0, (cur!!.title) to u)
        putList("bm", l); updateStar()
    }
    private fun updateStar() {
        val u = cur?.web?.url
        star.text = if (u != null && getList("bm").any { it.second == u }) "★" else "☆"
    }

    private fun showList(title: String, key: String, openItem: Boolean) {
        val l = getList(key)
        val b = AlertDialog.Builder(this).setTitle(title)
        if (l.isEmpty()) b.setMessage("এখানে কিছু নেই।")
        else b.setItems(l.map { it.first + "\n" + it.second }.toTypedArray()) { _, i ->
            if (openItem) cur?.web?.loadUrl(l[i].second)
            else startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS))
        }
        if (l.isNotEmpty()) b.setNeutralButton("সব মুছুন") { _, _ -> putList(key, emptyList()); updateStar() }
        if (key == "dl") b.setPositiveButton("ডাউনলোড ফোল্ডার") { _, _ -> startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)) }
        b.setNegativeButton("বন্ধ", null).show()
    }

    private fun showSwitcher() {
        val names = tabs.map { (if (it.incognito) "🕶 " else "") + it.title }.toTypedArray()
        AlertDialog.Builder(this).setTitle("ট্যাব (${tabs.size})")
            .setItems(names) { _, i -> selectTab(tabs[i]) }
            .setPositiveButton("+ নতুন") { _, _ -> newTab(false) }
            .setNeutralButton("🕶 ইনকগনিটো") { _, _ -> newTab(true) }
            .setNegativeButton("বন্ধ", null).show()
    }

    private fun showMenu(anchor: android.view.View) {
        val m = PopupMenu(this, anchor)
        listOf("নতুন ট্যাব", "ইনকগনিটো ট্যাব", "বুকমার্ক", "হিস্ট্রি", "ডাউনলোড ম্যানেজার", if (dark) "লাইট মোড" else "ডার্ক মোড")
            .forEachIndexed { i, s -> m.menu.add(0, i, i, s) }
        m.setOnMenuItemClickListener {
            when (it.itemId) {
                0 -> newTab(false)
                1 -> newTab(true)
                2 -> showList("⭐ বুকমার্ক", "bm", true)
                3 -> showList("🕘 হিস্ট্রি", "hi", true)
                4 -> showList("⬇ ডাউনলোড", "dl", false)
                5 -> { dark = !dark; prefs.edit().putBoolean("dark", dark).apply(); applyTheme() }
            }
            true
        }
        m.show()
    }
}
