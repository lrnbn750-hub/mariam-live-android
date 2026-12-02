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
    private var myFamilyMembers: JSONArray? = null
    private var pendingRequest: JSONObject? = null
    private var canCreate = false
    private var currentUserId = ""
    private var currentPublicId = ""
    private var canManageJoinRequests = false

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
        // Resolve the signed-in account first so member permissions fail closed.
        call("/api/auth/me") { accountResult ->
            val account = if (accountResult != null && accountResult.status in 200..299)
                accountResult.body.optJSONObject("user") else null
            currentUserId = account?.optString("id").orEmpty().takeUnless { it == "null" }.orEmpty()
            currentPublicId = account?.optString("public_id").orEmpty().takeUnless { it == "null" }.orEmpty()
            call("/api/families/me") { mine ->
                myFamily = if (mine != null && mine.status in 200..299) familyObject(mine.body) else null
                myFamilyMembers = if (mine != null && mine.status in 200..299) {
                    mine.body.optJSONArray("members")
                        ?: mine.body.optJSONObject("data")?.optJSONArray("members")
                        ?: myFamily?.optJSONArray("members")
                } else null
                canManageJoinRequests = hasFamilyManagementRole(myFamily, myFamilyMembers)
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
                    eligibility?.optBoolean("can_create", false) ?: false)
                pendingRequest = json.optJSONObject("pending_request")
                val rows = json.optJSONArray("families")
                    ?: json.optJSONObject("data")?.optJSONArray("families")
                    ?: JSONArray()
                render(rows)
                }
            }
        }
    }

    /**
     * Only the family owner or a deputy may see or load join requests.
     * Unknown/missing account or member identifiers deliberately hide the section.
     */
    private fun hasFamilyManagementRole(family: JSONObject?, members: JSONArray?): Boolean {
        if (family == null || currentUserId.isBlank()) return false

        val familyRole = family.optString("my_role", family.optString("role", ""))
            .trim().lowercase()
        if (familyRole == "owner" || familyRole == "deputy") return true

        val ownerId = family.optString("owner_user_id").takeUnless { it == "null" }.orEmpty()
        if (ownerId.isNotBlank() && ownerId == currentUserId) return true

        if (members == null) return false
        for (i in 0 until members.length()) {
            val member = members.optJSONObject(i) ?: continue
            val role = member.optString("role").trim().lowercase()
            if (role != "owner" && role != "deputy") continue

            val userId = member.optString("user_id")
                .ifBlank { member.optString("account_id") }
                .ifBlank { member.optString("member_user_id") }
                .takeUnless { it == "null" }.orEmpty()
            val publicId = member.optString("public_id").takeUnless { it == "null" }.orEmpty()
            val isCurrentMember = member.optBoolean("is_me", false) ||
                (userId.isNotBlank() && userId == currentUserId) ||
                (currentPublicId.isNotBlank() && publicId == currentPublicId)
            if (isCurrentMember) return true
        }
        return false
    }

    private fun render(rows: JSONArray) {
        body.removeAllViews()
        val mine = myFamily
        if (mine != null) {
            renderMine(mine, myFamilyMembers)
            return
        }
        body.addView(text("العوائل", 25f, ink, true))
        gap(body, 5)
        body.addView(text("اكتشف العوائل واطلب الانضمام إلى إحداها", 13f, muted))
        gap(body, 16)
        if (canCreate) {
            val createFamilyButton = actionButton("＋ إنشاء عائلة").apply {
                setOnClickListener { createDialog() }
            }
            body.addView(createFamilyButton, LinearLayout.LayoutParams(-1, dp(48)))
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
            val id = f.optLong("id", f.optLong("family_id", 0))
            val waitingForThisFamily = pendingRequest?.optLong("family_id", -1L) == id && id > 0
            val join = actionButton(
                if (waitingForThisFamily) "طلبك قيد المراجعة" else "طلب انضمام",
                !waitingForThisFamily
            )
            join.isEnabled = !waitingForThisFamily
            card.addView(join, LinearLayout.LayoutParams(-1, dp(43)))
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

    private fun renderMine(f: JSONObject, members: JSONArray?) {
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
        if (members == null || members.length() == 0) {
            body.addView(text("تفاصيل الأعضاء غير موجودة في استجابة الخادم", 12f, muted))
        } else {
            for (i in 0 until members.length()) {
                val m = members.optJSONObject(i) ?: continue
                val role = when (m.optString("role")) {
                    "owner" -> "القائد"
                    "deputy" -> "نائب"
                    else -> "عضو"
                }
                val name = m.optString("display_name",
                    m.optString("username", m.optString("public_id", "عضو")))
                body.addView(text("• " + name + " — " + role, 14f, ink))
                gap(body, 5)
            }
        }
        if (canManageJoinRequests) {
            gap(body, 16)
            body.addView(text("طلبات الانضمام", 18f, ink, true))
            gap(body, 8)
            val requestsBox = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
            }
            body.addView(requestsBox, LinearLayout.LayoutParams(-1, -2))
            loadJoinRequests(f.optLong("id", 0L), requestsBox)
        }

        gap(body, 18)
        val refreshButton = actionButton("تحديث البيانات", false).apply {
            setOnClickListener { refresh() }
        }
        body.addView(refreshButton, LinearLayout.LayoutParams(-1, dp(46)))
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


    private fun loadJoinRequests(familyId: Long, target: LinearLayout) {
        target.removeAllViews()
        if (familyId <= 0L) {
            target.addView(text("تعذر تحديد العائلة", 12f, muted))
            return
        }
        target.addView(text("جارٍ تحميل الطلبات...", 12f, muted))
        call("/api/families/" + familyId + "/requests") { result ->
            target.removeAllViews()
            if (result == null || result.status !in 200..299) {
                target.addView(text("تعذر تحميل طلبات الانضمام: " + message(result), 12f, muted))
                val retry = actionButton("إعادة تحميل الطلبات", false).apply {
                    setOnClickListener { loadJoinRequests(familyId, target) }
                }
                target.addView(retry, LinearLayout.LayoutParams(-1, dp(42)))
                return@call
            }

            val requests = result.body.optJSONArray("requests") ?: JSONArray()
            if (requests.length() == 0) {
                target.addView(text("لا توجد طلبات انضمام جديدة", 13f, muted))
                return@call
            }

            for (i in 0 until requests.length()) {
                val request = requests.optJSONObject(i) ?: continue
                val requestId = request.optLong("id", 0L)
                val displayName = request.optString("display_name").takeIf { it.isNotBlank() }
                    ?: request.optString("username").takeIf { it.isNotBlank() }
                    ?: request.optString("public_id").takeIf { it.isNotBlank() }
                    ?: "مستخدم"
                val publicId = request.optString("public_id")
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    background = shape(Color.WHITE, 13)
                    setPadding(dp(13), dp(11), dp(13), dp(11))
                }
                card.addView(text(displayName, 15f, ink, true))
                if (publicId.isNotBlank()) {
                    card.addView(text("ID: " + publicId, 11f, muted))
                }
                gap(card, 9)
                val actions = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                val approve = actionButton("قبول", true)
                val reject = actionButton("رفض", false).apply {
                    setTextColor(Color.rgb(190, 45, 60))
                    background = shape(Color.rgb(255, 235, 238), 12)
                }
                actions.addView(approve, LinearLayout.LayoutParams(0, dp(42), 1f).apply {
                    marginEnd = dp(5)
                })
                actions.addView(reject, LinearLayout.LayoutParams(0, dp(42), 1f).apply {
                    marginStart = dp(5)
                })
                card.addView(actions)
                target.addView(card, LinearLayout.LayoutParams(-1, -2).apply {
                    bottomMargin = dp(9)
                })

                val respond: (String) -> Unit = { action ->
                    approve.isEnabled = false
                    reject.isEnabled = false
                    val payload = JSONObject().put("action", action)
                    call("/api/families/requests/" + requestId + "/respond", "POST", payload) { response ->
                        Toast.makeText(this, message(response), Toast.LENGTH_LONG).show()
                        if (response != null && response.status in 200..299) {
                            refresh()
                        } else {
                            approve.isEnabled = true
                            reject.isEnabled = true
                        }
                    }
                }
                approve.setOnClickListener {
                    AlertDialog.Builder(this)
                        .setTitle("قبول طلب الانضمام")
                        .setMessage("هل تريد قبول " + displayName + " في العائلة؟")
                        .setNegativeButton("إلغاء", null)
                        .setPositiveButton("قبول") { _, _ -> respond("approve") }
                        .show()
                }
                reject.setOnClickListener {
                    AlertDialog.Builder(this)
                        .setTitle("رفض طلب الانضمام")
                        .setMessage("هل تريد رفض طلب " + displayName + "؟")
                        .setNegativeButton("إلغاء", null)
                        .setPositiveButton("رفض") { _, _ -> respond("reject") }
                        .show()
                }
            }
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
                if (value.length !in 3..30) {
                    name.error = "اسم العائلة يجب أن يكون من 3 إلى 30 حرفاً"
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
