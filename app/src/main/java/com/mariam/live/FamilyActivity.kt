package com.mariam.live

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

class FamilyActivity : Activity() {
    private val executor = Executors.newSingleThreadExecutor()
    private val green = Color.rgb(37, 166, 112)
    private val ink = Color.rgb(35, 45, 39)
    private val muted = Color.rgb(125, 132, 140)
    private lateinit var body: LinearLayout
    private var myFamily: JSONObject? = null
    private var familyMembers = JSONArray()
    private var canCreate = false

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun shape(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }
    private fun text(value: String, size: Float, color: Int = ink, bold: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            gravity = Gravity.CENTER_VERTICAL
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }
    private fun actionButton(value: String, primary: Boolean = true) =
        TextView(this).apply {
            text = value
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(if (primary) Color.WHITE else green)
            background = shape(if (primary) green else Color.rgb(232, 247, 239), 12)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            isClickable = true
        }
    private fun gap(parent: LinearLayout, height: Int) {
        parent.addView(View(this), LinearLayout.LayoutParams(1, dp(height)))
    }
    private fun token(): String? = getSharedPreferences("MariamLive", MODE_PRIVATE)
        .getString("token", null)

    private fun call(path: String, method: String = "GET", payload: JSONObject = JSONObject(),
                     callback: (AuthApi.Result?) -> Unit) {
        executor.execute {
            val result = try {
                val t = token() ?: throw IllegalStateException("يرجى تسجيل الدخول من جديد")
                when (method) {
                    "POST" -> AuthApi.post(path, payload, t)
                    else -> AuthApi.get(path, t)
                }
            } catch (e: Exception) {
                AuthApi.Result(0, JSONObject().put("error", e.message ?: "تعذر الاتصال"))
            }
            runOnUiThread { callback(result) }
        }
    }
    private fun message(result: AuthApi.Result?): String {
        val json = result?.body ?: return "تعذر الاتصال بالخادم"
        return json.optString("message").takeIf { it.isNotBlank() && it != "null" }
            ?: json.optString("error").takeIf { it.isNotBlank() && it != "null" }
            ?: "تم تنفيذ الطلب"
    }
    private fun familyObject(json: JSONObject?): JSONObject? {
        if (json == null) return null
        val direct = json.optJSONObject("family") ?: json.optJSONObject("my_family")
        if (direct != null) return direct
        val data = json.optJSONObject("data")
        return data?.optJSONObject("family")
            ?: data?.takeIf { it.has("id") && it.has("name") }
            ?: json.takeIf { it.has("id") && it.has("name") }
    }

    private fun refresh() {
        body.removeAllViews()
        body.addView(text("جارٍ تحميل بيانات العائلة...", 14f, muted))
        call("/api/families/me") { mine ->
            myFamily = if (mine != null && mine.status in 200..299) familyObject(mine.body) else null
            familyMembers = if (mine != null && mine.status in 200..299)
                mine.body?.optJSONArray("members")
                    ?: mine.body?.optJSONObject("data")?.optJSONArray("members")
                    ?: JSONArray()
                else JSONArray()
            call("/api/families") { listing ->
                if (listing == null || listing.status !in 200..299) {
                    body.removeAllViews()
                    body.addView(text("تعذر تحميل العوائل: " + message(listing), 14f, muted))
                    gap(body, 12)
                    body.addView(actionButton("إعادة المحاولة").apply { setOnClickListener { refresh() } })
                    return@call
                }
                val json = listing.body
                val eligibility = json.optJSONObject("eligibility")
                canCreate = json.optBoolean("can_create",
                    eligibility?.optBoolean("can_create", false) ?: false) &&
                    !(eligibility?.optBoolean("already_created_family", false) ?: false)
                val rows = json.optJSONArray("families")
                    ?: json.optJSONObject("data")?.optJSONArray("families")
                    ?: JSONArray()
                render(rows)
            }
        }
    }

