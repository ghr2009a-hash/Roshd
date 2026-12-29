package com.roshd.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import org.json.JSONObject
import java.util.Locale

class AccountActivity : Activity() {

    private lateinit var store: RoshdStore
    private lateinit var root: LinearLayout
    private lateinit var email: EditText
    private lateinit var password: EditText
    private lateinit var status: TextView
    private lateinit var amount: EditText
    private lateinit var transaction: EditText
    private lateinit var last4: EditText
    private lateinit var paidAt: EditText
    private lateinit var receiptLabel: TextView
    private lateinit var feedbackText: EditText

    private var receiptUri: Uri? = null
    private var categorySpinner: Spinner? = null

    private val colors = listOf(
        intArrayOf(
            0xFF2469B5.toInt(),
            0xFFF1F6FD.toInt(),
            0xFF182A42.toInt(),
            0xFFFFFFFF.toInt(),
            0xFFDCE5F0.toInt()
        ),
        intArrayOf(
            0xFF88633E.toInt(),
            0xFFF3EEE4.toInt(),
            0xFF3B3027.toInt(),
            0xFFFFFCF6.toInt(),
            0xFFE5D9C9.toInt()
        ),
        intArrayOf(
            0xFF8BB8FF.toInt(),
            0xFF111318.toInt(),
            0xFFF2F4F8.toInt(),
            0xFF20232B.toInt(),
            0xFF343A46.toInt()
        ),
        intArrayOf(
            0xFF8060B2.toInt(),
            0xFFF4F0FB.toInt(),
            0xFF302541.toInt(),
            0xFFFFFFFF.toInt(),
            0xFFE5DDF0.toInt()
        ),
        intArrayOf(
            0xFF47845D.toInt(),
            0xFFEEF5EF.toInt(),
            0xFF1F3828.toInt(),
            0xFFFFFFFF.toInt(),
            0xFFD9E7DC.toInt()
        )
    )

    private val palette: IntArray
        get() = colors[store.theme()]

