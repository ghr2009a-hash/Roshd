package com.roshd.app

import android.app.Activity
import android.os.CancellationSignal
import android.widget.Toast
import androidx.credentials.*
import androidx.credentials.exceptions.GetCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import org.json.JSONObject

/** Gets a Google ID token on the phone and lets the ROSHD server verify it. */
object GoogleLogin {
    fun start(a: Activity, store: RoshdStore) {
        fun toast(t: String) = Toast.makeText(a, t, Toast.LENGTH_LONG).show()
        val clientId = BuildConfig.GOOGLE_CLIENT_ID
        if (clientId.isBlank()) return toast("ورود با گوگل هنوز تنظیم نشده (Client ID خالی است).")

        val request = GetCredentialRequest.Builder()
            .addCredentialOption(GetSignInWithGoogleOption.Builder(clientId).build())
            .build()

        CredentialManager.create(a).getCredentialAsync(a, request, CancellationSignal(), a.mainExecutorCompat(),
            object : CredentialManagerCallback<GetCredentialResponse, GetCredentialException> {
                override fun onError(e: GetCredentialException) = toast("ورود با گوگل انجام نشد: ${e.message}")

                override fun onResult(result: GetCredentialResponse) {
                    val token = runCatching { GoogleIdTokenCredential.createFrom(result.credential.data).idToken }
                        .getOrNull() ?: return toast("پاسخ گوگل نامعتبر بود.")
                    Thread {
                        val response = runCatching {
                            RoshdBackend.postJson("/v1/auth/google",
                                JSONObject().put("id_token", token).put("device_id", store.deviceId()))
                        }
                        a.runOnUiThread {
                            response.onSuccess {
                                store.saveAccount(it.optString("token"), it.optString("email"),
                                    it.optString("user_id"), it.optBoolean("active", false))
                                toast("ورود موفق")
                                a.recreate()
                            }.onFailure { toast("سرور ورود را نپذیرفت: ${it.message}") }
                        }
                    }.start()
                }
            })
    }

    private fun Activity.mainExecutorCompat() = java.util.concurrent.Executor { runOnUiThread(it) }
}
