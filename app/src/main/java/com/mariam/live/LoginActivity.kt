package com.mariam.live

import android.app.Activity
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Paint
import android.graphics.Matrix
import android.graphics.drawable.RippleDrawable
import android.graphics.Color
import android.graphics.SurfaceTexture
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.view.SurfaceTexture
import android.widget.FrameLayout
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
    private var loginTexture: TextureView? = null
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

    private fun attachLoginVideo(texture: TextureView) {
        loginTexture = texture
        texture.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(surfaceTexture: SurfaceTexture, width: Int, height: Int) {
                val surface = Surface(surfaceTexture)
                loginSurface = surface
                try {
                    loginPlayer = MediaPlayer().apply {
                        setDataSource(this@LoginActivity, Uri.parse("android.resource://$packageName/${R.raw.mixkit_girl_dancing_in_nightclub_302_hd_ready}"))
                        setSurface(surface)
                        isLooping = true
                        setVolume(0f, 0f)
                        setOnPreparedListener { player ->
                            val videoWidth = player.videoWidth.toFloat()
                            val videoHeight = player.videoHeight.toFloat()
                            if (videoWidth > 0f && videoHeight > 0f && width > 0 && height > 0) {
                                val scale = maxOf(width / videoWidth, height / videoHeight)
                                val scaledWidth = videoWidth * scale
                                val scaledHeight = videoHeight * scale
                                val matrix = Matrix().apply {
                                    setScale(scaledWidth / width, scaledHeight / height, width / 2f, height / 2f)
                                }
                                texture.setTransform(matrix)
                            }
                            player.start()
                        }
                        setOnErrorListener { _, _, _ -> true }
                        prepareAsync()
                    }
                } catch (_: Exception) {
                    loginPlayer?.release()
                    loginPlayer = null
                }
            }
            override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {}
            override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                loginPlayer?.release()
                loginPlayer = null
                loginSurface?.release()
                loginSurface = null
                return true
            }
            override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {}
        }
    }

    private fun px(value: Int) = AuthUi.dp(this, value)

    private fun label(value: CharSequence, size: Float, color: Int, bold: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            gravity = Gravity.CENTER
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }

    private fun pill(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = px(radius).toFloat()
    }

    private fun wrap(top: Int = 0) =
        LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(top) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        actionBar?.hide()

        val ink = 0xFF1C1B29.toInt()
        val muted = 0xFF777A8C.toInt()
        val violet = 0xFF6C5CE7.toInt()
        val soft = 0xFFF3F1FF.toInt()
        val white = Color.WHITE

        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.BLACK
        window.decorView.systemUiVisibility = 0

        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(px(28), px(32), px(28), px(20))
        }

        fun space(weight: Float) =
            page.addView(View(this), LinearLayout.LayoutParams(1, 0, weight))

        space(1f)

        // شارة صغيرة
        val badge = label("●  بث مباشر", 13f, violet, true).apply {
            background = pill(white, 50)
            setPadding(px(16), px(7), px(16), px(7))
        }
        page.addView(badge, LinearLayout.LayoutParams(-2, -2))

        // اسم التطبيق
        val name = SpannableString("BAK LIVE").apply {
            setSpan(ForegroundColorSpan(violet), 4, 8, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        val appName = label(name, 46f, ink).apply {
            typeface = Typeface.create("sans-serif-black", Typeface.NORMAL)
            letterSpacing = 0.03f
            textDirection = View.TEXT_DIRECTION_LTR
        }
        appName.setTextColor(white)
        page.addView(appName, wrap(18))
        page.addView(label("تواصل مع أصدقائك أينما كنت", 15f, white), wrap(6))

        space(1.3f)

        page.addView(label("أهلاً بك", 26f, white, true), wrap(32))
        page.addView(label("خطوة واحدة وتكون معنا", 15f, white), wrap(8))

        googleMessage = AuthUi.message(this).apply { setTextColor(0xFFB32645.toInt()) }
        page.addView(googleMessage, wrap(16))

        val button = AuthUi.socialButton(this, "المتابعة باستخدام Google", "G").apply {
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(ink)
            val shape = pill(white, 30).apply { setStroke(px(1), 0xFFE3E1F0.toInt()) }
            background = RippleDrawable(ColorStateList.valueOf(0x226C5CE7), shape, null)
            elevation = px(4).toFloat()
            setOnClickListener { beginGoogleSignIn() }
        }
        googleButton = button
        page.addView(button, LinearLayout.LayoutParams(-1, px(58)).apply { topMargin = px(12) })

        space(0.7f)

        val privacy = label("سياسة الخصوصية", 13f, white).apply {
            paintFlags = paintFlags or Paint.UNDERLINE_TEXT_FLAG
            setPadding(px(16), px(14), px(16), px(14))
            setOnClickListener {
                startActivity(Intent(this@LoginActivity, LegalActivity::class.java)
                    .putExtra("legal_page", "privacy"))
            }
        }
        page.addView(privacy, LinearLayout.LayoutParams(-2, -2).apply { topMargin = px(16) })

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(Color.TRANSPARENT)
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(page)
        }

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
        }
        val video = TextureView(this)
        root.addView(video, FrameLayout.LayoutParams(-1, -1))
        root.addView(View(this).apply {
            setBackgroundColor(0x77000000)
        }, FrameLayout.LayoutParams(-1, -1))
        root.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
        attachLoginVideo(video)

        // ظهور سلس للعناصر
        for (index in 0 until page.childCount) {
            page.getChildAt(index).apply {
                alpha = 0f
                translationY = px(16).toFloat()
                animate().alpha(1f).translationY(0f)
                    .setStartDelay(index * 45L)
                    .setDuration(450L)
                    .start()
            }
        }
    }

    override fun onDestroy() {
        executor.shutdown()
        loginPlayer?.release()
        loginPlayer = null
        loginSurface?.release()
        loginSurface = null
        super.onDestroy()
    }
}
