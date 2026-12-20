
package com.mariam.live

import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.CornerPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.*
import kotlin.math.sin

// ---------------------------------------------------------------
// بيانات بطاقة البث
// ---------------------------------------------------------------
private data class Broadcast(
    val title: String,
    val emoji: String,
    val label: String,
    val labelColor: Int,
    val count: String,
    val colorTop: Int,
    val colorBottom: Int
)

// ---------------------------------------------------------------
// إطار مربع (الارتفاع = العرض) لصورة البطاقة
// ---------------------------------------------------------------
private class SquareFrame(context: Context) : FrameLayout(context) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val size = MeasureSpec.getSize(widthMeasureSpec)
        val spec = MeasureSpec.makeMeasureSpec(size, MeasureSpec.EXACTLY)
        super.onMeasure(spec, spec)
    }
}

// ---------------------------------------------------------------
// إشارة الـ 3 خطوط المتحركة (Equalizer)
// ---------------------------------------------------------------
private class EqualizerView(context: Context, barColor: Int) : View(context) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = barColor
        style = Paint.Style.FILL
    }
    private val rect = RectF()
    private var phase = 0f

    private val animator = ValueAnimator.ofFloat(0f, (2 * Math.PI).toFloat()).apply {
        duration = 950
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            phase = it.animatedValue as Float
            invalidate()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        animator.start()
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val barCount = 3
        val gap = width * 0.14f
        val barW = (width - gap * (barCount - 1)) / barCount
        for (i in 0 until barCount) {
            val wave = 0.5f + 0.5f * sin(phase + i * 2.2f)
            val h = height * (0.30f + 0.70f * wave)
            val left = i * (barW + gap)
            rect.set(left, height - h, left + barW, height.toFloat())
            canvas.drawRoundRect(rect, barW / 2f, barW / 2f, paint)
        }
    }
}

// ---------------------------------------------------------------
// أيقونات القائمة السفلية (مرسومة بالكود - خطية نظيفة)
// 0 مسلسلات | 1 الغرف | 2 استكشاف | 3 دردشة | 4 أنا
// ---------------------------------------------------------------
private class NavIconView(context: Context, private val type: Int) : View(context) {

    private var tint = Color.GRAY
    private var active = false
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rf = RectF()

    fun update(color: Int, isActive: Boolean) {
        tint = color
        active = isActive
        invalidate()
    }

    private fun stroke() {
        p.reset()
        p.isAntiAlias = true
        p.style = Paint.Style.STROKE
        p.strokeWidth = 1.8f
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
        p.color = tint
    }

    private fun fill() {
        p.reset()
        p.isAntiAlias = true
        p.style = Paint.Style.FILL
        p.color = tint
    }

    override fun onDraw(c: Canvas) {
        val s = width / 24f
        c.save()
        c.scale(s, s)
        when (type) {
            0 -> drawSeries(c)
            1 -> drawRooms(c)
            2 -> drawGamepad(c)
            3 -> drawChat(c)
            else -> drawFace(c)
        }
        c.restore()
    }

    // أنا: وجه
    private fun drawFace(c: Canvas) {
        stroke()
        c.drawCircle(12f, 12f, 9.6f, p)
        fill()
        c.drawCircle(8.9f, 10.4f, 1.15f, p)
        c.drawCircle(15.1f, 10.4f, 1.15f, p)
        stroke()
        rf.set(8f, 9f, 16f, 17f)
        c.drawArc(rf, 28f, 124f, false, p)
    }

    // دردشة: فقاعة
    private fun drawChat(c: Canvas) {
        stroke()
        rf.set(3f, 3.5f, 21f, 18f)
        c.drawOval(rf, p)
        path.reset()
        path.moveTo(8.2f, 16.6f)
        path.lineTo(6.2f, 21f)
        path.lineTo(12.2f, 18f)
        c.drawPath(path, p)
        fill()
        c.drawCircle(9.2f, 10.2f, 1.1f, p)
        c.drawCircle(14.8f, 10.2f, 1.1f, p)
        stroke()
        rf.set(9f, 8.5f, 15f, 14f)
        c.drawArc(rf, 30f, 120f, false, p)
    }

