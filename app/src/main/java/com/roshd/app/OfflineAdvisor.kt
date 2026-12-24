package com.roshd.app

/** Rule-based offline helper. It is not a local large language model. */
class OfflineAdvisor(private val store: RoshdStore) {

    fun answer(question: String, day: String): String {
        val lang = store.language()
        val q = question.lowercase().trim()

        if (q.isBlank()) {
            return when (lang) {
                1 -> "اكتب سؤالك أولاً."
                2 -> "Please write a question first."
                else -> "اول سؤالت رو بنویس."
            }
        }

        val minutes = store.minutes(day)
        val tasks = store.tasks(day)
        val checks = store.checks(day)
        val done = checks.count { it }
        val points = store.totalPoints()
        val rest = store.isRestDay(day)

        val greeting = listOf(
            "سلام", "درود", "hello", "hi", "مرحبا", "أهلا"
        ).any { q.contains(it) }

        val study = listOf(
            "مطالعه", "درس", "study", "learning", "دراسة", "تعلم"
        ).any { q.contains(it) }

        val motivation = listOf(
            "انگیزه", "خسته", "motivat", "tired", "تحفيز", "متعب"
        ).any { q.contains(it) }

        val score = listOf(
            "امتیاز", "نمره", "point", "score", "درجة", "نقاط"
        ).any { q.contains(it) }

        val health = listOf(
            "سلامت", "نبض", "فشار", "قند", "وزن",
            "health", "pulse", "pressure", "glucose", "weight",
            "ضغط", "سكر", "صحة"
        ).any { q.contains(it) }

        val tests = listOf(
            "آزمون", "جزوه", "نمره آزمون",
            "test", "quiz", "notes", "اختبار", "مذكرة"
        ).any { q.contains(it) }

        return when {

            greeting -> when (lang) {
                1 -> "مرحباً! كيف يمكنني مساعدتك في خطتك الدراسية اليوم؟"
                2 -> "Hello! How can I help with your study plan today?"
                else -> "سلام! امروز برای پیشرفت درسی چه کمکی از دستم برمیاد؟"
            }

            study -> if (rest) {
                when (lang) {
                    1 -> "سجلت اليوم كيوم راحة. الراحة جزء من خطة متوازنة."
                    2 -> "You marked today as a rest day. Rest is part of a balanced plan."
                    else -> "امروز رو روز استراحت ثبت کردی؛ استراحت هم بخشی از برنامهٔ سالمه."
                }
            } else {
                when (lang) {
                    1 -> "وقت الدراسة المسجل: $minutes دقيقة. المهام المنجزة: $done من ${tasks.size}. اختر مهمة صغيرة وابدأ بها."
                    2 -> "Recorded study time: $minutes minutes. Completed tasks: $done of ${tasks.size}. Start with one small task."
                    else -> "زمان مطالعهٔ ثبت‌شده: $minutes دقیقه. کارهای انجام‌شده: $done از ${tasks.size}. یک کار کوتاه انتخاب کن و با تمرکز شروع کن."
                }
            }

            motivation -> when (lang) {
                1 -> "لا تحتاج إلى إنجاز كل شيء دفعة واحدة. خطوة صغيرة اليوم أفضل من الانتظار."
                2 -> "You do not need to do everything at once. One small step today is better than waiting."
                else -> "لازم نیست همه‌چیز رو یک‌باره انجام بدی؛ یک قدم کوچک امروز از منتظر موندن بهتره."
            }

            score -> when (lang) {
                1 -> "إجمالي نقاطك المسجلة هو $points. بيانات الصحة والملاحظات الخاصة لا تدخل في النقاط الدراسية."
                2 -> "Your recorded total is $points points. Health data and private notes do not affect study points."
                else -> "امتیاز کل ثبت‌شده‌ات $points است. اطلاعات سلامتی و یادداشت خصوصی روی امتیاز درسی اثر ندارند."
            }

            tests -> when (lang) {
                1 -> "عدد الاختبارات المنجزة: ${store.getNumber("tests_taken", 0)}. آخر نتيجة: ${store.getNumber("last_test_percent", 0)}٪. يمكنك إنشاء اختبار من مذكرة قمت بتحميلها فقط."

                2 -> "Tests completed: ${store.getNumber("tests_taken", 0)}. Last score: ${store.getNumber("last_test_percent", 0)}%. You can create a test only from notes you uploaded."

                else -> "آزمون‌های انجام‌شده: ${store.getNumber("tests_taken", 0)}. آخرین نتیجه: ${store.getNumber("last_test_percent", 0)}٪. آزمون فقط از جزوه‌ای ساخته می‌شود که خودت بارگذاری کرده‌ای."
            }

            health -> {
                val pulse = store.health(day, "pulse").ifBlank { "—" }
                val pressure = store.health(day, "pressure").ifBlank { "—" }
                val glucose = store.health(day, "glucose").ifBlank { "—" }
                val stress = store.health(day, "stress").ifBlank { "—" }
                val weight = store.health(day, "weight").ifBlank { "—" }

                when (lang) {
                    1 -> "البيانات المسجلة اليوم — النبض: $pulse، الضغط: $pressure، السكر: $glucose، التوتر: $stress، الوزن: $weight. هذه معلومات للتتبع وليست تشخيصاً طبياً؛ لا تعتمد على كاميرا الهاتف لاتخاذ قرار طبي."

                    2 -> "Today's saved entries — pulse: $pulse, blood pressure: $pressure, glucose: $glucose, stress: $stress, weight: $weight. These are tracking entries, not a medical assessment. Do not rely on a phone camera for medical decisions."

                    else -> "اطلاعات ثبت‌شده امروز — نبض: $pulse، فشار: $pressure، قند: $glucose، استرس: $stress، وزن: $weight. این‌ها فقط برای پیگیری‌اند و تشخیص پزشکی نیستند؛ برای تصمیم پزشکی به اندازه‌گیری معتبر و پزشک تکیه کن."
                }
            }

            q.contains("نمودار") ||
                q.contains("عملکرد") ||
                q.contains("progress") ||
                q.contains("أداء") -> when (lang) {

                1 -> "سجلت $minutes دقيقة دراسة اليوم وأكملت $done من ${tasks.size} مهام. راجع الرسم البياني لمقارنة الأيام."

                2 -> "Today you recorded $minutes study minutes and completed $done of ${tasks.size} tasks. Use the chart to compare days."

                else -> "امروز $minutes دقیقه مطالعه ثبت کردی و $done مورد از ${tasks.size} فعالیت را کامل کردی. روند چند روز را در نمودار مقایسه کن."
            }

            else -> {
                val saved = store.offlineKnowledge().takeLast(700)

                if (saved.isNotBlank()) {
                    when (lang) {
                        1 -> "من المعلومات التي حفظتها على هذا الجهاز: ${saved.take(500)}"
                        2 -> "From information you saved on this device: ${saved.take(500)}"
                        else -> "از اطلاعاتی که خودت روی این گوشی ذخیره کرده‌ای: ${saved.take(500)}"
                    }
                } else {
                    when (lang) {
                        1 -> "أستطيع مراجعة بيانات ROSHD المحفوظة محلياً وتقديم إرشادات عامة. اسأل عن الدراسة أو الخطة أو النقاط أو الأداء."
                        2 -> "I can review ROSHD data saved on this device and offer general guidance. Ask about study time, plans, points, or progress."
                        else -> "من می‌تونم داده‌های ذخیره‌شدهٔ همین گوشی رو مرور کنم و راهنمایی عمومی بدم. دربارهٔ برنامه، مطالعه، امتیاز یا عملکردت دقیق‌تر بپرس."
                    }
                }
            }
        }
    }

