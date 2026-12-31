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
    private val green = Color.rgb(108, 77, 246)   // اللون الرئيسي
    private val ink = Color.rgb(22, 22, 37)
    private val muted = Color.rgb(138, 138, 158)
    private val soft = Color.rgb(246, 245, 251)
    private val pink = Color.rgb(236, 72, 153)
    private val red = Color.rgb(225, 55, 80)
    private lateinit var body: LinearLayout
    private var myFamily: JSONObject? = null
    private var familyMembers = JSONArray()
    private var canCreate = false

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun shape(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }
    private fun gradient(radius: Int, a: Int = green, b: Int = pink) =
        GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(a, b)).apply {
            cornerRadius = dp(radius).toFloat()
        }
    private fun card(radius: Int = 20) = shape(Color.WHITE, radius).apply {
        setStroke(dp(1), Color.rgb(236, 234, 244))
    }
    private fun ripple(bg: GradientDrawable) = android.graphics.drawable.RippleDrawable(
        android.content.res.ColorStateList.valueOf(Color.argb(40, 108, 77, 246)), bg, null)
    private fun text(value: String, size: Float, color: Int = ink, bold: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            gravity = Gravity.CENTER_VERTICAL
            includeFontPadding = true
            if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        }
    private fun actionButton(value: String, primary: Boolean = true) =
        text(value, 14f, if (primary) Color.WHITE else green, true).apply {
            gravity = Gravity.CENTER
            background = ripple(if (primary) gradient(26) else shape(Color.rgb(241, 238, 255), 26))
            setPadding(dp(18), dp(11), dp(18), dp(11))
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

    // ======== التصميم ========
    private val gold = Color.rgb(245, 176, 46)
    private val imageExecutor = Executors.newFixedThreadPool(3)
    private var sortBattle = false
    private var searchQuery = ""
    private var allRows = JSONArray()
    private var podiumBox: LinearLayout? = null
    private var listBox: LinearLayout? = null

    private fun fmt(n: Long): String = when {
        n >= 1_000_000 -> String.format(java.util.Locale.US, "%.1fM", n / 1_000_000.0)
        n >= 1_000 -> String.format(java.util.Locale.US, "%.1fK", n / 1_000.0)
        else -> n.toString()
    }
    private fun scoreOf(f: JSONObject): Long =
        if (sortBattle) f.optLong("battle_points", f.optLong("points", 0)) else f.optLong("points", 0)

    private fun rightText(value: String, size: Float, color: Int = ink, bold: Boolean = false) =
        text(value, size, color, bold).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }

    private fun column(center: Boolean = false) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        if (center) gravity = Gravity.CENTER_HORIZONTAL
    }
    private fun line() = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_LTR
    }
    private fun oneLine(v: TextView) = v.apply {
        maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
    }

    // صورة دائرية بإطار ملوّن
    private fun avatar(f: JSONObject, size: Int, ring: Int): View {
        val frame = FrameLayout(this).apply {
            background = shape(Color.WHITE, size).apply { setStroke(dp(2), ring) }
            setPadding(dp(4), dp(4), dp(4), dp(4))
            layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
        }
        val name = f.optString("name", f.optString("display_name", f.optString("username")))
        frame.addView(text(name.take(1).ifBlank { "♛" }, size / 3f, green, true).apply {
            gravity = Gravity.CENTER; background = shape(Color.rgb(241, 238, 255), size)
        }, FrameLayout.LayoutParams(-1, -1))
        val image = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = shape(Color.TRANSPARENT, size)
            clipToOutline = true
        }
        frame.addView(image, FrameLayout.LayoutParams(-1, -1))
        val url = listOf("avatar", "logo", "image", "avatar_url").map { f.optString(it) }
            .firstOrNull { it.startsWith("http") }
        if (url != null) imageExecutor.execute {
            try {
                val bmp = java.net.URL(url).openStream().use { android.graphics.BitmapFactory.decodeStream(it) }
                runOnUiThread { image.setImageBitmap(bmp) }
            } catch (_: Exception) {}
        }
        return frame
    }

    private fun joinFamily(f: JSONObject, button: View) {
        val id = f.optLong("id", f.optLong("family_id", 0))
        if (id <= 0) {
            Toast.makeText(this, "معرّف العائلة غير صالح", Toast.LENGTH_SHORT).show(); return
        }
        button.isEnabled = false
        call("/api/families/" + id + "/requests", "POST") { result ->
            Toast.makeText(this, message(result), Toast.LENGTH_LONG).show()
            button.isEnabled = true
            if (result != null && result.status in 200..299) refresh()
        }
    }

    private fun sortedFamilies(): List<JSONObject> {
        val list = ArrayList<JSONObject>()
        for (i in 0 until allRows.length()) allRows.optJSONObject(i)?.let { list.add(it) }
        list.sortByDescending { scoreOf(it) }
        return list
    }

    private fun podiumCard(f: JSONObject, rank: Int): View {
        val ring = when (rank) { 1 -> gold; 2 -> Color.rgb(124, 156, 214); else -> Color.rgb(205, 134, 90) }
        val tint = when (rank) {
            1 -> Color.rgb(255, 247, 228); 2 -> Color.rgb(239, 244, 255); else -> Color.rgb(253, 241, 234)
        }
        return column(true).apply {
            background = shape(tint, 22)
            setPadding(dp(6), dp(if (rank == 1) 18 else 12), dp(6), dp(12))
            addView(text(if (rank == 1) "👑" else "#$rank", 16f, ring, true))
            addView(avatar(f, if (rank == 1) 76 else 62, ring))
            gap(this, 8)
            addView(oneLine(text(f.optString("name", "عائلة"), 13f, ink, true)))
            addView(text("🔥 " + fmt(scoreOf(f)), 12f, muted))
            gap(this, 8)
            addView(actionButton("انضمام").apply {
                textSize = 12f; setPadding(dp(14), dp(7), dp(14), dp(7))
                setOnClickListener { joinFamily(f, this) }
            })
        }
    }

    private fun familyRow(f: JSONObject, rank: Int): View {
        val row = line().apply { background = card(); setPadding(dp(12), dp(12), dp(8), dp(12)) }
        row.addView(actionButton("انضمام", false).apply {
            textSize = 12f; setOnClickListener { joinFamily(f, this) }
        })
        val info = column().apply { setPadding(dp(10), 0, dp(10), 0) }
        val count = f.optInt("members_count", f.optInt("member_count", 0))
        val max = f.optInt("max_members", f.optInt("capacity", 0))
        info.addView(oneLine(rightText(f.optString("name", "عائلة"), 15f, ink, true)), LinearLayout.LayoutParams(-1, -2))
        info.addView(rightText("👥 " + count + (if (max > 0) "/$max" else "") + "   🔥 " + fmt(scoreOf(f)), 12f, muted),
            LinearLayout.LayoutParams(-1, -2))
        row.addView(info, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(avatar(f, 54, green))
        row.addView(text(rank.toString(), 15f, muted, true).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(dp(28), -2))
        return row
    }

    private fun refreshLists() {
        val podium = podiumBox ?: return
        val list = listBox ?: return
        podium.removeAllViews(); list.removeAllViews()
        val sorted = sortedFamilies()
        val q = searchQuery.trim().lowercase()
        podium.visibility = if (q.isEmpty() && sorted.isNotEmpty()) View.VISIBLE else View.GONE
        if (q.isEmpty()) for (idx in listOf(2, 0, 1)) {
            val lp = LinearLayout.LayoutParams(0, -2, 1f).apply {
                gravity = Gravity.BOTTOM; setMargins(dp(4), 0, dp(4), 0)
            }
            podium.addView(if (idx < sorted.size) podiumCard(sorted[idx], idx + 1) else View(this), lp)
        }
        var shown = 0
        for (i in (if (q.isEmpty()) 3 else 0) until sorted.size) {
            val f = sorted[i]
            if (q.isNotEmpty() && !f.optString("name").lowercase().contains(q) &&
                !f.optString("family_code").lowercase().contains(q)) continue
            list.addView(familyRow(f, i + 1), LinearLayout.LayoutParams(-1, -2))
            gap(list, 10)
            shown++
        }
        if (shown == 0 && (q.isNotEmpty() || sorted.isEmpty()))
            list.addView(text("لا توجد عوائل", 14f, muted).apply { gravity = Gravity.CENTER },
                LinearLayout.LayoutParams(-1, dp(80)))
    }

    private fun tab(label: String, selected: Boolean, onClick: () -> Unit) =
        text(label, 14f, if (selected) green else muted, true).apply {
            gravity = Gravity.CENTER
            background = shape(if (selected) Color.WHITE else Color.TRANSPARENT, 22)
            elevation = if (selected) dp(2).toFloat() else 0f
            setOnClickListener { onClick() }
        }

    private fun render(rows: JSONArray) {
        body.removeAllViews()
        val mine = myFamily
        if (mine != null) { renderMine(mine); return }
        allRows = rows
        searchQuery = ""

        val search = EditText(this).apply {
            hint = "🔍  ابحث عن عائلة أو رمزها"; textSize = 14f; setSingleLine(true)
            setHintTextColor(muted); setTextColor(ink)
            background = shape(soft, 26)
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setPadding(dp(18), 0, dp(18), 0)
            addTextChangedListener(object : android.text.TextWatcher {
                override fun afterTextChanged(s: android.text.Editable?) {
                    searchQuery = s?.toString() ?: ""; refreshLists()
                }
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            })
        }
        body.addView(search, LinearLayout.LayoutParams(-1, dp(48)))
        gap(body, 12)

        val tabs = line().apply { background = shape(soft, 26); setPadding(dp(4), dp(4), dp(4), dp(4)) }
        fun rebuildTabs() {
            tabs.removeAllViews()
            tabs.addView(tab("ترتيب النزال", sortBattle) { sortBattle = true; rebuildTabs(); refreshLists() },
                LinearLayout.LayoutParams(0, dp(40), 1f))
            tabs.addView(tab("هيبة العائلة", !sortBattle) { sortBattle = false; rebuildTabs(); refreshLists() },
                LinearLayout.LayoutParams(0, dp(40), 1f))
        }
        rebuildTabs()
        body.addView(tabs, LinearLayout.LayoutParams(-1, -2))
        gap(body, 16)

        if (canCreate) {
            val create = actionButton("＋ إنشاء عائلة")
            body.addView(create, LinearLayout.LayoutParams(-1, dp(50)))
            create.setOnClickListener { createDialog() }
            gap(body, 16)
        }
        podiumBox = line()
        body.addView(podiumBox, LinearLayout.LayoutParams(-1, -2))
        gap(body, 16)
        listBox = column()
        body.addView(listBox, LinearLayout.LayoutParams(-1, -2))
        refreshLists()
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
        val hero = column(true).apply {
            background = gradient(28)
            setPadding(dp(18), dp(22), dp(18), dp(18))
        }
        hero.addView(avatar(f, 88, Color.WHITE))
        gap(hero, 10)
        hero.addView(text(f.optString("name", "عائلتي"), 22f, Color.WHITE, true))
        val code = f.optString("family_code")
        if (code.isNotBlank()) hero.addView(text("رمز العائلة: " + code, 13f, Color.argb(220, 255, 255, 255)))
        gap(hero, 14)
        val stats = line().apply { background = shape(Color.argb(45, 255, 255, 255), 18); setPadding(0, dp(10), 0, dp(10)) }
        for ((label, value) in listOf("النقاط" to fmt(f.optLong("points", 0)), "المستوى" to f.optInt("level", 1).toString())) {
            stats.addView(text(value + "\n" + label, 15f, Color.WHITE, true).apply { gravity = Gravity.CENTER },
                LinearLayout.LayoutParams(0, -2, 1f))
        }
        hero.addView(stats, LinearLayout.LayoutParams(-1, -2))
        body.addView(hero, LinearLayout.LayoutParams(-1, -2))
        gap(body, 20)
        body.addView(rightText("أعضاء العائلة", 18f, ink, true), LinearLayout.LayoutParams(-1, -2))
        gap(body, 10)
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
                val row = line().apply { background = card(18); setPadding(dp(12), dp(10), dp(12), dp(10)) }
                val publicId = m.optString("public_id")
                val canRemoveTarget = isManager && targetRole != "owner" &&
                    (isOwner || targetRole == "member") && publicId.isNotBlank()
                if (canRemoveTarget) {
                    val remove = actionButton("إزالة", false).apply {
                        textSize = 12f
                        setTextColor(red)
                        background = ripple(shape(Color.rgb(255, 237, 240), 26))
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
                val info = column().apply { setPadding(dp(10), 0, dp(10), 0) }
                info.addView(oneLine(rightText(name, 15f, ink, true)), LinearLayout.LayoutParams(-1, -2))
                info.addView(rightText(roleLabel, 12f, if (targetRole == "member") muted else green),
                    LinearLayout.LayoutParams(-1, -2))
                row.addView(info, LinearLayout.LayoutParams(0, -2, 1f))
                row.addView(avatar(m, 46, if (targetRole == "owner") gold else green))
                body.addView(row, LinearLayout.LayoutParams(-1, -2))
                gap(body, 8)
            }
        }
        if (isManager && familyId > 0) {
            gap(body, 14)
            val requestsButton = actionButton("طلبات الانضمام", false)
            body.addView(requestsButton, LinearLayout.LayoutParams(-1, dp(50)))
            requestsButton.setOnClickListener { showJoinRequests(familyId) }
        }
        if (isOwner && familyId > 0) {
            gap(body, 8)
            val deputyButton = actionButton("إدارة النواب", false)
            body.addView(deputyButton, LinearLayout.LayoutParams(-1, dp(50)))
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
            body.addView(transferButton, LinearLayout.LayoutParams(-1, dp(50)))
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
        body.addView(refreshButton, LinearLayout.LayoutParams(-1, dp(50)))
        refreshButton.setOnClickListener { refresh() }
        gap(body, 10)
        gap(body, 8)
        val leave = actionButton("مغادرة العائلة", false).apply {
            setTextColor(red)
            background = ripple(shape(Color.rgb(255, 237, 240), 26))
        }
        body.addView(leave, LinearLayout.LayoutParams(-1, dp(50)))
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
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setBackgroundColor(Color.WHITE)
            // يمنع تداخل المحتوى مع شريط الحالة وأزرار النظام
            setOnApplyWindowInsetsListener { v, insets ->
                @Suppress("DEPRECATION")
                v.setPadding(0, insets.systemWindowInsetTop, 0, insets.systemWindowInsetBottom)
                insets
            }
        }
        val header = line().apply { setPadding(dp(12), dp(6), dp(17), dp(6)) }
        header.addView(View(this), LinearLayout.LayoutParams(dp(42), 1))
        header.addView(text("العائلة", 19f, ink, true).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(text("›", 30f, ink).apply {
            gravity = Gravity.CENTER
            background = ripple(shape(soft, 21))
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(dp(42), dp(42)))
        root.addView(header, LinearLayout.LayoutParams(-1, -2))
        val scroll = ScrollView(this).apply { isFillViewport = true }
        body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(dp(17), dp(15), dp(17), dp(26))
        }
        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        root.requestApplyInsets()
        refresh()
    }

    override fun onDestroy() {
        executor.shutdown()
        imageExecutor.shutdown()
        super.onDestroy()
    }
}

// Trigger the BAK LIVE Android CI build for this family feature branch.