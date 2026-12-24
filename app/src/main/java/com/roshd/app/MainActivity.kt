package com.roshd.app

import android.app.Activity
import android.app.DatePickerDialog
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import android.graphics.drawable.GradientDrawable
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {

    private lateinit var store: RoshdStore
    private lateinit var advisor: OfflineAdvisor

    private lateinit var page: LinearLayout

    private var selectedTab = 0
    private var selectedDay = todayKey()
    private var chartRange = 7
    private var onlineMode = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        store = RoshdStore(this)
        advisor = OfflineAdvisor(store)

        window.statusBarColor = Color.rgb(8, 43, 120)
        window.navigationBarColor = Color.rgb(7, 27, 70)

        buildShell()
        renderTab(0)
    }

    private fun todayKey(): String {
        return SimpleDateFormat(
            "yyyy-MM-dd",
            Locale.US
        ).format(Date())
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    private fun buildShell() {

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(244, 247, 252))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(12))
            setBackgroundColor(Color.rgb(8, 43, 120))
        }

        val icon = ImageView(this).apply {
            setImageResource(R.mipmap.ic_launcher)
            scaleType = ImageView.ScaleType.CENTER_CROP
        }

        header.addView(
            icon,
            LinearLayout.LayoutParams(dp(46), dp(46))
        )

        val titleArea = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }

        titleArea.addView(
            label("ROSHD", 21f, Color.WHITE, true)
        )

        titleArea.addView(
            label("رشد؛ هر روز یک قدم بهتر", 12f, Color.WHITE)
        )

        header.addView(titleArea)

        root.addView(
            header,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        val scroll = ScrollView(this).apply {
            isfillViewport = true
        }

        page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(18))
        }

        scroll.addView(page)

        root.addView(
            scroll,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        val navigation = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(7), dp(4), dp(7))
            setBackgroundColor(Color.WHITE)
        }

        val names = listOf(
            "مشاوره من",
            "رشد من",
            "آزمون‌های من",
            "تنظیمات"
        )

        for (i in names.indices) {

            val button = TextView(this).apply {
                text = names[i]
                gravity = Gravity.CENTER
                textSize = 11f
                setPadding(dp(3), dp(12), dp(3), dp(12))
                setTextColor(Color.rgb(20, 35, 61))
                setOnClickListener {
                    selectedTab = i
                    renderTab(i)
                    updateNavigation(navigation, names)
                }
            }

            navigation.addView(
                button,
                LinearLayout.LayoutParams(0, dp(52), 1f)
            )
        }

        root.addView(
            navigation,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        setContentView(root)

        updateNavigation(navigation, names)
    }

    private fun updateNavigation(
        navigation: LinearLayout,
        names: List<String>
    ) {

        for (i in 0 until navigation.childCount) {

            val item = navigation.getChildAt(i) as TextView

            if (i == selectedTab) {
                item.setTextColor(Color.rgb(7, 86, 201))
                item.setBackgroundColor(Color.rgb(234, 243, 255))
            } else {
                item.setTextColor(Color.rgb(100, 116, 139))
                item.setBackgroundColor(Color.TRANSPARENT)
            }
        }
    }

    private fun renderTab(index: Int) {

        page.removeAllViews()

        when (index) {
            0 -> buildConsultation()
            1 -> buildGrowth()
            2 -> buildTests()
            3 -> buildSettings()
        }
    }

    private fun label(
        value: String,
        size: Float = 15f,
        color: Int = Color.rgb(20, 35, 61),
        bold: Boolean = false
    ): TextView {

        return TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            gravity = Gravity.START
            if (bold) {
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
        }
    }

    private fun button(
        value: String,
        action: () -> Unit
    ): Button {

        return Button(this).apply {
            text = value
            textSize = 13f
            setOnClickListener { action() }
        }
    }

    private fun edit(
        hintText: String,
        value: String = "",
        inputType: Int = InputType.TYPE_CLASS_TEXT
    ): EditText {

        return EditText(this).apply {
            hint = hintText
            setText(value)
            textSize = 14f
            this.inputType = inputType
            setPadding(dp(12), dp(8), dp(12), dp(8))
            minHeight = dp(48)
        }
    }

    private fun card(
        title: String,
        content: LinearLayout
    ): LinearLayout {

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(15), dp(15), dp(15))

            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), Color.rgb(229, 236, 246))
            }

            elevation = dp(2).toFloat()
        }

        container.addView(
            label(title, 17f, Color.rgb(7, 68, 160), true)
        )

        val space = View(this)
        container.addView(
            space,
            LinearLayout.LayoutParams(1, dp(10))
        )

        container.addView(content)

        val params = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )

        params.bottomMargin = dp(13)

        page.addView(container, params)

        return container
    }

    private fun vertical(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
    }

    private fun addSpace(target: LinearLayout, height: Int = 10) {
        target.addView(
            View(this),
            LinearLayout.LayoutParams(1, dp(height))
        )
    }

    private fun toast(value: String) {
        Toast.makeText(this, value, Toast.LENGTH_LONG).show()
    }

    // ----------------------------------------------------
    // 1. مشاوره من
    // ----------------------------------------------------

    private fun buildConsultation() {

        val content = vertical()

        content.addView(
            label(
                "دو دستیار درسی تو",
                15f,
                Color.rgb(60, 75, 100)
            )
        )

        val modeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        modeRow.addView(
            button("هوش مصنوعی آفلاین") {
                onlineMode = false
                renderTab(0)
            },
            LinearLayout.LayoutParams(0, dp(55), 1f)
        )

        modeRow.addView(
            button("هوش مصنوعی آنلاین") {
                onlineMode = true
                renderTab(0)
            },
            LinearLayout.LayoutParams(0, dp(55), 1f)
        )

        content.addView(modeRow)

        addSpace(content)

        if (!onlineMode) {

            content.addView(
                label(
                    "هوش مصنوعی آفلاین",
                    18f,
                    Color.rgb(7, 86, 201),
                    true
                )
            )

            content.addView(
                label(
                    "پاسخ‌گویی با اطلاعات ذخیره‌شده و بدون اینترنت"
                )
            )

            val menuButton = button("⋮ گزینه‌های بیشتر") {

                val popup = PopupMenu(this, findViewById<View>(android.R.id.content))

                popup.menu.add("به‌روزرسانی اطلاعات")
                popup.menu.add("بازبینی دوباره اطلاعات امروز/هفته")

                popup.setOnMenuItemClickListener { item ->

                    when (item.title.toString()) {

                        "به‌روزرسانی اطلاعات" -> {
                            toast(
                                "برای دریافت بسته‌های تازه، سرور محتوای ROSHD باید راه‌اندازی شود."
                            )
                        }

                        "بازبینی دوباره اطلاعات امروز/هفته" -> {
                            showMessage(
                                advisor.review(selectedDay)
                            )
                        }
                    }

                    true
                }

                popup.show()
            }

            content.addView(menuButton)

            addSpace(content)

            val question = edit(
                "سؤالت رو اینجا بنویس...",
                inputType = InputType.TYPE_CLASS_TEXT or
                        InputType.TYPE_TEXT_FLAG_MULTI_LINE
            )

            content.addView(question)

            val answer = label(
                "پاسخ دستیار اینجا نمایش داده می‌شود.",
                14f,
                Color.rgb(50, 65, 85)
            )

            val send = button("ارسال سؤال") {

                answer.text = advisor.answer(
                    question.text.toString(),
                    selectedDay
                )
            }

            content.addView(send)
            addSpace(content)
            content.addView(answer)

        } else {

            content.addView(
                label(
                    "هوش مصنوعی آنلاین",
                    18f,
                    Color.rgb(7, 86, 201),
                    true
                )
            )

            content.addView(
                label(
                    "برای فعال شدن این بخش، اتصال امن به سرور و سرویس هوش مصنوعی باید ساخته شود."
                )
            )

            content.addView(
                button("وضعیت اتصال") {
                    toast("سرور آنلاین هنوز پیکربندی نشده است.")
                }
            )
        }

        card("دستیارهای ROSHD", content)
    }

    private fun showMessage(message: String) {

        android.app.AlertDialog.Builder(this)
            .setTitle("گزارش هوش مصنوعی آفلاین")
            .setMessage(message)
            .setPositiveButton("متوجه شدم", null)
            .show()
    }

    // ----------------------------------------------------
    // 2. رشد من
    // ----------------------------------------------------

    private fun buildGrowth() {

        val content = vertical()

        content.addView(
            label(
                "ثبت عملکرد روزانه",
                17f,
                Color.rgb(7, 86, 201),
                true
            )
        )

        content.addView(
            button("انتخاب تاریخ: $selectedDay") {

                val calendar = java.util.Calendar.getInstance()

                DatePickerDialog(
                    this,
                    { _, year, month, day ->

                        selectedDay = String.format(
                            Locale.US,
                            "%04d-%02d-%02d",
                            year,
                            month + 1,
                            day
                        )

                        renderTab(1)
                    },
                    calendar.get(java.util.Calendar.YEAR),
                    calendar.get(java.util.Calendar.MONTH),
                    calendar.get(java.util.Calendar.DAY_OF_MONTH)
                ).show()
            }
        )

        content.addView(
            label(
                "امتیاز فعلی: ${store.getPoints()}",
                18f,
                Color.rgb(7, 86, 201),
                true
            )
        )

        val restSwitch = Switch(this).apply {
            text = "امروز در حال استراحتم"
            isChecked = store.isRestDay(selectedDay)
        }

        content.addView(restSwitch)

        addSpace(content)

        val plan = edit(
            "برنامه امروزت را بنویس...",
            store.getPlan(selectedDay)
        )

        content.addView(
            label("برنامه مطالعه امروز", 14f, Color.DKGRAY, true)
        )
        content.addView(plan)

        val minutes = edit(
            "مدت مطالعه به دقیقه",
            store.getMinutes(selectedDay).toString(),
            InputType.TYPE_CLASS_NUMBER
        )

        content.addView(
            label("مقدار مطالعه", 14f, Color.DKGRAY, true)
        )
        content.addView(minutes)

        val sleep = edit(
            "مثلاً ۲۳:۰۰",
            store.getText("sleep_$selectedDay")
        )

        val wake = edit(
            "مثلاً ۰۷:۰۰",
            store.getText("wake_$selectedDay")
        )

        content.addView(label("ساعت خوابیدن"))
        content.addView(sleep)

        content.addView(label("ساعت بیدار شدن"))
        content.addView(wake)

        addSpace(content)

        val completed = CheckBox(this).apply {
            text = "فعالیت امروز را خواندم / انجام دادم"
            isChecked = store.isCompleted(selectedDay)
        }

        content.addView(completed)

        content.addView(
            label(
                "حس رضایت امروز",
                14f,
                Color.DKGRAY,
                true
            )
        )

        val moodGroup = RadioGroup(this).apply {
            orientation = RadioGroup.HORIZONTAL
        }

        val moods = listOf("😫", "🙁", "😐", "🙂", "😄")

        for (i in moods.indices) {

            val radio = RadioButton(this).apply {
                text = moods[i]
                id = 100 + i
                textSize = 21f
            }

            moodGroup.addView(
                radio,
                RadioGroup.LayoutParams(0, dp(50), 1f)
            )
        }

        moodGroup.check(100 + store.getMood(selectedDay).coerceIn(0, 4))

        content.addView(moodGroup)

        val note = edit(
            "یادداشت خصوصی امروز...",
            store.getNote(selectedDay),
            InputType.TYPE_CLASS_TEXT or
                    InputType.TYPE_TEXT_FLAG_MULTI_LINE
        )

        content.addView(
            label("یادداشت خصوصی", 14f, Color.DKGRAY, true)
        )

        content.addView(note)

        content.addView(
            button("ذخیره اطلاعات روز") {

                val minutesValue = minutes.text.toString()
                    .toIntOrNull() ?: 0

                val moodIndex = (
                    moodGroup.checkedRadioButtonId - 100
                ).coerceIn(0, 4)

                val pointsAdded = store.saveGrowth(
                    selectedDay,
                    minutesValue,
                    plan.text.toString(),
                    completed.isChecked,
                    restSwitch.isChecked,
                    moodIndex,
                    sleep.text.toString(),
                    wake.text.toString(),
                    note.text.toString()
                )

                val message = if (restSwitch.isChecked) {
                    "روز استراحت ذخیره شد؛ امتیاز منفی نداری."
                } else {
                    "اطلاعات ذخیره شد. امتیاز جدید: $pointsAdded"
                }

                toast(message)
                renderTab(1)
            }
        )

        card("اطلاعات امروز", content)

        // نمودارها

        val chartContent = vertical()

        val ranges = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        ranges.addView(
            button("روزانه") {
                chartRange = 1
                renderTab(1)
            },
            LinearLayout.LayoutParams(0, dp(48), 1f)
        )

        ranges.addView(
            button("هفتگی") {
                chartRange = 7
                renderTab(1)
            },
            LinearLayout.LayoutParams(0, dp(48), 1f)
        )

        ranges.addView(
            button("ماهانه") {
                chartRange = 30
                renderTab(1)
            },
            LinearLayout.LayoutParams(0, dp(48), 1f)
        )

        chartContent.addView(ranges)

        val values = store.getDailyHistory(
            chartRange,
            selectedDay
        )

        val labels = if (chartRange == 1) {
            listOf("روز")
        } else if (chartRange == 7) {
            listOf("۱", "۲", "۳", "۴", "۵", "۶", "۷")
        } else {
            (1..30).map { it.toString() }
        }

        chartContent.addView(
            BarChartView(this, values, labels),
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(210)
            )
        )

        chartContent.addView(
            label(
                "نمودار زمان مطالعه به دقیقه. اطلاعات از ثبت روزانه تو ساخته شده است."
            )
        )

        card("نمودار رشد من", chartContent)

        // بخش سلامتی

        if (store.getBoolean("health_enabled", true)) {

            buildHealthSection()
        }
    }

    // ----------------------------------------------------
    // سلامتی
    // ----------------------------------------------------

    private fun buildHealthSection() {

        val content = vertical()

        content.addView(
            label(
                "اطلاعات سلامتی",
                17f,
                Color.rgb(7, 86, 201),
                true
            )
        )

        content.addView(
            label(
                "این اطلاعات هیچ تأثیری بر امتیاز درسی ندارند."
            )
        )

        val pulse = edit(
            "نبض",
            store.getHealth(selectedDay, "pulse"),
            InputType.TYPE_CLASS_NUMBER
        )

        val pressure = edit(
            "فشار خون، مانند ۱۲۰/۸۰",
            store.getHealth(selectedDay, "pressure")
        )

        val glucose = edit(
            "قند خون",
            store.getHealth(selectedDay, "glucose")
        )

        val stress = edit(
            "میزان استرس",
            store.getHealth(selectedDay, "stress")
        )

        content.addView(pulse)
        content.addView(pressure)
        content.addView(glucose)
        content.addView(stress)

        content.addView(
            button("ذخیره اطلاعات سلامتی") {

                store.saveHealth(
                    selectedDay,
                    pulse.text.toString(),
                    pressure.text.toString(),
                    glucose.text.toString(),
                    stress.text.toString()
                )

                toast("اطلاعات سلامتی ذخیره شد.")
            }
        )

        content.addView(
            label(
                "این بخش جایگزین پزشک نیست. گوشی به‌تنهایی فشار خون یا قند خون را دقیق اندازه نمی‌گیرد؛ اطلاعات باید دستی یا از دستگاه سازگار وارد شوند.",
                12f,
                Color.rgb(100, 116, 139)
            )
        )

        card("سلامتی من", content)
    }

    // ----------------------------------------------------
    // 3. آزمون‌های من
    // ----------------------------------------------------

    private fun buildTests() {

        val content = vertical()

        content.addView(
            label(
                "آزمون نمونه علوم",
                18f,
                Color.rgb(7, 86, 201),
                true
            )
        )

        content.addView(
            label(
                "ابتدا این خلاصه را بخوان، سپس به سؤال‌ها پاسخ بده."
            )
        )

        content.addView(
            label(
                "خلاصه کلیدی:\n\n" +
                "۱. گیاهان در فتوسنتز از کربن‌دی‌اکسید استفاده می‌کنند.\n" +
                "۲. واحد اندازه‌گیری نیرو نیوتن است.\n" +
                "۳. هسته سلول در کنترل فعالیت‌های آن نقش دارد."
            )
        )

        addSpace(content)

        val questions = listOf(
            "گیاه در فتوسنتز کدام گاز را جذب می‌کند؟" to
                    listOf("اکسیژن", "کربن‌دی‌اکسید", "نیتروژن"),

            "واحد اندازه‌گیری نیرو چیست؟" to
                    listOf("وات", "نیوتن", "ژول"),

            "کدام بخش سلول فعالیت‌های آن را کنترل می‌کند؟" to
                    listOf("هسته", "غشای سلول", "سیتوپلاسم")
        )

        val correctAnswers = listOf(1, 1, 0)

        val groups = mutableListOf<RadioGroup>()

        for (questionIndex in questions.indices) {

            content.addView(
                label(
                    "${questionIndex + 1}. ${questions[questionIndex].first}",
                    14f,
                    Color.rgb(20, 35, 61),
                    true
                )
            )

            val group = RadioGroup(this).apply {
                orientation = RadioGroup.VERTICAL
            }

            for (option in questions[questionIndex].second) {

                val radio = RadioButton(this).apply {
                    text = option
                    id = View.generateViewId()
                    textSize = 14f
                }

                group.addView(radio)
            }

            groups.add(group)
            content.addView(group)

            addSpace(content)
        }

        val result = label(
            "",
            15f,
            Color.rgb(7, 86, 201),
            true
        )

        content.addView(
            button("ثبت پاسخ‌ها و مشاهده نتیجه") {

                var score = 0

                for (i in groups.indices) {

                    val checkedId = groups[i].checkedRadioButtonId

                    if (checkedId != -1) {

                        val selected = groups[i].findViewById<RadioButton>(
                            checkedId
                        )

                        val selectedIndex =
                            groups[i].indexOfChild(selected)

                        if (selectedIndex == correctAnswers[i]) {
                            score++
                        }
                    }
                }

                val percent = (score * 100) / questions.size

                result.text =
                    "نتیجه آزمون: $score از ${questions.size}\n" +
                    "درصد پاسخ صحیح: $percent٪\n\n" +
                    if (score == 3) {
                        "عالی بود! هر سه پاسخ درست بود."
                    } else {
                        "پاسخ‌های نادرست را دوباره مرور کن."
                    }

                val oldBest = store.getNumber("best_test_score", 0)

                if (percent > oldBest) {
                    store.saveNumber("best_test_score", percent)
                }
            }
        )

        content.addView(result)

        card("آزمون‌های من", content)

        val bank = vertical()

        bank.addView(
            label(
                "بانک سؤال فصل‌بندی‌شده و آزمون‌های تولیدشده از جزوه، در بخش‌های بعدی به این قسمت اضافه می‌شوند."
            )
        )

        card("بانک سؤالات", bank)
    }

    // ----------------------------------------------------
    // 4. تنظیمات
    // ----------------------------------------------------

    private fun buildSettings() {

        val content = vertical()

        content.addView(
            label(
                "تنظیمات برنامه",
                18f,
                Color.rgb(7, 86, 201),
                true
            )
        )

        content.addView(label("زبان برنامه"))

        val languages = listOf(
            "فارسی",
            "العربية",
            "English"
        )

        val languageSpinner = Spinner(this)

        languageSpinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            languages
        )

        languageSpinner.setSelection(
            store.getNumber("language", 0).coerceIn(0, 2)
        )

        languageSpinner.onItemSelectedListener =
            object : android.widget.AdapterView.OnItemSelectedListener {

                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}

                override fun onItemSelected(
                    parent: android.widget.AdapterView<*>?,
                    view: View?,
                    position: Int,
                    id: Long
                ) {
                    store.saveNumber("language", position)
                }
            }

        content.addView(languageSpinner)

        addSpace(content)

        content.addView(
            label("سرعت خوانش صوتی")
        )

        val voiceSpeed = SeekBar(this).apply {
            max = 150
            progress = store.getNumber("voice_speed", 50)
        }

        content.addView(voiceSpeed)

        content.addView(
            label("اعلان‌ها و یادآوری")
        )

        val notifications = Switch(this).apply {
            text = "فعال بودن اعلان‌ها"
            isChecked = store.getBoolean("notifications_enabled", true)
        }

        content.addView(notifications)

        val health = Switch(this).apply {
            text = "نمایش بخش سلامتی"
            isChecked = store.getBoolean("health_enabled", true)
        }

        content.addView(health)

        content.addView(
            label("میزان سخت‌گیری برنامه")
        )

        val strictness = SeekBar(this).apply {
            max = 100
            progress = store.getNumber("strictness", 50)
        }

        content.addView(strictness)

        val goal = edit(
            "هدف اصلی تو؛ مثلاً پزشکی یا دندان‌پزشکی",
            store.getText("main_goal")
        )

        content.addView(
            label("هدف اصلی")
        )

        content.addView(goal)

        content.addView(
            button("ذخیره تنظیمات") {

                store.saveNumber(
                    "language",
                    languageSpinner.selectedItemPosition
                )

                store.saveNumber(
                    "voice_speed",
                    voiceSpeed.progress
                )

                store.saveBoolean(
                    "notifications_enabled",
                    notifications.isChecked
                )

                store.saveBoolean(
                    "health_enabled",
                    health.isChecked
                )

                store.saveNumber(
                    "strictness",
                    strictness.progress
                )

                store.saveText(
                    "main_goal",
                    goal.text.toString()
                )

                toast("تنظیمات ذخیره شد.")
                renderTab(3)
            }
        )

        card("تنظیمات شخصی", content)

        val account = vertical()

        account.addView(
            label(
                "ثبت‌نام، ورود، فعال‌سازی حساب و پرداخت پس از راه‌اندازی سرور امن ROSHD فعال می‌شوند."
            )
        )

        card("حساب کاربری", account)

        val feedback = vertical()

        feedback.addView(
            label(
                "بخش پیشنهادهای عالی، نقدهای مهم و گزارش باگ‌ها در مرحله اتصال سرور و سیستم بررسی گزارش‌ها تکمیل می‌شود."
            )
        )

        card("پیشنهادات و انتقادات", feedback)
    }
}