    fun review(day: String): String {
        val lang = store.language()
        val tasks = store.tasks(day)
        val done = store.checks(day).count { it }
        val minutes = store.minutes(day)
        val testCount = store.getNumber("tests_taken", 0)
        val lastTest = store.getNumber("last_test_percent", 0)

        return when (lang) {
            1 -> "مراجعة اليوم\nوقت الدراسة: $minutes دقيقة\nالمهام المكتملة: $done من ${tasks.size}\nالنقاط: ${store.dailyPoints(day)}\nالاختبارات المنجزة: $testCount\nآخر نتيجة اختبار: $lastTest٪"

            2 -> "Daily review\nStudy time: $minutes minutes\nCompleted tasks: $done of ${tasks.size}\nPoints: ${store.dailyPoints(day)}\nTests completed: $testCount\nLast test score: $lastTest%"

            else -> "بازبینی روز\nزمان مطالعه: $minutes دقیقه\nفعالیت‌های تکمیل‌شده: $done از ${tasks.size}\nامتیاز روز: ${store.dailyPoints(day)}\nتعداد آزمون‌ها: $testCount\nآخرین درصد آزمون: $lastTest٪"
        }
    }

    fun makeKeyPoints(text: String): String {
        val sentences = text
            .replace('\n', ' ')
            .split(Regex("(?<=[.!؟?])\\s+|\\s{2,}"))
            .map { it.trim() }
            .filter { it.length in 35..350 }

        if (sentences.isEmpty()) {
            return text.take(1800)
        }

        return sentences
            .sortedByDescending { sentence ->
                sentence.split(' ').count { it.length > 4 }
            }
            .take(8)
            .mapIndexed { i, sentence ->
                "${i + 1}. $sentence"
            }
            .joinToString("\n\n")
    }
}
