package com.mariam.live
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import android.graphics.CornerPathEffect
import android.view.animation.LinearInterpolator
import kotlin.math.sin

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Bitmap
import android.net.Uri
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.ByteArrayInputStream
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Color
import android.graphics.Shader
import android.graphics.RadialGradient
import android.graphics.LinearGradient
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.view.View
import android.widget.*
import org.json.JSONObject
import java.net.URL
import java.net.HttpURLConnection
import java.util.concurrent.Executors

private class SquareFrame(context: Context) : FrameLayout(context) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val size = MeasureSpec.getSize(widthMeasureSpec)
        val spec = MeasureSpec.makeMeasureSpec(size, MeasureSpec.EXACTLY)
        super.onMeasure(spec, spec)
    }
}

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

internal class NavIconView(context: Context, private val type: Int) : View(context) {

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
            5 -> drawBroadcast(c)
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

    // بث مباشر: شاشة مع رمز البث
    private fun drawBroadcast(c: Canvas) {
        stroke()
        rf.set(2.5f, 5f, 17.5f, 19f)
        c.drawRoundRect(rf, 2.8f, 2.8f, p)
        path.reset()
        path.moveTo(17.5f, 9f)
        path.lineTo(22f, 6.5f)
        path.lineTo(22f, 17.5f)
        path.lineTo(17.5f, 15f)
        c.drawPath(path, p)
        c.drawCircle(10f, 12f, 2.5f, p)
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
    private val executor = Executors.newFixedThreadPool(4)
    private val ink = Color.rgb(35,45,39)
    private val muted = Color.rgb(125,132,140)
    private val gold = Color.rgb(37,166,112)
    private val goldDark = Color.rgb(28,139,94)
    private lateinit var grid: GridLayout
    private lateinit var roomStatus: TextView
    private lateinit var tabsRow: LinearLayout
    private var messagesBadge: TextView? = null
    private var tabMode = 0    // 0 شائع | 1 استكشف | 2 المميزات | 3 أتابعهم
    private var broadcastsOnly = false
    private var chipMode = 0   // 0 الكل | 1 الأكثر مشاهدة | 2 الأكثر تفاعلاً
    private var searchQuery = ""
    private var pendingRoomName = ""
    private val roomImagePicker = 7314
    private val tabsData = listOf(0 to "شائع", 2 to "المميزات", 1 to "استكشف", 3 to "أتابعهم", 4 to "الألعاب")
    private data class RoomItem(val id:String,val name:String,val count:Int,val max:Int,val imageUrl:String?,val roomMode:String="audio",val ownerId:String="",val isPublicStream:Boolean=false,val ownerDisplayName:String="")
    private val liveRooms= mutableListOf<RoomItem>()
    private val followingUserIds = mutableSetOf<String>()
    private var followsLoadInFlight = false
    private var roomsLoadInFlight = false
    private var roomsReloadPending = false
    private var lastCardsSignature = ""
    private fun dp(v:Int)=(v*resources.displayMetrics.density).toInt()
    private fun shape(c:Int,r:Int)=GradientDrawable().apply{setColor(c);cornerRadius=dp(r).toFloat()}
    private fun label(s:String,n:Float,c:Int,b:Boolean=false)=TextView(this).apply{
        text=s;textSize=n;setTextColor(c);gravity=Gravity.CENTER_VERTICAL
        if(b)typeface=Typeface.DEFAULT_BOLD
    }

    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        // طلب إذن إشعارات Android 13+ بعد دخول المستخدم إلى الصفحة الرئيسية.
        PushTokenManager.requestNotificationPermission(this)
        val pageBg=Color.WHITE
        window.statusBarColor=Color.WHITE
        window.navigationBarColor=Color.WHITE
        window.decorView.systemUiVisibility=View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR

        val root=FrameLayout(this).apply{layoutDirection=View.LAYOUT_DIRECTION_RTL;setBackgroundColor(pageBg)}
        val column=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;layoutDirection=View.LAYOUT_DIRECTION_RTL}
        root.addView(column,FrameLayout.LayoutParams(-1,-1))

        // ───────────── الهيدر: العنوان يمين + بحث/غرفتي يسار ─────────────
        val header=FrameLayout(this).apply{
            layoutDirection=View.LAYOUT_DIRECTION_LTR
        }
        fun headerIcon(kind:String,description:String)=LineIcon(this,kind,Color.rgb(31,36,48)).apply{
            setPadding(dp(11),dp(11),dp(11),dp(11))
            background=shape(Color.rgb(244,245,248),23)
            translationY=dp(8).toFloat() // إنزال الزر قليلاً
            contentDescription=description
            isClickable=true
        }
        val searchButton=headerIcon("search","بحث عن غرفة").apply{setOnClickListener{showSearchDialog()}}
        header.addView(searchButton,FrameLayout.LayoutParams(dp(46),dp(46),Gravity.LEFT or Gravity.CENTER_VERTICAL).apply{leftMargin=dp(12)})
        
