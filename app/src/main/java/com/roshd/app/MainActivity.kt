package com.roshd.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.InputType
import android.text.TextWatcher
import android.text.Editable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.*
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.max

class MainActivity : Activity() {
    private lateinit var store: RoshdStore
    private lateinit var advisor: OfflineAdvisor
    private lateinit var root: LinearLayout
    private lateinit var page: LinearLayout
    private lateinit var headerTitle: TextView
    private lateinit var nav: LinearLayout
    private var selectedTab = 1
    private var selectedDay = ""
    private var chartRange = 7
    private var chartType = "bar"
    private var healthChartMetric = "pulse"
    private var lastChatOnline = false
    private var currentChat = mutableListOf<ChatMessage>()
    private var quizInProgress = false
    private var chatOpen = false
    private var leaderboardBox: LinearLayout? = null

    private data class Palette(
        val name: String,
        val description: String,
        val background: Int,
        val surface: Int,
        val primary: Int,
        val accent: Int,
        val text: Int,
        val muted: Int,
        val border: Int
    )

    private val palettes = listOf(
        Palette("باغِ شب", "بنفش تیره با میوه‌های طلایی", 0xFF1B1438.toInt(), 0xFF2A2056.toInt(), 0xFF7C5CFF.toInt(), 0xFF3B2E74.toInt(), 0xFFF4EFFF.toInt(), 0xFFB5A9DD.toInt(), 0xFF46388A.toInt()),
        Palette("کلاسیک", "کرم و قهوه‌ای؛ گرم و اصیل", 0xFFF3EEE4.toInt(), 0xFFFFFCF6.toInt(), 0xFF88633E.toInt(), 0xFFE9DCC9.toInt(), 0xFF3B3027.toInt(), 0xFF87786A.toInt(), 0xFFE5D9C9.toInt()),
        Palette("مشکی", "تیره؛ ساده و مدرن", 0xFF111318.toInt(), 0xFF20232B.toInt(), 0xFF8BB8FF.toInt(), 0xFF303A4B.toInt(), 0xFFF2F4F8.toInt(), 0xFFB4BDCA.toInt(), 0xFF343A46.toInt()),
        Palette("بنفش", "لطیف؛ آرامش‌بخش و خاص", 0xFFF4F0FB.toInt(), 0xFFFFFFFF.toInt(), 0xFF8060B2.toInt(), 0xFFE8DDF7.toInt(), 0xFF302541.toInt(), 0xFF80758E.toInt(), 0xFFE5DDF0.toInt()),
        Palette("طبیعت", "سبز؛ تازه و متعادل", 0xFFEEF5EF.toInt(), 0xFFFFFFFF.toInt(), 0xFF47845D.toInt(), 0xFFDDECE0.toInt(), 0xFF1F3828.toInt(), 0xFF718777.toInt(), 0xFFD9E7DC.toInt())
    )

    private val p: Palette
        get() = palettes[store.theme()]