    private fun render(rows: JSONArray) {
        body.removeAllViews()
        val mine = myFamily
        if (mine != null) {
            renderMine(mine)
            return
        }
        body.addView(text("العوائل", 25f, ink, true))
        gap(body, 5)
        body.addView(text("اكتشف العوائل واطلب الانضمام إلى إحداها", 13f, muted))
        gap(body, 16)
        if (canCreate) {
            val createFamilyButton = actionButton("＋ إنشاء عائلة")
            body.addView(createFamilyButton, LinearLayout.LayoutParams(-1, dp(48)))
            createFamilyButton.setOnClickListener { createDialog() }
            gap(body, 14)
        } else {
            val hint = text("إنشاء العائلة متاح لمالك وكالة معتمدة أو صاحب SVIP فعال", 12f, muted)
            hint.background = shape(Color.WHITE, 12)
            hint.setPadding(dp(12), dp(12), dp(12), dp(12))
            body.addView(hint)
            gap(body, 14)
        }
        if (rows.length() == 0) {
            body.addView(text("لا توجد عوائل متاحة حالياً", 14f, muted))
            return
        }
        for (i in 0 until rows.length()) {
            val f = rows.optJSONObject(i) ?: continue
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = shape(Color.WHITE, 17)
                setPadding(dp(15), dp(14), dp(15), dp(14))
            }
            card.addView(text("♛  " + f.optString("name", "عائلة"), 17f, ink, true))
            gap(card, 6)
            card.addView(text("المستوى " + f.optInt("level", 1) + "  •  " +
                f.optLong("points", 0) + " نقطة", 12f, muted))
            val familyCode = f.optString("family_code")
            if (familyCode.isNotBlank()) card.addView(text("رمز العائلة: " + familyCode, 12f, muted))
            gap(card, 11)
            val join = actionButton("طلب انضمام", false)
            card.addView(join, LinearLayout.LayoutParams(-1, dp(43)))
            val id = f.optLong("id", f.optLong("family_id", 0))
            join.setOnClickListener {
                if (id <= 0) {
                    Toast.makeText(this, "معرّف العائلة غير صالح", Toast.LENGTH_SHORT).show()
                } else {
                    join.isEnabled = false
                    call("/api/families/" + id + "/requests", "POST") { result ->
                        Toast.makeText(this, message(result), Toast.LENGTH_LONG).show()
                        join.isEnabled = true
                        if (result != null && result.status in 200..299) refresh()
                    }
                }
            }
            body.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
        }
    }

    private fun promptPublicId(title: String, hint: String, onSubmit: (String) -> Unit) {
        val field = EditText(this).apply { this.hint = hint; maxLines = 1 }
        AlertDialog.Builder(this).setTitle(title).setView(field)
            .setNegativeButton("إلغاء", null)
            .setPositiveButton("متابعة") { _, _ ->
                val value = field.text.toString().trim()
                if (value.isNotBlank()) onSubmit(value)
                else Toast.makeText(this, "أدخل ID المستخدم", Toast.LENGTH_SHORT).show()
            }.show()
    }

    private fun postFamilyAction(path: String, payload: JSONObject, successRefresh: Boolean = true) {
        call(path, "POST", payload) { result ->
            Toast.makeText(this, message(result), Toast.LENGTH_LONG).show()
            if (result != null && result.status in 200..299 && successRefresh) refresh()
        }
    }

    private fun showJoinRequests(familyId: Long) {
        call("/api/families/" + familyId + "/requests") { result ->
            if (result == null || result.status !in 200..299) {
                Toast.makeText(this, message(result), Toast.LENGTH_LONG).show()
                return@call
            }
            val requests = result.body?.optJSONArray("requests") ?: JSONArray()
            if (requests.length() == 0) {
                AlertDialog.Builder(this).setTitle("طلبات الانضمام")
                    .setMessage("لا توجد طلبات معلقة حالياً").setPositiveButton("حسناً", null).show()
                return@call
            }
            val labels = Array(requests.length()) { i ->
                val r = requests.optJSONObject(i) ?: JSONObject()
                r.optString("display_name").ifBlank {
                    r.optString("username").ifBlank { r.optString("public_id", "مستخدم") }
                } + "  •  " + r.optString("public_id")
            }
            AlertDialog.Builder(this).setTitle("طلبات الانضمام")
                .setItems(labels) { _, which ->
                    val request = requests.optJSONObject(which) ?: return@setItems
                    val requestId = request.optLong("id")
                    AlertDialog.Builder(this).setTitle(labels[which])
                        .setItems(arrayOf("قبول الطلب", "رفض الطلب")) { _, action ->
                            postFamilyAction("/api/families/requests/" + requestId + "/respond",
                                JSONObject().put("action", if (action == 0) "approve" else "reject"))
                        }.setNegativeButton("إلغاء", null).show()
                }.setPositiveButton("إغلاق", null).show()
        }
    }

    private fun renderMine(f: JSONObject) {
        body.addView(text("عائلتي", 25f, ink, true))
        gap(body, 14)
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = shape(Color.WHITE, 18)
            setPadding(dp(17), dp(17), dp(17), dp(17))
        }
        card.addView(text("♛  " + f.optString("name", "عائلتي"), 21f, ink, true))
        gap(card, 8)
        card.addView(text("المستوى: " + f.optInt("level", 1), 14f, muted))
        card.addView(text("النقاط: " + f.optLong("points", 0), 14f, muted))
        val code = f.optString("family_code")
        if (code.isNotBlank()) card.addView(text("رمز العائلة: " + code, 14f, muted))
        body.addView(card, LinearLayout.LayoutParams(-1, -2))
        gap(body, 17)
        body.addView(text("أعضاء العائلة", 18f, ink, true))
        gap(body, 8)
        val familyId = f.optLong("id")
        val myRole = f.optString("role")
        val isOwner = myRole == "owner"
        val isManager = isOwner || myRole == "deputy"
        val members = f.optJSONArray("members")
            ?: f.optJSONObject("data")?.optJSONArray("members")
            ?: familyMembers
        if (members.length() == 0) {
            body.addView(text("تفاصيل الأعضاء غير موجودة في استجابة الخادم", 12f, muted))
        } else {
            for (i in 0 until members.length()) {
                val m = members.optJSONObject(i) ?: continue
                val targetRole = m.optString("role")
                val roleLabel = when (targetRole) {
                    "owner" -> "القائد"
                    "deputy" -> "نائب"
                    else -> "عضو"
                }
                val name = m.optString("display_name",
                    m.optString("username", m.optString("public_id", "عضو")))
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                row.addView(text("• " + name + " — " + roleLabel, 14f, ink),
                    LinearLayout.LayoutParams(0, dp(44), 1f))
                val publicId = m.optString("public_id")
                val canRemoveTarget = isManager && targetRole != "owner" &&
                    (isOwner || targetRole == "member") && publicId.isNotBlank()
                if (canRemoveTarget) {
                    val remove = actionButton("إزالة", false).apply {
                        textSize = 12f
                        setPadding(dp(12), dp(7), dp(12), dp(7))
                        setTextColor(Color.rgb(190, 45, 60))
                        background = shape(Color.rgb(255, 235, 238), 9)
                    }
                    remove.setOnClickListener {
                        AlertDialog.Builder(this@FamilyActivity)
                            .setTitle("إزالة عضو")
                            .setMessage("هل تريد إزالة " + name + " من العائلة؟")
                            .setNegativeButton("إلغاء", null)
                            .setPositiveButton("إزالة") { _, _ ->
                                postFamilyAction(
                                    "/api/families/" + familyId + "/members/remove",
                                    JSONObject().put("public_id", publicId)
                                )
                            }.show()
                    }
                    row.addView(remove)
                }
                body.addView(row)
                gap(body, 5)
            }
        }
        if (isManager && familyId > 0) {
            gap(body, 14)
            val requestsButton = actionButton("طلبات الانضمام", false)
            body.addView(requestsButton, LinearLayout.LayoutParams(-1, dp(44)))
            requestsButton.setOnClickListener { showJoinRequests(familyId) }
        }
        if (isOwner && familyId > 0) {
            gap(body, 8)
            val deputyButton = actionButton("إدارة النواب", false)
            body.addView(deputyButton, LinearLayout.LayoutParams(-1, dp(44)))
            deputyButton.setOnClickListener {
                AlertDialog.Builder(this).setTitle("إدارة النواب")
                    .setItems(arrayOf("تعيين نائب", "عزل نائب")) { _, which ->
                        promptPublicId(if (which == 0) "تعيين نائب" else "عزل نائب", "Public ID") { publicId ->
                            postFamilyAction("/api/families/" + familyId + "/deputies",
                                JSONObject().put("public_id", publicId)
                                    .put("action", if (which == 0) "appoint" else "remove"))
                        }
                    }.setNegativeButton("إلغاء", null).show()
            }
            gap(body, 8)
            val transferButton = actionButton("نقل قيادة العائلة", false)
            body.addView(transferButton, LinearLayout.LayoutParams(-1, dp(44)))
            transferButton.setOnClickListener {
                promptPublicId("نقل القيادة إلى نائب", "Public ID للنائب") { publicId ->
                    AlertDialog.Builder(this).setTitle("تأكيد نقل القيادة")
                        .setMessage("بعد النقل ستصبح عضواً عادياً ولن تعود قائداً.")
                        .setNegativeButton("إلغاء", null)
                        .setPositiveButton("نقل القيادة") { _, _ ->
                            postFamilyAction("/api/families/" + familyId + "/transfer-leadership",
                                JSONObject().put("public_id", publicId))
                        }.show()
                }
            }
        }
        gap(body, 18)
        val refreshButton = actionButton("تحديث البيانات", false)
        body.addView(refreshButton, LinearLayout.LayoutParams(-1, dp(46)))
        refreshButton.setOnClickListener { refresh() }
        gap(body, 10)
        val leave = actionButton("مغادرة العائلة", false).apply {
            setTextColor(Color.rgb(190, 45, 60))
            background = shape(Color.rgb(255, 235, 238), 12)
        }
        body.addView(leave, LinearLayout.LayoutParams(-1, dp(46)))
        leave.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("مغادرة العائلة")
                .setMessage("هل أنت متأكد من مغادرة العائلة؟ القائد يجب أن ينقل القيادة أولاً.")
                .setNegativeButton("إلغاء", null)
                .setPositiveButton("مغادرة") { _, _ ->
                    call("/api/families/leave", "POST") { result ->
                        Toast.makeText(this, message(result), Toast.LENGTH_LONG).show()
                        if (result != null && result.status in 200..299) refresh()
                    }
                }.show()
        }
    }

    private fun createDialog() {
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
        }
        val name = EditText(this).apply { hint = "اسم العائلة"; maxLines = 1 }
        val description = EditText(this).apply { hint = "وصف العائلة (اختياري)"; minLines = 2 }
        form.addView(name)
        form.addView(description)
        val dialog = AlertDialog.Builder(this).setTitle("إنشاء عائلة")
            .setView(form).setNegativeButton("إلغاء", null)
            .setPositiveButton("إنشاء", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val value = name.text.toString().trim()
                if (value.length !in 3..50) {
                    name.error = "اسم العائلة يجب أن يكون من 3 إلى 50 حرفاً"
                    return@setOnClickListener
                }
                val payload = JSONObject().put("name", value)
                    .put("description", description.text.toString().trim())
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = false
                call("/api/families", "POST", payload) { result ->
                    Toast.makeText(this, message(result), Toast.LENGTH_LONG).show()
                    dialog.dismiss()
                    if (result != null && result.status in 200..299) refresh()
                }
            }
        }
        dialog.show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.WHITE
        window.navigationBarColor = Color.WHITE
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setBackgroundColor(Color.rgb(248, 250, 248))
        }
        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = ColorDrawableCompat.white()
        }
        val back = text("‹", 30f, green, true).apply {
            gravity = Gravity.CENTER
            setOnClickListener { finish() }
        }
        header.addView(back, LinearLayout.LayoutParams(dp(42), dp(44)))
        header.addView(text("العائلة", 20f, ink, true))
        root.addView(header)
        val scroll = ScrollView(this).apply { isFillViewport = true }
        body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(17), dp(15), dp(17), dp(26))
        }
        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        refresh()
    }

    override fun onDestroy() {
        executor.shutdown()
        super.onDestroy()
    }
}

private object ColorDrawableCompat {
    fun white(): android.graphics.drawable.ColorDrawable =
        android.graphics.drawable.ColorDrawable(Color.WHITE)
}

// Trigger the BAK LIVE Android CI build for this family feature branch.
