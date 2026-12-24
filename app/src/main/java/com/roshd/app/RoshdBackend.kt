package com.roshd.app

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/** HTTPS client for the ROSHD server. Provider keys never live in the APK. */
object RoshdBackend {

    fun configured(): Boolean =
        RoshdConfig.API_BASE_URL.startsWith("https://")

    fun getJson(
        path: String,
        token: String = ""
    ): JSONObject {

        if (!configured()) {
            throw IllegalStateException(
                "ROSHD HTTPS server URL is not configured in the build."
            )
        }

        val connection =
            URL(RoshdConfig.API_BASE_URL + path)
                .openConnection() as HttpURLConnection

        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = 12_000
            connection.readTimeout = 30_000

            connection.setRequestProperty(
                "Accept",
                "application/json"
            )

            if (token.isNotBlank()) {
                connection.setRequestProperty(
                    "Authorization",
                    "Bearer $token"
                )
            }

            val code = connection.responseCode

            val stream =
                if (code in 200..299) {
                    connection.inputStream
                } else {
                    connection.errorStream
                }

            val body = stream
                ?.bufferedReader(Charsets.UTF_8)
                ?.use { it.readText() } ?: "{}"

            if (code !in 200..299) {
                val message = try {
                    JSONObject(body).optString(
                        "detail",
                        "HTTP $code"
                    )
                } catch (_: Exception) {
                    "HTTP $code"
                }

                throw IllegalStateException(message)
            }

            return JSONObject(body)

        } finally {
            connection.disconnect()
        }
    }

    fun postJson(
        path: String,
        payload: JSONObject,
        token: String = ""
    ): JSONObject {

        if (!configured()) {
            throw IllegalStateException(
                "ROSHD HTTPS server URL is not configured in the build."
            )
        }

        val connection =
            URL(RoshdConfig.API_BASE_URL + path)
                .openConnection() as HttpURLConnection

        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 15_000
            connection.readTimeout = 75_000
            connection.doOutput = true

            connection.setRequestProperty(
                "Content-Type",
                "application/json; charset=utf-8"
            )

            connection.setRequestProperty(
                "Accept",
                "application/json"
            )

            if (token.isNotBlank()) {
                connection.setRequestProperty(
                    "Authorization",
                    "Bearer $token"
                )
            }

            connection.outputStream.use {
                it.write(
                    payload.toString().toByteArray(Charsets.UTF_8)
                )
            }

            val code = connection.responseCode

            val stream =
                if (code in 200..299) {
                    connection.inputStream
                } else {
                    connection.errorStream
                }

            val body = stream
                ?.bufferedReader(Charsets.UTF_8)
                ?.use { it.readText() } ?: "{}"

            if (code !in 200..299) {
                val message = try {
                    JSONObject(body).optString(
                        "detail",
                        "HTTP $code"
                    )
                } catch (_: Exception) {
                    "HTTP $code"
                }

                throw IllegalStateException(message)
            }

            return JSONObject(body)

        } finally {
            connection.disconnect()
        }
    }

    fun uploadMultipart(
        path: String,
        fields: Map<String, String>,
        fileField: String,
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
        token: String
    ): JSONObject {

        if (!configured()) {
            throw IllegalStateException(
                "ROSHD HTTPS server URL is not configured in the build."
            )
        }

        require(bytes.isNotEmpty()) {
            "Selected file is empty."
        }

        require(bytes.size <= 20 * 1024 * 1024) {
            "File is larger than 20 MB."
        }

        val boundary = "----ROSHD-${UUID.randomUUID()}"

        val connection =
            URL(RoshdConfig.API_BASE_URL + path)
                .openConnection() as HttpURLConnection

        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 20_000
            connection.readTimeout = 120_000
            connection.doOutput = true

            connection.setRequestProperty(
                "Content-Type",
                "multipart/form-data; boundary=$boundary"
            )

            connection.setRequestProperty(
                "Accept",
                "application/json"
            )

            connection.setRequestProperty(
                "Authorization",
                "Bearer $token"
            )

            connection.outputStream.use { output ->

                fields.forEach { (name, value) ->

                    output.write("--$boundary\r\n".toByteArray())

                    output.write(
                        "Content-Disposition: form-data; name=\"$name\"\r\n\r\n"
                            .toByteArray()
                    )

                    output.write(
                        value.toByteArray(Charsets.UTF_8)
                    )

                    output.write("\r\n".toByteArray())
                }

                output.write("--$boundary\r\n".toByteArray())

                output.write(
                    "Content-Disposition: form-data; name=\"$fileField\"; filename=\"${fileName.replace("\"", "_")}\"\r\n"
                        .toByteArray()
                )

                output.write(
                    "Content-Type: $mimeType\r\n\r\n".toByteArray()
                )

                output.write(bytes)

                output.write(
                    "\r\n--$boundary--\r\n".toByteArray()
                )
            }

            val code = connection.responseCode

            val stream =
                if (code in 200..299) {
                    connection.inputStream
                } else {
                    connection.errorStream
                }

            val body = stream
                ?.bufferedReader(Charsets.UTF_8)
                ?.use { it.readText() } ?: "{}"

            if (code !in 200..299) {
                val message = try {
                    JSONObject(body).optString(
                        "detail",
                        "HTTP $code"
                    )
                } catch (_: Exception) {
                    "HTTP $code"
                }

                throw IllegalStateException(message)
            }

            return JSONObject(body)

        } finally {
            connection.disconnect()
        }
    }
}