    // استكشاف: يد تحكم
    private fun drawGamepad(c: Canvas) {
        stroke()
        rf.set(2.5f, 6.5f, 21.5f, 18f)
        c.drawRoundRect(rf, 5.5f, 5.5f, p)
        c.drawLine(7.5f, 9.8f, 7.5f, 14.6f, p)
        c.drawLine(5.1f, 12.2f, 9.9f, 12.2f, p)
        c.drawLine(9f, 6.5f, 9f, 4.2f, p)
        c.drawLine(15f, 6.5f, 15f, 4.2f, p)
        fill()
        c.drawCircle(16.2f, 10.9f, 1.05f, p)
        c.drawCircle(18.4f, 13.5f, 1.05f, p)
    }

    // الغرف: سداسي (ممتلئ عند التحديد)
    private fun drawRooms(c: Canvas) {
        path.reset()
        path.moveTo(12f, 2.8f)
        path.lineTo(20.4f, 7.6f)
        path.lineTo(20.4f, 16.4f)
        path.lineTo(12f, 21.2f)
        path.lineTo(3.6f, 16.4f)
        path.lineTo(3.6f, 7.6f)
        path.close()
        if (active) {
            fill()
            p.pathEffect = CornerPathEffect(2.6f)
            c.drawPath(path, p)
            p.reset()
            p.isAntiAlias = true
            p.color = Color.WHITE
            p.style = Paint.Style.STROKE
            p.strokeWidth = 1.9f
            p.strokeCap = Paint.Cap.ROUND
            c.drawLine(8.6f, 12f, 15.4f, 12f, p)
            c.drawLine(10.4f, 9.2f, 13.6f, 9.2f, p)
            c.drawLine(10.4f, 14.8f, 13.6f, 14.8f, p)
        } else {
            stroke()
            p.pathEffect = CornerPathEffect(2.6f)
            c.drawPath(path, p)
            p.pathEffect = null
            c.drawLine(8.6f, 12f, 15.4f, 12f, p)
            c.drawLine(10.4f, 9.2f, 13.6f, 9.2f, p)
            c.drawLine(10.4f, 14.8f, 13.6f, 14.8f, p)
        }
    }

    // مسلسلات: شاشة + زر تشغيل
    private fun drawSeries(c: Canvas) {
        stroke()
        rf.set(6f, 5.5f, 21f, 19.5f)
        c.drawRoundRect(rf, 3.5f, 3.5f, p)
        path.reset()
        path.moveTo(3.2f, 9f)
        path.lineTo(3.2f, 16.5f)
        c.drawPath(path, p)
        path.reset()
        path.moveTo(11.6f, 9.8f)
        path.lineTo(16.6f, 12.5f)
        path.lineTo(11.6f, 15.2f)
        path.close()
        c.drawPath(path, p)
    }
}

class HomeActivity : Activity() {

