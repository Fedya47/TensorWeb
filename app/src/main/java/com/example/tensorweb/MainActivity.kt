package com.example.tensorweb

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.*
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.json.JSONArray
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.URL

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var addressInput: EditText
    private lateinit var homeSearchInput: EditText
    private lateinit var homeSearchContainer: LinearLayout
    private lateinit var homePageContainer: LinearLayout
    private lateinit var securityIcon: ImageView
    private lateinit var wallpaperView: ImageView
    private lateinit var suggestionsList: RecyclerView
    private lateinit var suggestionsCard: View
    private lateinit var btnClearHomeSearch: TextView
    private lateinit var progressBar: ProgressBar

    private lateinit var topBar: LinearLayout
    private lateinit var bottomNavigation: LinearLayout
    private var activeInput: EditText? = null

    private val PREFS_NAME = "TensorWebPrefs"
    private val WALLPAPER_KEY = "wallpaper_path"
    private val THEME_KEY = "app_theme_mode"
    private val SEARCH_ENGINE_KEY = "search_engine_url"

    private val DDG_ENGINE = "https://duckduckgo.com/?q="
    private val GOOGLE_ENGINE = "https://www.google.com/search?q="

    // Оптимизированный поиск рекламных доменов O(1)
    private val adServers = hashSetOf(
        "doubleclick.net", "googlesyndication.com", "adservice.google.com",
        "adnxs.com", "adsafeprotected.com", "scorecardresearch.com",
        "taboola.com", "outbrain.com", "mc.yandex.ru", "an.yandex.ru",
        "amazon-adsystem.com", "criteo.com"
    )

    private val pickWallpaper = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            Thread {
                try {
                    val inputStream = contentResolver.openInputStream(uri)
                    val file = File(filesDir, "custom_wallpaper.jpg")
                    val outputStream = FileOutputStream(file)
                    inputStream?.copyTo(outputStream)
                    inputStream?.close()
                    outputStream.close()

                    getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putString(WALLPAPER_KEY, file.absolutePath).apply()

                    // ФИКС 1: Мгновенное обновление обоев через BitmapFactory в обход кэша ImageView
                    val bitmap = BitmapFactory.decodeFile(file.absolutePath)
                    runOnUiThread { wallpaperView.setImageBitmap(bitmap) }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }.start()
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        // ФИКС 2: Жесткое применение темы до загрузки интерфейса, чтобы она не слетала при рестарте
        val savedTheme = prefs.getInt(THEME_KEY, 0)
        val targetMode = when (savedTheme) {
            1 -> AppCompatDelegate.MODE_NIGHT_NO
            2 -> AppCompatDelegate.MODE_NIGHT_YES
            else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        }
        if (AppCompatDelegate.getDefaultNightMode() != targetMode) {
            AppCompatDelegate.setDefaultNightMode(targetMode)
        }

        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val isNightMode = resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES
        val primaryColor = if (isNightMode) Color.WHITE else Color.BLACK
        val hintColor = if (isNightMode) Color.parseColor("#AAAAAA") else Color.DKGRAY

        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT

        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
            window.isStatusBarContrastEnforced = false
        }

        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
            window.decorView.systemUiVisibility = if (isNightMode) 0 else (View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR)
        }

        webView = findViewById(R.id.mainWebView)
        addressInput = findViewById(R.id.addressInput)
        homeSearchInput = findViewById(R.id.homeSearchInput)
        btnClearHomeSearch = findViewById(R.id.btnClearHomeSearch)
        homeSearchContainer = findViewById(R.id.homeSearchContainer)
        homePageContainer = findViewById(R.id.homePageContainer)
        securityIcon = findViewById(R.id.securityIcon)
        wallpaperView = findViewById(R.id.wallpaperView)
        suggestionsCard = findViewById(R.id.suggestionsCard)
        suggestionsList = findViewById(R.id.suggestionsList)
        progressBar = findViewById(R.id.progressBar)
        suggestionsList.layoutManager = LinearLayoutManager(this)

        topBar = findViewById(R.id.topBar)
        bottomNavigation = findViewById(R.id.bottomNavigation)

        val btnBack: ImageButton = findViewById(R.id.btnBack)
        val btnForward: ImageButton = findViewById(R.id.btnForward)
        val btnHome: ImageButton = findViewById(R.id.btnHome)
        val btnMenu: ImageButton = findViewById(R.id.btnMenu)
        val btnTabsContainer: View = findViewById(R.id.btnTabsContainer)

        // Фикс наложения системных кнопок телефона
        ViewCompat.setOnApplyWindowInsetsListener(topBar) { view, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(view.paddingLeft, systemBars.top, view.paddingRight, view.paddingBottom)
            insets
        }

        ViewCompat.setOnApplyWindowInsetsListener(bottomNavigation) { view, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(view.paddingLeft, view.paddingTop, view.paddingRight, systemBars.bottom)
            insets
        }

        addressInput.setTextColor(primaryColor)
        addressInput.setHintTextColor(hintColor)
        homeSearchInput.setTextColor(primaryColor)
        homeSearchInput.setHintTextColor(hintColor)

        addressInput.setOnClickListener { addressInput.selectAll() }
        btnClearHomeSearch.setOnClickListener {
            homeSearchInput.text.clear()
            homeSearchInput.requestFocus()
        }

        btnBack.setColorFilter(primaryColor)
        btnForward.setColorFilter(primaryColor)
        btnHome.setColorFilter(primaryColor)
        btnMenu.setColorFilter(primaryColor)

        val tabsIcon = (btnTabsContainer as? android.widget.FrameLayout)?.getChildAt(0) as? ImageView
        tabsIcon?.setColorFilter(primaryColor)

        for (i in 0 until topBar.childCount) {
            val v = topBar.getChildAt(i)
            if (v is ImageView && v.id != R.id.securityIcon) v.setColorFilter(primaryColor)
        }

        val glassDrawable = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = 64f
            setColor(if (isNightMode) Color.parseColor("#80000000") else Color.parseColor("#4DFFFFFF"))
        }
        homeSearchContainer.background = glassDrawable

        val savedWallpaper = prefs.getString(WALLPAPER_KEY, null)
        if (savedWallpaper != null && File(savedWallpaper).exists()) {
            val bitmap = BitmapFactory.decodeFile(savedWallpaper)
            wallpaperView.setImageBitmap(bitmap)
        } else {
            try {
                wallpaperView.setImageResource(R.drawable.default_wallpaper)
            } catch (e: Exception) {
                wallpaperView.setBackgroundColor(if (isNightMode) Color.parseColor("#121212") else Color.WHITE)
            }
        }

        // НАСТРОЙКИ ДВИЖКА И ПРИВАТНОСТЬ
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            cacheMode = WebSettings.LOAD_DEFAULT
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            // ФИКС 3: Маскировка под Pixel 7 Pro для мобильного вида, вместо Windows 11
            userAgentString = "Mozilla/5.0 (Linux; Android 13; Pixel 7 Pro) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
        }

        webView.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, false)

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                if (newProgress < 100) {
                    progressBar.visibility = View.VISIBLE
                    progressBar.progress = newProgress
                } else {
                    progressBar.visibility = View.GONE
                }
            }
            override fun onPermissionRequest(request: PermissionRequest?) {
                request?.deny() // Блокировка WebRTC
            }
        }

        webView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                super.onPageStarted(view, url, favicon)
                updateSecurityStatus(url)
                suggestionsCard.visibility = View.GONE
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (webView.visibility == View.VISIBLE) {
                    addressInput.setText(url)
                }
                updateSecurityStatus(url)
            }

            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                val host = request?.url?.host ?: ""
                if (adServers.contains(host) || adServers.any { host.endsWith(".$it") }) {
                    return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                }
                return super.shouldInterceptRequest(view, request)
            }
        }

        setupSearchInput(addressInput)
        setupSearchInput(homeSearchInput)

        setupBouncyClick(btnBack)
        setupBouncyClick(btnForward)
        setupBouncyClick(btnHome)
        setupBouncyClick(btnMenu)
        setupBouncyClick(btnTabsContainer)

        btnBack.setOnClickListener { webBack() }
        btnForward.setOnClickListener { if (webView.canGoForward()) webView.goForward() }
        btnHome.setOnClickListener { showHomePage() }
        btnMenu.setOnClickListener { showCustomMenu(isNightMode) }

        btnTabsContainer.setOnClickListener {
            showCardDialog("📭\n\nВ этом браузере нет вкладок.\nОн ориентирован на максимальную быстроту и минимализм.")
        }

        showHomePage()
    }

    private fun showCardDialog(msg: String) {
        val isNightMode = resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES
        val dialog = android.app.Dialog(this)
        val tv = TextView(this).apply {
            text = msg
            textSize = 16f
            setTextColor(if (isNightMode) Color.WHITE else Color.BLACK)
            setPadding(64, 64, 64, 64)
            gravity = android.view.Gravity.CENTER
        }
        val card = androidx.cardview.widget.CardView(this).apply {
            radius = 32f
            setCardBackgroundColor(if (isNightMode) Color.parseColor("#252525") else Color.WHITE)
            addView(tv)
        }
        dialog.setContentView(card)
        dialog.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
        dialog.show()
    }

    private fun showCustomMenu(isNightMode: Boolean) {
        val dialog = android.app.Dialog(this)
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)

        val bgColor = if (isNightMode) Color.parseColor("#252525") else Color.WHITE
        val textColor = if (isNightMode) Color.WHITE else Color.BLACK
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        val maxHeight = resources.displayMetrics.heightPixels / 2
        val scrollView = object : ScrollView(this) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val heightSpec = MeasureSpec.makeMeasureSpec(maxHeight, MeasureSpec.AT_MOST)
                super.onMeasure(widthMeasureSpec, heightSpec)
            }
        }.apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val createMenuItem = { text: String, action: () -> Unit ->
            android.widget.TextView(this).apply {
                this.text = text
                this.textSize = 18f
                this.setTextColor(textColor)
                this.setPadding(64, 48, 64, 48)
                this.isClickable = true
                val outValue = android.util.TypedValue()
                context.theme.resolveAttribute(android.R.attr.selectableItemBackground, outValue, true)
                this.setBackgroundResource(outValue.resourceId)
                this.setOnClickListener {
                    action()
                    dialog.dismiss()
                }
            }
        }

        val currentEngine = prefs.getString(SEARCH_ENGINE_KEY, DDG_ENGINE)
        val engineName = if (currentEngine == DDG_ENGINE) "DuckDuckGo 🦆" else "Google 🔍"

        layout.addView(createMenuItem("🔎 Поиск: $engineName") {
            val nextEngine = if (currentEngine == DDG_ENGINE) GOOGLE_ENGINE else DDG_ENGINE
            prefs.edit().putString(SEARCH_ENGINE_KEY, nextEngine).apply()
            Toast.makeText(this, "Поисковая система изменена!", Toast.LENGTH_SHORT).show()
        })

        layout.addView(createMenuItem("🖼 Выбрать обои из галереи") { pickWallpaper.launch("image/*") })

        val currentThemeId = prefs.getInt(THEME_KEY, 0)
        val themeText = when (currentThemeId) {
            1 -> "☀️ Тема: Светлая"
            2 -> "🌙 Тема: Темная"
            else -> "⚙️ Тема: Авто (Системная)"
        }

        layout.addView(createMenuItem(themeText) {
            val nextTheme = if (currentThemeId == 0) 2 else if (currentThemeId == 2) 1 else 0
            prefs.edit().putInt(THEME_KEY, nextTheme).apply()

            val newMode = when (nextTheme) {
                1 -> AppCompatDelegate.MODE_NIGHT_NO
                2 -> AppCompatDelegate.MODE_NIGHT_YES
                else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            }
            AppCompatDelegate.setDefaultNightMode(newMode)
            dialog.dismiss()
        })

        layout.addView(createMenuItem("ℹ️ О браузере TensorWeb") {
            showCardDialog("🚀 TensorWeb Browser\n\nСоздатель: Fedya_47\n\nПриватный Android браузер.")
        })

        layout.addView(createMenuItem("🔥 Очистить данные и выйти") { incinerateAndExit() })

        scrollView.addView(layout)

        val cardView = androidx.cardview.widget.CardView(this).apply {
            radius = 32f
            setCardBackgroundColor(bgColor)
            cardElevation = 0f
            setContentPadding(0, 16, 0, 16)
            layoutParams = android.widget.FrameLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(32, 32, 32, 32) }
            addView(scrollView)
        }

        dialog.setContentView(cardView)
        dialog.window?.apply {
            setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
            setGravity(android.view.Gravity.BOTTOM)
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
        }
        dialog.show()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupBouncyClick(view: View) {
        view.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.85f).scaleY(0.85f).setDuration(100).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.animate().scaleX(1f).scaleY(1f).setDuration(100).start()
            }
            false
        }
    }

    private fun setupSearchInput(editText: EditText) {
        editText.setOnEditorActionListener { _, actionId, _ ->
            if (actionId in listOf(EditorInfo.IME_ACTION_GO, EditorInfo.IME_ACTION_DONE, EditorInfo.IME_ACTION_SEARCH)) {
                loadUrlOrSearch(editText.text.toString())
                suggestionsCard.visibility = View.GONE
                editText.clearFocus()
                val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                imm.hideSoftInputFromWindow(editText.windowToken, 0)
                true
            } else false
        }

        editText.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) suggestionsCard.visibility = View.GONE
        }

        editText.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                val query = s.toString()
                activeInput = editText
                if (editText == homeSearchInput) {
                    btnClearHomeSearch.visibility = if (query.isNotEmpty()) View.VISIBLE else View.GONE
                }
                if (query.length > 1 && query != webView.url) fetchSuggestions(query)
                else suggestionsCard.visibility = View.GONE
            }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_DOWN) {
            val v = currentFocus
            if (v is EditText) {
                val outRect = Rect()
                v.getGlobalVisibleRect(outRect)
                val suggestionsRect = Rect()
                if (suggestionsCard.visibility == View.VISIBLE) suggestionsCard.getGlobalVisibleRect(suggestionsRect)

                val clearBtnRect = Rect()
                if (btnClearHomeSearch.visibility == View.VISIBLE) btnClearHomeSearch.getGlobalVisibleRect(clearBtnRect)

                if (!outRect.contains(event.rawX.toInt(), event.rawY.toInt()) &&
                    !suggestionsRect.contains(event.rawX.toInt(), event.rawY.toInt()) &&
                    !clearBtnRect.contains(event.rawX.toInt(), event.rawY.toInt())) {
                    v.clearFocus()
                    val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                    imm.hideSoftInputFromWindow(v.windowToken, 0)
                    suggestionsCard.visibility = View.GONE
                }
            }
        }
        return super.dispatchTouchEvent(event)
    }

    private fun fetchSuggestions(query: String) {
        Thread {
            try {
                val url = "https://suggestqueries.google.com/complete/search?client=firefox&q=$query"
                val content = URL(url).readText()
                val jsonArray = JSONArray(content)
                val suggestionsJson = jsonArray.getJSONArray(1)
                val list = List(suggestionsJson.length()) { suggestionsJson.getString(it) }
                runOnUiThread { if (list.isNotEmpty()) showSuggestions(list) else suggestionsCard.visibility = View.GONE }
            } catch (e: Exception) { e.printStackTrace() }
        }.start()
    }

    private fun showSuggestions(list: List<String>) {
        suggestionsCard.visibility = View.VISIBLE
        suggestionsList.adapter = SuggestionsAdapter(list) { selected ->
            activeInput?.setText(selected)
            loadUrlOrSearch(selected)
            suggestionsCard.visibility = View.GONE
            activeInput?.clearFocus()
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.hideSoftInputFromWindow(activeInput?.windowToken, 0)
        }
    }

    private fun updateSecurityStatus(url: String?) {
        if (url == null || url == "about:blank" || homePageContainer.visibility == View.VISIBLE) {
            securityIcon.visibility = View.GONE
            return
        }
        securityIcon.visibility = View.VISIBLE
        if (url.startsWith("https://")) {
            securityIcon.setImageResource(R.drawable.ic_secure)
            securityIcon.setColorFilter(Color.parseColor("#4CAF50"))
        } else {
            securityIcon.setImageResource(R.drawable.ic_insecure)
            securityIcon.setColorFilter(Color.parseColor("#F44336"))
        }
    }

    private fun loadUrlOrSearch(query: String) {
        val url = if (URLUtil.isValidUrl(query)) query
        else if (query.contains(".") && !query.contains(" ")) "https://$query"
        else {
            val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val engineUrl = prefs.getString(SEARCH_ENGINE_KEY, DDG_ENGINE) ?: DDG_ENGINE
            engineUrl + query
        }
        webView.loadUrl(url)
        hideHomePage()
    }

    private fun showHomePage() {
        homePageContainer.visibility = View.VISIBLE
        webView.visibility = View.GONE
        addressInput.setText("")
        securityIcon.visibility = View.GONE
        suggestionsCard.visibility = View.GONE
        progressBar.visibility = View.GONE
        webView.loadUrl("about:blank")

        topBar.setBackgroundColor(Color.TRANSPARENT)
        bottomNavigation.setBackgroundColor(Color.TRANSPARENT)
    }

    private fun hideHomePage() {
        homePageContainer.visibility = View.GONE
        webView.visibility = View.VISIBLE

        val isNightMode = resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES
        val bgColor = if (isNightMode) Color.parseColor("#121212") else Color.WHITE
        topBar.setBackgroundColor(bgColor)
        bottomNavigation.setBackgroundColor(bgColor)
    }

    private fun webBack() {
        if (webView.canGoBack()) webView.goBack() else showHomePage()
    }

    private fun incinerateAndExit() {
        webView.clearHistory()
        webView.clearCache(true)
        WebStorage.getInstance().deleteAllData()
        CookieManager.getInstance().removeAllCookies(null)
        finishAffinity()
    }

    override fun onBackPressed() {
        if (suggestionsCard.visibility == View.VISIBLE) {
            suggestionsCard.visibility = View.GONE
            activeInput?.clearFocus()
        } else if (webView.visibility == View.VISIBLE) webBack()
        else super.onBackPressed()
    }
}

// КЛАСС ДЛЯ ПОДСКАЗОК
class SuggestionsAdapter(private val list: List<String>, private val onClick: (String) -> Unit) : RecyclerView.Adapter<SuggestionsAdapter.VH>() {
    class VH(v: View) : RecyclerView.ViewHolder(v) { val t = v as TextView }
    override fun onCreateViewHolder(p: ViewGroup, t: Int) = VH(TextView(p.context).apply { setPadding(32, 24, 32, 24); textSize = 16f })
    override fun onBindViewHolder(h: VH, p: Int) { h.t.text = list[p]; h.t.setOnClickListener { onClick(list[p]) } }
    override fun getItemCount() = list.size
}