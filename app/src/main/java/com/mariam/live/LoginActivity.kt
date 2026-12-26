package com.mariam.live

import android.app.Activity
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import android.content.Intent
import android.graphics.Color
import android.graphics.SurfaceTexture
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.widget.*
import org.json.JSONObject
import java.util.concurrent.Executors

class LoginActivity : Activity() {
    private val executor = Executors.newSingleThreadExecutor()
    private var loginPlayer: MediaPlayer? = null
    private var loginSurface: Surface? = null
    private var googleMessage: TextView? = null
    private var googleButton: TextView? = null
    private val firebaseAuth: FirebaseAuth by lazy { FirebaseAuth.getInstance() }
    private val googleRequestCode = 9107

    private fun actionButton(text: String, colors: IntArray): TextView = TextView(this).apply {
        this.text = text
        textSize = 16f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, colors).apply {
            cornerRadius = AuthUi.dp(this@LoginActivity, 28).toFloat()
        }
        elevation = AuthUi.dp(this@LoginActivity, 3).toFloat()
        layoutParams = LinearLayout.LayoutParams(-1, AuthUi.dp(this@LoginActivity, 54)).apply {
            leftMargin = AuthUi.dp(this@LoginActivity, 8)
            rightMargin = AuthUi.dp(this@LoginActivity, 8)
            topMargin = AuthUi.dp(this@LoginActivity, 9)
        }
    }

    private fun saveSession(result: JSONObject) {
        val token = result.optString("token")
        if (token.isBlank() || token == "null") throw Exception("لم يصل رمز الدخول من الخادم")
        val user = result.optJSONObject("user") ?: JSONObject()
        getSharedPreferences("MariamLive", MODE_PRIVATE).edit()
            .putString("token", token)
            .putString("user_id", user.optString("id"))
            .putString("username", user.optString("username"))
            .putString("phone", user.optString("phone"))
            .putString("email", user.optString("email")).apply()
    }


    private fun beginGoogleSignIn() {
        val button = googleButton ?: return
        val message = googleMessage ?: return
        try {
            button.isEnabled = false
            button.text = "جارٍ فتح حساب Google..."
            message.visibility = View.GONE
            val options = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                .requestIdToken(getString(R.string.default_web_client_id))
                .requestEmail()
                .build()
            startActivityForResult(GoogleSignIn.getClient(this, options).signInIntent, googleRequestCode)
        } catch (error: Exception) {
            button.isEnabled = true
            button.text = "المتابعة باستخدام Google"
            AuthUi.showMessage(message, "تعذر بدء تسجيل Google: " + (error.localizedMessage ?: "حاول مرة أخرى"))
        }
    }

    @Deprecated("Deprecated by Android; retained for Google Sign-In result compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != googleRequestCode) return
        val button = googleButton ?: return
        val message = googleMessage ?: return
        if (data == null) {
            button.isEnabled = true
            button.text = "المتابعة باستخدام Google"
            AuthUi.showMessage(message, "لم تُرجع Google نتيجة اختيار الحساب (resultCode=$resultCode).")
            return
        }

        try {
            // Read the Google task result even when Android reports RESULT_CANCELED.
            // Google places the real ApiException (for example DEVELOPER_ERROR) in this Intent.
            val account = GoogleSignIn.getSignedInAccountFromIntent(data).getResult(ApiException::class.java)
            val googleIdToken = account.idToken
            if (googleIdToken.isNullOrBlank()) {
                button.isEnabled = true
                button.text = "المتابعة باستخدام Google"
                AuthUi.showMessage(message, "اختار Google الحساب لكن لم يُرجع رمز الدخول. تحقق من Web Client ID وإعداد OAuth.")
                return
            }
            val credential = GoogleAuthProvider.getCredential(googleIdToken, null)
            firebaseAuth.signInWithCredential(credential).addOnCompleteListener(this) { task ->
                if (!task.isSuccessful) {
                    button.isEnabled = true
                    button.text = "المتابعة باستخدام Google"
                    AuthUi.showMessage(message, "تعذر التحقق من حساب Google. حاول مرة أخرى.")
                    return@addOnCompleteListener
                }

                firebaseAuth.currentUser?.getIdToken(false)?.addOnCompleteListener(this) { tokenTask ->
                    val idToken = if (tokenTask.isSuccessful) tokenTask.result?.token else null
                    if (idToken.isNullOrBlank()) {
                        button.isEnabled = true
                        button.text = "المتابعة باستخدام Google"
                        AuthUi.showMessage(message, "تعذر الحصول على رمز التحقق من Google")
                        return@addOnCompleteListener
                    }

                    button.text = "جارٍ تسجيل الدخول..."
                    executor.execute {
                        try {
                            val response = AuthApi.post("/api/auth/google", JSONObject().put("idToken", idToken))
                            if (response.status in 200..299) {
                                saveSession(response.body)
                                runOnUiThread {
                                    startActivity(Intent(this, HomeActivity::class.java).apply {
                                        intent.extras?.let { putExtras(it) }
                                    })
                                    finish()
                                }
                            } else {
                                val error = when (response.body.optString("code")) {
                                    "ACCOUNT_LINK_REQUIRED" -> "هذا البريد مرتبط بحساب سابق. سجّل دخولك بالطريقة القديمة أولاً."
                                    "ACCOUNT_BANNED" -> response.body.optString("reason", "هذا الحساب محظور")
                                    else -> response.body.optString("error", "تعذر تسجيل الدخول باستخدام Google")
                                }
                                runOnUiThread {
                                    button.isEnabled = true
                                    button.text = "المتابعة باستخدام Google"
                                    AuthUi.showMessage(message, error)
                                }
                            }
                        } catch (_: Exception) {
                            runOnUiThread {
                                button.isEnabled = true
                                button.text = "المتابعة باستخدام Google"
                                AuthUi.showMessage(message, "تعذر الاتصال بالخادم. تحقق من الإنترنت.")
                            }
                        }
                    }
                }
            }
        } catch (error: Exception) {
            button.isEnabled = true
            button.text = "المتابعة باستخدام Google"
            val text = if (error is ApiException) {
                "فشل Google: statusCode=" + error.statusCode + "، " + (error.statusMessage ?: "بدون تفاصيل")
            } else {
                "تعذر إكمال تسجيل Google: " + (error.localizedMessage ?: "خطأ غير معروف")
            }
            AuthUi.showMessage(message, text)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = Color.WHITE
        window.navigationBarColor = Color.WHITE
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.WHITE)
            setPadding(
                AuthUi.dp(this@LoginActivity, 28),
                AuthUi.dp(this@LoginActivity, 24),
                AuthUi.dp(this@LoginActivity, 28),
                AuthUi.dp(this@LoginActivity, 24)
            )
        }

        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }

        val brand = AuthUi.brand(this, "تواصل مع أصدقائك أينما كنت")
        if (brand is LinearLayout && brand.childCount >= 3) {
            (brand.getChildAt(1) as? TextView)?.setTextColor(0xFF171923.toInt())
            (brand.getChildAt(2) as? TextView)?.setTextColor(0xFF737887.toInt())
        }
        page.addView(brand, LinearLayout.LayoutParams(-1, AuthUi.dp(this, 190)).apply {
            bottomMargin = AuthUi.dp(this@LoginActivity, 28)
        })

        val heading = TextView(this).apply {
            text = "مرحباً بك في BAK LIVE"
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(0xFF171923.toInt())
        }
        page.addView(heading, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = AuthUi.dp(this@LoginActivity, 8)
        })

        val subtitle = TextView(this).apply {
            text = "سجّل الدخول بأمان باستخدام حساب Google"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(0xFF737887.toInt())
        }
        page.addView(subtitle, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = AuthUi.dp(this@LoginActivity, 26)
        })

        googleMessage = AuthUi.message(this).apply {
            setTextColor(0xFFB32645.toInt())
        }
        page.addView(googleMessage, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = AuthUi.dp(this@LoginActivity, 8)
        })

        googleButton = AuthUi.socialButton(this, "المتابعة باستخدام Google", "G").apply {
            textSize = 16f
            setTextColor(0xFF202124.toInt())
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = AuthUi.dp(this@LoginActivity, 16).toFloat()
                setStroke(AuthUi.dp(this@LoginActivity, 1), 0xFFDADCE0.toInt())
            }
            elevation = AuthUi.dp(this@LoginActivity, 2).toFloat()
            setOnClickListener { beginGoogleSignIn() }
        }
        page.addView(googleButton, LinearLayout.LayoutParams(-1, AuthUi.dp(this, 58)))

        val privacy = TextView(this).apply {
            text = "سياسة الخصوصية"
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(0xFF5B45C6.toInt())
            setPadding(
                AuthUi.dp(this@LoginActivity, 18),
                AuthUi.dp(this@LoginActivity, 18),
                AuthUi.dp(this@LoginActivity, 18),
                AuthUi.dp(this@LoginActivity, 10)
            )
            setOnClickListener {
                startActivity(Intent(this@LoginActivity, LegalActivity::class.java)
                    .putExtra("legal_page", "privacy"))
            }
        }
        page.addView(privacy, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = AuthUi.dp(this@LoginActivity, 18)
        })

        root.addView(page, LinearLayout.LayoutParams(-1, -2))
        setContentView(root)
    }

    override fun onDestroy() {
        executor.shutdown()
        super.onDestroy()
    }
}