    override fun onCreate(savedInstanceState: Bundle?) {
        val savedTheme = RoshdStore(this).theme()
        if (savedTheme == 0 || savedTheme == 2) setTheme(android.R.style.Theme_Material_NoActionBar)
        super.onCreate(savedInstanceState)
        store = RoshdStore(this)
        advisor = OfflineAdvisor(store)
        watchCrashes()
        selectedDay = store.todayKey()
        chartType = when (store.getNumber("chart_type", 0)) {
            1 -> "pie"
            2 -> "scatter"
            else -> "bar"
        }
        chartRange = store.getNumber("chart_range", 7)
            .let { if (it == 1 || it == 7 || it == 30) it else 7 }

        ReminderReceiver.schedule(this)

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                REQ_NOTIFICATIONS
            )
        }

        buildShell()
        renderTab(selectedTab)
    }

    /** Saves the last crash to a file and shows it on the next start. */
    private fun watchCrashes() {
        val file = java.io.File(applicationContext.filesDir, "crash.txt")
        if (file.exists()) {
            val report = file.readText()
            file.delete()
            AlertDialog.Builder(this)
                .setTitle("گزارش خطا")
                .setMessage(report)
                .setPositiveButton("کپی") { _, _ ->
                    (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                        .setPrimaryClip(android.content.ClipData.newPlainText("crash", report))
                }
                .setNegativeButton("بستن", null)
                .show()
        }
        if (crashHandlerSet) return
        crashHandlerSet = true
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                file.writeText(
                    "Android ${Build.VERSION.RELEASE}\n" +
                        android.util.Log.getStackTraceString(error).take(3000)
                )
            }
            previous?.uncaughtException(thread, error)
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + .5f).toInt()

    private fun rtl(): Boolean = store.language() != 2

    private fun text(fa: String, en: String, ar: String): String =
        when (store.language()) {
            1 -> ar
            2 -> en
            else -> fa
        }

    private fun tabName(index: Int): String = when (index) {
        0 -> text("مشاوره", "Advisor", "المستشار")
        1 -> text("رشد من", "My growth", "نموّي")
        2 -> text("گزارش رشد", "Progress", "التقدم")
        3 -> text("سلامتی", "Health", "الصحة")
        4 -> text("آزمون تمام", "All tests", "كل الاختبارات")
        else -> text("تنظیمات", "Settings", "الإعدادات")
    }

    private fun buildShell() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(p.background)
            layoutDirection = if (rtl()) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(10), dp(18), dp(10))
            setBackgroundColor(p.surface)
            layoutDirection = if (rtl()) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        }

        headerTitle = TextView(this).apply {
            text = tabName(selectedTab)
            textSize = 19f
            setTextColor(p.text)
            setTypeface(null, Typeface.BOLD)
        }

        header.addView(
            headerTitle,
            LinearLayout.LayoutParams(0, dp(44), 1f)
        )

        val menuButton = TextView(this).apply {
            text = "⋮"
            textSize = 29f
            gravity = Gravity.CENTER
            setTextColor(p.primary)
            background = rounded(p.accent, 16)
            setOnClickListener { showMainMenu(this) }
        }

        header.addView(
            menuButton,
            LinearLayout.LayoutParams(dp(46), dp(44))
        )

        root.addView(header, LinearLayout.LayoutParams(-1, dp(58)))

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
        }

        page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(22))
            layoutDirection = if (rtl()) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        }

        scroll.addView(page)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(3), dp(5), dp(3), dp(5))
            setBackgroundColor(p.surface)
            layoutDirection = if (rtl()) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        }

        val names = (0..5).map { tabName(it) }
        val icons = listOf("💬", "🌱", "📊", "❤️", "📝", "⚙")

        for (i in 0..5) {
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(1), dp(5), dp(1), dp(5))
                setOnClickListener {
                    selectedTab = i
                    renderTab(i)
                    updateNav(icons, names)
                }
            }

            item.addView(TextView(this).apply {
                text = icons[i]
                textSize = 18f
                gravity = Gravity.CENTER
                setTextColor(if (i == selectedTab) p.primary else p.muted)
            })

            item.addView(TextView(this).apply {
                text = names[i]
                textSize = 9.5f
                gravity = Gravity.CENTER
                setTextColor(if (i == selectedTab) p.primary else p.muted)
                maxLines = 1
            })

            nav.addView(item, LinearLayout.LayoutParams(0, dp(55), 1f))
        }

        nav.getChildAt(5).visibility = View.GONE
        root.addView(nav, LinearLayout.LayoutParams(-1, dp(64)))
        setContentView(root)
        updateNav(icons, names)
        updateSystemBars()
    }

    private fun updateSystemBars() {
        window.statusBarColor = p.surface
        window.navigationBarColor = p.surface

        if (store.theme() == 0 || store.theme() == 2) {
            if (Build.VERSION.SDK_INT >= 23) {
                window.decorView.systemUiVisibility = 0
            }
        } else if (Build.VERSION.SDK_INT >= 23) {
            window.decorView.systemUiVisibility =
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
                    View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        }
    }

    private fun updateNav(icons: List<String>, names: List<String>) {
        for (i in 0 until nav.childCount) {
            val item = nav.getChildAt(i) as LinearLayout
            val selected = i == selectedTab
            item.background = if (selected) rounded(p.accent, 14) else null
            (item.getChildAt(0) as TextView)
                .setTextColor(if (selected) p.primary else p.muted)
            (item.getChildAt(1) as TextView)
                .setTextColor(if (selected) p.primary else p.muted)
        }
        headerTitle.text = tabName(selectedTab)
    }

    private fun rounded(color: Int, radius: Int, stroke: Int = 0): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            if (stroke != 0) setStroke(dp(1), stroke)
        }

    private fun label(
        value: String,
        size: Float = 14f,
        bold: Boolean = false,
        color: Int = p.text
    ): TextView = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(null, Typeface.BOLD)
        gravity = if (rtl()) Gravity.RIGHT else Gravity.LEFT
        layoutDirection = if (rtl()) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
    }

    private fun actionButton(
        value: String,
        action: () -> Unit,
        primary: Boolean = false
    ): TextView = TextView(this).apply {
        text = value
        textSize = 14f
        gravity = Gravity.CENTER
        setPadding(dp(13), dp(12), dp(13), dp(12))
        setTextColor(if (primary) Color.WHITE else p.primary)
        background = rounded(if (primary) p.primary else p.accent, 16)
        setOnClickListener { action() }
    }

    private fun editField(
        hintText: String,
        value: String = "",
        type: Int = InputType.TYPE_CLASS_TEXT,
        multiline: Boolean = false
    ): EditText = EditText(this).apply {
        hint = hintText
        setText(value)
        textSize = 15f
        inputType = type or if (multiline) InputType.TYPE_TEXT_FLAG_MULTI_LINE else 0
        if (multiline) {
            minLines = 2
            gravity = Gravity.TOP or if (rtl()) Gravity.RIGHT else Gravity.LEFT
        }
        setPadding(dp(13), dp(11), dp(13), dp(11))
        setTextColor(p.text)
        setHintTextColor(p.muted)
        background = rounded(p.surface, 15, p.border)
        layoutDirection = if (rtl()) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
    }

    private fun addCard(
        title: String,
        build: (LinearLayout) -> Unit
    ): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(15), dp(16), dp(15))
            background = rounded(p.surface, 8, p.border).apply {
                val big = dp(38).toFloat()
                val small = dp(8).toFloat()
                cornerRadii = floatArrayOf(big, big, small, small, big, big, small, small)
            }
            elevation = dp(2).toFloat()
            layoutDirection = if (rtl()) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        }

        card.addView(label(title, 16f, true, p.primary))
        val spacer = View(this)
        card.addView(spacer, LinearLayout.LayoutParams(1, dp(10)))

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = if (rtl()) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        }

        card.addView(body)
        build(body)

        page.addView(
            card,
            LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(14)
            }
        )

        return card
    }

    private fun addGap(target: LinearLayout, height: Int = 10) {
        target.addView(View(this), LinearLayout.LayoutParams(1, dp(height)))
    }

    private fun showMainMenu(anchor: View) {
        val popup = PopupMenu(this, anchor)

        popup.menu.add(0, 5, 0, text("تنظیمات", "Settings", "الإعدادات"))
        popup.menu.add(0, 6, 0, text("📡 چت نزدیک (بلوتوث)", "📡 Nearby chat (Bluetooth)", "📡 محادثة قريبة (بلوتوث)"))

        popup.menu.add(
            0, 1, 0,
            text(
                "به‌روزرسانی اطلاعات هوش مصنوعی آفلاین",
                "Update offline AI information",
                "تحديث معلومات الذكاء الاصطناعي دون اتصال"
            )
        )

        popup.menu.add(
            0, 2, 1,
            text("پاک‌سازی تاریخچه چت آفلاین", "Clear offline chat history", "مسح سجل المحادثة دون اتصال")
        )

        popup.menu.add(
            0, 3, 2,
            text("پاک‌سازی تاریخچه چت آنلاین", "Clear online chat history", "مسح سجل المحادثة عبر الإنترنت")
        )

        if (selectedTab in 1..3) {
            popup.menu.add(
                0, 4, 3,
                text("ویرایش چیدمان کارت‌ها", "Edit card layout", "تعديل ترتيب البطاقات")
            )
        }

        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> showOfflineUpdateDialog()
                2 -> confirmClearChat(false)
                3 -> confirmClearChat(true)
                4 -> editCardLayout()
                6 -> startActivity(Intent(this, BluetoothChatActivity::class.java))
                5 -> { renderTab(5); updateNav(emptyList(), emptyList()) }
            }
            true
        }

        popup.show()
    }    override fun onStart() {
        super.onStart()
        Music.start(this)
    }

    override fun onStop() {
        super.onStop()
        Music.stop()
    }

    private fun confirmClearChat(online: Boolean) {
        AlertDialog.Builder(this)
            .setTitle(text("پاک‌سازی تاریخچه", "Clear history", "مسح السجل"))
            .setMessage(text(
                "تمام پیام‌های این گفت‌وگو پاک شوند؟",
                "Delete all messages in this chat?",
                "هل تريد حذف جميع رسائل هذه المحادثة؟"
            ))
            .setNegativeButton(text("لغو", "Cancel", "إلغاء"), null)
            .setPositiveButton(text("پاک کن", "Clear", "مسح")) { _, _ ->
                store.clearChat(online)
                toast(text("تاریخچه پاک شد.", "History cleared.", "تم مسح السجل."))
            }
            .show()
    }

    private fun showOfflineUpdateDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(4))
        }

        val query = editField(
            text("عبارت مورد جست‌وجو", "Search phrase", "عبارة البحث")
        )

        val pasted = editField(
            text(
                "متن معتبر را پس از جست‌وجو اینجا وارد کن تا روی گوشی ذخیره شود",
                "Paste trusted text here to save it on this device",
                "الصق النص الموثوق هنا لحفظه على الجهاز"
            ),
            multiline = true
        )

        box.addView(label(
            text("۱) انتخاب موتور جست‌وجو", "1) Choose a search engine", "١) اختر محرك البحث"),
            13f, true
        ))
        box.addView(query)

        val engines = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        listOf("Google", "ذره‌بین", "گردو").forEachIndexed { index, name ->
            engines.addView(
                actionButton(name, { openSearch(index, query.text.toString()) }, true),
                LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                    marginEnd = dp(4)
                }
            )
        }

        box.addView(engines)
        addGap(box, 12)

        box.addView(label(
            text(
                "۲) پس از بررسی منبع، متن مورداعتماد را اینجا ذخیره کن",
                "2) After reviewing the source, paste trusted text here",
                "٢) بعد التحقق من المصدر، الصق النص الموثوق هنا"
            ),
            13f, true
        ))

        box.addView(pasted)

        AlertDialog.Builder(this)
            .setTitle(text(
                "به‌روزرسانی اطلاعات آفلاین",
                "Update offline information",
                "تحديث المعلومات دون اتصال"
            ))
            .setView(box)
            .setNegativeButton(text("بستن", "Close", "إغلاق"), null)
            .setPositiveButton(text(
                "ذخیره در گوشی",
                "Save on device",
                "حفظ على الجهاز"
            )) { _, _ ->
                val value = pasted.text.toString().trim()

                if (value.length >= 30) {
                    store.appendOfflineKnowledge(value)
                    toast(text(
                        "اطلاعات روی گوشی ذخیره شد.",
                        "Information saved on this device.",
                        "تم حفظ المعلومات على الجهاز."
                    ))
                } else {
                    toast(text(
                        "برای ذخیره، متن معتبر بیشتری وارد کن.",
                        "Paste more source text before saving.",
                        "الصق نصاً أطول قبل الحفظ."
                    ))
                }
            }
            .show()
    }

    private fun openSearch(engine: Int, query: String) {
        val encoded = try {
            URLEncoder.encode(query, "UTF-8")
        } catch (_: Exception) {
            query
        }

        val url = when (engine) {
            0 -> "https://www.google.com/search?q=$encoded"
            1 -> "https://zarebin.ir/"
            else -> "https://gerdoo.me/"
        }

        try {
            val clip = getSystemService(CLIPBOARD_SERVICE)
                as android.content.ClipboardManager

            clip.setPrimaryClip(
                android.content.ClipData.newPlainText("ROSHD search", query)
            )

            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))

            if (engine != 0 && query.isNotBlank()) {
                toast(text(
                    "عبارت جست‌وجو کپی شد؛ آن را در کادر جست‌وجوی سایت بچسبان.",
                    "Search phrase copied; paste it into the site's search box.",
                    "تم نسخ عبارة البحث؛ الصقها في مربع بحث الموقع."
                ))
            }
        } catch (_: Exception) {
            toast(text(
                "مرورگر در دسترس نیست.",
                "No browser available.",
                "لا يوجد متصفح متاح."
            ))
        }
    }

    private fun showHealthTab() {
        nav.getChildAt(3).visibility =
            if (store.getBoolean("health_enabled", true)) View.VISIBLE else View.GONE
    }

    private fun renderTab(index: Int) {
        showHealthTab()
        selectedTab = index
        page.removeAllViews()
        headerTitle.text = tabName(index)

        when (index) {
            0 -> buildConsultation()
            1 -> {
                Garden.build(this, page, store) { renderTab(1) }
                buildGrowth()
            }
            2 -> buildProgress()
            3 -> buildHealth()
            4 -> buildTests()
            else -> {
                page.addView(actionButton(text("موسیقی", "Music", "الموسيقى"), {
                    startActivity(Intent(this, MusicActivity::class.java))
                }))
                buildSettings()
            }
        }

        updateSystemBars()
    }

    private fun toast(value: String) {
        Toast.makeText(this, value, Toast.LENGTH_LONG).show()
    }

    // Advisor home and full-screen chat

    private fun buildConsultation() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = rounded(p.surface, 24, p.border)
            elevation = dp(3).toFloat()
            layoutDirection =
                if (rtl()) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        }

        fun assistantOption(
            title: String,
            subtitle: String,
            symbol: String,
            action: () -> Unit
        ) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(13), dp(14), dp(13), dp(14))
                background = rounded(p.accent, 18)
                setOnClickListener { action() }
                isClickable = true
                isFocusable = true
            }

            row.addView(
                label(symbol, 28f, true, p.primary),
                LinearLayout.LayoutParams(dp(42), dp(46))
            )

            val textBox = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(8), 0, dp(8), 0)
            }

            textBox.addView(label(title, 16f, true))
            textBox.addView(label(subtitle, 11f, false, p.muted))

            row.addView(textBox, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(label(if (rtl()) "‹" else "›", 25f, true, p.primary))

            container.addView(row, LinearLayout.LayoutParams(-1, -2))
        }

        assistantOption(
            text("هوش مصنوعی آفلاین", "Offline AI", "الذكاء الاصطناعي دون اتصال"),
            text("روی همین گوشی", "On this device", "على هذا الجهاز"),
            "◉"
        ) {
            openChat(false)
        }

        addGap(container, 10)

        assistantOption(
            text("هوش مصنوعی آنلاین", "Online AI", "الذكاء الاصطناعي عبر الإنترنت"),
            text("گفت‌وگوی متنی و جست‌وجو", "Text chat and web search", "محادثة نصية وبحث"),
            "✧"
        ) {
            openChat(true)
        }

        page.addView(
            container,
            LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(14)
            }
        )
    }

    private fun openChat(online: Boolean) {
        chatOpen = true
        window.setFlags(
            WindowManager.LayoutParams.FLAG_FULLSCREEN,
            WindowManager.LayoutParams.FLAG_FULLSCREEN
        )

        lastChatOnline = online
        currentChat = store.loadChat(online)

        val chatRoot = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(p.background)
            layoutDirection =
                if (rtl()) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        }

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setBackgroundColor(p.surface)
            layoutDirection =
                if (rtl()) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        }

        val back = TextView(this).apply {
            text = if (rtl()) "→" else "←"
            textSize = 28f
            setTextColor(p.primary)
            gravity = Gravity.CENTER
            setOnClickListener { closeChat() }
        }

        bar.addView(back, LinearLayout.LayoutParams(dp(48), dp(48)))

        bar.addView(
            TextView(this).apply {
                text = if (online) {
                    text("هوش مصنوعی آنلاین", "Online AI", "الذكاء الاصطناعي عبر الإنترنت")
                } else {
                    text("هوش مصنوعی آفلاین", "Offline AI", "الذكاء الاصطناعي دون اتصال")
                }
                textSize = 18f
                setTextColor(p.text)
                setTypeface(null, Typeface.BOLD)
            },
            LinearLayout.LayoutParams(0, dp(48), 1f)
        )

        chatRoot.addView(bar)

        if (online) {
            val engines = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(dp(8), dp(6), dp(8), dp(6))
                setBackgroundColor(p.surface)
            }

            listOf("Google", "ذره‌بین", "گردو").forEachIndexed { i, name ->
                engines.addView(
                    actionButton(name, {
                        val last = currentChat.lastOrNull { it.fromUser }?.text ?: ""
                        openSearch(i, last)
                    }),
                    LinearLayout.LayoutParams(0, dp(43), 1f).apply {
                        marginEnd = dp(5)
                    }
                )
            }

            chatRoot.addView(engines)
        }

        val scroll = ScrollView(this).apply {
            isFillViewport = true
        }

        val messages = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }

        currentChat.forEach {
            addMessageBubble(messages, it)
        }

        scroll.addView(messages)
        chatRoot.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        val inputRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(9), dp(7), dp(9), dp(7))
            setBackgroundColor(p.surface)
            layoutDirection =
                if (rtl()) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        }

        val input = editField(
            text("پیامت را بنویس...", "Write a message...", "اكتب رسالتك..."),
            type = InputType.TYPE_CLASS_TEXT,
            multiline = true
        )

        inputRow.addView(input, LinearLayout.LayoutParams(0, dp(52), 1f))

        val send = TextView(this).apply {
            text = "↑"
            textSize = 23f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = rounded(p.primary, 50)

            setOnClickListener {
                val message = input.text.toString().trim()

                if (message.isNotBlank()) {
                    currentChat.add(ChatMessage(true, message))
                    store.saveChat(online, currentChat)
                    addMessageBubble(messages, currentChat.last())
                    input.setText("")

                    scroll.post {
                        scroll.fullScroll(View.FOCUS_DOWN)
                    }

                    if (online) {
                        sendOnlineMessage(message, messages, scroll)
                    } else {
                        val smart = AdviceBank.reply(message, store, selectedDay)
                        val urgent = smart?.first?.contains("اورژانس") == true
                        val mine = if (urgent) null else MiniAI.answer(this@MainActivity, message)
                        val response = mine ?: smart?.first ?: advisor.answer(message, selectedDay)
                        currentChat.add(ChatMessage(false, response))
                        store.saveChat(false, currentChat)
                        addMessageBubble(messages, currentChat.last())
                        if (mine == null) smart?.second?.forEach { option ->
                            messages.addView(actionButton(option, {
                                input.setText(option)
                                this@apply.performClick()
                            }))
                            addGap(messages, 6)
                        }

                        scroll.post {
                            scroll.fullScroll(View.FOCUS_DOWN)
                        }
                    }
                }
            }
        }

        inputRow.addView(
            send,
            LinearLayout.LayoutParams(dp(50), dp(50)).apply {
                marginStart = dp(7)
            }
        )

        chatRoot.addView(inputRow)
        Garden.missing(store)?.let { addMessageBubble(messages, ChatMessage(false, it)) }
        setContentView(chatRoot)

        if (online && RoshdConfig.ONLINE_CHAT_ENDPOINT.isBlank()) {
            val msg = text(
                "جست‌وجو فعال است؛ برای پاسخ‌گویی هوش مصنوعی آنلاین باید سرور امن ROSHD تنظیم شود.",
                "Web search is available. The secure ROSHD backend must be configured for AI replies.",
                "البحث متاح؛ يجب إعداد خادم ROSHD الآمن لتفعيل إجابات الذكاء الاصطناعي."
            )

            if (currentChat.isEmpty()) {
                currentChat.add(ChatMessage(false, msg))
                store.saveChat(true, currentChat)
                addMessageBubble(messages, currentChat.last())
            }
        }
    }

    private fun closeChat() {
        chatOpen = false
        window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        buildShell()
        renderTab(0)
    }

    private fun addMessageBubble(target: LinearLayout, message: ChatMessage) {
        val bubble = TextView(this).apply {
            text = message.text
            textSize = 14f
            setTextColor(p.text)
            setPadding(dp(13), dp(10), dp(13), dp(10))
            background = rounded(
                if (message.fromUser) p.accent else p.surface,
                17,
                p.border
            )
            gravity = if (rtl()) Gravity.RIGHT else Gravity.LEFT
        }

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = if (message.fromUser) Gravity.END else Gravity.START
            setPadding(0, 0, 0, dp(8))
        }

        bubble.maxWidth = resources.displayMetrics.widthPixels * 4 / 5
        row.addView(bubble, LinearLayout.LayoutParams(-2, -2))
        target.addView(row)
    }    private fun buildProgress() {
        val firstCardIndex = page.childCount

        addCard(text("امتیاز فعلی", "Current points", "النقاط الحالية")) { body ->
            body.addView(label(store.totalPoints().toString(), 38f, true, p.primary))
            body.addView(label(
                text(
                    "امتیاز از فعالیت‌های ثبت‌شده در برنامه",
                    "Points from activities recorded in ROSHD",
                    "نقاط من الأنشطة المسجلة في التطبيق"
                ),
                12f, false, p.muted
            ))
        }

        addCard(text("نمودار رشد و مطالعه", "Growth and study chart", "مخطط النمو والدراسة")) { body ->
            val controls = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }

            listOf(
                1 to text("روز", "Day", "يوم"),
                7 to text("هفته", "Week", "أسبوع"),
                30 to text("ماه", "Month", "شهر")
            ).forEach { (range, name) ->
                controls.addView(
                    actionButton(name, {
                        chartRange = range
                        store.saveNumber("chart_range", range)
                        renderTab(2)
                    }, chartRange == range),
                    LinearLayout.LayoutParams(0, dp(44), 1f).apply {
                        marginEnd = dp(4)
                    }
                )
            }

            body.addView(controls)

            val top = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            top.addView(
                label(
                    text("زمان مطالعه به دقیقه", "Study time in minutes", "وقت الدراسة بالدقائق"),
                    12f, false, p.muted
                ),
                LinearLayout.LayoutParams(0, dp(42), 1f)
            )

            top.addView(
                actionButton("⋮", { showChartTypeMenu(it = null) }),
                LinearLayout.LayoutParams(dp(48), dp(42))
            )

            body.addView(top)

            body.addView(
                ChartView(
                    this,
                    store.studyHistory(chartRange, selectedDay),
                    chartType,
                    p.primary,
                    p.border,
                    p.text
                ),
                LinearLayout.LayoutParams(-1, dp(220))
            )

            addGap(body, 8)

            body.addView(label(
                text(
                    "مجموع امتیاز امروز: ${store.dailyPoints(selectedDay)}",
                    "Today's points: ${store.dailyPoints(selectedDay)}",
                    "نقاط اليوم: ${store.dailyPoints(selectedDay)}"
                ),
                13f, true
            ))
        }

        addCard(text(
            "توصیهٔ هوش مصنوعی آفلاین",
            "Offline AI recommendation",
            "توصية الذكاء الاصطناعي دون اتصال"
        )) { body ->
            body.addView(label(advisor.review(selectedDay), 13f))
            addGap(body, 8)

            body.addView(label(
                when (store.language()) {
                    1 -> "حاول توزيع الدراسة على فترات قصيرة مع استراحات منتظمة."
                    2 -> "Try dividing study into short focused sessions with regular breaks."
                    else -> "مطالعه را به بازه‌های کوتاه و متمرکز تقسیم کن و بین آن‌ها استراحت داشته باش."
                },
                13f, false, p.primary
            ))
        }

        addCard(text(
            "رتبه‌بندی و نشان روزانه",
            "Leaderboard and daily medals",
            "التصنيف والميداليات اليومية"
        )) { body ->
            leaderboardBox = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
            }

            body.addView(leaderboardBox)
            addGap(body, 8)

            body.addView(actionButton(
                text("به‌روزرسانی رتبه‌ها", "Refresh rankings", "تحديث التصنيف"),
                { refreshLeaderboard(leaderboardBox) },
                true
            ))

            body.addView(label(
                text(
                    "فقط امتیاز درسی برای رتبه‌بندی ارسال می‌شود؛ داده‌های سلامتی و یادداشت‌ها ارسال نمی‌شوند. رتبه‌ها بر اساس امتیازهای ثبت‌شده کاربران‌اند و تأیید مستقل فعالیت‌ها نیستند.",
                    "Only study points are shared for ranking; health data and private notes are not sent. Rankings use user-reported points and do not independently verify activity.",
                    "تُرسل نقاط الدراسة فقط للتصنيف؛ ولا تُرسل بيانات الصحة أو الملاحظات الخاصة. يعتمد التصنيف على نقاط يرسلها المستخدم ولا يتحقق بشكل مستقل من النشاط."
                ),
                11f, false, p.muted
            ))

            renderLeaderboardNotReady(leaderboardBox!!)
        }

        applyCardOrder(
            "progress",
            listOf("points", "chart", "advice", "leaderboard"),
            firstCardIndex
        )
    }

    private fun renderLeaderboardNotReady(target: LinearLayout) {
        target.removeAllViews()

        val message = when {
            !store.getBoolean("leaderboard_enabled", false) ->
                text(
                    "برای ارسال امتیاز به رتبه‌بندی، اجازه‌اش را در تنظیمات روشن کن.",
                    "Enable leaderboard sharing in Settings to submit your points.",
                    "فعّل مشاركة التصنيف في الإعدادات لإرسال نقاطك."
                )

            store.authToken().isBlank() ->
                text(
                    "برای دیدن رتبه‌بندی، ابتدا حساب کاربری بساز یا وارد شو.",
                    "Create an account or sign in to view rankings.",
                    "أنشئ حساباً أو سجّل الدخول لعرض التصنيف."
                )

            !store.accountActive() ->
                text(
                    "حساب باید توسط مدیر فعال شده باشد.",
                    "Your account must be activated by an administrator.",
                    "يجب تفعيل حسابك من المدير."
                )

            !RoshdBackend.configured() ->
                text(
                    "نشانی سرور رتبه‌بندی هنوز تنظیم نشده است.",
                    "The leaderboard server URL is not configured.",
                    "لم يتم إعداد عنوان خادم التصنيف."
                )

            else ->
                text(
                    "برای دریافت پنج نفر برتر، دکمهٔ به‌روزرسانی را بزن.",
                    "Tap Refresh rankings to load the top five.",
                    "اضغط تحديث التصنيف لعرض أفضل خمسة."
                )
        }

        target.addView(label(message, 12f, false, p.muted))

        if (store.authToken().isBlank()) {
            target.addView(actionButton(
                text("حساب کاربری", "Account", "الحساب"),
                {
                    startActivity(Intent(this, AccountActivity::class.java))
                }
            ))
        }
    }

    private fun syncLeaderboardInBackground() {
        if (
            !store.getBoolean("leaderboard_enabled", false) ||
            !store.accountActive() ||
            !RoshdBackend.configured() ||
            store.authToken().isBlank()
        ) return

        val token = store.authToken()
        val day = selectedDay

        val payload = JSONObject()
            .put("total_points", store.totalPoints())
            .put("day_key", day)
            .put("daily_points", store.dailyPoints(day))

        Thread {
            try {
                RoshdBackend.postJson("/v1/leaderboard/sync", payload, token)
            } catch (_: Exception) {
            }
        }.start()
    }

    private fun refreshLeaderboard(target: LinearLayout?) {
        target ?: return

        if (
            !store.getBoolean("leaderboard_enabled", false) ||
            store.authToken().isBlank() ||
            !store.accountActive() ||
            !RoshdBackend.configured()
        ) {
            renderLeaderboardNotReady(target)

            if (store.authToken().isBlank()) {
                startActivity(Intent(this, AccountActivity::class.java))
            } else if (!store.getBoolean("leaderboard_enabled", false)) {
                toast(text(
                    "ابتدا اجازه رتبه‌بندی را در تنظیمات فعال کن.",
                    "Enable leaderboard sharing in Settings first.",
                    "فعّل مشاركة التصنيف في الإعدادات أولاً."
                ))
            }

            return
        }

        target.removeAllViews()
        target.addView(label(
            text("در حال دریافت رتبه‌ها...", "Loading rankings...", "جارٍ تحميل التصنيف..."),
            12f, false, p.muted
        ))

        val token = store.authToken()
        val day = selectedDay

        val payload = JSONObject()
            .put("total_points", store.totalPoints())
            .put("day_key", day)
            .put("daily_points", store.dailyPoints(day))

        Thread {
            try {
                RoshdBackend.postJson("/v1/leaderboard/sync", payload, token)

                val total = RoshdBackend.getJson(
                    "/v1/leaderboard?scope=total",
                    token
                )

                val daily = RoshdBackend.getJson(
                    "/v1/leaderboard?scope=daily&day_key=$day",
                    token
                )

                runOnUiThread {
                    target.removeAllViews()

                    fun addRanking(title: String, data: JSONObject) {
                        target.addView(label(title, 14f, true, p.primary))
                        addGap(target, 4)

                        val list = data.optJSONArray("top5")
                            ?: org.json.JSONArray()

                        if (list.length() == 0) {
                            target.addView(label(
                                text(
                                    "هنوز رتبه‌ای ثبت نشده است.",
                                    "No ranking entries yet.",
                                    "لا توجد نتائج تصنيف بعد."
                                ),
                                12f, false, p.muted
                            ))
                        }

                        for (i in 0 until list.length()) {
                            val item = list.getJSONObject(i)

                            val medal = when (item.optInt("rank")) {
                                1 -> "🥇"
                                2 -> "🥈"
                                3 -> "🥉"
                                else -> "${item.optInt("rank")}."
                            }

                            target.addView(label(
                                "$medal ${item.optString("label")} — ${item.optInt("points")} ${
                                    text("امتیاز", "points", "نقطة")
                                }",
                                12f
                            ))
                        }

                        val rank = if (data.isNull("rank")) 0 else data.optInt("rank")
                        val score = if (data.isNull("score")) 0 else data.optInt("score")

                        if (rank > 0) {
                            target.addView(label(
                                text(
                                    "رتبه شما: $rank از امتیاز $score",
                                    "Your rank: $rank (score $score)",
                                    "ترتيبك: $rank (النقاط $score)"
                                ),
                                12f, true
                            ))
                        }

                        addGap(target, 8)
                    }

                    addRanking(
                        text("رتبه‌بندی کل", "Overall ranking", "التصنيف العام"),
                        total
                    )

                    addRanking(
                        text(
                            "رتبه‌بندی روز ${CalendarUtils.display(day, store.language())}",
                            "Daily ranking — $day",
                            "تصنيف اليوم — ${CalendarUtils.display(day, store.language())}"
                        ),
                        daily
                    )

                    if (!daily.isNull("rank") && daily.optInt("rank") in 1..3) {
                        val medal = when (daily.optInt("rank")) {
                            1 -> "🥇"
                            2 -> "🥈"
                            else -> "🥉"
                        }

                        target.addView(label(
                            text(
                                "نشان امروز: $medal",
                                "Today's medal: $medal",
                                "ميدالية اليوم: $medal"
                            ),
                            14f, true, p.primary
                        ))
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    target.removeAllViews()
                    target.addView(label(
                        e.message ?: text(
                            "دریافت رتبه‌ها ناموفق بود.",
                            "Could not load rankings.",
                            "تعذر تحميل التصنيف."
                        ),
                        12f, false, p.muted
                    ))
                }
            }
        }.start()
    }

    private fun showChartTypeMenu(it: View?) {
        val anchor = it ?: headerTitle
        val popup = PopupMenu(this, anchor)

        popup.menu.add(0, 10, 0, text("ستونی", "Bar", "أعمدة"))
        popup.menu.add(0, 11, 1, text("دایره‌ای", "Pie", "دائري"))
        popup.menu.add(0, 12, 2, text("نقطه‌ای", "Scatter", "نقاط"))

        popup.setOnMenuItemClickListener { item ->
            chartType = when (item.itemId) {
                11 -> "pie"
                12 -> "scatter"
                else -> "bar"
            }

            store.saveNumber(
                "chart_type",
                when (chartType) {
                    "pie" -> 1
                    "scatter" -> 2
                    else -> 0
                }
            )

            renderTab(selectedTab)
            true
        }

        popup.show()
    }

    private fun buildHealth() {
        if (!store.getBoolean("health_enabled", true)) {
            addCard(text("سلامتی غیرفعال است", "Health is disabled", "الصحة معطلة")) { body ->
                body.addView(actionButton(
                    text("فعال‌سازی در تنظیمات", "Enable in settings", "تفعيل من الإعدادات"),
                    {
                        selectedTab = 5
                        renderTab(5)
                    },
                    true
                ))
            }
            return
        }

        page.addView(label(
            text(
                "اطلاعات سلامتی از امتیاز درسی جداست.",
                "Health data is separate from study points.",
                "بيانات الصحة منفصلة عن نقاط الدراسة."
            ),
            13f, false, p.muted
        ))

        addGap(page, 10)
        val firstCardIndex = page.childCount

        addHealthCard("pulse", text("نبض", "Pulse", "النبض"), "bpm",
            text("ضربان در دقیقه", "beats per minute", "نبضة في الدقيقة"))

        addHealthCard("pressure", text("فشار خون", "Blood pressure", "ضغط الدم"), "mmHg",
            text("ثبت دستی یا دستگاه سازگار", "Manual or compatible device", "إدخال يدوي أو جهاز متوافق"))

        addHealthCard("stress", text("استرس", "Stress", "التوتر"), "/10",
            text("امتیاز شخصی از صفر تا ده", "Self-rating from 0 to 10", "تقييم ذاتي من صفر إلى عشرة"))

        addHealthCard("glucose", text("قند خون", "Blood glucose", "سكر الدم"), "",
            text("ورودی دستی یا دستگاه سازگار", "Manual entry or compatible device", "إدخال يدوي أو جهاز متوافق"))

        addHealthCard("weight", text("وزن", "Weight", "الوزن"), "kg",
            text("وزن به کیلوگرم", "Weight in kilograms", "الوزن بالكيلوغرام"))

        addCard(text("نمودار سلامتی", "Health chart", "مخطط الصحة")) { body ->
            val names = listOf(
                "pulse" to text("نبض", "Pulse", "النبض"),
                "pressure" to text("فشار خون", "Blood pressure", "ضغط الدم"),
                "stress" to text("استرس", "Stress", "التوتر"),
                "glucose" to text("قند خون", "Blood glucose", "سكر الدم"),
                "weight" to text("وزن", "Weight", "الوزن")
            )

            val spinner = Spinner(this)

            spinner.adapter = ArrayAdapter(
                this,
                android.R.layout.simple_spinner_dropdown_item,
                names.map { it.second }
            )

            spinner.setSelection(
                names.indexOfFirst { it.first == healthChartMetric }.coerceAtLeast(0)
            )

            spinner.onItemSelectedListener =
                object : android.widget.AdapterView.OnItemSelectedListener {
                    override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}

                    override fun onItemSelected(
                        parent: android.widget.AdapterView<*>?,
                        view: View?,
                        position: Int,
                        id: Long
                    ) {
                        healthChartMetric = names[position].first
                        updateHealthChart(chartBox)
                    }
                }

            body.addView(spinner)

            val rangeRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }

            listOf(
                1 to text("روزانه", "Daily", "يومي"),
                7 to text("هفتگی", "Weekly", "أسبوعي"),
                30 to text("ماهانه", "Monthly", "شهري")
            ).forEach { (n, name) ->
                rangeRow.addView(
                    actionButton(name, {
                        chartRange = n
                        store.saveNumber("chart_range", n)
                        updateHealthChart(chartBox)
                    }, chartRange == n),
                    LinearLayout.LayoutParams(0, dp(44), 1f).apply {
                        marginEnd = dp(4)
                    }
                )
            }

            body.addView(rangeRow)

            chartBox = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
            }

            body.addView(chartBox)
            updateHealthChart(chartBox)

            val menuRow = LinearLayout(this).apply {
                gravity = Gravity.END
            }

            menuRow.addView(actionButton("⋮", {
                showChartTypeMenu(null)
            }))

            body.addView(menuRow)
        }

        addCard(text("راهنمای سلامتی", "Health guidance", "إرشادات الصحة")) { body ->
            body.addView(label(
                text(
                    "اطلاعات این بخش برای ثبت و پیگیری است و تشخیص پزشکی محسوب نمی‌شود. دوربین گوشی فقط می‌تواند نبض را به‌صورت آزمایشی تخمین بزند؛ فشار خون، وزن و استرس به ورودی دستی یا دستگاه سازگار نیاز دارند.",
                    "This section is for tracking, not diagnosis. The camera can only provide an experimental pulse estimate; blood pressure, weight, and stress require manual entry or a compatible device.",
                    "هذا القسم للتسجيل والمتابعة وليس للتشخيص. يمكن للكاميرا تقدير النبض تجريبياً فقط؛ أما ضغط الدم والوزن والتوتر فتحتاج إلى إدخال يدوي أو جهاز متوافق."
                ),
                12f, false, p.muted
            ))

            addGap(body, 8)

            body.addView(actionButton(
                text(
                    "تحلیل مشترک هوش آفلاین و آنلاین",
                    "Combined offline and online AI review",
                    "تحليل مشترك من الذكاء الاصطناعي دون اتصال وعبر الإنترنت"
                ),
                { analyzeHealthTogether() },
                true
            ))

            addGap(body, 6)

            body.addView(actionButton(
                text("فقط مرور آفلاین", "Offline review only", "مراجعة دون اتصال فقط"),
                { showHealthAnalysis() }
            ))
        }

        applyCardOrder(
            "health",
            listOf("pulse", "pressure", "stress", "glucose", "weight", "chart", "guide"),
            firstCardIndex
        )
    }

    private var chartBox: LinearLayout? = null

    private fun addHealthCard(
        metric: String,
        title: String,
        unit: String,
        description: String
    ) {
        addCard(title) { body ->
            val value = store.health(selectedDay, metric).ifBlank { "—" }

            body.addView(label("$value $unit", 25f, true, p.primary))
            body.addView(label(description, 12f, false, p.muted))
            addGap(body, 8)

            body.addView(actionButton(
                text("اندازه‌گیری", "Measure", "قياس"),
                {
                    val intent = Intent(this, MeasurementActivity::class.java)
                        .putExtra("metric", metric)
                        .putExtra("language", store.language())
                        .putExtra("theme", store.theme())

                    startActivityForResult(intent, REQ_MEASUREMENT)
                },
                true
            ))
        }
    }

    private fun updateHealthChart(target: LinearLayout?) {
        target ?: return
        target.removeAllViews()

        val dayCount = chartRange

        val values = (dayCount - 1 downTo 0).map { offset ->
            val c = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US)
                .parse(selectedDay) ?: java.util.Date()

            val cal = java.util.Calendar.getInstance().apply {
                time = c
                add(java.util.Calendar.DAY_OF_YEAR, -offset)
            }

            val key = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US)
                .format(cal.time)

            val raw = store.health(key, healthChartMetric)

            when (healthChartMetric) {
                "pressure" -> raw.substringBefore('/').toIntOrNull() ?: 0
                else -> raw.replace(',', '.').toFloatOrNull()?.toInt() ?: 0
            }
        }

        target.addView(
            ChartView(this, values, chartType, p.primary, p.border, p.text),
            LinearLayout.LayoutParams(-1, dp(190))
        )

        target.addView(label(
            text(
                "نمایش بر اساس داده‌های ثبت‌شده؛ خانه‌های خالی صفر در نظر گرفته می‌شوند.",
                "Based on saved entries; missing days are shown as zero.",
                "يعتمد على البيانات المسجلة؛ تُعرض الأيام غير المسجلة كصفر."
            ),
            11f, false, p.muted
        ))
    }

    private fun showHealthAnalysis() {
        val message = buildString {
            append(advisor.review(selectedDay))
            append("\n\n")

            append(text("نبض: ", "Pulse: ", "النبض: "))
            append(store.health(selectedDay, "pulse").ifBlank { "—" })
            append("\n")

            append(text("فشار خون: ", "Blood pressure: ", "ضغط الدم: "))
            append(store.health(selectedDay, "pressure").ifBlank { "—" })
            append("\n")

            append(text("استرس: ", "Stress: ", "التوتر: "))
            append(store.health(selectedDay, "stress").ifBlank { "—" })
            append("\n")

            append(text("قند خون: ", "Blood glucose: ", "سكر الدم: "))
            append(store.health(selectedDay, "glucose").ifBlank { "—" })
            append("\n")

            append(text("وزن: ", "Weight: ", "الوزن: "))
            append(store.health(selectedDay, "weight").ifBlank { "—" })
            append("\n\n")

            append(text(
                "این تحلیل فقط مرور داده‌های واردشده است و تشخیص پزشکی نیست. تحلیل آنلاین پس از راه‌اندازی سرور امن فعال می‌شود.",
                "This is only a review of entered data, not a medical diagnosis. Online analysis requires a secure backend.",
                "هذا مجرد مراجعة للبيانات المدخلة وليس تشخيصاً طبياً. يتطلب التحليل عبر الإنترنت إعداد خادم آمن."
            ))
        }

        AlertDialog.Builder(this)
            .setTitle(text("تحلیل سلامتی", "Health analysis", "تحليل الصحة"))
            .setMessage(message)
            .setPositiveButton(text("بستن", "Close", "إغلاق"), null)
            .show()
    }

    private data class QuizQuestion(
        val prompt: String,
        val options: List<String>,
        val correct: Int,
        val multipleChoice: Boolean
    )

    private fun buildTests() {
        addCard(text("نکات کلیدی", "Key points", "النقاط الرئيسية")) { body ->
            body.addView(label(
                text(
                    "ابتدا جزوه یا PDF خودت را بارگذاری کن؛ نکات از همان فایل استخراج می‌شوند.",
                    "Upload your own notes or PDF first; key points come from that file.",
                    "حمّل مذكرتك أو ملف PDF أولاً؛ تُستخرج النقاط منه."
                ),
                13f, false, p.muted
            ))

            addGap(body, 8)

            body.addView(actionButton(
                text(
                    "بارگذاری جزوه یا PDF",
                    "Upload notes or PDF",
                    "تحميل مذكرة أو PDF"
                ),
                { openNotePicker() },
                true
            ))
        }

        addCard(text("آزمون", "Test", "اختبار")) { body ->
            body.addView(label(
                text(
                    "آزمون فقط از جزوه‌هایی ساخته می‌شود که خودت بارگذاری کرده‌ای.",
                    "Tests are generated only from notes you upload.",
                    "تُنشأ الاختبارات فقط من المذكرات التي تحمّلها."
                ),
                13f, false, p.muted
            ))

            addGap(body, 8)

            body.addView(actionButton(
                text(
                    "انتخاب جزوه و طراحی آزمون",
                    "Choose notes and create a test",
                    "اختر مذكرة وأنشئ اختباراً"
                ),
                { chooseNoteForQuiz() },
                true
            ))
        }
    }    private fun sendOnlineMessage(
        message: String,
        target: LinearLayout,
        scroll: ScrollView
    ) {
        if (RoshdConfig.ONLINE_CHAT_ENDPOINT.isBlank()) {
            val reply = text(
                "سرور هوش مصنوعی آنلاین هنوز به پروژه وصل نشده است. در حال حاضر از دکمه‌های Google، ذره‌بین و گردو برای جست‌وجو استفاده کن.",
                "The online AI backend is not configured yet. Use Google, Zarebin, or Gerdoo for search for now.",
                "لم يتم إعداد خادم الذكاء الاصطناعي بعد. استخدم Google أو ذره‌بین أو گردو للبحث حالياً."
            )
            currentChat.add(ChatMessage(false, reply))
            store.saveChat(true, currentChat)
            addMessageBubble(target, currentChat.last())
            scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
            return
        }

        val waitText = text(
            "در حال دریافت پاسخ...",
            "Waiting for a reply...",
            "جارٍ انتظار الرد..."
        )

        val wait = TextView(this).apply {
            text = waitText
            setTextColor(p.muted)
            textSize = 13f
        }

        target.addView(wait)

        Thread {
            var reply = ""
            var error = ""

            try {
                val connection =
                    URL(RoshdConfig.ONLINE_CHAT_ENDPOINT)
                        .openConnection() as HttpURLConnection

                connection.requestMethod = "POST"
                connection.connectTimeout = 12_000
                connection.readTimeout = 75_000
                connection.doOutput = true

                connection.setRequestProperty(
                    "Content-Type",
                    "application/json; charset=utf-8"
                )

                if (store.authToken().isNotBlank()) {
                    connection.setRequestProperty(
                        "Authorization",
                        "Bearer ${store.authToken()}"
                    )
                }

                val context = buildOnlineContext()

                val languageCode = when (store.language()) {
                    1 -> "ar"
                    2 -> "en"
                    else -> "fa"
                }

                val payload = JSONObject()
                    .put("task", "chat")
                    .put("message", message)
                    .put("language", languageCode)
                    .put("context", context)

                connection.outputStream.use {
                    it.write(payload.toString().toByteArray(Charsets.UTF_8))
                }

                val code = connection.responseCode

                val stream = if (code in 200..299) {
                    connection.inputStream
                } else {
                    connection.errorStream
                }

                val body = stream
                    ?.bufferedReader()
                    ?.use { it.readText() } ?: "{}"

                if (code in 200..299) {
                    reply = JSONObject(body).optString("reply")
                } else {
                    error = "HTTP $code"
                }

                connection.disconnect()

            } catch (e: Exception) {
                error = e.localizedMessage ?: "Network error"
            }

            runOnUiThread {
                target.removeView(wait)

                if (reply.isBlank()) {
                    reply = text(
                        "پاسخ دریافت نشد؛ اتصال یا تنظیمات سرور را بررسی کن. $error",
                        "No reply received. Check the connection or backend settings. $error",
                        "لم يصل رد؛ تحقق من الاتصال وإعدادات الخادم. $error"
                    )
                }

                currentChat.add(ChatMessage(false, reply))
                store.saveChat(true, currentChat)
                addMessageBubble(target, currentChat.last())
                scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
            }
        }.start()
    }

    private fun buildOnlineContext(): JSONObject {
        val c = JSONObject()

        if (store.getBoolean("online_app_data_sharing", false)) {
            c.put("study_minutes_today", store.minutes(selectedDay))
                .put("daily_plan", store.tasks(selectedDay).joinToString(" | "))
                .put("completed_tasks", store.checks(selectedDay).count { it })
                .put("daily_points", store.dailyPoints(selectedDay))
                .put("rest_day", store.isRestDay(selectedDay))
                .put("sleep_time", store.sleep(selectedDay))
                .put("wake_time", store.wake(selectedDay))
                .put("mood_index", store.mood(selectedDay))
                .put("total_points", store.totalPoints())
                .put("tests_taken", store.getNumber("tests_taken", 0))
                .put("last_test_percent", store.getNumber("last_test_percent", 0))
                .put("best_test_score", store.getNumber("best_test_score", 0))
                .put("last_test_questions", store.getNumber("last_test_questions", 0))
                .put("uploaded_notes_count", store.notes().size)
                .put(
                    "uploaded_note_titles",
                    store.notes().joinToString(" | ") { it.title }
                )
                .put("goal", store.getText("main_goal"))

            val history = org.json.JSONArray()
            val dateFormat = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US)

            val date = try {
                dateFormat.parse(selectedDay) ?: java.util.Date()
            } catch (_: Exception) {
                java.util.Date()
            }

            val calendar = java.util.Calendar.getInstance().apply {
                time = date
            }

            for (offset in 6 downTo 0) {
                val dayCalendar =
                    (calendar.clone() as java.util.Calendar).apply {
                        add(java.util.Calendar.DAY_OF_YEAR, -offset)
                    }

                val key = dateFormat.format(dayCalendar.time)

                history.put(
                    JSONObject()
                        .put("date", key)
                        .put("study_minutes", store.minutes(key))
                        .put("daily_points", store.dailyPoints(key))
                        .put("completed_tasks", store.checks(key).count { it })
                        .put("planned_tasks", store.tasks(key).size)
                        .put("rest_day", store.isRestDay(key))
                )
            }

            c.put("last_7_days", history)
        }

        if (store.getBoolean("online_notes_sharing", false)) {
            val noteArray = org.json.JSONArray()

            store.notes().take(3).forEach { note ->
                noteArray.put(
                    JSONObject()
                        .put("title", note.title)
                        .put("excerpt", store.readNote(note).take(2500))
                )
            }

            c.put("uploaded_note_excerpts", noteArray)
        }

        if (store.getBoolean("online_health_sharing", false)) {
            c.put("health_pulse", store.health(selectedDay, "pulse"))
                .put("health_pressure", store.health(selectedDay, "pressure"))
                .put("health_stress", store.health(selectedDay, "stress"))
                .put("health_glucose", store.health(selectedDay, "glucose"))
                .put("health_weight", store.health(selectedDay, "weight"))
        }

        return c
    }

    private fun buildGrowth() {
        val firstCardIndex = page.childCount

        val restSwitch = Switch(this).apply {
            text = text(
                "امروز در حال استراحتم",
                "Today is a rest day",
                "اليوم يوم راحة"
            )
            isChecked = store.isRestDay(selectedDay)
            setTextColor(p.text)
        }

        val taskEdit = editField(
            text(
                "مثلاً: فصل اول علوم را بخوانم",
                "e.g. Read science chapter 1",
                "مثلاً: دراسة الفصل الأول"
            ),
            store.tasks(selectedDay).joinToString("\n"),
            multiline = true
        )

        val checksBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(6), dp(4), 0)
        }

        fun updateChecks() {
            val old = mutableMapOf<Int, Boolean>()

            for (i in 0 until checksBox.childCount) {
                val cb = checksBox.getChildAt(i) as? CheckBox ?: continue
                old[i] = cb.isChecked
            }

            checksBox.removeAllViews()

            val lines = taskEdit.text.toString()
                .lines()
                .map { it.trim() }
                .filter { it.isNotBlank() }

            lines.forEachIndexed { index, line ->
                val cb = CheckBox(this).apply {
                    text = line
                    textSize = 13f
                    setTextColor(p.text)
                    isChecked =
                        old[index] ?: store.checks(selectedDay).getOrNull(index) ?: false
                }

                checksBox.addView(cb)
            }
        }

        taskEdit.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(
                s: CharSequence?,
                start: Int,
                count: Int,
                after: Int
            ) {}

            override fun onTextChanged(
                s: CharSequence?,
                start: Int,
                before: Int,
                count: Int
            ) {
                updateChecks()
            }

            override fun afterTextChanged(s: Editable?) {}
        })

        updateChecks()

        val minutes = editField(
            text("مدت مطالعه به دقیقه", "Study time in minutes", "مدة الدراسة بالدقائق"),
            store.minutes(selectedDay).takeIf { it > 0 }?.toString() ?: "",
            InputType.TYPE_CLASS_NUMBER
        )

        val sleep = editField(
            text("ساعت خوابیدن", "Bedtime", "وقت النوم"),
            store.sleep(selectedDay)
        )

        val wake = editField(
            text("ساعت بیدارشدن", "Wake-up time", "وقت الاستيقاظ"),
            store.wake(selectedDay)
        )

        val note = editField(
            text("یادداشت فقط برای خودت...", "A note just for you...", "ملاحظة خاصة بك..."),
            store.note(selectedDay),
            multiline = true
        )

        val moods = listOf("😫", "🙁", "😐", "🙂", "😄")
        var selectedMood = store.mood(selectedDay)

        val moodRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        fun refreshMood() {
            for (i in 0 until moodRow.childCount) {
                moodRow.getChildAt(i).background =
                    if (i == selectedMood) {
                        rounded(p.accent, 16, p.primary)
                    } else {
                        rounded(p.surface, 16, p.border)
                    }
            }
        }

        addCard(text("تاریخ و وضعیت روز", "Date and day status", "التاريخ وحالة اليوم")) { body ->
            body.addView(actionButton(
                CalendarUtils.display(selectedDay, store.language()),
                { showCalendarDialog() }
            ))

            addGap(body, 8)
            body.addView(restSwitch)
        }

        addCard(text("برنامهٔ امروز", "Today's plan", "خطة اليوم")) { body ->
            body.addView(label(
                text(
                    "هر خط یک فعالیت جداست؛ کنار هر خط تیک بزن.",
                    "Each line is a separate task; tick it when done.",
                    "كل سطر مهمة مستقلة؛ ضع علامة عند إنجازها."
                ),
                12f, false, p.muted
            ))

            body.addView(taskEdit)
            body.addView(checksBox)
        }

        addCard(text("مقدار مطالعه", "Study time", "مدة الدراسة")) { body ->
            body.addView(minutes)
        }

        addCard(text("خواب و بیداری", "Sleep and wake-up", "النوم والاستيقاظ")) { body ->
            val sleepWake = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }

            sleepWake.addView(
                sleep,
                LinearLayout.LayoutParams(0, dp(52), 1f).apply {
                    marginEnd = dp(6)
                }
            )

            sleepWake.addView(
                wake,
                LinearLayout.LayoutParams(0, dp(52), 1f).apply {
                    marginStart = dp(6)
                }
            )

            body.addView(sleepWake)
        }

        moods.forEachIndexed { index, emoji ->
            val item = TextView(this).apply {
                text = emoji
                textSize = 26f
                gravity = Gravity.CENTER
                setOnClickListener {
                    selectedMood = index
                    refreshMood()
                }
            }

            moodRow.addView(
                item,
                LinearLayout.LayoutParams(0, dp(54), 1f).apply {
                    marginEnd = dp(3)
                    marginStart = dp(3)
                }
            )
        }

        val moodCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(13), dp(8), dp(13), dp(8))
            background = rounded(p.surface, 22, p.border)
            elevation = dp(2).toFloat()
            addView(moodRow)
        }

        page.addView(
            moodCard,
            LinearLayout.LayoutParams(
                -1,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(14)
            }
        )

        refreshMood()

        addCard(text("یادداشت خصوصی", "Private note", "ملاحظة خاصة")) { body ->
            body.addView(note)

            body.addView(label(
                text(
                    "یادداشت خصوصی روی امتیاز درسی اثر ندارد.",
                    "Private notes do not affect study points.",
                    "الملاحظات الخاصة لا تؤثر في نقاط الدراسة."
                ),
                11f, false, p.muted
            ))
        }

        addCard(text(
            "ذخیره اطلاعات روز",
            "Save daily information",
            "حفظ بيانات اليوم"
        )) { body ->
            body.addView(actionButton(
                text("ذخیره", "Save", "حفظ"),
                {
                    val lines = taskEdit.text.toString()
                        .lines()
                        .map { it.trim() }
                        .filter { it.isNotBlank() }

                    val checked = (0 until checksBox.childCount).map {
                        (checksBox.getChildAt(it) as CheckBox).isChecked
                    }

                    val weight = store.health(selectedDay, "weight")
                    val health = store.healthScore(selectedDay)

                    val score = store.saveDaily(
                        selectedDay,
                        minutes.text.toString().toIntOrNull() ?: 0,
                        lines,
                        checked,
                        sleep.text.toString(),
                        wake.text.toString(),
                        restSwitch.isChecked,
                        selectedMood,
                        note.text.toString(),
                        weight,
                        health
                    )

                    syncLeaderboardInBackground()

                    toast(
                        if (restSwitch.isChecked) {
                            text(
                                "روز استراحت ذخیره شد؛ امتیاز منفی نداری.",
                                "Rest day saved; no points were deducted.",
                                "تم حفظ يوم الراحة؛ لا توجد نقاط سلبية."
                            )
                        } else {
                            text(
                                "اطلاعات ذخیره شد؛ امتیاز امروز: $score",
                                "Saved; today's points: $score",
                                "تم الحفظ؛ نقاط اليوم: $score"
                            )
                        }
                    )

                    renderTab(1)
                },
                true
            ))
        }

        addCard(text("نتیجهٔ امروز", "Today's result", "نتيجة اليوم")) { body ->
            val tasks = store.tasks(selectedDay)
            val completed = store.checks(selectedDay).count { it }
            val healthScore = store.healthScore(selectedDay)

            val completedNames = tasks
                .zip(store.checks(selectedDay))
                .filter { it.second }
                .map { it.first }

            val lines = listOf(
                text(
                    "تعداد فعالیت‌های انجام‌شده: $completed",
                    "Completed activities: $completed",
                    "عدد المهام المكتملة: $completed"
                ),
                text(
                    "مطالعه: ${store.minutes(selectedDay)} دقیقه",
                    "Study: ${store.minutes(selectedDay)} minutes",
                    "الدراسة: ${store.minutes(selectedDay)} دقيقة"
                ),
                text(
                    "وزن: ${store.health(selectedDay, "weight").ifBlank { "—" }}",
                    "Weight: ${store.health(selectedDay, "weight").ifBlank { "—" }}",
                    "الوزن: ${store.health(selectedDay, "weight").ifBlank { "—" }}"
                ),
                text(
                    "درصد تکمیل ثبت سلامتی: ${if (healthScore == 0) "—" else "$healthScore٪"}",
                    "Health tracking completion: ${if (healthScore == 0) "—" else "$healthScore%"}",
                    "اكتمال تسجيل الصحة: ${if (healthScore == 0) "—" else "$healthScore٪"}"
                ),
                text(
                    "امتیاز درسی امروز: ${store.dailyPoints(selectedDay)}",
                    "Study points today: ${store.dailyPoints(selectedDay)}",
                    "نقاط الدراسة اليوم: ${store.dailyPoints(selectedDay)}"
                )
            )

            lines.forEach {
                body.addView(label(it, 13f))
                addGap(body, 5)
            }

            if (completedNames.isNotEmpty()) {
                body.addView(label(
                    text("کارهای انجام‌شده", "Completed work", "المهام المنجزة"),
                    12f, true, p.primary
                ))

                completedNames.forEach {
                    body.addView(label("✓ $it", 12f))
                    addGap(body, 3)
                }
            }
        }

        applyCardOrder(
            "growth",
            listOf("date", "plan", "study", "sleep", "mood", "note", "save", "summary"),
            firstCardIndex
        )
    }

    private fun showCalendarDialog() {
        val lang = store.language()

        val parts = selectedDay.split("-")
            .mapNotNull { it.toIntOrNull() }

        val current =
            if (parts.size == 3) {
                CalendarUtils.fromGregorian(parts[0], parts[1], parts[2], lang)
            } else {
                CalendarUtils.currentParts(lang)
            }

        val months = when (lang) {
            1 -> listOf(
                "محرم", "صفر", "ربيع الأول", "ربيع الثاني",
                "جمادى الأولى", "جمادى الآخرة", "رجب", "شعبان",
                "رمضان", "شوال", "ذو القعدة", "ذو الحجة"
            )

            2 -> listOf(
                "Jan", "Feb", "Mar", "Apr", "May", "Jun",
                "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
            )

            else -> listOf(
                "فروردین", "اردیبهشت", "خرداد", "تیر",
                "مرداد", "شهریور", "مهر", "آبان",
                "آذر", "دی", "بهمن", "اسفند"
            )
        }

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }

        fun spinner(items: List<String>, selected: Int): Spinner {
            val s = Spinner(this)
            s.adapter = ArrayAdapter(
                this,
                android.R.layout.simple_spinner_dropdown_item,
                items
            )
            s.setSelection(selected.coerceIn(0, items.size - 1))
            return s
        }

        val now = CalendarUtils.currentParts(lang)
        val years = (now.year - 12..now.year + 2).map { it.toString() }

        val yearSpinner = spinner(
            years,
            (current.year - (now.year - 12)).coerceIn(0, years.lastIndex)
        )

        val monthSpinner = spinner(months, current.month - 1)
        val daySpinner = spinner((1..31).map { it.toString() }, current.day - 1)

        box.addView(daySpinner, LinearLayout.LayoutParams(0, dp(54), 1f))
        box.addView(monthSpinner, LinearLayout.LayoutParams(0, dp(54), 1.5f))
        box.addView(yearSpinner, LinearLayout.LayoutParams(0, dp(54), 1f))

        AlertDialog.Builder(this)
            .setTitle(text("انتخاب تاریخ", "Choose date", "اختر التاريخ"))
            .setView(box)
            .setNegativeButton(text("لغو", "Cancel", "إلغاء"), null)
            .setPositiveButton(text("تأیید", "Select", "تأكيد")) { _, _ ->
                val y = yearSpinner.selectedItem.toString().toInt()
                val m = monthSpinner.selectedItemPosition + 1
                val d = daySpinner.selectedItem.toString().toInt()

                val maxDay = when (lang) {
                    2 -> java.util.GregorianCalendar(y, m - 1, 1)
                        .getActualMaximum(java.util.Calendar.DAY_OF_MONTH)

                    1 -> if (m % 2 == 1) 30 else 29

                    else -> when {
                        m <= 6 -> 31
                        m <= 11 -> 30
                        else -> 29
                    }
                }

                val g = CalendarUtils.toGregorian(
                    y, m, d.coerceAtMost(maxDay), lang
                )

                selectedDay = String.format(
                    Locale.US,
                    "%04d-%02d-%02d",
                    g.year,
                    g.month,
                    g.day
                )

                renderTab(1)
            }
            .show()
    }    private fun openNotePicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(
                Intent.EXTRA_MIME_TYPES,
                arrayOf(
                    "application/pdf",
                    "text/plain",
                    "text/markdown",
                    "image/jpeg",
                    "image/png",
                    "image/webp"
                )
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        try {
            startActivityForResult(intent, REQ_NOTE)
        } catch (_: Exception) {
            toast(text(
                "انتخاب‌گر فایل در دسترس نیست.",
                "File picker unavailable.",
                "منتقي الملفات غير متاح."
            ))
        }
    }

    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if (resultCode != RESULT_OK) return

        when (requestCode) {
            REQ_NOTE -> {
                val uri = data?.data ?: return
                importNote(uri)
            }

            REQ_MEASUREMENT -> {
                val resultData = data ?: return
                val metric = resultData.getStringExtra("metric") ?: return
                val value = resultData.getStringExtra("value") ?: return

                store.saveHealth(selectedDay, metric, value)

                store.saveDaily(
                    selectedDay,
                    store.minutes(selectedDay),
                    store.tasks(selectedDay),
                    store.checks(selectedDay),
                    store.sleep(selectedDay),
                    store.wake(selectedDay),
                    store.isRestDay(selectedDay),
                    store.mood(selectedDay),
                    store.note(selectedDay),
                    store.health(selectedDay, "weight"),
                    store.healthScore(selectedDay)
                )

                renderTab(3)
            }
        }
    }

    private fun importNote(uri: Uri) {
        Thread {
            var content = ""
            var fileName = "study-note"

            try {
                contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        fileName = cursor.getString(0) ?: fileName
                    }
                }

                val lower = fileName.lowercase(Locale.ROOT)
                val mime = (contentResolver.getType(uri) ?: "").lowercase(Locale.ROOT)

                if (lower.endsWith(".pdf") || mime == "application/pdf") {
                    PDFBoxResourceLoader.init(applicationContext)

                    contentResolver.openInputStream(uri)?.use { stream ->
                        val document = PDDocument.load(stream)

                        try {
                            content = PDFTextStripper()
                                .getText(document)
                                .take(250_000)
                        } finally {
                            document.close()
                        }
                    }

                } else if (
                    mime.startsWith("image/") ||
                    lower.endsWith(".png") ||
                    lower.endsWith(".jpg") ||
                    lower.endsWith(".jpeg") ||
                    lower.endsWith(".webp")
                ) {
                    // Image notes are handled by the optional server-side OCR endpoint.
                    content = ""
                } else {
                    contentResolver.openInputStream(uri)?.use {
                        content = it.bufferedReader(Charsets.UTF_8)
                            .readText()
                            .take(250_000)
                    }
                }

            } catch (e: Exception) {
                runOnUiThread {
                    toast(text(
                        "خواندن فایل ممکن نشد: ${e.localizedMessage}",
                        "Could not read file: ${e.localizedMessage}",
                        "تعذرت قراءة الملف: ${e.localizedMessage}"
                    ))
                }
                return@Thread
            }

            if (
                content.isBlank() &&
                RoshdConfig.OCR_ENDPOINT.isNotBlank() &&
                store.authToken().isNotBlank()
            ) {
                try {
                    val bytes = contentResolver.openInputStream(uri)
                        ?.use { it.readBytes() } ?: ByteArray(0)

                    if (bytes.isNotEmpty() && bytes.size <= 20 * 1024 * 1024) {
                        val mime = contentResolver.getType(uri)
                            ?: if (fileName.lowercase(Locale.ROOT).endsWith(".pdf")) {
                                "application/pdf"
                            } else {
                                "image/jpeg"
                            }

                        val lang = when (store.language()) {
                            1 -> "ar"
                            2 -> "en"
                            else -> "fa"
                        }

                        content = RoshdBackend.uploadMultipart(
                            "/v1/ocr",
                            mapOf("language" to lang),
                            "file",
                            fileName,
                            mime,
                            bytes,
                            store.authToken()
                        ).optString("text")
                    }

                } catch (_: Exception) {
                    content = ""
                }
            }

            if (content.isBlank()) {
                runOnUiThread {
                    toast(text(
                        "متنی استخراج نشد. برای PDF اسکن‌شده، سرور OCR باید تنظیم باشد و حساب فعال داشته باشی.",
                        "No text was extracted. Scanned PDFs require the OCR server and an active account.",
                        "لم يتم استخراج نص. تتطلب ملفات PDF الممسوحة خادم OCR وحساباً نشطاً."
                    ))
                }
                return@Thread
            }

            val note = store.addStudyNote(
                fileName.substringBeforeLast('.'),
                content,
                fileName
            )

            runOnUiThread {
                toast(text(
                    "جزوه ذخیره شد.",
                    "Notes saved.",
                    "تم حفظ المذكرة."
                ))
                renderTab(4)
                showNoteKeyPoints(note)
            }
        }.start()
    }

    private fun showNoteKeyPoints(note: StudyNote) {
        val raw = store.readNote(note)
        val localPoints = advisor.makeKeyPoints(raw)

        if (RoshdConfig.ONLINE_CHAT_ENDPOINT.isBlank()) {
            showKeyPointsDialog(note, localPoints, usedOffline = true)
            return
        }

        val loading = android.app.ProgressDialog(this).apply {
            setMessage(text(
                "هوش آنلاین در حال بررسی جزوه است...",
                "Online AI is reviewing your notes...",
                "الذكاء الاصطناعي عبر الإنترنت يراجع المذكرة..."
            ))
            setCancelable(false)
            show()
        }

        Thread {
            val response = requestBackend(
                "key_points",
                text(
                    "نکات کلیدی جزوه را دقیق، کوتاه و به زبان انتخاب‌شده استخراج کن.",
                    "Extract concise, accurate key points from these notes in the selected language.",
                    "استخرج النقاط الرئيسية بدقة واختصار بلغة التطبيق المحددة."
                ),
                JSONObject()
                    .put("note_title", note.title)
                    .put("notes_text", raw.take(100_000))
            )

            val onlinePoints = response?.optString("reply").orEmpty().trim()

            runOnUiThread {
                loading.dismiss()

                showKeyPointsDialog(
                    note,
                    onlinePoints.ifBlank { localPoints },
                    usedOffline = onlinePoints.isBlank()
                )
            }
        }.start()
    }

    private fun showKeyPointsDialog(
        note: StudyNote,
        points: String,
        usedOffline: Boolean
    ) {
        val content = ScrollView(this)

        content.addView(TextView(this).apply {
            text = points
            textSize = 15f
            setTextColor(p.text)
            setPadding(dp(16), dp(14), dp(16), dp(14))
        })

        val title = if (usedOffline) {
            "${note.title} • ${text("خلاصه آفلاین", "Offline summary", "ملخص دون اتصال")}"
        } else {
            "${note.title} • ${text("خلاصه آنلاین", "Online summary", "ملخص عبر الإنترنت")}"
        }

        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(content)
            .setPositiveButton(text("بازگشت", "Back", "رجوع"), null)
            .show()
    }

    private fun chooseNoteForQuiz() {
        val notes = store.notes()

        if (notes.isEmpty()) {
            toast(text(
                "ابتدا باید جزوه بارگذاری کنی.",
                "Upload notes before creating a test.",
                "يجب تحميل مذكرة أولاً."
            ))
            return
        }

        AlertDialog.Builder(this)
            .setTitle(text("جزوه را انتخاب کن", "Choose a note", "اختر مذكرة"))
            .setItems(notes.map { it.title }.toTypedArray()) { _, which ->
                configureQuiz(notes[which])
            }
            .show()
    }

    private fun configureQuiz(note: StudyNote) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(4))
        }

        val count = editField(
            text("تعداد سؤال", "Number of questions", "عدد الأسئلة"),
            "10",
            InputType.TYPE_CLASS_NUMBER
        )

        val type = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                listOf(
                    text("تستی", "Multiple choice", "اختيار من متعدد"),
                    text("تشریحی", "Written", "مقالي"),
                    text("تستی و تشریحی", "Mixed", "مختلط")
                )
            )
        }

        val difficulty = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                listOf(
                    text("آسان", "Easy", "سهل"),
                    text("معمولی", "Normal", "عادي"),
                    text("سخت", "Hard", "صعب"),
                    text("بسیار سخت", "Very hard", "صعب جداً")
                )
            )
        }

        box.addView(label(
            text("تعداد سؤال‌ها", "Question count", "عدد الأسئلة"),
            13f, true
        ))
        box.addView(count)

        box.addView(label(
            text("نوع آزمون", "Question type", "نوع الاختبار"),
            13f, true
        ))
        box.addView(type)

        box.addView(label(
            text("سختی آزمون", "Difficulty", "مستوى الصعوبة"),
            13f, true
        ))
        box.addView(difficulty)

        AlertDialog.Builder(this)
            .setTitle(note.title)
            .setView(box)
            .setNegativeButton(text("لغو", "Cancel", "إلغاء"), null)
            .setPositiveButton(text("ساخت آزمون", "Create test", "إنشاء الاختبار")) { _, _ ->
                val number = (count.text.toString().toIntOrNull() ?: 10)
                    .coerceIn(1, 50)

                generateQuizWithFallback(
                    note,
                    number,
                    type.selectedItemPosition,
                    difficulty.selectedItemPosition
                )
            }
            .show()
    }

    private fun generateQuizWithFallback(
        note: StudyNote,
        count: Int,
        type: Int,
        difficulty: Int
    ) {
        val raw = store.readNote(note)

        val offlineQuestions = {
            generateQuestions(raw, count, type, difficulty)
        }

        if (RoshdConfig.ONLINE_CHAT_ENDPOINT.isBlank()) {
            val questions = offlineQuestions()

            if (questions.isEmpty()) {
                toast(text(
                    "از این فایل سؤال قابل استخراج نیست.",
                    "Could not generate questions from this file.",
                    "تعذر إنشاء أسئلة من هذا الملف."
                ))
            } else {
                toast(text(
                    "سرور آنلاین تنظیم نشده؛ آزمون از جزوه به‌صورت آفلاین ساخته شد.",
                    "Online server is not configured; the test was created offline from your notes.",
                    "الخادم غير مُعد؛ تم إنشاء الاختبار دون اتصال من المذكرة."
                ))
                renderQuiz(note, questions)
            }

            return
        }

        val loading = android.app.ProgressDialog(this).apply {
            setMessage(text(
                "در حال طراحی آزمون از جزوه...",
                "Creating a test from your notes...",
                "جارٍ إنشاء اختبار من المذكرة..."
            ))
            setCancelable(false)
            show()
        }

        Thread {
            val typeName = when (type) {
                0 -> "multiple_choice"
                1 -> "written"
                else -> "mixed"
            }

            val difficultyName = listOf(
                "easy", "normal", "hard", "very_hard"
            ).getOrElse(difficulty) { "normal" }

            val result = requestBackend(
                "generate_quiz",
                text(
                    "از متن جزوه آزمونی با تعداد، نوع و سختی درخواستی بساز. فقط از همین جزوه سؤال طرح کن.",
                    "Create a test using only this note, with the requested count, type and difficulty.",
                    "أنشئ اختباراً من هذه المذكرة فقط، بالعدد والنوع ومستوى الصعوبة المطلوب."
                ),
                JSONObject()
                    .put("note_title", note.title)
                    .put("notes_text", raw.take(100_000))
                    .put("question_count", count)
                    .put("question_type", typeName)
                    .put("difficulty", difficultyName)
            )

            val onlineQuestions = parseOnlineQuestions(result, type).take(count)
            val usedOnline = onlineQuestions.isNotEmpty()
            val questions = if (usedOnline) onlineQuestions else offlineQuestions()

            runOnUiThread {
                loading.dismiss()

                if (questions.isEmpty()) {
                    toast(text(
                        "از این فایل سؤال قابل استخراج نیست.",
                        "Could not generate questions from this file.",
                        "تعذر إنشاء أسئلة من هذا الملف."
                    ))
                } else {
                    if (!usedOnline) {
                        toast(text(
                            "پاسخ آنلاین در دسترس نبود؛ آزمون آفلاین ساخته شد.",
                            "Online generation was unavailable; the test was created offline.",
                            "تعذر إنشاء الاختبار عبر الإنترنت؛ تم إنشاؤه دون اتصال."
                        ))
                    }

                    renderQuiz(note, questions)
                }
            }
        }.start()
    }

    private fun parseOnlineQuestions(
        response: JSONObject?,
        requestedType: Int
    ): List<QuizQuestion> {
        val array = response?.optJSONArray("questions") ?: return emptyList()
        val out = mutableListOf<QuizQuestion>()

        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val prompt = item.optString("prompt").trim()

            if (prompt.isBlank()) continue

            val kind = item.optString("type", "mcq")
                .lowercase(Locale.ROOT)

            val isMc = kind == "mcq" || kind == "multiple_choice"

            if (requestedType == 0 && !isMc) continue
            if (requestedType == 1 && isMc) continue

            if (isMc) {
                val optionsJson = item.optJSONArray("options") ?: continue
                if (optionsJson.length() < 2) continue

                val options = (0 until optionsJson.length())
                    .map { optionsJson.optString(it) }
                    .filter { it.isNotBlank() }

                val correct = item.optInt("correctIndex", -1)

                if (options.size < 2 || correct !in options.indices) {
                    continue
                }

                out.add(
                    QuizQuestion(prompt, options, correct, true)
                )
            } else {
                out.add(
                    QuizQuestion(prompt, emptyList(), -1, false)
                )
            }
        }

        return out
    }

    private fun requestBackend(
        task: String,
        message: String,
        context: JSONObject
    ): JSONObject? {
        if (RoshdConfig.ONLINE_CHAT_ENDPOINT.isBlank()) return null

        return try {
            val connection =
                URL(RoshdConfig.ONLINE_CHAT_ENDPOINT)
                    .openConnection() as HttpURLConnection

            try {
                connection.requestMethod = "POST"
                connection.connectTimeout = 12_000
                connection.readTimeout = 45_000
                connection.doOutput = true

                connection.setRequestProperty(
                    "Content-Type",
                    "application/json; charset=utf-8"
                )

                if (store.authToken().isNotBlank()) {
                    connection.setRequestProperty(
                        "Authorization",
                        "Bearer ${store.authToken()}"
                    )
                }

                val languageCode = when (store.language()) {
                    1 -> "ar"
                    2 -> "en"
                    else -> "fa"
                }

                val payload = JSONObject()
                    .put("task", task)
                    .put("message", message)
                    .put("language", languageCode)
                    .put("context", context)

                connection.outputStream.use {
                    it.write(payload.toString().toByteArray(Charsets.UTF_8))
                }

                val code = connection.responseCode

                val stream = if (code in 200..299) {
                    connection.inputStream
                } else {
                    connection.errorStream
                }

                val responseText = stream
                    ?.bufferedReader()
                    ?.use { it.readText() } ?: "{}"

                if (code in 200..299) {
                    JSONObject(responseText)
                } else {
                    null
                }

            } finally {
                connection.disconnect()
            }

        } catch (_: Exception) {
            null
        }
    }

    private fun generateQuestions(
        raw: String,
        count: Int,
        type: Int,
        difficulty: Int
    ): List<QuizQuestion> {
        val sentences = raw
            .replace('\n', ' ')
            .split(Regex("(?<=[.!؟?])\\s+|\\s{2,}"))
            .map { it.trim().replace(Regex("\\s+"), " ") }
            .filter {
                it.length >= when (difficulty) {
                    0 -> 25
                    1 -> 40
                    2 -> 55
                    else -> 70
                } && it.length <= 280
            }
            .distinct()

        if (sentences.isEmpty()) return emptyList()

        val selected = sentences.shuffled().take(count)

        val allWords = sentences
            .flatMap { it.split(Regex("\\s+")) }
            .map { it.trim('،', ',', '.', ':', ';', '؟', '?', '!', '(', ')') }
            .filter { it.length >= 4 && it.any { ch -> ch.isLetter() } }
            .distinct()

        return selected.mapIndexed { index, sentence ->
            val isMc = when (type) {
                0 -> true
                1 -> false
                else -> index % 2 == 0
            }

            if (isMc) {
                val target = sentence
                    .split(Regex("\\s+"))
                    .map { it.trim('،', ',', '.', ':', ';', '؟', '?') }
                    .filter { it.length >= 4 }
                    .maxByOrNull { it.length }
                    ?: sentence.take(8)

                val options = (
                    listOf(target) +
                        allWords.filter { it != target }.shuffled().take(3)
                    ).shuffled()

                QuizQuestion(
                    sentence.replaceFirst(target, "________") + "؟",
                    options,
                    options.indexOf(target),
                    true
                )
            } else {
                QuizQuestion(
                    text(
                        "بر اساس جزوه، این مفهوم را توضیح بده: ",
                        "Explain this idea from your notes: ",
                        "اشرح هذه الفكرة وفقاً للمذكرة: "
                    ) + sentence,
                    emptyList(),
                    -1,
                    false
                )
            }
        }
    }    private fun renderQuiz(
        note: StudyNote,
        questions: List<QuizQuestion>
    ) {
        quizInProgress = true
        page.removeAllViews()

        page.addView(actionButton(
            text("← بازگشت به آزمون‌ها", "← Back to tests", "→ العودة إلى الاختبارات"),
            {
                quizInProgress = false
                renderTab(4)
            }
        ))

        addGap(page, 10)
        page.addView(label(note.title, 19f, true, p.primary))

        val groups = mutableListOf<RadioGroup>()
        val writtenAnswers = mutableListOf<EditText>()

        questions.forEachIndexed { i, question ->
            addCard("${i + 1}. ${question.prompt}") { body ->
                if (question.multipleChoice) {
                    val group = RadioGroup(this).apply {
                        orientation = RadioGroup.VERTICAL
                    }

                    question.options.forEach { option ->
                        group.addView(RadioButton(this).apply {
                            text = option
                            textSize = 14f
                            setTextColor(p.text)
                            id = View.generateViewId()
                        })
                    }

                    groups.add(group)
                    body.addView(group)

                } else {
                    val answer = editField(
                        text("پاسخت را بنویس...", "Write your answer...", "اكتب إجابتك..."),
                        multiline = true
                    )

                    writtenAnswers.add(answer)
                    body.addView(answer)
                }
            }
        }

        addCard(text("ثبت پاسخ‌ها", "Submit answers", "إرسال الإجابات")) { body ->
            body.addView(actionButton(
                text(
                    "پایان آزمون و مشاهده نتیجه",
                    "Finish and view result",
                    "إنهاء الاختبار وعرض النتيجة"
                ),
                {
                    var correct = 0
                    var totalMc = 0
                    var groupIndex = 0

                    val writtenPrompts =
                        questions.filterNot { it.multipleChoice }

                    val writtenValues =
                        writtenAnswers.map { it.text.toString().trim() }

                    questions.forEach { q ->
                        if (q.multipleChoice) {
                            totalMc++

                            val checked =
                                groups[groupIndex].checkedRadioButtonId

                            if (checked != -1) {
                                val selected =
                                    groups[groupIndex]
                                        .findViewById<RadioButton>(checked)

                                if (
                                    groups[groupIndex]
                                        .indexOfChild(selected) == q.correct
                                ) {
                                    correct++
                                }
                            }

                            groupIndex++
                        }
                    }

                    val percent =
                        if (totalMc == 0) 0
                        else (correct * 100 / totalMc)

                    store.saveTestResult(
                        note.id,
                        percent,
                        questions.size
                    )

                    val baseResult = text(
                        "پاسخ درست: $correct از $totalMc\nدرصد تستی: $percent٪",
                        "Correct: $correct of $totalMc\nMCQ score: $percent%",
                        "الإجابات الصحيحة: $correct من $totalMc\nالنتيجة: $percent٪"
                    )

                    val nonBlankAnswers = writtenValues.mapIndexedNotNull {
                        index, value ->
                        if (value.isBlank()) null else index to value
                    }

                    if (
                        nonBlankAnswers.isNotEmpty() &&
                        RoshdConfig.ONLINE_CHAT_ENDPOINT.isNotBlank() &&
                        store.authToken().isNotBlank() &&
                        store.accountActive()
                    ) {
                        val loading = AlertDialog.Builder(this)
                            .setMessage(text(
                                "در حال بررسی پاسخ‌های تشریحی...",
                                "Checking written answers...",
                                "جارٍ مراجعة الإجابات المقالية..."
                            ))
                            .setCancelable(false)
                            .create()

                        loading.show()

                        Thread {
                            val feedback = StringBuilder()

                            for ((answerIndex, answer) in nonBlankAnswers) {
                                val prompt =
                                    writtenPrompts.getOrNull(answerIndex)?.prompt
                                        ?: continue

                                val response = requestBackend(
                                    "grade_written",
                                    prompt,
                                    JSONObject()
                                        .put(
                                            "note_text",
                                            store.readNote(note).take(50000)
                                        )
                                        .put("student_answer", answer)
                                )

                                val review =
                                    response?.optString("reply").orEmpty().trim()

                                if (review.isNotBlank()) {
                                    feedback.append("\n\n• ").append(review)
                                }
                            }

                            runOnUiThread {
                                loading.dismiss()

                                val writtenText =
                                    if (feedback.isNotBlank()) {
                                        feedback.toString()
                                    } else {
                                        text(
                                            "\n\nپاسخ‌های تشریحی از سرور نمره قابل اتکا نگرفتند؛ آن‌ها را با جزوه مرور کن.",
                                            "\n\nThe server did not return reliable written-answer feedback; review them against your notes.",
                                            "\n\nلم يقدم الخادم تقييماً موثوقاً للإجابات المقالية؛ راجعها مع المذكرة."
                                        )
                                    }

                                showQuizResult(baseResult + writtenText)
                            }
                        }.start()

                    } else {
                        val writtenText =
                            if (writtenAnswers.isNotEmpty()) {
                                text(
                                    "\n\nبرای تصحیح خودکار تشریحی، حساب فعال و سرور هوش آنلاین لازم است. پاسخ‌ها را با جزوه مرور کن.",
                                    "\n\nAutomatic written grading requires an active account and the online AI server. Review your answers against the notes.",
                                    "\n\nيتطلب التصحيح التلقائي للإجابات المقالية حساباً نشطاً وخادم الذكاء الاصطناعي. راجع إجاباتك مع المذكرة."
                                )
                            } else {
                                ""
                            }

                        showQuizResult(baseResult + writtenText)
                    }
                },
                true
            ))
        }
    }

    private fun showQuizResult(message: String) {
        AlertDialog.Builder(this)
            .setTitle(text("نتیجه آزمون", "Test result", "نتيجة الاختبار"))
            .setMessage(message)
            .setPositiveButton(text("پایان", "Done", "تم")) { _, _ ->
                quizInProgress = false
                renderTab(4)
            }
            .show()
    }

    private fun analyzeHealthTogether() {
        val offline = buildString {
            append(advisor.review(selectedDay))
            append("\n\n")

            listOf(
                "pulse",
                "pressure",
                "stress",
                "glucose",
                "weight"
            ).forEach { metric ->
                val name = when (metric) {
                    "pulse" -> text("نبض", "Pulse", "النبض")
                    "pressure" -> text("فشار خون", "Blood pressure", "ضغط الدم")
                    "stress" -> text("استرس", "Stress", "التوتر")
                    "glucose" -> text("قند خون", "Blood glucose", "سكر الدم")
                    else -> text("وزن", "Weight", "الوزن")
                }

                append(name)
                    .append(": ")
                    .append(store.health(selectedDay, metric).ifBlank { "—" })
                    .append("\n")
            }
        }

        val sharingAllowed =
            store.getBoolean("online_health_sharing", false)

        if (
            RoshdConfig.ONLINE_CHAT_ENDPOINT.isBlank() ||
            !store.accountActive() ||
            !sharingAllowed
        ) {
            val reason = when {
                RoshdConfig.ONLINE_CHAT_ENDPOINT.isBlank() ->
                    text(
                        "سرور آنلاین هنوز تنظیم نشده است.",
                        "Online server is not configured yet.",
                        "لم يتم إعداد الخادم عبر الإنترنت بعد."
                    )

                !store.accountActive() ->
                    text(
                        "برای بخش آنلاین به حساب فعال نیاز است.",
                        "An active account is required for online review.",
                        "يلزم حساب نشط للمراجعة عبر الإنترنت."
                    )

                else ->
                    text(
                        "ارسال داده‌های سلامتی به هوش آنلاین در تنظیمات مجاز نشده است.",
                        "Health-data sharing with online AI is not enabled in Settings.",
                        "لم يتم السماح بمشاركة بيانات الصحة مع الذكاء الاصطناعي عبر الإنترنت في الإعدادات."
                    )
            }

            AlertDialog.Builder(this)
                .setTitle(text("مرور سلامتی", "Health review", "مراجعة الصحة"))
                .setMessage(offline + "\n\n" + reason)
                .setPositiveButton(
                    text("رفتن به تنظیمات", "Open settings", "فتح الإعدادات")
                ) { _, _ ->
                    selectedTab = 5
                    renderTab(5)
                }
                .setNegativeButton(text("بستن", "Close", "إغلاق"), null)
                .show()

            return
        }

        val loading = AlertDialog.Builder(this)
            .setMessage(text(
                "دو دستیار در حال بررسی اطلاعات هستند...",
                "Both assistants are reviewing the entries...",
                "المساعدان يراجعان البيانات..."
            ))
            .setCancelable(false)
            .create()

        loading.show()

        val context = buildOnlineContext()
            .put("health_pulse", store.health(selectedDay, "pulse"))
            .put("health_pressure", store.health(selectedDay, "pressure"))
            .put("health_stress", store.health(selectedDay, "stress"))
            .put("health_glucose", store.health(selectedDay, "glucose"))
            .put("health_weight", store.health(selectedDay, "weight"))

        val prompt = text(
            "با توجه به این داده‌های ثبت‌شده، یک مرور عمومی، غیرتشخیصی و محتاطانه بنویس. تشخیص یا نسخه نده.",
            "Provide a cautious, general, non-diagnostic review of these entries. Do not diagnose or prescribe.",
            "قدم مراجعة عامة وحذرة وغير تشخيصية لهذه البيانات. لا تقدم تشخيصاً أو وصفة علاجية."
        )

        Thread {
            val response = requestBackend(
                "health_review",
                prompt,
                context
            )?.optString("reply").orEmpty().trim()

            runOnUiThread {
                loading.dismiss()

                val online = response.ifBlank {
                    text(
                        "پاسخ آنلاین دریافت نشد؛ فعلاً فقط مرور آفلاین در دسترس است.",
                        "No online response was received; only the offline review is available.",
                        "لم يصل رد عبر الإنترنت؛ المراجعة المحلية فقط متاحة حالياً."
                    )
                }

                AlertDialog.Builder(this)
                    .setTitle(text(
                        "نتیجهٔ مشترک دو دستیار",
                        "Combined assistant review",
                        "نتيجة مراجعة المساعدين"
                    ))
                    .setMessage(text(
                        "مرور آفلاین\n$offline\n\nمرور آنلاین\n$online\n\nاین اطلاعات تشخیص پزشکی نیست.",
                        "Offline review\n$offline\n\nOnline review\n$online\n\nThis is not a medical diagnosis.",
                        "المراجعة دون اتصال\n$offline\n\nالمراجعة عبر الإنترنت\n$online\n\nهذه المعلومات ليست تشخيصاً طبياً."
                    ))
                    .setPositiveButton(text("بستن", "Close", "إغلاق"), null)
                    .show()
            }
        }.start()
    }

    private fun requestOnlineHealthAnalysis() {
        if (RoshdConfig.ONLINE_CHAT_ENDPOINT.isBlank()) {
            toast(text(
                "سرور امن هوش آنلاین هنوز تنظیم نشده است.",
                "The secure online AI backend is not configured yet.",
                "لم يتم إعداد خادم الذكاء الاصطناعي الآمن بعد."
            ))
            return
        }

        if (!store.getBoolean("online_health_sharing", false)) {
            AlertDialog.Builder(this)
                .setTitle(text("اجازه دسترسی", "Permission", "الإذن"))
                .setMessage(text(
                    "برای ارسال داده‌های سلامتی به سرور، ابتدا اجازه آن را در تنظیمات فعال کن.",
                    "Enable health-data sharing in Settings before sending these entries to the server.",
                    "فعّل مشاركة بيانات الصحة من الإعدادات قبل إرسالها إلى الخادم."
                ))
                .setPositiveButton(
                    text("رفتن به تنظیمات", "Open settings", "فتح الإعدادات")
                ) { _, _ ->
                    selectedTab = 5
                    renderTab(5)
                }
                .setNegativeButton(text("لغو", "Cancel", "إلغاء"), null)
                .show()

            return
        }

        val message = text(
            "با توجه به داده‌های سلامتی ثبت‌شده، یک مرور عمومی و غیرتشخیصی ارائه کن. اگر داده ناکافی است، صریح بگو.",
            "Review the recorded health entries and provide general, non-diagnostic guidance. State clearly if data is insufficient.",
            "راجع بيانات الصحة المسجلة وقدم إرشادات عامة غير تشخيصية، واذكر بوضوح إذا كانت البيانات غير كافية."
        )

        val context = buildOnlineContext()
            .put("health_pulse", store.health(selectedDay, "pulse"))
            .put("health_pressure", store.health(selectedDay, "pressure"))
            .put("health_stress", store.health(selectedDay, "stress"))
            .put("health_glucose", store.health(selectedDay, "glucose"))
            .put("health_weight", store.health(selectedDay, "weight"))

        Thread {
            var reply = ""
            var error = ""

            try {
                val connection =
                    URL(RoshdConfig.ONLINE_CHAT_ENDPOINT)
                        .openConnection() as HttpURLConnection

                connection.requestMethod = "POST"
                connection.connectTimeout = 12_000
                connection.readTimeout = 25_000
                connection.doOutput = true

                connection.setRequestProperty(
                    "Content-Type",
                    "application/json; charset=utf-8"
                )

                if (store.authToken().isNotBlank()) {
                    connection.setRequestProperty(
                        "Authorization",
                        "Bearer ${store.authToken()}"
                    )
                }

                val languageCode = when (store.language()) {
                    1 -> "ar"
                    2 -> "en"
                    else -> "fa"
                }

                val payload = JSONObject()
                    .put("task", "health_review")
                    .put("message", message)
                    .put("language", languageCode)
                    .put("context", context)

                connection.outputStream.use {
                    it.write(payload.toString().toByteArray(Charsets.UTF_8))
                }

                val code = connection.responseCode
                val stream = if (code in 200..299) {
                    connection.inputStream
                } else {
                    connection.errorStream
                }

                val response = stream
                    ?.bufferedReader()
                    ?.use { it.readText() } ?: "{}"

                if (code in 200..299) {
                    reply = JSONObject(response).optString("reply")
                } else {
                    error = "HTTP $code"
                }

                connection.disconnect()

            } catch (e: Exception) {
                error = e.localizedMessage ?: "Network error"
            }

            runOnUiThread {
                val result = if (reply.isBlank()) {
                    text(
                        "پاسخی دریافت نشد: $error",
                        "No response received: $error",
                        "لم يصل رد: $error"
                    )
                } else {
                    reply
                }

                AlertDialog.Builder(this)
                    .setTitle(text(
                        "مرور آنلاین سلامت",
                        "Online health review",
                        "مراجعة الصحة عبر الإنترنت"
                    ))
                    .setMessage(result)
                    .setPositiveButton(text("بستن", "Close", "إغلاق"), null)
                    .show()
            }
        }.start()
    }    private fun applyCardOrder(
        screen: String,
        defaults: List<String>,
        startIndex: Int
    ) {
        if (page.childCount - startIndex != defaults.size) return

        val views = defaults
            .mapIndexed { index, key ->
                key to page.getChildAt(startIndex + index)
            }
            .toMap()

        val ordered = store.cardOrder(screen, defaults)

        val groups = store.cardGroups(screen)
            .map { it.filter { key -> key in defaults } }
            .filter { it.size >= 2 }

        page.removeViews(startIndex, defaults.size)

        val handled = mutableSetOf<String>()

        ordered.forEach { key ->
            if (key in handled) return@forEach

            val group = groups.firstOrNull { key in it }

            if (group == null) {
                views[key]?.let {
                    page.addView(
                        it,
                        LinearLayout.LayoutParams(
                            -1,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply {
                            bottomMargin = dp(14)
                        }
                    )
                }

                handled.add(key)

            } else {
                val groupContainer = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(6), dp(6), dp(6), dp(2))
                    background = rounded(p.surface, 22, p.border)
                    elevation = dp(2).toFloat()
                }

                val members = ordered.filter { it in group }

                members.forEachIndexed { index, member ->
                    val child = views[member] ?: return@forEachIndexed

                    groupContainer.addView(
                        child,
                        LinearLayout.LayoutParams(
                            -1,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply {
                            bottomMargin = dp(4)
                        }
                    )

                    if (index < members.lastIndex) {
                        groupContainer.addView(
                            View(this).apply {
                                setBackgroundColor(p.border)
                            },
                            LinearLayout.LayoutParams(-1, dp(1)).apply {
                                topMargin = dp(2)
                                bottomMargin = dp(2)
                            }
                        )
                    }

                    handled.add(member)
                }

                page.addView(
                    groupContainer,
                    LinearLayout.LayoutParams(
                        -1,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply {
                        bottomMargin = dp(14)
                    }
                )
            }
        }
    }

    private fun editCardLayout() {
        val (screen, defaults, titles) = when (selectedTab) {
            1 -> Triple(
                "growth",
                listOf(
                    "date", "plan", "study", "sleep",
                    "mood", "note", "save", "summary"
                ),
                listOf(
                    text("تاریخ و وضعیت روز", "Date and day status", "التاريخ وحالة اليوم"),
                    text("برنامه امروز", "Today's plan", "خطة اليوم"),
                    text("مقدار مطالعه", "Study time", "مدة الدراسة"),
                    text("خواب و بیداری", "Sleep and wake-up", "النوم والاستيقاظ"),
                    text("شکلک‌های حال", "Mood emojis", "رموز المزاج"),
                    text("یادداشت خصوصی", "Private note", "ملاحظة خاصة"),
                    text("ذخیره اطلاعات روز", "Save daily information", "حفظ بيانات اليوم"),
                    text("نتیجه امروز", "Today's result", "نتيجة اليوم")
                )
            )

            2 -> Triple(
                "progress",
                listOf("points", "chart", "advice", "leaderboard"),
                listOf(
                    text("امتیاز فعلی", "Current points", "النقاط الحالية"),
                    text("نمودار رشد", "Growth chart", "مخطط النمو"),
                    text("توصیه آفلاین", "Offline advice", "نصيحة دون اتصال"),
                    text("رتبه‌بندی و نشان روزانه", "Leaderboard and daily medals", "التصنيف والميداليات اليومية")
                )
            )

            else -> Triple(
                "health",
                listOf(
                    "pulse", "pressure", "stress",
                    "glucose", "weight", "chart", "guide"
                ),
                listOf(
                    text("نبض", "Pulse", "النبض"),
                    text("فشار خون", "Blood pressure", "ضغط الدم"),
                    text("استرس", "Stress", "التوتر"),
                    text("قند خون", "Blood glucose", "سكر الدم"),
                    text("وزن", "Weight", "الوزن"),
                    text("نمودار سلامتی", "Health chart", "مخطط الصحة"),
                    text("راهنمای سلامتی", "Health guidance", "إرشادات الصحة")
                )
            )
        }

        val order = store.cardOrder(screen, defaults).toMutableList()
        val selected = mutableSetOf<String>()

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }

        val rows = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        var dialog: AlertDialog? = null

        fun drawRows() {
            rows.removeAllViews()

            order.forEachIndexed { index, key ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(5), 0, dp(5))
                }

                val check = CheckBox(this).apply {
                    isChecked = key in selected

                    setOnCheckedChangeListener { _, checked ->
                        if (checked) selected.add(key)
                        else selected.remove(key)
                    }
                }

                row.addView(
                    check,
                    LinearLayout.LayoutParams(dp(42), dp(44))
                )

                row.addView(
                    label(titles[defaults.indexOf(key)], 13f, true),
                    LinearLayout.LayoutParams(0, dp(44), 1f)
                )

                row.addView(
                    actionButton("↑", {
                        if (index > 0) {
                            val item = order.removeAt(index)
                            order.add(index - 1, item)
                            drawRows()
                        }
                    }),
                    LinearLayout.LayoutParams(dp(42), dp(40)).apply {
                        marginEnd = dp(3)
                    }
                )

                row.addView(
                    actionButton("↓", {
                        if (index < order.lastIndex) {
                            val item = order.removeAt(index)
                            order.add(index + 1, item)
                            drawRows()
                        }
                    }),
                    LinearLayout.LayoutParams(dp(42), dp(40))
                )

                rows.addView(row)
            }
        }

        drawRows()

        box.addView(label(
            text(
                "کارت‌ها را با فلش جابه‌جا کن. برای چسباندن، حداقل دو کارت را انتخاب کن؛ برای جداکردن، یک کارت از گروه را انتخاب کن.",
                "Use arrows to reorder cards. Select at least two cards to group them, or one grouped card to ungroup it.",
                "استخدم الأسهم لترتيب البطاقات. اختر بطاقتين على الأقل لدمجهما أو بطاقة واحدة لفصلها."
            ),
            12f, false, p.muted
        ))

        box.addView(rows)

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        actions.addView(
            actionButton(
                text("چسباندن انتخابی‌ها", "Group selected", "دمج المحدد"),
                {
                    if (selected.size < 2) {
                        toast(text(
                            "حداقل دو کارت انتخاب کن.",
                            "Select at least two cards.",
                            "اختر بطاقتين على الأقل."
                        ))
                    } else {
                        store.groupCards(screen, order.filter { it in selected })
                        store.saveCardOrder(screen, order)
                        dialog?.dismiss()
                        renderTab(selectedTab)
                    }
                },
                true
            ),
            LinearLayout.LayoutParams(0, -2, 1f).apply {
                marginEnd = dp(4)
            }
        )

        actions.addView(
            actionButton(
                text("جداکردن", "Ungroup", "فصل"),
                {
                    if (selected.size != 1) {
                        toast(text(
                            "برای جداکردن فقط یک کارت از گروه را انتخاب کن.",
                            "Select one card from a group to ungroup it.",
                            "اختر بطاقة واحدة من المجموعة لفصلها."
                        ))
                    } else {
                        store.ungroupCard(screen, selected.first())
                        dialog?.dismiss()
                        renderTab(selectedTab)
                    }
                }
            ),
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        box.addView(actions)

        dialog = AlertDialog.Builder(this)
            .setTitle(text(
                "ویرایش چیدمان کارت‌ها",
                "Edit card layout",
                "تعديل ترتيب البطاقات"
            ))
            .setView(box)
            .setNegativeButton(text("لغو", "Cancel", "إلغاء"), null)
            .setPositiveButton(text("ذخیره ترتیب", "Save order", "حفظ الترتيب")) { _, _ ->
                store.saveCardOrder(screen, order)
                renderTab(selectedTab)
            }
            .create()

        dialog?.show()
    }

    private fun buildSettings() {
        addCard(text(
            "ظاهر و رنگ برنامه",
            "Appearance and colors",
            "المظهر وألوان التطبيق"
        )) { body ->
            palettes.forEachIndexed { index, palette ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(5), dp(6), dp(5), dp(6))

                    background = rounded(
                        if (store.theme() == index) p.accent else p.surface,
                        15,
                        if (store.theme() == index) p.primary else p.border
                    )

                    setOnClickListener {
                        store.saveNumber("theme", index)
                        buildShell()
                        renderTab(5)
                    }
                }

                val swatch = View(this).apply {
                    background = rounded(palette.primary, 12)
                }

                row.addView(swatch, LinearLayout.LayoutParams(dp(38), dp(38)))

                val texts = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(10), 0, dp(10), 0)
                }

                texts.addView(label(palette.name, 14f, true))
                texts.addView(label(palette.description, 11f, false, p.muted))

                row.addView(texts, LinearLayout.LayoutParams(0, -2, 1f))

                row.addView(label(
                    if (store.theme() == index) "✓" else "○",
                    19f,
                    true,
                    p.primary
                ))

                body.addView(row)
                addGap(body, 5)
            }
        }

        addCard(text("زبان برنامه", "App language", "لغة التطبيق")) { body ->
            val languages = listOf("فارسی", "العربية", "English")

            val spinner = Spinner(this).apply {
                adapter = ArrayAdapter(
                    this@MainActivity,
                    android.R.layout.simple_spinner_dropdown_item,
                    languages
                )
                setSelection(store.language())
            }

            body.addView(spinner)

            body.addView(actionButton(
                text("ذخیره زبان", "Save language", "حفظ اللغة"),
                {
                    store.saveNumber("language", spinner.selectedItemPosition)
                    buildShell()
                    renderTab(5)
                },
                true
            ))
        }

        addCard(text(
            "سرعت خوانش صوتی",
            "Voice reading speed",
            "سرعة القراءة الصوتية"
        )) { body ->
            val speed = SeekBar(this).apply {
                max = 150
                progress = store.getNumber("voice_speed", 50)
            }

            body.addView(speed)

            body.addView(label(
                text(
                    "این تنظیم برای فعال‌سازی صدای دستیار در نسخه بعد نگه داشته می‌شود.",
                    "This setting is retained for voice features in a future version.",
                    "يُحتفظ بهذا الإعداد لميزة الصوت في إصدار لاحق."
                ),
                11f, false, p.muted
            ))

            body.addView(actionButton(
                text("ذخیره سرعت", "Save speed", "حفظ السرعة"),
                {
                    store.saveNumber("voice_speed", speed.progress)
                    toast(text("ذخیره شد.", "Saved.", "تم الحفظ."))
                }
            ))
        }

        addCard(text(
            "یادآوری و حریم خصوصی",
            "Reminders and privacy",
            "التذكيرات والخصوصية"
        )) { body ->
            val notifications = Switch(this).apply {
                text = text("یادآوری روزانه", "Daily reminders", "تذكير يومي")
                setTextColor(p.text)
                isChecked = store.getBoolean("notifications_enabled", true)
            }

            val health = Switch(this).apply {
                text = text("نمایش بخش سلامتی", "Show health section", "إظهار قسم الصحة")
                setTextColor(p.text)
                isChecked = store.getBoolean("health_enabled", true)
            }

            val shareAppData = Switch(this).apply {
                text = text(
                    "اجازه دسترسی هوش آنلاین به اطلاعات رشد و آزمون‌ها",
                    "Allow online AI to access growth and test records",
                    "السماح للذكاء الاصطناعي بالوصول إلى بيانات النمو والاختبارات"
                )
                setTextColor(p.text)
                isChecked = store.getBoolean("online_app_data_sharing", false)
            }

            val shareHealth = Switch(this).apply {
                text = text(
                    "اجازه ارسال اطلاعات سلامتی به هوش آنلاین",
                    "Allow health data to be sent to online AI",
                    "السماح بإرسال بيانات الصحة إلى الذكاء الاصطناعي عبر الإنترنت"
                )
                setTextColor(p.text)
                isChecked = store.getBoolean("online_health_sharing", false)
            }

            val shareNotes = Switch(this).apply {
                text = text(
                    "اجازه ارسال بخش‌هایی از جزوه‌ها به هوش آنلاین",
                    "Allow excerpts from uploaded notes to be sent to online AI",
                    "السماح بإرسال مقتطفات من المذكرات إلى الذكاء الاصطناعي عبر الإنترنت"
                )
                setTextColor(p.text)
                isChecked = store.getBoolean("online_notes_sharing", false)
            }

            val shareLeaderboard = Switch(this).apply {
                text = text(
                    "ارسال امتیاز درسی برای رتبه‌بندی پنج نفر برتر",
                    "Share study points for the top-five leaderboard",
                    "مشاركة نقاط الدراسة لتصنيف أفضل خمسة"
                )
                setTextColor(p.text)
                isChecked = store.getBoolean("leaderboard_enabled", false)
            }

            body.addView(notifications)
            body.addView(health)
            body.addView(shareAppData)
            body.addView(shareHealth)
            body.addView(shareNotes)
            body.addView(shareLeaderboard)

            body.addView(actionButton(
                text("ذخیره", "Save", "حفظ"),
                {
                    store.saveBoolean(
                        "notifications_enabled",
                        notifications.isChecked
                    )

                    store.saveBoolean(
                        "health_enabled",
                        health.isChecked
                    )
                    showHealthTab()

                    store.saveBoolean(
                        "online_app_data_sharing",
                        shareAppData.isChecked
                    )

                    store.saveBoolean(
                        "online_health_sharing",
                        shareHealth.isChecked
                    )

                    store.saveBoolean(
                        "online_notes_sharing",
                        shareNotes.isChecked
                    )

                    store.saveBoolean(
                        "leaderboard_enabled",
                        shareLeaderboard.isChecked
                    )

                    if (notifications.isChecked) {
                        ReminderReceiver.schedule(this)
                    }

                    if (shareLeaderboard.isChecked) {
                        syncLeaderboardInBackground()
                    }

                    toast(text(
                        "تنظیمات ذخیره شد.",
                        "Settings saved.",
                        "تم حفظ الإعدادات."
                    ))
                },
                true
            ))
        }

        addCard(text("هدف و سخت‌گیری", "Goal and strictness", "الهدف ومستوى الصرامة")) { body ->
            val goal = editField(
                text(
                    "هدف اصلی؛ مثلاً دندان‌پزشکی",
                    "Main goal, e.g. dentistry",
                    "الهدف الرئيسي، مثلاً طب الأسنان"
                ),
                store.getText("main_goal")
            )

            body.addView(goal)

            body.addView(label(
                text("میزان سخت‌گیری", "Strictness", "مستوى الصرامة"),
                13f, true
            ))

            val strict = SeekBar(this).apply {
                max = 100
                progress = store.getNumber("strictness", 50)
            }

            body.addView(strict)

            body.addView(actionButton(
                text(
                    "ذخیره هدف و سخت‌گیری",
                    "Save goal and strictness",
                    "حفظ الهدف والصرامة"
                ),
                {
                    store.saveText("main_goal", goal.text.toString())
                    store.saveNumber("strictness", strict.progress)
                    toast(text("ذخیره شد.", "Saved.", "تم الحفظ."))
                },
                true
            ))
        }

        addCard(text(
            "بازگشت چیدمان به حالت پیش‌فرض",
            "Reset layout to default",
            "إعادة التخطيط إلى الوضع الافتراضي"
        )) { body ->
            body.addView(label(
                text(
                    "تنظیمات ظاهری و عمومی به حالت اولیه برمی‌گردند؛ اطلاعات روزانه، جزوه‌ها و گفت‌وگوها پاک نمی‌شوند.",
                    "Appearance and general settings return to defaults; daily records, notes, and chats are kept.",
                    "تعود إعدادات المظهر والعامة إلى الوضع الافتراضي؛ وتبقى السجلات والمذكرات والمحادثات محفوظة."
                ),
                12f, false, p.muted
            ))

            body.addView(actionButton(
                text(
                    "تنظیم به حالت پیش‌فرض",
                    "Restore defaults",
                    "استعادة الافتراضي"
                ),
                {
                    store.saveNumber("theme", 0)
                    store.saveNumber("language", 0)
                    store.saveNumber("voice_speed", 50)
                    store.saveNumber("strictness", 50)
                    store.saveNumber("chart_type", 0)
                    store.saveNumber("chart_range", 7)
                    store.saveText("main_goal", "")

                    store.saveBoolean("notifications_enabled", true)
                    store.saveBoolean("health_enabled", true)
                    store.saveBoolean("online_app_data_sharing", false)
                    store.saveBoolean("online_health_sharing", false)
                    store.saveBoolean("online_notes_sharing", false)
                    store.saveBoolean("leaderboard_enabled", false)

                    store.resetCardOrders()

                    chartType = "bar"
                    chartRange = 7

                    ReminderReceiver.schedule(this)
                    buildShell()
                    renderTab(5)

                    toast(text(
                        "تنظیمات پیش‌فرض شد؛ اطلاعات شخصی پاک نشد.",
                        "Defaults restored; personal records were kept.",
                        "تمت استعادة الإعدادات؛ لم تُحذف بياناتك."
                    ))
                },
                true
            ))
        }

        addCard(text(
            "حساب کاربری و فعال‌سازی",
            "Account and activation",
            "الحساب والتفعيل"
        )) { body ->
            val accountMessage = if (store.authToken().isBlank()) {
                text(
                    "برای ساخت حساب یا ورود، این بخش را باز کن.",
                    "Open this section to register or sign in.",
                    "افتح هذا القسم للتسجيل أو الدخول."
                )
            } else if (store.accountActive()) {
                text(
                    "حساب فعال: ${store.userEmail()}",
                    "Active account: ${store.userEmail()}",
                    "حساب نشط: ${store.userEmail()}"
                )
            } else {
                text(
                    "حساب ثبت شده و در انتظار فعال‌سازی مدیر است.",
                    "Account registered; waiting for administrator activation.",
                    "الحساب مسجل وبانتظار تفعيل المدير."
                )
            }

            body.addView(label(accountMessage, 12f, false, p.muted))
            addGap(body, 8)

            body.addView(actionButton(
                text("باز کردن حساب کاربری", "Open account", "فتح الحساب"),
                {
                    startActivity(Intent(this, AccountActivity::class.java))
                },
                true
            ))
        }

        addCard(text(
            "پیشنهادات و انتقادات",
            "Feedback",
            "الاقتراحات والانتقادات"
        )) { body ->
            body.addView(label(
                text(
                    "گزارش باگ، نقد یا پیشنهاد را از این قسمت ارسال کن.",
                    "Submit a bug report, criticism, or suggestion here.",
                    "أرسل بلاغ خطأ أو نقداً أو اقتراحاً من هنا."
                ),
                12f, false, p.muted
            ))

            addGap(body, 8)

            body.addView(actionButton(
                text("ارسال پیشنهاد یا انتقاد", "Send feedback", "إرسال ملاحظة"),
                {
                    startActivity(Intent(this, AccountActivity::class.java))
                }
            ))
        }

        addCard(text("درباره نسخه ۲", "About version 2", "حول الإصدار ٢")) { body ->
            body.addView(label(
                text(
                    "نسخه ۲ امکانات محلی، آزمون از جزوه، ثبت سلامتی، گزارش رشد، حساب و اتصال اختیاری به سرور امن را فراهم می‌کند. دستیار آفلاین بر پایه قواعد و داده‌های ذخیره‌شده است و مدل زبانی کامل روی دستگاه نیست.",
                    "Version 2 provides local study tools, note-based tests, health tracking, progress reports, accounts, and optional secure-server integration. The offline helper uses local rules and saved data; it is not a full on-device language model.",
                    "يوفر الإصدار الثاني أدوات دراسة محلية واختبارات من المذكرات وتتبع الصحة وتقارير التقدم والحسابات والاتصال الاختياري بخادم آمن. يعتمد المساعد المحلي على قواعد وبيانات محفوظة وليس نموذجاً لغوياً كاملاً على الجهاز."
                ),
                12f, false, p.muted
            ))
        }
    }

    override fun onBackPressed() {
        when {
            chatOpen -> closeChat()
            quizInProgress -> {
                quizInProgress = false
                renderTab(4)
            }
            else -> super.onBackPressed()
        }
    }

    companion object {
        private var crashHandlerSet = false
        private const val REQ_NOTE = 701
        private const val REQ_MEASUREMENT = 702
        private const val REQ_NOTIFICATIONS = 703
    }
}