        val prefs=getSharedPreferences("MariamLive",MODE_PRIVATE)
        val returnRoomButton=headerIcon("mic","العودة إلى غرفتك").apply{
            tag="return_room_button"
            visibility=if(prefs.getString("active_room_id",null).isNullOrBlank())View.GONE else View.VISIBLE
            setOnClickListener{
                val id=prefs.getString("active_room_id",null).orEmpty()
                if(id.isNotBlank())startActivity(Intent(this@HomeActivity,RoomActivity::class.java).putExtra("room_id",id).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
                else visibility=View.GONE
            }
        }
        header.addView(returnRoomButton,FrameLayout.LayoutParams(dp(46),dp(46),Gravity.LEFT or Gravity.CENTER_VERTICAL).apply{leftMargin=dp(64)})
        
        // حاوية علوية بيضاء بزوايا سفلية دائرية، مطابقة للقائمة السفلية.
        val topBar=LinearLayout(this).apply{
            orientation=LinearLayout.VERTICAL
            background=GradientDrawable().apply{
                setColor(Color.WHITE)
                val r=dp(22).toFloat()
                cornerRadii=floatArrayOf(0f,0f,0f,0f,r,r,r,r)
            }
            elevation=dp(10).toFloat()
            setPadding(dp(6),0,dp(6),dp(4))
        }
        topBar.addView(header,LinearLayout.LayoutParams(-1,dp(70)))
        column.addView(topBar,LinearLayout.LayoutParams(-1,-2))

        // ───────────── التبويبات ─────────────
        tabsRow=LinearLayout(this).apply{
            orientation=LinearLayout.HORIZONTAL;layoutDirection=View.LAYOUT_DIRECTION_RTL
        }
        topBar.addView(tabsRow,LinearLayout.LayoutParams(-1,dp(48)))
        buildTabs()

        // ───────────── المحتوى القابل للتمرير ─────────────
        val content=LinearLayout(this).apply{
            orientation=LinearLayout.VERTICAL;layoutDirection=View.LAYOUT_DIRECTION_RTL
            setPadding(dp(12),dp(10),dp(12),dp(110));setBackgroundColor(pageBg)
        }
        val scroll=ScrollView(this).apply{
            isVerticalScrollBarEnabled=false;isFillViewport=false;clipToPadding=false;addView(content)
        }
        column.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))


        grid=GridLayout(this).apply{columnCount=2;useDefaultMargins=false;layoutDirection=View.LAYOUT_DIRECTION_RTL}
        content.addView(grid,LinearLayout.LayoutParams(-1,-2))
        roomStatus=TextView(this).apply{text="جارٍ تحميل الغرف...";textSize=12f;setTextColor(muted);gravity=Gravity.CENTER}
        content.addView(roomStatus,LinearLayout.LayoutParams(-1,dp(42)))

        // القائمة السفلية الجديدة من التصميم المرفوع، مع ربطها بوظائف BAK LIVE الحقيقية.
        val navActive=Color.rgb(31,36,48)
        val navInactive=Color.rgb(176,180,192)
        val navWrap=FrameLayout(this).apply{layoutDirection=View.LAYOUT_DIRECTION_RTL;clipChildren=false;clipToPadding=false}
        val navigation=LinearLayout(this).apply{
            orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER
            layoutDirection=View.LAYOUT_DIRECTION_RTL
            background=GradientDrawable().apply{
                setColor(Color.WHITE)
                val r=dp(22).toFloat()
                cornerRadii=floatArrayOf(r,r,r,r,0f,0f,0f,0f)
            }
            elevation=dp(18).toFloat()
            setPadding(dp(6),dp(4),dp(6),dp(3))
        }
        // ترتيب القائمة من اليسار إلى اليمين، والبث المباشر في المنتصف.
        val navItems=listOf(1 to "الغرف",2 to "استكشاف",5 to "بث مباشر",3 to "دردشة",4 to "أنا")
        val navIcons=mutableListOf<NavIconView>()
        val navLabels=mutableListOf<TextView>()
        fun selectNav(selectedIndex:Int){
            navIcons.forEachIndexed{i,icon->icon.update(if(i==selectedIndex)navActive else navInactive,i==selectedIndex)}
            navLabels.forEachIndexed{i,item->
                item.setTextColor(if(i==selectedIndex)navActive else navInactive)
                item.typeface=if(i==selectedIndex)Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            }
        }
        navItems.forEachIndexed{index,item->
            val itemLayout=LinearLayout(this).apply{
                orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER
                setPadding(0,dp(4),0,dp(2))
            }
            val iconBox=FrameLayout(this)
            val icon=NavIconView(this,item.first)
            navIcons.add(icon)
            iconBox.addView(icon,FrameLayout.LayoutParams(dp(27),dp(27),Gravity.CENTER))
            itemLayout.addView(iconBox,LinearLayout.LayoutParams(dp(40),dp(34)))
            if(item.first==5) iconBox.translationY=dp(3).toFloat()
            val navLabel=label(item.second,12.5f,navInactive).apply{
                gravity=Gravity.CENTER;setPadding(0,dp(3),0,0)
            }
            navLabels.add(navLabel);itemLayout.addView(navLabel)
            itemLayout.setOnClickListener{
                when(item.first){
                    1->{
                        selectNav(index);broadcastsOnly=false
                        tabMode=0;buildTabs();buildCards();loadRooms()
                        scroll.smoothScrollTo(0,0)
                    }
                    2->{
                        selectNav(index);broadcastsOnly=false
                        tabMode=1;buildTabs();buildCards();loadRooms()
                        scroll.smoothScrollTo(0,0)
                    }
                    5->{
                        selectNav(index)
                        // زر البث في المنتصف يفتح شاشة إعداد البث الفعلية.
                        startActivity(Intent(this@HomeActivity,RoomSetupActivity::class.java))
                    }
                    3->{selectNav(index);startActivity(Intent(this@HomeActivity,MessagesActivity::class.java))}
                    4->{selectNav(index);startActivity(Intent(this@HomeActivity,ProfileActivity::class.java))}
                }
            }
            navigation.addView(itemLayout,LinearLayout.LayoutParams(0,-2,1f))
        }
        selectNav(0)
        navWrap.addView(navigation,FrameLayout.LayoutParams(-1,dp(70),Gravity.BOTTOM).apply{bottomMargin=dp(0)})
        root.addView(navWrap,FrameLayout.LayoutParams(-1,dp(70),Gravity.BOTTOM))
        ViewCompat.setOnApplyWindowInsetsListener(navWrap){ view,insets->
            val b=insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            val wrapLp=view.layoutParams
            if(wrapLp.height!=dp(88)+b){wrapLp.height=dp(88)+b;view.layoutParams=wrapLp}
            navigation.translationY= -b.toFloat()
            content.setPadding(dp(12),dp(10),dp(12),dp(106)+b)
            insets
        }
        setContentView(root)
        ViewCompat.requestApplyInsets(navWrap)
        if (intent.getBooleanExtra("open_discover", false)) {
            broadcastsOnly = false
            selectNav(1)
            tabMode = 1
            buildTabs()
            buildCards()
            loadRooms()
        }
        if (intent.getBooleanExtra("open_broadcasts", false)) {
            broadcastsOnly = true
            selectNav(2)
            tabMode = 0
            buildTabs()
            buildCards()
            loadRooms()
        }
        handlePushIntent(intent)
    }

    override fun onNewIntent(newIntent: Intent) {
        super.onNewIntent(newIntent)
        setIntent(newIntent)
        handlePushIntent(newIntent)
    }

    private fun handlePushIntent(pushIntent: Intent?) {
        if (pushIntent?.getBooleanExtra("from_push", false) != true) return
        val screen = pushIntent.getStringExtra("screen").orEmpty().lowercase()
        val type = pushIntent.getStringExtra("type").orEmpty().lowercase()
        val conversationId = (pushIntent.getStringExtra("conversation_id")
            ?: pushIntent.getStringExtra("conversationId")
            ?: pushIntent.getStringExtra("chat_id")).orEmpty()
        val roomId = (pushIntent.getStringExtra("room_id")
            ?: pushIntent.getStringExtra("live_room_id")
            ?: pushIntent.getStringExtra("roomId")
            ?: pushIntent.getStringExtra("broadcast_id")).orEmpty()
        val userId = (pushIntent.getStringExtra("user_id")
            ?: pushIntent.getStringExtra("sender_id")
            ?: pushIntent.getStringExtra("from_user_id")).orEmpty()
        val isMessage = screen == "chat" || screen == "message" ||
            type.contains("message") || type.contains("chat")
        val isLive = screen.contains("live") || type.contains("live") ||
            type.contains("broadcast") || type.contains("stream")
        val destination = when {
            isMessage ->
                Intent(this, DirectChatActivity::class.java)
                    .putExtra("conversation_id", conversationId)
                    .putExtra("other_user_id", userId)
                    .putExtra("other_name", pushIntent.getStringExtra("sender_name").orEmpty())
            (isLive || screen.contains("room") || screen.contains("invite") ||
                type == "gift" || type.contains("room") || type.contains("invite")) && roomId.isNotBlank() ->
                Intent(this, RoomActivity::class.java).putExtra("room_id", roomId)
            (screen == "profile" || type == "follow") && userId.isNotBlank() ->
                Intent(this, ProfileActivity::class.java).putExtra("profile_user_id", userId)
            screen == "agency" || type.contains("agency") ->
                Intent(this, AgencyActivity::class.java)
            else -> null
        }
        // Clear the push marker before navigating so returning to Home cannot reopen it.
        pushIntent.removeExtra("from_push")
        if (destination != null) {
            destination.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
            startActivity(destination)
        }
    }

    override fun onResume(){
        super.onResume()
        // Retry FCM registration when returning to the app after sign-in/network recovery.
        PushTokenManager.sync(this)
        verifyAccount()
        val activeId=getSharedPreferences("MariamLive",MODE_PRIVATE).getString("active_room_id",null)
        window.decorView.findViewWithTag<View>("return_room_button")?.visibility=if(activeId.isNullOrBlank())View.GONE else View.VISIBLE
        if(::grid.isInitialized && ::roomStatus.isInitialized){loadRooms();loadFollowingUsers()}
    }

    /** اربطها بعدد الرسائل غير المقروءة (0 = إخفاء الشارة). */
    fun setMessagesBadge(count:Int){
        messagesBadge?.apply{
            if(count<=0){visibility=View.GONE}
            else{text=if(count>99)"99+" else count.toString();visibility=View.VISIBLE}
        }
    }

    private fun buildTabs(){
        tabsRow.removeAllViews()
        tabsData.forEach{(mode,title)->
            val selected=mode==tabMode
            val col=LinearLayout(this).apply{
                orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER
                isClickable=true;isFocusable=true
                setOnClickListener{
                    tabMode=mode;buildTabs();buildCards()
                }
            }
            val color=if(selected)Color.rgb(31,36,48) else Color.rgb(150,155,168)
            col.addView(TextView(this).apply{
                text=title;textSize=14.5f;gravity=Gravity.CENTER;maxLines=1
                setTextColor(color)
                typeface=if(selected)Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            },LinearLayout.LayoutParams(-2,-2))
            col.addView(View(this).apply{
                background=shape(color,2)
                visibility=if(selected)View.VISIBLE else View.INVISIBLE
            },LinearLayout.LayoutParams(dp(18),dp(3)).apply{topMargin=dp(6)})
            tabsRow.addView(col,LinearLayout.LayoutParams(0,-1,1f))
        }
    }

    private fun buildCards(){
        if(tabMode==4){
            lastCardsSignature="games"
            grid.removeAllViews()
            roomStatus.visibility=View.GONE
            val game=LinearLayout(this).apply{
                orientation=LinearLayout.VERTICAL
                gravity=Gravity.CENTER
                setPadding(dp(14),dp(18),dp(14),dp(18))
                background=GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    intArrayOf(Color.rgb(255,220,92),Color.rgb(255,177,35))).apply{
                    cornerRadius=dp(20).toFloat()
                    setStroke(dp(2),Color.rgb(44,105,190))
                }
                isClickable=true
                setOnClickListener{startActivity(Intent(this@HomeActivity,GreedyGameActivity::class.java))}
            }
            game.addView(TextView(this).apply{text="🥕  🍅  🥬  🌽";textSize=30f;gravity=Gravity.CENTER})
            game.addView(TextView(this).apply{text="Greedy";textSize=22f;setTextColor(Color.rgb(38,45,62));typeface=Typeface.DEFAULT_BOLD;gravity=Gravity.CENTER})
            game.addView(TextView(this).apply{text="لعبة الخضار • العب واربح";textSize=13f;setTextColor(Color.rgb(60,60,60));gravity=Gravity.CENTER})
            game.addView(TextView(this).apply{text="افتح اللعبة ←";textSize=14f;setTextColor(Color.WHITE);typeface=Typeface.DEFAULT_BOLD;gravity=Gravity.CENTER;background=shape(Color.rgb(32,139,101),18);setPadding(dp(18),dp(9),dp(18),dp(9))})
            val params=GridLayout.LayoutParams(GridLayout.spec(0),GridLayout.spec(0,2)).apply{
                width=-1;height=dp(190);setMargins(dp(4),dp(6),dp(4),dp(10))
            }
            grid.addView(game,params)
            return
        }
        val avail=resources.displayMetrics.widthPixels-dp(24)
        val cardW=(avail/2-dp(8)).coerceAtLeast(dp(120))
        var list:List<RoomItem> = liveRooms.filter{it.name.contains(searchQuery,true)}
        list=when(tabMode){
            0->list.sortedByDescending{it.count}
            2->list.filter{!it.imageUrl.isNullOrBlank()}.sortedByDescending{it.count}
            3->list.filter{it.ownerId.isNotBlank() && followingUserIds.contains(it.ownerId)}.sortedByDescending{it.count}
            else->list
        }
        if(broadcastsOnly) list=list.filter{it.isPublicStream}
        list=when(chipMode){
            1->list.sortedByDescending{it.count}
            2->list.sortedByDescending{if(it.max>0)it.count.toFloat()/it.max else 0f}
            else->list
        }
        val cardsSignature = "$tabMode|$chipMode|$searchQuery|" + list.joinToString(";") { "${it.id}:${it.name}:${it.count}:${it.max}:${it.imageUrl.orEmpty()}" }
        if(cardsSignature==lastCardsSignature)return
        lastCardsSignature=cardsSignature
        grid.removeAllViews()
        if(list.isEmpty()){
            roomStatus.visibility=View.VISIBLE
            roomStatus.text=when{
                searchQuery.isNotBlank()->"لا توجد غرف تطابق البحث"
                tabMode==3 && followsLoadInFlight->"جارٍ تحميل الغرف التي تتابعها..."
                tabMode==3 && followingUserIds.isEmpty()->"تابع المذيعين لتظهر غرفهم المباشرة هنا"
                tabMode==3->"لا توجد غرف مباشرة للأشخاص الذين تتابعهم حالياً"
                broadcastsOnly->"لا توجد بثوث مباشرة حالياً"
                else->"لا توجد غرف مباشرة حالياً"
            }
            return
        }
        roomStatus.visibility=View.GONE
        list.forEach{room->
            val cell=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
            val image=SquareFrame(this).apply{
                background=GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf(Color.rgb(73,55,110),Color.rgb(38,34,55))).apply{cornerRadius=dp(18).toFloat()}
                clipToOutline=true
                isClickable=true
                setOnClickListener{
                    if(room.isPublicStream)startActivity(Intent(this@HomeActivity,PublicLiveActivity::class.java)
                        .putExtra("public_stream_id",room.id).putExtra("host_name",room.ownerDisplayName).putExtra("live_title",room.name))
                    else joinRoom(room.id,room.name)
                }
            }
            image.addView(LineIcon(this,"mic",Color.WHITE),FrameLayout.LayoutParams(dp(48),dp(48),Gravity.CENTER))
            if(!room.imageUrl.isNullOrBlank()){
                val cover=ImageView(this).apply{scaleType=ImageView.ScaleType.CENTER_CROP}
                image.addView(cover,FrameLayout.LayoutParams(-1,-1))
                cover.tag=room.imageUrl
                loadRoomCover(cover,room.imageUrl)
            }
            image.addView(View(this).apply{
                background=GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf(Color.TRANSPARENT,0x99000000.toInt()))
            },FrameLayout.LayoutParams(-1,dp(76),Gravity.BOTTOM))
            val live=LinearLayout(this).apply{
                orientation=LinearLayout.HORIZONTAL
                gravity=Gravity.CENTER_VERTICAL
                layoutDirection=View.LAYOUT_DIRECTION_LTR
            }
            live.addView(label(room.count.toString(),14f,Color.WHITE,true).apply{
                gravity=Gravity.CENTER
                setShadowLayer(dp(3).toFloat(),0f,dp(1).toFloat(),0x99000000.toInt())
            })
            live.addView(EqualizerView(this,Color.rgb(45,212,167)),
                LinearLayout.LayoutParams(dp(14),dp(14)).apply{leftMargin=dp(5)})
            image.addView(live,FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM or Gravity.LEFT).apply{
                leftMargin=dp(11);bottomMargin=dp(10)
            })
            val modeText=if(room.isPublicStream)"بث مباشر" else if(room.roomMode=="camera"||room.roomMode=="camera6"||room.roomMode=="video")"فيديو" else "غرفة صوتية"
            image.addView(TextView(this).apply{
                text=modeText;textSize=11f;typeface=Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE);gravity=Gravity.CENTER
                background=GradientDrawable().apply{setColor(0xAA17131F.toInt());cornerRadius=dp(9).toFloat()}
                setPadding(dp(9),dp(4),dp(9),dp(4))
            },FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM or Gravity.RIGHT).apply{
                rightMargin=dp(9);bottomMargin=dp(9)
            })
            cell.addView(image,LinearLayout.LayoutParams(-1,-2))
            cell.addView(label(room.name,14f,ink,true).apply{
                maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END
                gravity=Gravity.CENTER_VERTICAL or Gravity.START
                setPadding(dp(4),dp(8),dp(4),0)
            },LinearLayout.LayoutParams(-1,-2))
            cell.setOnClickListener{
                if(room.isPublicStream)startActivity(Intent(this@HomeActivity,PublicLiveActivity::class.java)
                    .putExtra("public_stream_id",room.id).putExtra("host_name",room.ownerDisplayName).putExtra("live_title",room.name))
                else joinRoom(room.id,room.name)
            }
            grid.addView(cell,GridLayout.LayoutParams().apply{
                width=cardW;height=-2;setMargins(dp(4),dp(5),dp(4),dp(9))
            })
        }
    }

    private fun verifyAccount(){
        val prefs=getSharedPreferences("MariamLive",MODE_PRIVATE)
        val token=prefs.getString("token",null)?:return
        executor.execute{
            try{
                val r=AuthApi.get("/api/auth/me",token)
                if(r.status==401 || r.status==403){
                    val banned=r.body.optBoolean("banned") ||
                        r.body.optString("code")=="ACCOUNT_BANNED"
                    if(banned){
                        runOnUiThread{
                            if(isFinishing || isDestroyed)return@runOnUiThread
                            startActivity(Intent(this,AccountBannedActivity::class.java).apply{
                                putExtra("reason",r.body.optString("reason"))
                                putExtra("ban_type",r.body.optString("ban_type"))
                                putExtra("started_at",r.body.optString("created_at"))
                                putExtra("expires_at",r.body.optString("expires_at"))
                                flags=Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                            })
                            finishAffinity()
                        }
                    }else{
                        prefs.edit().clear().apply()
                        runOnUiThread{if(!isFinishing && !isDestroyed)openLogin()}
                    }
                }
            }catch(_:Exception){}
        }
    }
    private fun loadRooms(){
        val token=getSharedPreferences("MariamLive",MODE_PRIVATE).getString("token",null)
        if(token.isNullOrBlank()){roomStatus.text="سجّل الدخول لعرض الغرف";return}
        if (roomsLoadInFlight) { roomsReloadPending = true; return }
        roomsLoadInFlight = true
        roomStatus.text="جارٍ تحميل الغرف الحقيقية..."
        executor.execute{
            var parsed = mutableListOf<RoomItem>()
            var errorMessage: String? = null
            try{
                val result=AuthApi.get("/api/voice-rooms",token)
                val array=result.body.optJSONArray("rooms")
                if(result.status in 200..299 && array!=null){
                    for(i in 0 until array.length()){
                        val item=array.optJSONObject(i)?:continue
                        parsed.add(RoomItem(
                            item.optString("id"),
                            item.optString("name","غرفة صوتية"),
                            item.optInt("member_count",0),
                            item.optInt("max_members",8),
                            roomImageUrl(item),
                            item.optString("room_mode","audio").lowercase(),
                            roomOwnerId(item)
                        ))
                    }
                } else errorMessage=result.body.optString("error","تعذر تحميل الغرف")
                // Public camera streams are independent from voice rooms; merge both feeds on Home.
                try {
                    val publicResult=AuthApi.get("/api/public-live/streams",token)
                    val publicArray=publicResult.body.optJSONArray("streams")
                    if(publicResult.status in 200..299 && publicArray!=null) {
                        for(i in 0 until publicArray.length()) {
                            val item=publicArray.optJSONObject(i)?:continue
                            val streamId=item.optString("id")
                            if(streamId.isBlank()) continue
                            val hostName=item.optString("host_name").ifBlank { "بث مباشر" }
                            val title=item.optString("title").ifBlank { hostName }
                            parsed.add(RoomItem(
                                streamId,
                                title,
                                item.optInt("viewer_count",0),
                                0,
                                item.optString("avatar_url").takeIf { it.isNotBlank() && it!="null" },
                                "public_camera",
                                item.optString("host_user_id"),
                                true,
                                hostName
                            ))
                        }
                    }
                } catch(_:Exception) { /* Keep voice rooms visible if public-live is temporarily unavailable. */ }
            }catch(_:Exception){ errorMessage="تعذر الاتصال بالخادم" }
            runOnUiThread{
                if (!isFinishing && !isDestroyed) {
                    if (errorMessage == null) {
                        liveRooms.clear();liveRooms.addAll(parsed);buildCards()
                    } else if (liveRooms.isEmpty()) {
                        roomStatus.text=errorMessage
                    }
                }
                roomsLoadInFlight = false
                if (roomsReloadPending && !isFinishing && !isDestroyed) {
                    roomsReloadPending = false
                    loadRooms()
                }
            }        }
    }
    private fun roomOwnerId(item:JSONObject):String {
        val directKeys=listOf("owner_id","host_id","creator_id","user_id","broadcaster_id","created_by")
        for(key in directKeys){
            val value=item.optString(key).trim()
            if(value.isNotBlank() && value!="null" && value!="0") return value
        }
        val nested=item.optJSONObject("owner") ?: item.optJSONObject("host") ?: item.optJSONObject("creator") ?: item.optJSONObject("user")
        if(nested!=null){
            for(key in listOf("id","user_id")){
                val value=nested.optString(key).trim()
                if(value.isNotBlank() && value!="null" && value!="0") return value
            }
        }
        return ""
    }

    /** Load followed accounts and refresh the Followed tab. */
    private fun loadFollowingUsers(){
        val token=getSharedPreferences("MariamLive",MODE_PRIVATE).getString("token",null) ?: return
        if(followsLoadInFlight) return
        followsLoadInFlight=true
        executor.execute{
            val ids=mutableSetOf<String>()
            var ok=false
            try{
                val result=AuthApi.get("/api/follows/me",token)
                if(result.status in 200..299){
                    val array=result.body.optJSONArray("following") ?: org.json.JSONArray()
                    for(i in 0 until array.length()){
                        val entry=array.optJSONObject(i) ?: continue
                        val nested=entry.optJSONObject("user") ?: entry.optJSONObject("profile")
                        val id=listOf("id","user_id","following_id","follower_id").firstNotNullOfOrNull{key->
                            entry.optString(key).trim().takeIf{it.isNotBlank() && it!="null" && it!="0"}
                        } ?: nested?.optString("id")?.trim()?.takeIf{it.isNotBlank() && it!="null" && it!="0"}
                        if(id!=null) ids.add(id)
                    }
                    ok=true
                }
            }catch(_:Exception){}
            runOnUiThread{
                followsLoadInFlight=false
                if(ok && !isFinishing && !isDestroyed){
                    followingUserIds.clear()
                    followingUserIds.addAll(ids)
                    if(tabMode==3) buildCards()
                } else if(tabMode==3) {
                    roomStatus.text="تعذر تحميل قائمة المتابعة، حاول مرة أخرى"
                }
            }
        }
    }
    private fun roomImageUrl(item:JSONObject):String?{
        val image=item.optJSONObject("image")
        val raw=sequenceOf(            item.optString("image_url"),
            item.optString("imageUrl"),
            item.optString("cover_url"),
            item.optString("coverUrl"),
            image?.optString("url").orEmpty()
        ).firstOrNull{it.isNotBlank()&&it!="null"} ?: return null
        return when{
            raw.startsWith("https://",true)->raw
            raw.startsWith("http://",true)->raw
            raw.startsWith("/")->"https://nokiraq.duckdns.org$raw"
            else->"https://nokiraq.duckdns.org/uploads/rooms/$raw"
        }
    }
    private fun loadRoomCover(view:ImageView,imageUrl:String){
        executor.execute{
            var connection:HttpURLConnection?=null
            try{
                connection=(URL(imageUrl).openConnection() as HttpURLConnection).apply{
                    connectTimeout=10000
                    readTimeout=12000
                    instanceFollowRedirects=true
                    setRequestProperty("Accept","image/avif,image/webp,image/png,image/jpeg,*/*")
                    setRequestProperty("User-Agent","MariamLive-Android")
                    connect()
                }
                if(connection.responseCode !in 200..299)throw Exception("HTTP ${connection.responseCode}")
                val bytes=connection.inputStream.use{it.readBytes()}
                val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
                BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
                val maxDimension=720
                var sample=1
                while(bounds.outWidth/sample>maxDimension || bounds.outHeight/sample>maxDimension) sample*=2
                val options=BitmapFactory.Options().apply{
                    inSampleSize=sample
                    inPreferredConfig=Bitmap.Config.RGB_565
                }
                val bitmap=BitmapFactory.decodeByteArray(bytes,0,bytes.size,options)
                    ?: throw Exception("Invalid room image")
                runOnUiThread{
                    if(!isFinishing && !isDestroyed && view.tag==imageUrl) view.setImageBitmap(bitmap)
                    else bitmap.recycle()
                }
            }catch(e:Exception){
                android.util.Log.w("MariamLive","Room cover load failed: $imageUrl",e)
            }finally{connection?.disconnect()}
        }
    }
    private fun joinRoom(id:String,name:String){
        val token=getSharedPreferences("MariamLive",MODE_PRIVATE).getString("token",null)?:return
        executor.execute{
            try{
                val result=AuthApi.post("/api/voice-rooms/$id/join",JSONObject(),token)
                runOnUiThread{
                    if(result.status in 200..299){
                        startActivity(Intent(this,RoomActivity::class.java).putExtra("room_id",id).putExtra("room_name",name))
                    }else Toast.makeText(this,result.body.optString("error","تعذر دخول الغرفة"),Toast.LENGTH_LONG).show()
                }
            }catch(_:Exception){runOnUiThread{Toast.makeText(this,"تعذر الاتصال بالخادم",Toast.LENGTH_SHORT).show()}}
        }
    }
    private fun showSearchDialog(){
        val input=EditText(this).apply{hint="ابحث عن اسم غرفة";setSingleLine(true);setText(searchQuery)}
        android.app.AlertDialog.Builder(this).setTitle("بحث في الغرف الحقيقية").setView(input)
            .setNegativeButton("مسح"){_,_->searchQuery="";buildCards()}
            .setPositiveButton("بحث"){_,_->searchQuery=input.text.toString().trim();buildCards()}.show()
    }
    private fun showCreateRoomDialog(){
        // زر المايك يفتح إعداد البث مباشرة؛ اختيار النوع يتم داخل الصفحة نفسها.
        startActivity(Intent(this, RoomSetupActivity::class.java))
    }
    @Deprecated("Deprecated in Android API; retained for broad device compatibility")
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?){
        super.onActivityResult(requestCode,resultCode,data)
        if(requestCode==roomImagePicker && resultCode==RESULT_OK){
            val uri=data?.data ?: return
            try {
                val flags=data.flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                contentResolver.takePersistableUriPermission(uri, flags and Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch(_:Exception) {}
            startActivity(Intent(this,RoomSetupActivity::class.java)
                .putExtra("room_name",pendingRoomName)
                .putExtra("image_uri",uri.toString()))
        }
    }
    private fun createRoomWithImage(name:String,uri:Uri){
        val token=getSharedPreferences("MariamLive",MODE_PRIVATE).getString("token",null)?:return
        Toast.makeText(this,"جارٍ تجهيز الصورة وإنشاء الغرفة...",Toast.LENGTH_SHORT).show()
        executor.execute{
            try{
                val source=contentResolver.openInputStream(uri)?.use{BitmapFactory.decodeStream(it)} ?: throw Exception("تعذر قراءة الصورة")
                val maxSide=1280
                val scale=minOf(1f,maxSide.toFloat()/maxOf(source.width,source.height))
                val resized=if(scale<1f)Bitmap.createScaledBitmap(source,(source.width*scale).toInt().coerceAtLeast(1),(source.height*scale).toInt().coerceAtLeast(1),true)else source
                val bytes=ByteArrayOutputStream()
                var quality=85
                do{bytes.reset();resized.compress(Bitmap.CompressFormat.JPEG,quality,bytes);quality-=10}while(bytes.size()>3*1024*1024 && quality>=45)
                if(bytes.size()>3*1024*1024)throw Exception("الصورة كبيرة جداً، اختر صورة أصغر")
                val payload=JSONObject().put("name",name).put("max_members",8)
                    .put("image_mime","image/jpeg").put("image_base64",Base64.encodeToString(bytes.toByteArray(),Base64.NO_WRAP))
                if(resized!==source)resized.recycle()
                if(!source.isRecycled)source.recycle()
                val result=AuthApi.post("/api/voice-rooms",payload,token)
                runOnUiThread{
                    if(result.status in 200..299){
                        Toast.makeText(this,"تم إنشاء الغرفة وحفظ صورتها",Toast.LENGTH_LONG).show()
                        loadRooms()
                    }else{
                        Toast.makeText(this,result.body.optString("error","تعذر إنشاء الغرفة"),Toast.LENGTH_LONG).show()
                    }
                }
            }catch(e:Exception){runOnUiThread{Toast.makeText(this,e.message?:"تعذر تجهيز الصورة",Toast.LENGTH_LONG).show()}}
        }
    }

    private fun openLogin(){startActivity(Intent(this,LoginActivity::class.java).apply{flags=Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK});finish()}
    override fun onDestroy(){executor.shutdownNow();super.onDestroy()}

    // ═══════════════════════════ Custom Views ═══════════════════════════

    /** أيقونات خطية للهيدر: search / mic */
    private class LineIcon(context:android.content.Context,private val kind:String,tint:Int):View(context){
        private val p=Paint(Paint.ANTI_ALIAS_FLAG).apply{
            style=Paint.Style.STROKE;strokeWidth=2.1f
            strokeCap=Paint.Cap.ROUND;strokeJoin=Paint.Join.ROUND;color=tint
        }
        override fun onDraw(canvas:Canvas){
            super.onDraw(canvas)
            val w=width-paddingLeft-paddingRight
            val h=height-paddingTop-paddingBottom
            val side=minOf(w,h).toFloat()
            if(side<=0f)return
            canvas.save()
            canvas.translate(paddingLeft+(w-side)/2f,paddingTop+(h-side)/2f)
            canvas.scale(side/24f,side/24f)
            when(kind){
                "search"->{
                    canvas.drawCircle(10.5f,10.5f,6.5f,p)
                    canvas.drawLine(15.4f,15.4f,21f,21f,p)
                }
                "mic"->{
                    canvas.drawRoundRect(RectF(8.8f,2.5f,15.2f,13.5f),3.2f,3.2f,p)
                    canvas.drawArc(RectF(5.3f,7.5f,18.7f,19.5f),0f,180f,false,p)
                    canvas.drawLine(12f,19.5f,12f,22f,p)
                    canvas.drawLine(8.5f,22f,15.5f,22f,p)
                }
                else -> Unit
            }
            canvas.restore()
        }
    }

    /** أيقونات القائمة السفلية الذهبية: home / discover / messages / profile */
    internal class NavIcon(context:android.content.Context,private val kind:String,private val selected:Boolean):View(context){        private val fill=Paint(Paint.ANTI_ALIAS_FLAG).apply{style=Paint.Style.STROKE;strokeWidth=1.8f;strokeCap=Paint.Cap.ROUND;strokeJoin=Paint.Join.ROUND}
        private val line=Paint(Paint.ANTI_ALIAS_FLAG).apply{style=Paint.Style.STROKE;strokeWidth=1.4f;strokeJoin=Paint.Join.ROUND;strokeCap=Paint.Cap.ROUND}
        private val detail=Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(canvas:Canvas){
            super.onDraw(canvas)
            val side=minOf(width,height).toFloat()
            if(side<=0f)return
            canvas.save()
            canvas.translate((width-side)/2f,(height-side)/2f)
            canvas.scale(side/24f,side/24f)
            val top=if(selected)Color.rgb(30,155,105) else Color.rgb(116,132,126)
            val bottom=if(selected)Color.rgb(30,155,105) else Color.rgb(116,132,126)
            fill.shader=LinearGradient(0f,2f,0f,22f,top,bottom,Shader.TileMode.CLAMP)
            line.color=if(selected)Color.rgb(30,155,105) else Color.rgb(116,132,126)
            detail.color=if(selected)Color.rgb(30,155,105) else Color.rgb(116,132,126)
            if(selected){
                val glow=Paint(Paint.ANTI_ALIAS_FLAG).apply{
                    shader=RadialGradient(12f,12f,12f,0x2235B77A,0x0035B77A,Shader.TileMode.CLAMP)
                }
                canvas.drawCircle(12f,12f,12f,glow)
            }
            when(kind){
                "home"->{
                    val house=Path().apply{
                        moveTo(12f,2.8f);lineTo(21.8f,11f);lineTo(19.5f,11f);lineTo(19.5f,20f)
                        quadTo(19.5f,21.2f,18.3f,21.2f);lineTo(5.7f,21.2f)
                        quadTo(4.5f,21.2f,4.5f,20f);lineTo(4.5f,11f);lineTo(2.2f,11f);close()
                    }
                    canvas.drawPath(house,fill);canvas.drawPath(house,line)
                    canvas.drawRoundRect(RectF(9.8f,13.5f,14.2f,21.2f),1.2f,1.2f,detail)
                }
                "discover"->{
                    canvas.drawCircle(12f,12f,9.6f,fill);canvas.drawCircle(12f,12f,9.6f,line)
                    val needle=Path().apply{moveTo(16.2f,7.8f);lineTo(13.4f,13.4f);lineTo(7.8f,16.2f);lineTo(10.6f,10.6f);close()}
                    canvas.drawPath(needle,detail)
                    val dot=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=line.color}
                    canvas.drawCircle(12f,12f,1.2f,dot)
                }
                "messages"->{
                    val tail=Path().apply{moveTo(7.5f,16.5f);lineTo(6.5f,21.3f);lineTo(12.5f,16.5f);close()}
                    canvas.drawPath(tail,fill);canvas.drawPath(tail,line)
                    val body=RectF(2.8f,3.6f,21.2f,17f)
                    canvas.drawRoundRect(body,5f,5f,fill);canvas.drawRoundRect(body,5f,5f,line)
                    for(x in floatArrayOf(8f,12f,16f))canvas.drawCircle(x,10.3f,1.2f,detail)
                }
                "profile"->{
                    val torso=Path().apply{
                        moveTo(4.2f,21f);cubicTo(4.2f,15f,7.5f,13.2f,12f,13.2f)
                        cubicTo(16.5f,13.2f,19.8f,15f,19.8f,21f);close()
                    }
                    canvas.drawPath(torso,fill);canvas.drawPath(torso,line)
                    canvas.drawCircle(12f,7.6f,4.3f,fill);canvas.drawCircle(12f,7.6f,4.3f,line)
                }
            }
            canvas.restore()
        }
    }

    /** الزر المركزي الذهبي البارز: ميكروفون + علامة (+) */
    internal class CreateRoomButton(context:android.content.Context):View(context){
        private val d=resources.displayMetrics.density
        private val ring=Paint(Paint.ANTI_ALIAS_FLAG)
        private val inner=Paint(Paint.ANTI_ALIAS_FLAG)
        private val rim=Paint(Paint.ANTI_ALIAS_FLAG).apply{style=Paint.Style.STROKE;color=Color.WHITE;strokeWidth=2f*d}
        private val iconFill=Paint(Paint.ANTI_ALIAS_FLAG)
        private val iconLine=Paint(Paint.ANTI_ALIAS_FLAG).apply{style=Paint.Style.STROKE;strokeCap=Paint.Cap.ROUND}
        private fun drawMic(c:Canvas,cx:Float,cy:Float,r:Float,color:Int){
            iconFill.color=color;iconLine.color=color;iconLine.strokeWidth=r*0.11f
            c.drawRoundRect(RectF(cx-r*0.17f,cy-r*0.52f,cx+r*0.17f,cy+r*0.10f),r*0.17f,r*0.17f,iconFill)
            c.drawArc(RectF(cx-r*0.34f,cy-r*0.30f,cx+r*0.34f,cy+r*0.38f),0f,180f,false,iconLine)
            c.drawLine(cx,cy+r*0.38f,cx,cy+r*0.54f,iconLine)
            c.drawLine(cx-r*0.18f,cy+r*0.54f,cx+r*0.18f,cy+r*0.54f,iconLine)
        }
        override fun onDraw(canvas:Canvas){
            super.onDraw(canvas)
            val cx=width/2f;val cy=height/2f;val r=minOf(width,height)/2f-1f*d
            ring.shader=LinearGradient(cx-r,cy-r,cx+r,cy+r,Color.rgb(220,250,236),Color.rgb(35,166,112),Shader.TileMode.CLAMP)
            canvas.drawCircle(cx,cy,r,ring)
            inner.shader=LinearGradient(cx,cy-r,cx,cy+r,Color.rgb(53,190,139),Color.rgb(24,139,94),Shader.TileMode.CLAMP)
            canvas.drawCircle(cx,cy,r*0.82f,inner)
            canvas.drawCircle(cx,cy,r*0.82f,rim)
            drawMic(canvas,cx-r*0.04f,cy+r*0.02f+1.2f*d,r,Color.rgb(18,110,75))   // ظل
            drawMic(canvas,cx-r*0.04f,cy+r*0.02f,r,Color.WHITE)
            // علامة +
            val bx=cx+r*0.40f;val by=cy+r*0.40f;val br=r*0.24f
            iconFill.color=Color.WHITE;canvas.drawCircle(bx,by,br,iconFill)
            iconLine.color=Color.rgb(25,139,94);iconLine.strokeWidth=r*0.09f
            canvas.drawLine(bx-br*0.5f,by,bx+br*0.5f,by,iconLine)
            canvas.drawLine(bx,by-br*0.5f,bx,by+br*0.5f,iconLine)
        }
    }

    /** عدد المتواجدين + أيقونة شخص (أعلى يسار البطاقة) */
    private class RoomCountView(context:android.content.Context,private val memberCount:Int):View(context){
        private val d=resources.displayMetrics.density
        private val text=Paint(Paint.ANTI_ALIAS_FLAG).apply{
            color=Color.WHITE;textSize=13f*d;typeface=Typeface.create("sans-serif",Typeface.BOLD)
            setShadowLayer(2f*d,0f,1f*d,0x99000000.toInt())
        }
        private val ic=Paint(Paint.ANTI_ALIAS_FLAG).apply{
            color=Color.WHITE;style=Paint.Style.STROKE;strokeWidth=1.5f*d;strokeCap=Paint.Cap.ROUND
        }
        override fun onDraw(canvas:Canvas){
            super.onDraw(canvas)
            val cy=height/2f
            val label=memberCount.toString()
            canvas.drawText(label,0f,cy-text.ascent()/2f-text.descent()/2f,text)
            val x=text.measureText(label)+5f*d
            canvas.drawCircle(x+5f*d,cy-3f*d,2.6f*d,ic)
            canvas.drawArc(RectF(x,cy+1f*d,x+10f*d,cy+11f*d),180f,180f,false,ic)
        }
    }

    /** أعمدة الإشارة المتحركة (أعلى يمين البطاقة) */
    private class SignalBarsView(context:android.content.Context):View(context){
        private val d=resources.displayMetrics.density
        private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply{
            color=Color.rgb(35,205,226);strokeWidth=3f*d;strokeCap=Paint.Cap.ROUND
        }
        private val started=android.os.SystemClock.uptimeMillis()
        override fun onDraw(canvas:Canvas){
            super.onDraw(canvas)
            val phase=(android.os.SystemClock.uptimeMillis()-started)/180.0
            val bottom=height-1.5f*d
            for(i in 0..2){
                val wave=(kotlin.math.sin(phase+i*1.3)+1.0)/2.0
                val h=((0.35+0.65*wave)*(height-3f*d)).toFloat()
                val x=(2.5f+i*6f)*d
                canvas.drawLine(x,bottom,x,bottom-h,paint)
            }
            postInvalidateDelayed(90)
        }
    }

}