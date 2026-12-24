package com.roshd.app

class OfflineAdvisor(
    private val store: RoshdStore
) {

    fun answer(question: String, day: String): String {

        val q = question
            .trim()
            .lowercase()
            .replace("ي", "ی")
            .replace("ك", "ک")

        if (q.isEmpty()) {
            return "سؤالت رو بنویس تا راهنماییت کنم."
        }

        val minutes = store.getMinutes(day)
        val points = store.getPoints()
        val rest = store.isRestDay(day)
        val completed = store.isCompleted(day)

        return when {

            q.contains("سلام") || q.contains("درود") ->
                "سلام! خوش اومدی. امروز چه برنامه‌ای برای پیشرفتت داری؟"

            q.contains("انگیزه") || q.contains("خسته") ->
                "گاهی لازم نیست یک‌باره خیلی پیشرفت کنی. همین که امروز یک قدم کوچک برداری، یعنی از دیروز جلوتر هستی."

            q.contains("برنامه") || q.contains("مطالعه") ->

                if (rest) {
                    "امروز را به‌عنوان روز استراحت ثبت کرده‌ای. استراحت بخشی از یک برنامه سالم است."
                } else {
                    "برنامه امروزت: ${store.getPlan(day)}\n\n" +
                    "زمان مطالعه ثبت‌شده: $minutes دقیقه.\n" +
                    "پیشنهاد من این است که یک بخش کوتاه را با تمرکز کامل بخوانی."
                }

            q.contains("امتیاز") ->
                "امتیاز ثبت‌شده تو $points است. امتیاز سلامتی و یادداشت خصوصی در امتیاز درسی محاسبه نمی‌شود."

            q.contains("نمودار") || q.contains("عملکرد") ->
                "گزارش امروز:\n" +
                "زمان مطالعه: $minutes دقیقه\n" +
                "فعالیت کامل‌شده: ${if (completed) "بله" else "خیر"}\n" +
                "روز استراحت: ${if (rest) "بله" else "خیر"}\n\n" +
                "با بررسی روند چند روز گذشته می‌توانیم برنامه بهتری تنظیم کنیم."

            q.contains("استراحت") ->
                "استراحت مناسب به حفظ تمرکز کمک می‌کند. در ROSHD روز استراحت باعث امتیاز منفی نمی‌شود."

            q.contains("علوم") ->
                "برای علوم، اول مفاهیم اصلی را بخوان، سپس شکل‌ها و مثال‌ها را بررسی کن و در پایان چند سؤال حل کن."

            q.contains("ریاضی") ->
                "برای ریاضی، اول یک مثال حل‌شده را بررسی کن، بعد چند تمرین را خودت بدون نگاه کردن به پاسخ حل کن."

            q.contains("امتحان") || q.contains("آزمون") ->
                "قبل از آزمون، خلاصه نکات مهم را مرور کن. بعد از هر آزمون، اشتباهاتت را جداگانه بررسی کن."

            else ->
                "من در حالت آفلاین از بانک اطلاعاتی ذخیره‌شده و اطلاعات برنامه استفاده می‌کنم. سؤال را کمی دقیق‌تر بپرس؛ مثلاً درباره برنامه درسی، انگیزه، ریاضی یا علوم."
        }
    }

    fun review(day: String): String {

        val minutes = store.getMinutes(day)
        val plan = store.getPlan(day)
        val completed = store.isCompleted(day)

        return "بازبینی اطلاعات روز:\n\n" +
                "برنامه ثبت‌شده: $plan\n" +
                "مطالعه: $minutes دقیقه\n" +
                "وضعیت فعالیت: ${if (completed) "انجام شده" else "انجام نشده"}\n\n" +
                "اطلاعات ذخیره‌شده دوباره بررسی شد."
    }
}