    private fun tr(fa: String, en: String, ar: String): String =
        when (store.language()) {
            1 -> ar
            2 -> en
            else -> fa
        }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + .5f).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = RoshdStore(this)
        buildUi()
    }

    private fun shape(
        color: Int,
        radius: Int,
        stroke: Int = 0
    ): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            if (stroke != 0) setStroke(dp(1), stroke)
        }

    private fun textView(
        value: String,
        size: Float = 14f,
        bold: Boolean = false,
        color: Int = palette[2]
    ): TextView =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(null, Typeface.BOLD)

            gravity = if (store.language() == 2) {
                Gravity.LEFT
            } else {
                Gravity.RIGHT
            }

            layoutDirection = if (store.language() == 2) {
                View.LAYOUT_DIRECTION_LTR
            } else {
                View.LAYOUT_DIRECTION_RTL
            }
        }

    private fun field(
        hint: String,
        value: String = "",
        type: Int = android.text.InputType.TYPE_CLASS_TEXT
    ): EditText =
        EditText(this).apply {
            this.hint = hint
            setText(value)
            inputType = type
            textSize = 14f
            setSingleLine(true)
            setPadding(dp(13), dp(10), dp(13), dp(10))
            setTextColor(palette[2])
            setHintTextColor(0xFF778397.toInt())
            background = shape(palette[3], 13, palette[4])

            layoutDirection = if (store.language() == 2) {
                View.LAYOUT_DIRECTION_LTR
            } else {
                View.LAYOUT_DIRECTION_RTL
            }
        }

    private fun button(
        value: String,
        primary: Boolean = false,
        action: () -> Unit
    ): TextView =
        TextView(this).apply {
            text = value
            gravity = Gravity.CENTER
            textSize = 14f
            setPadding(dp(13), dp(12), dp(13), dp(12))

            setTextColor(
                if (primary) Color.WHITE else palette[0]
            )

            background = shape(
                if (primary) palette[0] else palette[1],
                14,
                if (primary) 0 else palette[4]
            )

            setOnClickListener { action() }
        }

    private fun card(
        title: String,
        body: (LinearLayout) -> Unit
    ) {
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(15), dp(16), dp(15))
            background = shape(palette[3], 20, palette[4])
            elevation = dp(2).toFloat()

            layoutDirection = if (store.language() == 2) {
                View.LAYOUT_DIRECTION_LTR
            } else {
                View.LAYOUT_DIRECTION_RTL
            }
        }

        outer.addView(
            textView(title, 16f, true, palette[0])
        )

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(10), 0, 0)
        }

        outer.addView(content)
        body(content)

        root.addView(
            outer,
            LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(13)
            }
        )
    }

    private fun gap(target: LinearLayout, n: Int = 8) {
        target.addView(
            View(this),
            LinearLayout.LayoutParams(1, dp(n))
        )
    }

    private fun buildUi() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette[1])

            layoutDirection = if (store.language() == 2) {
                View.LAYOUT_DIRECTION_LTR
            } else {
                View.LAYOUT_DIRECTION_RTL
            }
        }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(8), dp(14), dp(8))
            setBackgroundColor(palette[3])
        }

        top.addView(
            button(if (store.language() == 2) "‹" else "›") {
                finish()
            },
            LinearLayout.LayoutParams(dp(48), dp(46))
        )

        top.addView(
            textView(
                tr(
                    "حساب کاربری و پشتیبانی",
                    "Account and support",
                    "الحساب والدعم"
                ),
                18f,
                true
            ),
            LinearLayout.LayoutParams(0, dp(46), 1f)
        )

        root.addView(top)

        val scroll = ScrollView(this).apply {
            isFillViewport = true
        }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(15), dp(16), dp(22))
        }

        scroll.addView(content)

        root.addView(
            scroll,
            LinearLayout.LayoutParams(-1, 0, 1f)
        )

        setContentView(root)

        val previousRoot = root
        root = content

        if (!RoshdBackend.configured()) {
            card(
                tr(
                    "اتصال سرور هنوز تنظیم نشده",
                    "Server is not configured",
                    "لم يتم إعداد الخادم"
                )
            ) { body ->
                body.addView(
                    textView(
                        tr(
                            "برای فعال شدن حساب، پرداخت، پنل مدیریت و هوش آنلاین باید نشانی HTTPS سرور ROSHD در تنظیمات ساخت GitHub Actions ثبت شود.",
                            "Account activation, payments, admin tools, and online AI require the HTTPS ROSHD server URL to be set in the GitHub Actions build configuration.",
                            "يتطلب تفعيل الحساب والدفع وأدوات الإدارة والذكاء الاصطناعي عبر الإنترنت إعداد عنوان خادم ROSHD الآمن."
                        ),
                        12f,
                        false,
                        0xFF718096.toInt()
                    )
                )
            }
        }

        buildAccountCard()
        buildPaymentCard()
        buildFeedbackCard()

        root = previousRoot
    }

    private fun buildAccountCard() {
        card(
            tr(
                "ورود یا ساخت حساب",
                "Sign in or create an account",
                "تسجيل الدخول أو إنشاء حساب"
            )
        ) { body ->

            email = field(
                tr("شماره تلفن یا ایمیل", "Phone or email", "الهاتف أو البريد"),
                store.userEmail(),
                android.text.InputType.TYPE_CLASS_TEXT
            )

            password = field(
                tr(
                    "رمز عبور؛ حداقل ۱۰ نویسه",
                    "Password; at least 10 characters",
                    "كلمة المرور؛ ١٠ أحرف على الأقل"
                ),
                "",
                android.text.InputType.TYPE_CLASS_TEXT or
                    android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            )

            body.addView(email)
            gap(body)
            body.addView(password)
            gap(body)

            body.addView(android.widget.Button(this).apply {
                text = "ورود با گوگل"
                isAllCaps = false
                setOnClickListener { GoogleLogin.start(this@AccountActivity, store) }
            })
            gap(body)

            status = textView(
                accountStatusText(),
                12f,
                false,
                0xFF718096.toInt()
            )

            body.addView(status)
            gap(body)

            if (store.authToken().isNotBlank()) {
                body.addView(
                    button(
                        tr(
                            "بررسی دوباره وضعیت حساب",
                            "Refresh account status",
                            "تحديث حالة الحساب"
                        )
                    ) {
                        refreshAccountStatus()
                    }
                )
                gap(body)
            }

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }

            row.addView(
                button(tr("ورود", "Sign in", "دخول"), true) {
                    submitAuth(false)
                },
                LinearLayout.LayoutParams(0, -2, 1f).apply {
                    marginEnd = dp(5)
                }
            )

            row.addView(
                button(tr("ثبت‌نام", "Register", "تسجيل")) {
                    submitAuth(true)
                },
                LinearLayout.LayoutParams(0, -2, 1f).apply {
                    marginStart = dp(5)
                }
            )

            body.addView(row)

            if (store.authToken().isNotBlank()) {
                gap(body)

                body.addView(
                    button(tr("خروج از حساب", "Sign out", "تسجيل الخروج")) {
                        store.clearAccount()
                        buildUi()
                    }
                )
            }
        }
    }

    private fun accountStatusText(): String =
        when {
            store.authToken().isBlank() ->
                tr(
                    "وارد حساب نشده‌ای.",
                    "You are not signed in.",
                    "لم تسجل الدخول."
                )

            store.accountActive() ->
                tr(
                    "حساب فعال است: ${store.userEmail()}",
                    "Account active: ${store.userEmail()}",
                    "الحساب نشط: ${store.userEmail()}"
                )

            else ->
                tr(
                    "حساب ثبت شده ولی هنوز توسط مدیر فعال نشده است.",
                    "Account is registered but not yet activated by the administrator.",
                    "تم تسجيل الحساب لكنه لم يُفعّل من المدير بعد."
                )
        }

    private fun submitAuth(register: Boolean) {
        val e = email.text.toString().trim().lowercase(Locale.ROOT)
        val pw = password.text.toString()

        if (e.isBlank() || pw.isBlank()) {
            toast(tr(
                "ایمیل و رمز را وارد کن.",
                "Enter email and password.",
                "أدخل البريد وكلمة المرور."
            ))
            return
        }

        if (register && pw.length < 10) {
            toast(tr(
                "رمز عبور باید حداقل ۱۰ نویسه باشد.",
                "Password must be at least 10 characters.",
                "يجب أن تتكون كلمة المرور من ١٠ أحرف على الأقل."
            ))
            return
        }

        runNetwork(
            tr("در حال اتصال...", "Connecting...", "جارٍ الاتصال...")
        ) {
            val path = if (register) {
                "/v1/auth/register"
            } else {
                "/v1/auth/login"
            }

            val response = RoshdBackend.postJson(
                path,
                JSONObject()
                    .put("email", e)
                    .put("password", pw)
                    .put("device_id", store.deviceId())
            )

            store.saveAccount(
                response.optString("token"),
                response.optString("email", e),
                response.optString("user_id"),
                response.optBoolean("active", false)
            )

            if (register) {
                tr(
                    "حساب ساخته شد. برای فعال‌سازی، درخواست پرداخت ثبت کن.",
                    "Account created. Submit a payment request for activation.",
                    "تم إنشاء الحساب. أرسل طلب دفع للتفعيل."
                )
            } else if (response.optBoolean("active")) {
                tr(
                    "ورود موفق؛ حساب فعال است.",
                    "Signed in; account is active.",
                    "تم الدخول؛ الحساب نشط."
                )
            } else {
                tr(
                    "ورود موفق؛ حساب هنوز فعال نشده است.",
                    "Signed in; account is not activated yet.",
                    "تم الدخول؛ الحساب غير مفعل بعد."
                )
            }
        }
    }

    private fun buildPaymentCard() {
        card(
            tr(
                "درخواست فعال‌سازی و پرداخت",
                "Activation and payment request",
                "طلب التفعيل والدفع"
            )
        ) { body ->

            body.addView(
                textView(
                    tr(
                        "پس از واریز، مبلغ و کد پیگیری را ثبت و تصویر یا PDF رسید را پیوست کن. تأیید نهایی فقط پس از بررسی مدیر انجام می‌شود.",
                        "After payment, enter the amount and transaction reference and attach the receipt image or PDF. Final approval is performed by an administrator after review.",
                        "بعد الدفع، أدخل المبلغ ورقم العملية وأرفق صورة الإيصال أو ملف PDF. تتم الموافقة النهائية بعد مراجعة المدير."
                    ),
                    12f,
                    false,
                    0xFF718096.toInt()
                )
            )

            gap(body)

            amount = field(
                tr("مبلغ به ریال", "Amount in IRR", "المبلغ بالريال"),
                "",
                android.text.InputType.TYPE_CLASS_NUMBER
            )

            transaction = field(
                tr("کد پیگیری یا شماره تراکنش", "Transaction reference", "رقم التتبع أو المعاملة")
            )

            last4 = field(
                tr(
                    "چهار رقم آخر کارت مبدأ (اختیاری)",
                    "Last four source-card digits (optional)",
                    "آخر أربعة أرقام من البطاقة (اختياري)"
                ),
                "",
                android.text.InputType.TYPE_CLASS_NUMBER
            )

            paidAt = field(
                tr(
                    "تاریخ و ساعت واریز (اختیاری)",
                    "Payment date and time (optional)",
                    "تاريخ ووقت الدفع (اختياري)"
                )
            )

            listOf(amount, transaction, last4, paidAt).forEach {
                body.addView(it)
                gap(body, 6)
            }

            receiptLabel = textView(
                tr(
                    "هنوز رسیدی انتخاب نشده است.",
                    "No receipt selected.",
                    "لم يتم اختيار إيصال."
                ),
                12f,
                false,
                0xFF718096.toInt()
            )

            body.addView(
                button(
                    tr(
                        "انتخاب تصویر یا PDF رسید",
                        "Choose receipt image or PDF",
                        "اختر صورة الإيصال أو PDF"
                    )
                ) {
                    chooseReceipt()
                }
            )

            body.addView(receiptLabel)
            gap(body)

            body.addView(
                button(
                    tr(
                        "ارسال درخواست پرداخت",
                        "Submit payment request",
                        "إرسال طلب الدفع"
                    ),
                    true
                ) {
                    submitPayment()
                }
            )

            if (store.authToken().isNotBlank()) {
                gap(body)

                body.addView(
                    button(
                        tr(
                            "مشاهده وضعیت درخواست‌های قبلی",
                            "View previous payment requests",
                            "عرض طلبات الدفع السابقة"
                        )
                    ) {
                        loadMyPayments()
                    }
                )
            }
        }
    }

    private fun refreshAccountStatus() {
        runNetwork(
            tr("در حال بررسی حساب...", "Checking account...", "جارٍ التحقق من الحساب...")
        ) {
            val response = RoshdBackend.getJson(
                "/v1/auth/me",
                store.authToken()
            )

            store.updateAccountActive(
                response.optBoolean("active", false)
            )

            tr(
                if (store.accountActive()) "حساب فعال است." else "حساب هنوز فعال نشده است.",
                if (store.accountActive()) "Account is active." else "Account is not active yet.",
                if (store.accountActive()) "الحساب نشط." else "الحساب غير مفعل بعد."
            )
        }
    }

    private fun loadMyPayments() {
        if (!RoshdBackend.configured() || store.authToken().isBlank()) {
            toast(tr(
                "ابتدا وارد حساب شو و اتصال سرور را تنظیم کن.",
                "Sign in and configure the server first.",
                "سجل الدخول وأعد إعداد الخادم أولاً."
            ))
            return
        }

        toast(tr(
            "در حال دریافت درخواست‌ها...",
            "Loading requests...",
            "جارٍ تحميل الطلبات..."
        ))

        Thread {
            try {
                val url = java.net.URL(
                    RoshdConfig.API_BASE_URL + "/v1/payments/mine"
                )

                val connection =
                    url.openConnection() as java.net.HttpURLConnection

                val lines = try {
                    connection.requestMethod = "GET"

                    connection.setRequestProperty(
                        "Authorization",
                        "Bearer ${store.authToken()}"
                    )

                    connection.connectTimeout = 12_000
                    connection.readTimeout = 20_000

                    val code = connection.responseCode

                    val stream = if (code in 200..299) {
                        connection.inputStream
                    } else {
                        connection.errorStream
                    }

                    val raw = stream
                        ?.bufferedReader(Charsets.UTF_8)
                        ?.use { it.readText() } ?: "[]"

                    if (code !in 200..299) {
                        val detail = try {
                            org.json.JSONObject(raw)
                                .optString("detail", "HTTP $code")
                        } catch (_: Exception) {
                            "HTTP $code"
                        }

                        throw IllegalStateException(detail)
                    }

                    val array = org.json.JSONArray(raw)

                    (0 until array.length()).map { i ->
                        val item = array.getJSONObject(i)

                        "${item.optString("created_at")} • " +
                            "${item.optLong("amount")} • " +
                            "${item.optString("status")} • " +
                            item.optString("transaction_reference")
                    }

                } finally {
                    connection.disconnect()
                }

                runOnUiThread {
                    AlertDialog.Builder(this)
                        .setTitle(tr(
                            "درخواست‌های پرداخت",
                            "Payment requests",
                            "طلبات الدفع"
                        ))
                        .setMessage(
                            lines.joinToString("\n").ifBlank {
                                tr(
                                    "درخواستی ثبت نشده است.",
                                    "No requests found.",
                                    "لا توجد طلبات."
                                )
                            }
                        )
                        .setPositiveButton(
                            tr("بستن", "Close", "إغلاق"),
                            null
                        )
                        .show()
                }

            } catch (e: Exception) {
                runOnUiThread {
                    toast(
                        e.message ?: tr(
                            "دریافت درخواست‌ها ناموفق بود.",
                            "Could not load requests.",
                            "تعذر تحميل الطلبات."
                        )
                    )
                }
            }
        }.start()
    }

    private fun chooseReceipt() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(
                Intent.EXTRA_MIME_TYPES,
                arrayOf(
                    "image/jpeg",
                    "image/png",
                    "image/webp",
                    "application/pdf"
                )
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        startActivityForResult(intent, REQ_RECEIPT)
    }

    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if (requestCode == REQ_RECEIPT && resultCode == RESULT_OK) {
            receiptUri = data?.data

            receiptLabel.text =
                receiptUri?.lastPathSegment
                    ?: tr(
                        "رسید انتخاب شد.",
                        "Receipt selected.",
                        "تم اختيار الإيصال."
                    )
        }
    }

    private fun submitPayment() {
        val token = store.authToken()

        if (token.isBlank()) {
            toast(tr(
                "ابتدا وارد حساب شو.",
                "Sign in first.",
                "سجل الدخول أولاً."
            ))
            return
        }

        val uri = receiptUri ?: run {
            toast(tr(
                "رسید را انتخاب کن.",
                "Choose a receipt file.",
                "اختر ملف الإيصال."
            ))
            return
        }

        val amountValue = amount.text.toString().toLongOrNull()

        if (amountValue == null || amountValue <= 0L) {
            toast(tr(
                "مبلغ معتبر وارد کن.",
                "Enter a valid amount.",
                "أدخل مبلغاً صالحاً."
            ))
            return
        }

        val ref = transaction.text.toString().trim()

        if (ref.isBlank()) {
            toast(tr(
                "کد پیگیری را وارد کن.",
                "Enter the transaction reference.",
                "أدخل رقم العملية."
            ))
            return
        }

        val digits = last4.text.toString().trim()

        if (digits.isNotBlank() && !Regex("\\d{4}").matches(digits)) {
            toast(tr(
                "چهار رقم آخر کارت باید دقیقاً ۴ رقم باشد.",
                "Last four digits must contain exactly four numbers.",
                "يجب أن تتكون آخر أربعة أرقام من أربعة أرقام."
            ))
            return
        }

        runNetwork(
            tr("در حال ارسال رسید...", "Uploading receipt...", "جارٍ رفع الإيصال...")
        ) {
            val bytes = contentResolver.openInputStream(uri)
                ?.use { it.readBytes() }
                ?: throw IllegalStateException("Could not read the selected file.")

            if (bytes.size > 20 * 1024 * 1024) {
                throw IllegalStateException("File must be no larger than 20 MB.")
            }

            val name = queryName(uri)
            val mime = contentResolver.getType(uri)
                ?: "application/octet-stream"

            RoshdBackend.uploadMultipart(
                "/v1/payments",
                mapOf(
                    "amount" to amountValue.toString(),
                    "transaction_reference" to ref,
                    "last4" to digits,
                    "paid_at" to paidAt.text.toString().trim()
                ),
                "receipt_file",
                name,
                mime,
                bytes,
                token
            )

            tr(
                "درخواست پرداخت ثبت شد و در انتظار بررسی مدیر است.",
                "Payment request submitted and is waiting for administrator review.",
                "تم تسجيل طلب الدفع وهو بانتظار مراجعة المدير."
            )
        }
    }

    private fun queryName(uri: Uri): String {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "receipt"

        contentResolver.query(
            uri,
            arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                name = cursor.getString(0) ?: name
            }
        }

        return name
    }

    private fun buildFeedbackCard() {
        card(
            tr(
                "پیشنهادات و انتقادات",
                "Suggestions and feedback",
                "الاقتراحات والملاحظات"
            )
        ) { body ->

            val categories = listOf(
                tr("پیشنهاد عالی", "Great suggestion", "اقتراح ممتاز") to "suggestion",
                tr("نقد مهم", "Important criticism", "انتقاد مهم") to "important_criticism",
                tr("ضعف یا باگ برنامه", "App issue or bug", "خلل أو خطأ في التطبيق") to "bug"
            )

            val spinner = Spinner(this).apply {
                adapter = ArrayAdapter(
                    this@AccountActivity,
                    android.R.layout.simple_spinner_dropdown_item,
                    categories.map { it.first }
                )
            }

            categorySpinner = spinner

            feedbackText = EditText(this).apply {
                hint = tr(
                    "متن پیشنهاد یا گزارش را بنویس...",
                    "Write your suggestion or report...",
                    "اكتب اقتراحك أو بلاغك..."
                )
                minLines = 4
                gravity = Gravity.TOP
                textSize = 14f
                setPadding(dp(12), dp(10), dp(12), dp(10))
                setTextColor(palette[2])
                setHintTextColor(0xFF718096.toInt())
                background = shape(palette[3], 14, palette[4])
            }

            body.addView(spinner)
            gap(body)
            body.addView(feedbackText)
            gap(body)

            body.addView(
                button(
                    tr("ارسال گزارش", "Submit feedback", "إرسال الملاحظة"),
                    true
                ) {
                    val token = store.authToken()

                    if (token.isBlank()) {
                        toast(tr(
                            "برای ارسال گزارش ابتدا وارد حساب شو.",
                            "Sign in to submit feedback.",
                            "سجل الدخول لإرسال الملاحظة."
                        ))
                        return@button
                    }

                    val selected =
                        categories[spinner.selectedItemPosition].second

                    val message = feedbackText.text.toString().trim()

                    if (message.length < 5) {
                        toast(tr(
                            "متن گزارش کوتاه است.",
                            "Please enter a longer message.",
                            "الرسالة قصيرة جداً."
                        ))
                        return@button
                    }

                    runNetwork(
                        tr("در حال ارسال...", "Submitting...", "جارٍ الإرسال...")
                    ) {
                        RoshdBackend.postJson(
                            "/v1/feedback",
                            JSONObject()
                                .put("category", selected)
                                .put("message", message),
                            token
                        )

                        tr(
                            "گزارش برای بررسی مدیر ارسال شد.",
                            "Feedback was submitted for administrator review.",
                            "تم إرسال الملاحظة لمراجعة المدير."
                        )
                    }
                }
            )
        }
    }

    private fun runNetwork(
        working: String,
        request: () -> String
    ) {
        statusOrToast(working)

        Thread {
            try {
                val message = request()

                runOnUiThread {
                    Toast.makeText(
                        this,
                        message,
                        Toast.LENGTH_LONG
                    ).show()

                    buildUi()
                }

            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(
                        this,
                        e.message ?: "Network error",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }.start()
    }

    private fun statusOrToast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    companion object {
        private const val REQ_RECEIPT = 910
    }
}
