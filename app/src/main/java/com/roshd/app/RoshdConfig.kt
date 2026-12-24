package com.roshd.app

/**
 * ROSHD API configuration.
 * Never store private AI provider keys in the Android application.
 */
object RoshdConfig {

    val API_BASE_URL: String
        get() = BuildConfig.ROSHD_API_BASE_URL
            .trim()
            .trimEnd('/')

    val ONLINE_CHAT_ENDPOINT: String
        get() = if (API_BASE_URL.startsWith("https://")) {
            "$API_BASE_URL/v1/ai"
        } else {
            ""
        }

    val OCR_ENDPOINT: String
        get() = if (API_BASE_URL.startsWith("https://")) {
            "$API_BASE_URL/v1/ocr"
        } else {
            ""
        }
}