// --------------------------------------------------------
// نمودار ستونی رشد
// --------------------------------------------------------

class BarChartView(
    context: android.content.Context,
    private val values: List<Int>,
    private val labels: List<String>
) : View(context) {

    private val density =
        resources.displayMetrics.density

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {

        super.onDraw(canvas)

        val width = width.toFloat()
        val height = height.toFloat()

        val left = 35f * density
        val right = width - 15f * density
        val top = 15f * density
        val bottom = height - 35f * density

        paint.color = Color.rgb(220, 228, 240)
        paint.strokeWidth = 1.5f * density

        canvas.drawLine(
            left,
            bottom,
            right,
            bottom,
            paint
        )

        if (values.isEmpty()) return

        val maxValue = maxOf(
            60,
            values.maxOrNull() ?: 60
        )

        val chartWidth = right - left
        val chartHeight = bottom - top

        val slotWidth = chartWidth / values.size

        for (i in values.indices) {

            val value = values[i].coerceAtLeast(0)

            val barHeight =
                chartHeight * value.toFloat() / maxValue.toFloat()

            val barWidth = slotWidth * 0.55f

            val x = left + slotWidth * i +
                    (slotWidth - barWidth) / 2f

            val y = bottom - barHeight

            paint.color = Color.rgb(22, 119, 242)

            canvas.drawRoundRect(
                RectF(
                    x,
                    y,
                    x + barWidth,
                    bottom
                ),
                8f * density,
                8f * density,
                paint
            )

            paint.color = Color.rgb(90, 105, 125)
            paint.textSize = 10f * density
            paint.textAlign = Paint.Align.CENTER

            val label = labels.getOrNull(i) ?: ""

            canvas.drawText(
                label,
                x + barWidth / 2f,
                height - 8f * density,
                paint
            )
        }
    }
}