    // Public reusable bottom-navigation icon used by ProfileActivity.
    class NavIcon(context: Context, kind: String, selected: Boolean) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f * resources.displayMetrics.density
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = if (selected) Color.rgb(25, 125, 72) else Color.rgb(110, 118, 114)
        }
        private val iconKind = kind

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val d = resources.displayMetrics.density
            val sx = width / 24f
            val sy = height / 24f
            canvas.save()
            canvas.scale(sx, sy)
            val p = paint
            when (iconKind) {
                "home" -> {
                    val path = Path().apply {
                        moveTo(3f, 11f); lineTo(12f, 3.5f); lineTo(21f, 11f)
                        moveTo(5.5f, 9.5f); lineTo(5.5f, 20f); lineTo(18.5f, 20f); lineTo(18.5f, 9.5f)
                        moveTo(9.5f, 20f); lineTo(9.5f, 14f); lineTo(14.5f, 14f); lineTo(14.5f, 20f)
                    }
                    canvas.drawPath(path, p)
                }
                "discover" -> {
                    canvas.drawCircle(10.5f, 10.5f, 6.5f, p)
                    canvas.drawLine(15.5f, 15.5f, 21f, 21f, p)
                }
                "messages" -> {
                    val path = Path().apply {
                        moveTo(4f, 5f); quadTo(4f, 3.5f, 6f, 3.5f)
                        lineTo(18f, 3.5f); quadTo(20f, 3.5f, 20f, 5.5f)
                        lineTo(20f, 15f); quadTo(20f, 17f, 18f, 17f)
                        lineTo(10f, 17f); lineTo(5f, 21f); lineTo(6f, 17f)
                        quadTo(4f, 17f, 4f, 15f); close()
                    }
                    canvas.drawPath(path, p)
                    canvas.drawLine(8f, 9f, 16f, 9f, p)
                    canvas.drawLine(8f, 12.5f, 14f, 12.5f, p)
                }
                else -> {
                    canvas.drawCircle(12f, 8f, 4f, p)
                    val path = Path().apply {
                        moveTo(4f, 21f); quadTo(4f, 14f, 12f, 14f)
                        quadTo(20f, 14f, 20f, 21f)
                    }
                    canvas.drawPath(path, p)
                }
            }
            canvas.restore()
        }
    }

    // Green create-room action button used in the profile bottom bar.
    class CreateRoomButton(context: Context) : View(context) {
        private val density = resources.displayMetrics.density
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(35, 183, 112)
            style = Paint.Style.FILL
        }
        private val plusPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = 3.2f * density
            strokeCap = Paint.Cap.ROUND
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f
            val cy = height / 2f
            val radius = minOf(width, height) * 0.46f
            canvas.drawCircle(cx, cy, radius, fillPaint)
            val arm = radius * 0.38f
            canvas.drawLine(cx - arm, cy, cx + arm, cy, plusPaint)
            canvas.drawLine(cx, cy - arm, cx, cy + arm, plusPaint)
        }
    }

    private val purple = Color.rgb(112, 78, 255)
    private val darkPurple = Color.rgb(78, 48, 210)
    private val backgroundColor = Color.rgb(246, 247, 251)
    private val dark = Color.rgb(35, 35, 50)
    private val gray = Color.rgb(135, 137, 153)

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    private fun rounded(color: Int, radius: Int): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }
    }

    private fun gradient(): GradientDrawable {
        return GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(purple, darkPurple)
        ).apply {
            cornerRadius = dp(18).toFloat()
        }
    }

    private fun text(
        value: String,
        size: Float,
        color: Int = dark,
        bold: Boolean = false
    ): TextView {
        return TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            gravity = Gravity.CENTER_VERTICAL
        }
    }

    private fun makeButton(
        value: String,
        color: Int,
        textColor: Int
    ): TextView {
        return text(value, 14f, textColor, true).apply {
            gravity = Gravity.CENTER
            background = rounded(color, 14)
            setPadding(dp(15), dp(10), dp(15), dp(10))
        }
    }

    // فتح غرفة الصوت
    private fun openRoom(roomName: String) {
        val intent = Intent(this, RoomActivity::class.java)
        intent.putExtra("room_name", roomName)
        startActivity(intent)
    }

    // بطاقة بث: صورة مربعة + عدد المتواجدين + 3 خطوط متحركة + شارة النوع + العنوان أسفلها
    private fun buildBroadcastCard(b: Broadcast): LinearLayout {
        val cell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val image = SquareFrame(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(b.colorTop, b.colorBottom)
            ).apply { cornerRadius = dp(20).toFloat() }
            clipToOutline = true
        }

        // رمز البث في الوسط (استبدله بصورة المذيع عند توفرها)
        image.addView(
            TextView(this).apply {
                text = b.emoji
                textSize = 56f
                gravity = Gravity.CENTER
            },
            FrameLayout.LayoutParams(-1, -1)
        )

        // تدرج أسود خفيف أسفل الصورة لوضوح الأرقام
        image.addView(
            View(this).apply {
                background = GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf(Color.TRANSPARENT, 0x88000000.toInt())
                )
            },
            FrameLayout.LayoutParams(-1, dp(70), Gravity.BOTTOM)
        )

        // عدد المتواجدين + الخطوط المتحركة (أسفل اليسار)
        val live = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        live.addView(
            text(b.count, 15f, Color.WHITE, true).apply {
                gravity = Gravity.CENTER
                setShadowLayer(4f, 0f, 1f, 0x66000000)
            }
        )
        live.addView(
            EqualizerView(this, Color.rgb(45, 212, 167)),
            LinearLayout.LayoutParams(dp(14), dp(13)).apply { leftMargin = dp(5) }
        )
        image.addView(
            live,
            FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.LEFT).apply {
                leftMargin = dp(12)
                bottomMargin = dp(10)
            }
        )

        // شارة النوع (أسفل اليمين)
        image.addView(
            TextView(this).apply {
                text = b.label
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                background = rounded(b.labelColor, 10)
                setPadding(dp(11), dp(4), dp(11), dp(4))
            },
            FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.RIGHT).apply {
                rightMargin = dp(10)
                bottomMargin = dp(10)
            }
        )

        cell.addView(image, LinearLayout.LayoutParams(-1, -2))

        cell.addView(
            text(b.title, 14.5f, dark, true).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                gravity = Gravity.CENTER_VERTICAL or Gravity.START
                setPadding(dp(4), dp(9), dp(4), 0)
            },
            LinearLayout.LayoutParams(-1, -2)
        )

        cell.setOnClickListener { openRoom(b.title) }
        return cell
    }

    private fun showProfile(scroll: ScrollView) {
        val profile = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(20), dp(24), dp(20), dp(30))
        }

        profile.addView(text("الملف الشخصي", 24f, dark, true))

        val subtitle = text("إدارة معلومات حسابك في Mariam Live", 13f, gray)
        subtitle.setPadding(0, dp(6), 0, dp(22))
        profile.addView(subtitle)

        val avatar = TextView(this).apply {
            text = "👤"
            textSize = 42f
            gravity = Gravity.CENTER
            background = rounded(Color.rgb(235, 228, 255), 60)
        }
        val avatarParams = LinearLayout.LayoutParams(dp(100), dp(100))
        avatarParams.gravity = Gravity.CENTER_HORIZONTAL
        profile.addView(avatar, avatarParams)

        val prefs = getSharedPreferences("MariamLive", MODE_PRIVATE)
        val displayName = EditText(this).apply {
            hint = "الاسم الظاهر"
            setSingleLine()
            setText(prefs.getString("profile_display_name", ""))
            textSize = 15f
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = rounded(Color.WHITE, 12)
        }
        val nameParams = LinearLayout.LayoutParams(-1, dp(54))
        nameParams.topMargin = dp(22)
        profile.addView(displayName, nameParams)

        val bio = EditText(this).apply {
            hint = "نبذة عنك"
            minLines = 3
            maxLines = 4
            gravity = Gravity.TOP or Gravity.RIGHT
            setText(prefs.getString("profile_bio", ""))
            textSize = 15f
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = rounded(Color.WHITE, 12)
        }
        val bioParams = LinearLayout.LayoutParams(-1, dp(110))
        bioParams.topMargin = dp(12)
        profile.addView(bio, bioParams)

        val save = TextView(this).apply {
            text = "حفظ التعديلات"
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = gradient()
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        val saveParams = LinearLayout.LayoutParams(-1, dp(52))
        saveParams.topMargin = dp(18)
        profile.addView(save, saveParams)

        save.setOnClickListener {
            val nameValue = displayName.text.toString().trim()
            val bioValue = bio.text.toString().trim()
            if (nameValue.length > 30 || bioValue.length > 150) {
                Toast.makeText(
                    this,
                    "الاسم بحد أقصى 30 حرفاً والنبذة 150 حرفاً",
                    Toast.LENGTH_LONG
                ).show()
                return@setOnClickListener
            }
            prefs.edit()
                .putString("profile_display_name", nameValue)
                .putString("profile_bio", bioValue)
                .apply()
            Toast.makeText(this, "تم حفظ التعديلات على هذا الجهاز", Toast.LENGTH_SHORT).show()
        }

        // تسجيل الخروج أسفل رابط/زر حفظ التعديلات مباشرة
        val logout = TextView(this).apply {
            text = "تسجيل الخروج"
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(210, 45, 65))
            background = rounded(Color.rgb(255, 235, 239), 12)
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        val logoutParams = LinearLayout.LayoutParams(-1, dp(52))
        logoutParams.topMargin = dp(12)
        profile.addView(logout, logoutParams)

        logout.setOnClickListener {
            android.app.AlertDialog.Builder(this)
                .setTitle("تسجيل الخروج")
                .setMessage("هل تريد تسجيل الخروج من حسابك؟")
                .setNegativeButton("إلغاء", null)
                .setPositiveButton("خروج") { _, _ -> performLogout() }
                .show()
        }

        scroll.removeAllViews()
        scroll.addView(profile)
        scroll.smoothScrollTo(0, 0)
    }

    private fun performLogout() {
        getSharedPreferences("MariamLive", MODE_PRIVATE)
            .edit()
            .clear()
            .apply()

        val intent = Intent(this, LoginActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        startActivity(intent)
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = backgroundColor
        window.navigationBarColor = Color.WHITE

        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
            View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(backgroundColor)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            overScrollMode = View.OVER_SCROLL_NEVER
        }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(15), dp(18), dp(20))
        }

        // رأس الصفحة
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val logo = TextView(this).apply {
            text = "M"
            textSize = 25f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = gradient()
        }

        header.addView(logo, LinearLayout.LayoutParams(dp(48), dp(48)))

        val brand = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), 0, 0, 0)
        }

        brand.addView(text("Mariam Live", 21f, purple, true))
        brand.addView(text("عالمك.. أصدقاء.. وأصوات", 11f, gray))

        header.addView(brand, LinearLayout.LayoutParams(0, -2, 1f))

        val notification = TextView(this).apply {
            text = "♧"
            textSize = 25f
            gravity = Gravity.CENTER
            background = rounded(Color.WHITE, 15)
        }

        header.addView(notification, LinearLayout.LayoutParams(dp(46), dp(46)))

        notification.setOnClickListener {
            Toast.makeText(this, "الإشعارات قريباً", Toast.LENGTH_SHORT).show()
        }

        content.addView(header)

        // الترحيب
        val welcome = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(28), 0, dp(18))
        }

        welcome.addView(text("مرحباً بك في مريم لايف ❤️", 22f, dark, true))
        welcome.addView(
            text("اكتشف أصدقاء جدد وشاركهم أجمل الأوقات", 13f, gray)
        )

        content.addView(welcome)

        // البطاقة الرئيسية
        val banner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = gradient()
            setPadding(dp(20), dp(19), dp(20), dp(19))
        }

        banner.addView(text("✨ عالمك يبدأ من هنا", 21f, Color.WHITE, true))

        val bannerDescription = text(
            "ادخل الغرف الصوتية وتعرّف على أشخاص جدد",
            13f,
            Color.WHITE
        )

        bannerDescription.setPadding(0, dp(8), 0, dp(15))
        banner.addView(bannerDescription)

        val discoverButton = makeButton(
            "اكتشف الغرف ←",
            Color.WHITE,
            darkPurple
        )

        banner.addView(
            discoverButton,
            LinearLayout.LayoutParams(dp(145), dp(43))
        )

        discoverButton.setOnClickListener {
            scroll.smoothScrollTo(0, dp(650))
        }

        val bannerParams = LinearLayout.LayoutParams(-1, -2)
        bannerParams.bottomMargin = dp(25)
        content.addView(banner, bannerParams)

        // المستخدمون النشطون
        val activeHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        activeHeader.addView(
            text("🟢 متصلون الآن", 18f, dark, true),
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        activeHeader.addView(text("عرض الكل", 12f, purple, true))
        content.addView(activeHeader)

        val usersScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }

        val usersRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(15), 0, dp(22))
        }

        val users = listOf(
            "أحمد" to "أ",
            "سارة" to "س",
            "علي" to "ع",
            "نور" to "ن",
            "محمد" to "م",
            "ليلى" to "ل"
        )

        val avatarColors = listOf(
            0xFFFFD8E5.toInt(),
            0xFFE2D8FF.toInt(),
            0xFFD6F2FF.toInt(),
            0xFFFFE8C8.toInt(),
            0xFFD8F5E5.toInt(),
            0xFFFFDCCD.toInt()
        )

        users.forEachIndexed { index, user ->
            val userColumn = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
            }

            val avatar = TextView(this).apply {
                text = user.second
                textSize = 23f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(purple)
                gravity = Gravity.CENTER
                background = rounded(avatarColors[index], 50)
            }

            userColumn.addView(
                avatar,
                LinearLayout.LayoutParams(dp(57), dp(57))
            )

            userColumn.addView(
                text(user.first, 12f, dark, true).apply {
                    gravity = Gravity.CENTER
                    setPadding(0, dp(6), 0, 0)
                }
            )

            usersRow.addView(
                userColumn,
                LinearLayout.LayoutParams(dp(68), -2)
            )
        }

        usersScroll.addView(usersRow)
        content.addView(usersScroll)

        // عنوان الغرف
        val roomHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        roomHeader.addView(
            text("🎙️ الغرف الصوتية", 19f, dark, true),
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        roomHeader.addView(text("عرض الكل ←", 12f, purple, true))
        content.addView(roomHeader)

        // بطاقات البث (شبكة عمودين)
        val broadcasts = listOf(
            Broadcast("سهرات مريم 🌙", "🌙", "إذاعة", Color.rgb(139, 92, 246), "30", 0xFF3B2A6B.toInt(), 0xFF8E6BD8.toInt()),
            Broadcast("قهوة الصباح ☕", "☕", "دردشة", Color.rgb(34, 197, 94), "41", 0xFFB5651D.toInt(), 0xFFF2B26B.toInt()),
            Broadcast("عالم الموسيقى 🎵", "🎵", "مشاعر", Color.rgb(255, 90, 122), "133", 0xFF1E3A8A.toInt(), 0xFF5AA9F0.toInt()),
            Broadcast("أصدقاء للأبد 💜", "💜", "إذاعة", Color.rgb(139, 92, 246), "64", 0xFFB02A6B.toInt(), 0xFFF58AB5.toInt()),
            Broadcast("ليالي الشعر 📖", "📖", "دردشة", Color.rgb(34, 197, 94), "27", 0xFF1F3B2F.toInt(), 0xFF4FA37F.toInt()),
            Broadcast("وكالة التميز 👑", "👑", "إذاعة", Color.rgb(139, 92, 246), "58", 0xFF6B4A0F.toInt(), 0xFFE9B949.toInt())
        )

        val gridTop = View(this)
        content.addView(gridTop, LinearLayout.LayoutParams(-1, dp(14)))

        broadcasts.chunked(2).forEach { pair ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
            }
            for (i in 0 until 2) {
                val lp = LinearLayout.LayoutParams(0, -2, 1f)
                if (i == 1) lp.marginStart = dp(12)
                if (i < pair.size) {
                    row.addView(buildBroadcastCard(pair[i]), lp)
                } else {
                    row.addView(View(this), lp)
                }
            }
            val rowParams = LinearLayout.LayoutParams(-1, -2)
            rowParams.bottomMargin = dp(16)
            content.addView(row, rowParams)
        }

        scroll.addView(content)

        root.addView(
            scroll,
            LinearLayout.LayoutParams(-1, 0, 1f)
        )

        // ---------------------------------------------------
        // القائمة السفلية: بيضاء مرفوعة بحواف علوية دائرية
        // ---------------------------------------------------
        val navActive = Color.rgb(31, 36, 48)
        val navInactive = Color.rgb(176, 180, 192)

        val navigation = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                val r = dp(22).toFloat()
                cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            }
            elevation = dp(18).toFloat()
            setPadding(dp(6), dp(8), dp(6), dp(6))
        }

        // الترتيب من اليمين لليسار: مسلسلات - الغرف - استكشاف - دردشة - أنا
        val navItems = listOf(
            0 to "مسلسلات",
            1 to "الغرف",
            2 to "استكشاف",
            3 to "دردشة",
            4 to "أنا"
        )

        val navIcons = mutableListOf<NavIconView>()
        val navLabels = mutableListOf<TextView>()

        fun selectTab(selectedIndex: Int) {
            navIcons.forEachIndexed { i, icon ->
                icon.update(if (i == selectedIndex) navActive else navInactive, i == selectedIndex)
            }
            navLabels.forEachIndexed { i, label ->
                label.setTextColor(if (i == selectedIndex) navActive else navInactive)
                label.typeface = if (i == selectedIndex) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            }
        }

        navItems.forEachIndexed { index, item ->

            val itemLayout = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(0, dp(4), 0, dp(2))
            }

            val iconBox = FrameLayout(this)
            val icon = NavIconView(this, item.first)
            navIcons.add(icon)
            iconBox.addView(
                icon,
                FrameLayout.LayoutParams(dp(27), dp(27), Gravity.CENTER)
            )

            // شارة الرقم على أيقونة الدردشة
            if (item.first == 3) {
                iconBox.addView(
                    TextView(this).apply {
                        text = "5"
                        textSize = 11f
                        typeface = Typeface.DEFAULT_BOLD
                        setTextColor(Color.WHITE)
                        gravity = Gravity.CENTER
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            setColor(Color.rgb(255, 69, 58))
                        }
                    },
                    FrameLayout.LayoutParams(dp(19), dp(19), Gravity.TOP or Gravity.LEFT).apply {
                        leftMargin = dp(1)
                        topMargin = dp(-2)
                    }
                )
            }

            // نقطة حمراء على أيقونة أنا
            if (item.first == 4) {
                iconBox.addView(
                    View(this).apply {
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            setColor(Color.rgb(255, 69, 58))
                        }
                    },
                    FrameLayout.LayoutParams(dp(9), dp(9), Gravity.TOP or Gravity.LEFT).apply {
                        leftMargin = dp(3)
                        topMargin = dp(0)
                    }
                )
            }

            itemLayout.addView(iconBox, LinearLayout.LayoutParams(dp(40), dp(32)))

            val label = text(item.second, 11.5f, navInactive, false).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(3), 0, 0)
            }
            navLabels.add(label)
            itemLayout.addView(label)

            itemLayout.setOnClickListener {
                when (item.first) {
                    1 -> {
                        selectTab(index)
                        scroll.removeAllViews()
                        scroll.addView(content)
                        scroll.smoothScrollTo(0, 0)
                    }
                    4 -> {
                        selectTab(index)
                        showProfile(scroll)
                    }
                    else -> Toast.makeText(
                        this@HomeActivity,
                        "${item.second} قريباً",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }

            navigation.addView(
                itemLayout,
                LinearLayout.LayoutParams(0, -2, 1f)
            )
        }

        selectTab(1) // "الغرف" هي الصفحة الافتراضية

        root.addView(
            navigation,
            LinearLayout.LayoutParams(-1, dp(72))
        )

        setContentView(root)
    }
}