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
        if (resultCode != Activity.RESULT_OK || data == null) {
            button.isEnabled = true
            button.text = "المتابعة باستخدام Google"
            AuthUi.showMessage(
                message,
                if (data == null) "لم يرجع Google بيانات الحساب (resultCode=$resultCode). حاول مرة أخرى."
                else "لم يكتمل اختيار حساب Google (resultCode=$resultCode)."
            )
            return
        }

        try {
            val account = GoogleSignIn.getSignedInAccountFromIntent(data).getResult(ApiException::class.java)
            val googleIdToken = account.idToken
            if (googleIdToken.isNullOrBlank()) {
                button.isEnabled = true
                button.text = "المتابعة باستخدام Google"
                AuthUi.showMessage(message, "Google لم يرجع رمز الدخول. تحقق من إعداد Web Client ID وSHA-1 في Firebase.")
                return
            }
            val credential = GoogleAuthProvider.getCredential(googleIdToken, null)
            firebaseAuth.signInWithCredential(credential).addOnCompleteListener(this) { task ->
                if (!task.isSuccessful) {
                    button.isEnabled = true
                    button.text = "المتابعة باستخدام Google"
                    val detail = task.exception?.localizedMessage ?: "سبب غير معروف"
                    AuthUi.showMessage(message, "فشل تحقق Firebase: $detail")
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
            val text = if (error is ApiException) "فشل اختيار حساب Google (رمز " + error.statusCode + "): " + (error.statusMessage ?: "بدون تفاصيل") else "تعذر إكمال تسجيل Google: " + (error.localizedMessage ?: "خطأ غير معروف")
            AuthUi.showMessage(message, text)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(AuthUi.dp(this@LoginActivity, 30), AuthUi.dp(this@LoginActivity, 28),
                AuthUi.dp(this@LoginActivity, 30), AuthUi.dp(this@LoginActivity, 24))
            background = ColorDrawable(Color.TRANSPARENT)
        }

        // Brand area, centered like the reference screen.
        val brand = AuthUi.brand(this, "صوتك وأصدقاؤك وعالمك يبدأ من هنا")
        page.addView(brand, LinearLayout.LayoutParams(-1, AuthUi.dp(this, 190)).apply {
            bottomMargin = AuthUi.dp(this@LoginActivity, 34)
        })

        val intro = TextView(this).apply {
            text = "قم بتسجيل الدخول لإكمال ملفك"
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setShadowLayer(5f, 0f, 2f, 0x99000000.toInt())
            setPadding(0, 0, 0, AuthUi.dp(this@LoginActivity, 16))
        }
        page.addView(intro)

        googleMessage = AuthUi.message(this)
        page.addView(googleMessage)
        googleButton = AuthUi.socialButton(this, "المتابعة باستخدام Google", "G").apply {
            setOnClickListener { beginGoogleSignIn() }
        }
        page.addView(googleButton)

        // Phone login is the only password-based login method.

        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(AuthUi.dp(this@LoginActivity, 18), AuthUi.dp(this@LoginActivity, 18),
                AuthUi.dp(this@LoginActivity, 18), AuthUi.dp(this@LoginActivity, 18))
            background = GradientDrawable().apply {
                setColor(0xCC17152B.toInt())
                cornerRadius = AuthUi.dp(this@LoginActivity, 22).toFloat()
                setStroke(AuthUi.dp(this@LoginActivity, 1), 0x44FFFFFF)
            }
        }
        val formTitle = TextView(this).apply {
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.RIGHT
        }
        form.addView(formTitle)

        val identifierLabel = AuthUi.label(this, "البريد الإلكتروني").apply { setTextColor(Color.WHITE) }
        val identifier = AuthUi.field(this, "أدخل البريد الإلكتروني", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
        val phoneLabel = AuthUi.label(this, "رقم الهاتف").apply { setTextColor(Color.WHITE) }
        val phone = AuthUi.field(this, "+964 7XX XXX XXXX", InputType.TYPE_CLASS_PHONE).apply {
            textDirection = View.TEXT_DIRECTION_LTR
            gravity = Gravity.CENTER_VERTICAL or Gravity.LEFT
        }
        val passwordLabel = AuthUi.label(this, "كلمة المرور").apply { setTextColor(Color.WHITE) }
        val password = AuthUi.field(this, "أدخل كلمة المرور", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        password.textDirection = View.TEXT_DIRECTION_LTR

        form.addView(identifierLabel); form.addView(identifier)
        form.addView(phoneLabel); form.addView(phone)
        form.addView(passwordLabel); form.addView(password)

        val showPassword = CheckBox(this).apply {
            text = "إظهار كلمة المرور"
            textSize = 12f
            setTextColor(Color.WHITE)
            buttonTintList = android.content.res.ColorStateList.valueOf(0xFFB58BFF.toInt())
            setOnCheckedChangeListener { _, checked ->
                val pos = password.selectionStart
                password.inputType = if (checked) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                    else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                password.setSelection(pos.coerceAtLeast(0))
            }
        }
        form.addView(showPassword)
        val message = AuthUi.message(this)
        form.addView(message)
        val submit = AuthUi.primaryButton(this, "تسجيل الدخول")
        form.addView(submit)

        var usePhone = false
        fun choose(phoneMode: Boolean) {
            usePhone = phoneMode
            formTitle.text = if (phoneMode) "تسجيل الدخول برقم الهاتف" else "تسجيل الدخول بالبريد الإلكتروني"
            identifierLabel.visibility = if (phoneMode) View.GONE else View.VISIBLE
            identifier.visibility = if (phoneMode) View.GONE else View.VISIBLE
            phoneLabel.visibility = if (phoneMode) View.VISIBLE else View.GONE
            phone.visibility = if (phoneMode) View.VISIBLE else View.GONE
            message.visibility = View.GONE
            form.visibility = View.VISIBLE
        }
        choose(true)

        submit.setOnClickListener {
            val id = if (usePhone) phone.text.toString().trim().replace(" ", "").replace("-", "")
                else identifier.text.toString().trim()
            val pass = password.text.toString()
            if (id.isBlank() || pass.isBlank()) {
                AuthUi.showMessage(message, "أدخل بيانات الدخول وكلمة المرور")
                return@setOnClickListener
            }
            if (usePhone && !Regex("^\\+?[1-9][0-9]{7,14}$").matches(id)) {
                AuthUi.showMessage(message, "أدخل رقم هاتف دولي صحيحاً، مثال +9647XXXXXXXXX")
                return@setOnClickListener
            }
            submit.isEnabled = false
            submit.text = "جارٍ تسجيل الدخول..."
            message.visibility = View.GONE
            executor.execute {
                try {
                    val endpoint = if (usePhone) "/api/auth/phone/login" else "/api/auth/login"
                    val payload = JSONObject().apply {
                        if (usePhone) put("phone", id) else put("identifier", id)
                        put("password", pass)
                    }
                    val result = AuthApi.post(endpoint, payload)
                    if (result.status in 200..299) {
                        saveSession(result.body)
                        runOnUiThread {
                            startActivity(Intent(this, HomeActivity::class.java).apply {
                                intent.extras?.let { putExtras(it) }
                            })
                            finish()
                        }
                    } else {
                        val ban = result.body.optJSONObject("ban")
                        val isBanned = result.status == 403 &&
                            (result.body.optBoolean("banned") || result.body.optString("code") == "ACCOUNT_BANNED" || ban != null)
                        if (isBanned) {
                            runOnUiThread {
                                startActivity(Intent(this, AccountBannedActivity::class.java).apply {
                                    putExtra("reason", ban?.optString("reason").orEmpty().ifBlank { result.body.optString("reason") })
                                    putExtra("ban_type", ban?.optString("ban_type").orEmpty().ifBlank { result.body.optString("ban_type") })
                                    putExtra("started_at", ban?.optString("created_at").orEmpty().ifBlank { result.body.optString("created_at") })
                                    putExtra("expires_at", ban?.optString("expires_at").orEmpty().ifBlank { result.body.optString("expires_at") })
                                })
                            }
                        } else {
                            val error = when (result.status) {
                                401 -> "بيانات الدخول أو كلمة المرور غير صحيحة"
                                403 -> result.body.optString("error", "هذا الحساب غير نشط")
                                404 -> "الحساب غير موجود"
                                else -> result.body.optString("error", "تعذر تسجيل الدخول")
                            }
                            runOnUiThread { AuthUi.showMessage(message, error); submit.isEnabled = true; submit.text = "تسجيل الدخول" }
                        }
                    }
                } catch (_: Exception) {
                    runOnUiThread {
                        AuthUi.showMessage(message, "تعذر الاتصال بالخادم. تأكد من اتصال الإنترنت.")
                        submit.isEnabled = true
                        submit.text = "تسجيل الدخول"
                    }
                }
            }
        }

        page.addView(form)
        val create = AuthUi.link(this, "ليس لديك حساب؟ أنشئ حساباً جديداً").apply {
            textSize = 13f
            setPadding(0, AuthUi.dp(this@LoginActivity, 3), 0, AuthUi.dp(this@LoginActivity, 2))
            setTextColor(Color.WHITE)
            setOnClickListener {
                startActivity(Intent(this@LoginActivity, RegisterActivity::class.java).apply {
                    putExtra("registration_mode", "phone")
                })
            }
        }
        val forgot = AuthUi.link(this, "نسيت كلمة المرور؟").apply {
            textSize = 13f
            setPadding(0, AuthUi.dp(this@LoginActivity, 2), 0, AuthUi.dp(this@LoginActivity, 2))
            setTextColor(0xFFE0D9F5.toInt())
            setOnClickListener { Toast.makeText(this@LoginActivity, "استعادة كلمة المرور ستُضاف بعد ربط التحقق", Toast.LENGTH_LONG).show() }
        }
        page.addView(create)
        page.addView(forgot)

        val legalLinks = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(AuthUi.dp(this@LoginActivity, 8), AuthUi.dp(this@LoginActivity, 6),
                AuthUi.dp(this@LoginActivity, 8), AuthUi.dp(this@LoginActivity, 6))
            background = GradientDrawable().apply {
                setColor(0x33100D20)
                cornerRadius = AuthUi.dp(this@LoginActivity, 18).toFloat()
            }
        }
        val privacyLink = AuthUi.link(this, "سياسة الخصوصية").apply {
            setTextColor(Color.WHITE)
            setOnClickListener {
                startActivity(Intent(this@LoginActivity, LegalActivity::class.java).putExtra("legal_page", "privacy"))
            }
        }
        val separator = TextView(this).apply {
            text = "  |  "
            textSize = 14f
            setTextColor(0xFFBEB8D0.toInt())
        }
        val termsLink = AuthUi.link(this, "شروط الاستخدام").apply {
            setTextColor(Color.WHITE)
            setOnClickListener {
                startActivity(Intent(this@LoginActivity, LegalActivity::class.java).putExtra("legal_page", "terms"))
            }
        }
        legalLinks.addView(privacyLink)
        legalLinks.addView(separator)
        legalLinks.addView(termsLink)

        val root = FrameLayout(this).apply { setBackgroundColor(0xFF17152B.toInt()) }
        val videoId = resources.getIdentifier("login_background", "raw", packageName)
        if (videoId != 0) {
            val video = TextureView(this)
            root.addView(video, FrameLayout.LayoutParams(-1, -1))
            video.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
                    try {
                        val surface = Surface(texture)
                        loginSurface = surface
                        val player = MediaPlayer()
                        loginPlayer = player
                        player.setSurface(surface)
                        player.setDataSource(this@LoginActivity, Uri.parse("android.resource://$packageName/$videoId"))
                        player.isLooping = true
                        player.setVolume(0f, 0f)
                        player.setOnPreparedListener {
                            try {
                                it.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING)
                                it.start()
                            } catch (_: Exception) { }
                        }
                        player.setOnErrorListener { _, _, _ -> true }
                        player.prepareAsync()
                    } catch (_: Exception) {
                        root.setBackgroundColor(0xFF17152B.toInt())
                    }
                }
                override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {}
                override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
                    loginPlayer?.release(); loginPlayer = null
                    loginSurface?.release(); loginSurface = null
                    return true
                }
                override fun onSurfaceTextureUpdated(texture: SurfaceTexture) {}
            }
        }
        root.addView(View(this).apply { setBackgroundColor(0x660D0B1B) },
            FrameLayout.LayoutParams(-1, -1))
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            addView(page)
            background = ColorDrawable(Color.TRANSPARENT)
        }
        root.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        // Keep legal links anchored near the bottom, matching the reference login screen.
        page.addView(legalLinks, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = AuthUi.dp(this@LoginActivity, 10)
            bottomMargin = AuthUi.dp(this@LoginActivity, 18)
        })
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = 0xFF17152B.toInt()
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
        setContentView(root)
    }

    override fun onDestroy() {
        loginPlayer?.release(); loginPlayer = null
        loginSurface?.release(); loginSurface = null
        executor.shutdown()
        super.onDestroy()
    }
}
