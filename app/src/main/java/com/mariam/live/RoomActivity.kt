package com.mariam.live


import android.Manifest
import android.app.Activity
import android.app.PictureInPictureParams
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.provider.MediaStore
import android.view.WindowManager
import android.graphics.*
import android.graphics.drawable.Drawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.PorterDuff
import android.media.Ringtone
import android.media.RingtoneManager
import android.widget.ImageView
import com.airbnb.lottie.LottieAnimationView
import com.airbnb.lottie.LottieDrawable
import android.os.Build
import android.os.Bundle
import android.net.Uri
import android.util.Base64
import android.util.Rational
import java.io.ByteArrayOutputStream
import android.view.Gravity
import android.view.MotionEvent
import io.livekit.android.room.track.LocalAudioTrack
import io.livekit.android.room.track.VideoTrack
import io.livekit.android.renderer.TextureViewRenderer
import livekit.org.webrtc.RendererCommon
import io.livekit.android.room.track.Track
import android.view.inputmethod.EditorInfo
import android.view.View
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import io.livekit.android.LiveKit
import io.livekit.android.room.Room
import io.livekit.android.room.track.DataPublishReliability
import io.livekit.android.events.RoomEvent
import kotlinx.coroutines.*
import com.mariam.live.data.GiftRepository
import com.mariam.live.model.Gift
import com.opensource.svgaplayer.SVGACallback
import com.opensource.svgaplayer.SVGAImageView
import com.opensource.svgaplayer.SVGAParser
import com.opensource.svgaplayer.SVGAVideoEntity
import java.io.ByteArrayInputStream
import java.net.URL
import java.util.Locale
import io.livekit.android.events.collect

class RoomActivity : Activity() {
 private lateinit var room: Room
 private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main)
 private var connected=false; private var leaving=false; private var microphoneEnabled=true; private var isSeated=false
 private var canPublishVideo=false; private var cameraEnabled=false
 private val cameraTracks=HashMap<String,VideoTrack>()
 private val cameraRenderers=HashMap<String,TextureViewRenderer>()
 private val cameraRendererTracks=HashMap<String,VideoTrack>()
 private var handRaised=false; private var isOwner=false; private var ownerSeatSetupDone=false
 private var roomId=""; private var authToken=""; private var currentUserId=""
 private var seats=JSONArray(); private var cameraSeats=JSONArray(); private var hands=JSONArray()
 private var roomMode="audio"; private var cameraSeatCount=0; private var cameraMainUserId=""
 private var lastSeatRenderSignature=""
 private val bg=Color.rgb(241,243,238); private val purple=Color.rgb(83,126,94); private val gold=Color.rgb(83,126,94); private val mutedText=Color.rgb(103,111,101)
 private lateinit var status:TextView; private lateinit var grid:LinearLayout
 private lateinit var roomPage:LinearLayout
 private lateinit var roomTopOverlay:LinearLayout
 private lateinit var roomBackgroundView:ImageView
 private lateinit var roomOverlayLayer:FrameLayout
 private var watchLayer:FrameLayout?=null
 private var pipMiniLayer:LinearLayout?=null
 private var pipModeActive=false
 private var roomResumed=false
 /** 1 second while the room is visible (also PiP / floating window), slower in the background to save battery, data and server load. */
 private fun roomPollDelay():Long=if(roomResumed||pipModeActive||floatingRoomOverlay!=null)ROOM_POLL_MS else ROOM_POLL_BG_MS
 private var floatingRoomOverlay:FrameLayout?=null
 private var pendingFloatingRoomLaunch=false
 private val floatingOverlayRequestCode=7319
 private var watchPlayer:RoomWatchPlayer?=null
 private lateinit var roomBackgroundFillView:ImageView
 private lateinit var ownerAvatarView:ImageView
 private lateinit var ownerNameView:TextView
 private lateinit var ownerIdView:TextView
 private var ownerProfileRequestedForUser=""
 private var roomOwnerUserId=""
 private var currentUserLevel=1
 private var currentRoomLevel=1
 private var currentUserVipLevel=0
 private var roomDataStarted=false   // seats/chat/members polling started (after join succeeded)
 private var seatsLoaded=false       // first seats snapshot received; until then seats show a loading placeholder
 private var followRequestSent=false
 private val memberFollowStates=HashMap<String,Boolean>()
 private var ownerFollowButton:TextView?=null
 private var loadedBackgroundUrl=""
 private var swipeDownX=0f; private var swipeDownY=0f; private var switchingRoom=false
 private var roomSwipeGestureEligible=false
 private var seatRefreshJob:Job?=null
 private var speakerEventsJob:Job?=null
 private val activeSpeakerLevels=HashMap<String,Float>()
 private val speakerWaveViews=HashMap<String,CircularAudioWaveView>()
 private val avatarBitmaps=HashMap<String,Bitmap>()
 private val seatFrameBytes=HashMap<String,ByteArray>()
 private val seatFrameLoading=HashSet<String>()
 private val seatFrameViews=HashMap<String,MutableList<RoyalGifFrame>>()
 private var currentUserEquippedFrameUrl=""
  private val svipLevelsByUser=HashMap<String,Int>()
  private val svipEntryEffectsByUser=HashMap<String,String>()
  private val svipChatBubbleUrlsByUser=HashMap<String,String>()
  private val svipChatBubbleBitmaps=HashMap<String,Bitmap>()
  private val svipChatBubbleLoading=HashSet<String>()
  private val svipProfileLoading=HashSet<String>()
  private val svipProfileLoaded=HashSet<String>()
 private val chatBubbleStylesByUser=HashMap<String,String>()
 private var chatBubbleSelectionRefreshAt=0L
 private var lastRenderedChatSignature=""
 private var lastAnimatedChatKey=""
 private val avatarLoading=HashSet<String>()
 private lateinit var mic:LinearLayout
 private lateinit var micControl:ImageView
 private lateinit var cameraControl:ImageView
 private lateinit var musicButton:LinearLayout
 private var musicMixer:RoomMusicMixer?=null
 private var roomMusicIndicator:View?=null
 private var roomMusicDiscAnimator:android.animation.ObjectAnimator?=null
 private var roomMusicSyncJob:Job?=null
 private var remoteRoomMusicTitle:String?=null
 private lateinit var chatPanel:LinearLayout
 private lateinit var roomComposer:LinearLayout
 private var chatPoll:Job?=null
 private lateinit var chatMessages:LinearLayout
 private lateinit var chatScroll:ScrollView
 private lateinit var chatInput:EditText
 private lateinit var chatIcon:ImageView
 private lateinit var sendButton:TextView
 private lateinit var roomGiftButton:FrameLayout
 private lateinit var roomToolsButton:View
 private lateinit var controlsSpacer:View
 private var composerExpanded=false
 private lateinit var membersButton:LinearLayout
 private lateinit var memberAvatars:LinearLayout
 private var roomMembers=JSONArray()
 private val giftRepository=GiftRepository()
 private var giftPoll:Job?=null
 private var trendHeartbeatJob:Job?=null
 private var trendRefreshJob:Job?=null
 private var trendRequestInFlight=false
 private var trendButton:TextView?=null
 private var trendPoints=0L
 private var trendScoreLoaded=false
 private var trendAnimator:android.animation.ValueAnimator?=null
 private var lastGiftEventId=0L
 private var giftFeedInitialized=false
 private var giftSound:Ringtone?=null
 // ---- Gift combo (sender): floating "xN" button with a countdown ring ----
 private var comboView:FrameLayout?=null
 private var comboRing:ComboRingView?=null
 private var comboCountText:TextView?=null
 private var comboGift:Gift?=null
 private var comboRecipientId=""
 private var comboQty=1
 private var comboCount=0
 private var comboTimer:android.animation.ValueAnimator?=null
 private val comboWindowMs=4000L
 // ---- Gift combo (receiver): repeated gifts merge into one banner ----
 private class ComboBanner(val card:LinearLayout,val sub:TextView,var count:Int,val dismiss:Runnable)
 private val comboBanners=HashMap<String,ComboBanner>()
 private var previousMemberIds:MutableSet<String>?=null
 private var roomMembersLoadInFlight=false
 private data class RoomJoinNotice(val name:String,val level:Int,val userId:String,val avatarUrl:String="",val createdAt:Long=System.currentTimeMillis(),val vipLevel:Int=0,val svipLevel:Int=0,val svipEntryEffectUrl:String="")
 private val joinNotices=ArrayList<RoomJoinNotice>()
 private val pendingJoinToasts=ArrayList<RoomJoinNotice>()
 private var joinToastShowing=false
 private fun dp(v:Int)=(v*resources.displayMetrics.density).toInt()
 /** SVIP badge: metal pill + round "S" emblem + italic SVIPn text. Tier colours grow with the level. Used in chat and on seats. */
 private fun svipBadge(level:Int,textSp:Float,heightDp:Int,withCrown:Boolean=true):View{
  val t=chatBubbleTheme(level)
  val h=dp(heightDp)
  val emblemSize=(h-dp(3)).coerceAtLeast(dp(10))
  return LinearLayout(this).apply{
   orientation=LinearLayout.HORIZONTAL
   gravity=Gravity.CENTER_VERTICAL
   layoutDirection=View.LAYOUT_DIRECTION_LTR
   setPadding(dp(1),0,dp(6),0)
   val base=GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,intArrayOf(t.badgeA,t.badgeB)).apply{
    cornerRadius=h/2f;setStroke(dp(1),t.badgeBorder)
   }
   val gloss=GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,intArrayOf(Color.argb(95,255,255,255),Color.argb(0,255,255,255))).apply{
    cornerRadius=h/2f
   }
   background=android.graphics.drawable.LayerDrawable(arrayOf<Drawable>(base,gloss))
   // round emblem with an S
   addView(TextView(this@RoomActivity).apply{
    text="S";gravity=Gravity.CENTER
    textSize=textSp+1.5f
    setTextColor(t.badgeA)
    typeface=Typeface.create("sans-serif-black",Typeface.BOLD_ITALIC)
    includeFontPadding=false
    background=GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(Color.WHITE,t.badgeBorder,t.badgeB)).apply{
     shape=GradientDrawable.OVAL;setStroke(dp(1),Color.argb(200,255,255,255))
    }
   },LinearLayout.LayoutParams(emblemSize,emblemSize).apply{marginEnd=dp(3)})
   addView(TextView(this@RoomActivity).apply{
    text="SVIP$level"
    textSize=textSp
    setTextColor(t.badgeText)
    typeface=Typeface.create("sans-serif-black",Typeface.BOLD_ITALIC)
    includeFontPadding=false
    setShadowLayer(2f,0f,1f,Color.argb(190,0,0,0))
   },LinearLayout.LayoutParams(-2,-2))
  }
 }
 /** Level badge: coloured pill with a faceted gem and the number (like the reference screenshot). */
 private fun chatLevelBadge(level:Int,heightDp:Int=17,textSp:Float=10f):View{
  val lc=memberLevelColors(level)
  val max=level>=100
  val h=dp(heightDp)
  val gemSize=h-dp(5)
  return LinearLayout(this).apply{
   orientation=LinearLayout.HORIZONTAL
   gravity=Gravity.CENTER_VERTICAL
   layoutDirection=View.LAYOUT_DIRECTION_LTR
   setPadding(dp(3),0,dp(if(heightDp<=15)5 else 7),0)
   val base=GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
    if(max)intArrayOf(Color.rgb(255,214,100),Color.rgb(232,140,40)) else intArrayOf(lc[1],lc[0])).apply{
    cornerRadius=h/2f;setStroke(dp(1),if(max)Color.argb(170,255,255,255) else lc[5])
   }
   val gloss=GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,intArrayOf(Color.argb(70,255,255,255),Color.argb(0,255,255,255))).apply{cornerRadius=h/2f}
   background=android.graphics.drawable.LayerDrawable(arrayOf<Drawable>(base,gloss))
   addView(GemView(this@RoomActivity,if(max)Color.WHITE else lc[4],if(max)Color.rgb(255,170,60) else lc[3]),
    LinearLayout.LayoutParams(gemSize,gemSize).apply{marginEnd=dp(2)})
   addView(TextView(this@RoomActivity).apply{
    text="$level"
    textSize=textSp
    setTextColor(if(max)Color.rgb(70,40,4) else lc[4])
    typeface=Typeface.create("sans-serif-black",Typeface.BOLD)
    includeFontPadding=false
    if(!max)setShadowLayer(2f,0f,1f,Color.argb(170,0,0,0))
   },LinearLayout.LayoutParams(-2,-2))
  }.also{ it.minimumHeight=h }
 }
 private fun defaultBackdrop():Drawable=GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,intArrayOf(Color.rgb(28,17,17),Color.rgb(18,13,16),Color.rgb(9,8,12)))
 private fun glassBg(alpha:Int=110,radius:Int=22,strokeAlpha:Int=60)=GradientDrawable().apply{
  setColor(Color.argb(alpha,16,12,30));cornerRadius=dp(radius).toFloat();setStroke(dp(1),Color.argb(strokeAlpha,255,255,255))
 }
 private fun label(s:String,n:Float,c:Int,b:Boolean=false)=TextView(this).apply{text=s;textSize=n;setTextColor(c);gravity=Gravity.CENTER;typeface=android.graphics.Typeface.create("sans-serif",if(b)android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)}
 private fun panel(c:Int,r:Int)=GradientDrawable().apply{setColor(c);cornerRadius=dp(r).toFloat();setStroke(dp(1),Color.rgb(85,85,85))}
 private fun ctrlBg(active:Boolean=false,danger:Boolean=false):Drawable=GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
  if(danger)intArrayOf(Color.rgb(255,92,110),Color.rgb(222,40,80))
  else if(active)intArrayOf(Color.rgb(255,140,60),Color.rgb(255,64,140))
  else intArrayOf(Color.argb(115,0,0,0),Color.argb(115,0,0,0))).apply{
  shape=GradientDrawable.OVAL
  setStroke(dp(1),Color.argb(0,255,255,255))
 }
 private fun pillBg(radius:Int=20,alpha:Int=150):Drawable=GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
  intArrayOf(Color.argb(alpha,0,0,0),Color.argb(alpha,0,0,0))).apply{
  cornerRadius=dp(radius).toFloat();setStroke(dp(1),Color.argb(0,255,255,255))
 }
 private class SheetOption(val text:String,val style:Int,val action:()->Unit)
 private fun sheetBg()=GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,intArrayOf(Color.rgb(38,38,42),Color.rgb(20,20,24))).apply{
  val r=dp(28).toFloat()
  cornerRadii=floatArrayOf(r,r,r,r,0f,0f,0f,0f)
  setStroke(dp(1),Color.argb(60,255,255,255))
 }
 private fun whiteSheetBg()=GradientDrawable().apply{
  val r=dp(26).toFloat()
  setColor(Color.WHITE)
  cornerRadii=floatArrayOf(r,r,r,r,0f,0f,0f,0f)
 }
 private fun whiteSheetRoot():LinearLayout=LinearLayout(this).apply{
  orientation=LinearLayout.VERTICAL
  layoutDirection=View.LAYOUT_DIRECTION_RTL
  setPadding(dp(18),dp(10),dp(18),dp(18))
  background=whiteSheetBg()
  addView(View(this@RoomActivity).apply{
   background=GradientDrawable().apply{cornerRadius=dp(3).toFloat();setColor(Color.rgb(214,216,222))}
  },LinearLayout.LayoutParams(dp(40),dp(4)).apply{gravity=Gravity.CENTER_HORIZONTAL;bottomMargin=dp(12)})
 }
 private fun sheetRoot():LinearLayout=LinearLayout(this).apply{
  orientation=LinearLayout.VERTICAL
  layoutDirection=View.LAYOUT_DIRECTION_RTL
  setPadding(dp(18),dp(10),dp(18),dp(18))
  background=sheetBg()
  addView(View(this@RoomActivity).apply{
   background=GradientDrawable().apply{cornerRadius=dp(3).toFloat();setColor(Color.argb(90,255,255,255))}
  },LinearLayout.LayoutParams(dp(40),dp(4)).apply{gravity=Gravity.CENTER_HORIZONTAL;bottomMargin=dp(12)})
 }
 private fun presentSheet(dialog:android.app.Dialog,root:View){
  dialog.setContentView(root)
  dialog.window?.apply{
   setBackgroundDrawableResource(android.R.color.transparent)
   setDimAmount(0.62f)
   setWindowAnimations(android.R.style.Animation_InputMethod)
  }
  dialog.show()
  dialog.window?.setLayout(-1,-2)
  dialog.window?.setGravity(Gravity.BOTTOM)
 }
 private fun showSheet(root:View):android.app.Dialog{
  val dialog=android.app.Dialog(this)
  presentSheet(dialog,root)
  return dialog
 }
 private fun showActionSheet(title:String,items:List<String>,onPick:(Int)->Unit){
  val root=sheetRoot()
  var dialogRef:android.app.Dialog?=null
  root.addView(label(title,17f,Color.WHITE,true),LinearLayout.LayoutParams(-1,dp(30)).apply{bottomMargin=dp(10)})
  val list=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
  items.forEachIndexed{index,text->
   list.addView(label(text,14f,Color.WHITE,true).apply{
    gravity=Gravity.CENTER_VERTICAL or Gravity.START
    setPadding(dp(16),0,dp(16),0)
    maxLines=1
    ellipsize=android.text.TextUtils.TruncateAt.END
    background=glassBg(60,16,40)
    isClickable=true
    setOnClickListener{dialogRef?.dismiss();onPick(index)}
   },LinearLayout.LayoutParams(-1,dp(50)).apply{bottomMargin=dp(7)})
  }
  val scroll=ScrollView(this).apply{overScrollMode=View.OVER_SCROLL_NEVER;addView(list)}
  root.addView(scroll,LinearLayout.LayoutParams(-1,if(items.size>6)dp(340) else -2))
  root.addView(label("إلغاء",14f,Color.WHITE,true).apply{
   background=glassBg(40,24,70)
   isClickable=true
   setOnClickListener{dialogRef?.dismiss()}
  },LinearLayout.LayoutParams(-1,dp(46)).apply{topMargin=dp(4)})
  dialogRef=showSheet(root)
 }
 private fun showChoiceSheet(title:String,message:String,options:List<SheetOption>){
  val root=sheetRoot()
  var dialogRef:android.app.Dialog?=null
  root.addView(label(title,18f,Color.WHITE,true),LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(6)})
  root.addView(label(message,13f,Color.argb(205,255,255,255)).apply{setLineSpacing(0f,1.15f)},LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(16)})
  for(option in options){
   root.addView(label(option.text,14.5f,Color.WHITE,true).apply{
    background=when(option.style){
     0->GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,intArrayOf(Color.rgb(255,64,129),Color.rgb(255,140,60))).apply{cornerRadius=dp(24).toFloat()}
     1->GradientDrawable().apply{setColor(Color.argb(220,235,64,90));cornerRadius=dp(24).toFloat()}
     else->glassBg(40,24,70)
    }
    isClickable=true
    setOnClickListener{dialogRef?.dismiss();option.action()}
   },LinearLayout.LayoutParams(-1,dp(48)).apply{bottomMargin=dp(8)})
  }
  dialogRef=showSheet(root)
 }
 override fun onCreate(savedInstanceState:Bundle?){
  super.onCreate(savedInstanceState)
  window.statusBarColor=Color.BLACK;window.navigationBarColor=Color.BLACK;window.setSoftInputMode(if(Build.VERSION.SDK_INT>=30) android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING else android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);window.decorView.systemUiVisibility=0
  roomId=intent.getStringExtra("room_id").orEmpty()
  // A room created in RoomSetupActivity already has its owner in room_members.
  // The token endpoint still verifies membership, so this only skips a duplicate join request.
  isOwner=intent.getBooleanExtra("room_owner",false)
  // Keep the first joined room as the persistent return target while the user browses other screens/broadcasts.
  val roomPrefs=getSharedPreferences("MariamLive",MODE_PRIVATE)
  if(roomPrefs.getString("active_room_id",null).isNullOrBlank()){
   roomPrefs.edit().putString("active_room_id",roomId).apply()
  }
  authToken=getSharedPreferences("MariamLive",MODE_PRIVATE).getString("token",null).orEmpty()
  // Speed: reuse the identity from the last visit so seats/chat/members do not wait for /auth/me.
  run{
   val key=authToken.takeLast(16)
   currentUserId=roomPrefs.getString("cached_uid_$key","").orEmpty()
   currentUserLevel=roomPrefs.getInt("cached_level_$key",1).coerceIn(1,100)
   currentUserVipLevel=roomPrefs.getInt("cached_vip_$key",0)
  }
  roomPage=LinearLayout(this).apply{orientation=1;setPadding(dp(12),dp(8),dp(12),dp(10));setBackgroundColor(Color.TRANSPARENT)}
  fun glassCircleButton(iconRes:Int,description:String,onClick:()->Unit)=FrameLayout(this).apply{
   isClickable=true;isFocusable=true;elevation=dp(4).toFloat()
   background=GradientDrawable().apply{
    shape=GradientDrawable.OVAL
    setColor(Color.argb(110,16,12,30))
    setStroke(dp(1),Color.argb(70,255,255,255))
   }
   addView(ImageView(this@RoomActivity).apply{
    setImageResource(iconRes)
    scaleType=ImageView.ScaleType.CENTER_INSIDE
    setPadding(dp(9),dp(9),dp(9),dp(9))
    contentDescription=description
   },FrameLayout.LayoutParams(-1,-1,Gravity.CENTER))
   contentDescription=description
   setOnClickListener{onClick()}
  }
  fun headerIcon(kind:String,description:String,onClick:()->Unit)=FrameLayout(this).apply{
   isClickable=true;isFocusable=true;elevation=dp(3).toFloat()
   background=ctrlBg()
   addView(ImageView(this@RoomActivity).apply{
    setImageDrawable(VectorIcon(kind,Color.WHITE,dp(18)))
    scaleType=ImageView.ScaleType.CENTER_INSIDE
    setPadding(dp(10),dp(10),dp(10),dp(10))
    contentDescription=description
   },FrameLayout.LayoutParams(-1,-1,Gravity.CENTER))
   contentDescription=description
   setOnClickListener{onClick()}
  }
  val top=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;layoutDirection=View.LAYOUT_DIRECTION_LTR}
  val topRow=LinearLayout(this).apply{gravity=Gravity.CENTER_VERTICAL;layoutDirection=View.LAYOUT_DIRECTION_LTR}
  topRow.addView(headerIcon("share","مشاركة البث"){shareRoom()},LinearLayout.LayoutParams(dp(38),dp(38)).apply{marginEnd=dp(6)})
  topRow.addView(headerIcon("leave","خروج من الغرفة"){leaveRoom()},LinearLayout.LayoutParams(dp(38),dp(38)).apply{marginEnd=dp(6)})
  topRow.addView(label("⌂",22f,Color.WHITE,true).apply{
   background=ctrlBg();isClickable=true;isFocusable=true
   contentDescription="العودة إلى الصفحة الرئيسية مع استمرار الغرفة"
   setOnClickListener{
    startActivity(Intent(this@RoomActivity,HomeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
   }
  },LinearLayout.LayoutParams(dp(38),dp(38)).apply{marginEnd=dp(6)})
  topRow.addView(View(this),LinearLayout.LayoutParams(0,1,1f))
  topRow.addView(buildPremiumRoomHeader(),LinearLayout.LayoutParams(-2,dp(52)).apply{topMargin=dp(5)})
  top.addView(topRow,LinearLayout.LayoutParams(-1,dp(58)))
  // Members pill. Child 0 must stay the counter TextView: loadRoomMembers() updates it.
  membersButton=LinearLayout(this).apply{
   orientation=0;gravity=Gravity.CENTER;layoutDirection=View.LAYOUT_DIRECTION_LTR
   setPadding(dp(10),dp(3),dp(4),dp(3))
   elevation=dp(3).toFloat()
   background=pillBg(17,105)
   addView(label("0",12.5f,Color.WHITE,true).apply{
    gravity=Gravity.CENTER
    includeFontPadding=false
   },LinearLayout.LayoutParams(-2,dp(22)).apply{marginEnd=dp(6)})
   memberAvatars=LinearLayout(this@RoomActivity).apply{
    orientation=LinearLayout.HORIZONTAL
    gravity=Gravity.CENTER_VERTICAL
    layoutDirection=View.LAYOUT_DIRECTION_LTR
   }
   repeat(3){index->
    val thumb=ImageView(this@RoomActivity).apply{
     scaleType=ImageView.ScaleType.CENTER_CROP
     clipToOutline=true
     background=GradientDrawable().apply{shape=GradientDrawable.OVAL;setColor(Color.rgb(83,83,83));setStroke(dp(2),Color.rgb(24,24,24))}
     setImageDrawable(VectorIcon("user",Color.rgb(255,190,220),dp(13)))
     contentDescription="صورة مصغرة لمشاهد الغرفة ${index+1}"
    }
    memberAvatars.addView(thumb,LinearLayout.LayoutParams(dp(26),dp(26)).apply{if(index>0)marginStart=dp(-8)})
   }
   addView(memberAvatars,LinearLayout.LayoutParams(dp(58),dp(26)))
   setOnClickListener{showRoomMembers()}
  }
  // Trend chip: small translucent pill (points + flame), same look as the reference design.
  val trendChip=LinearLayout(this).apply{
   orientation=LinearLayout.HORIZONTAL
   gravity=Gravity.CENTER_VERTICAL
   layoutDirection=View.LAYOUT_DIRECTION_LTR
   setPadding(dp(12),dp(3),dp(10),dp(3))
   background=GradientDrawable().apply{cornerRadius=dp(17).toFloat();setColor(Color.argb(105,0,0,0))}
   isClickable=true
   isFocusable=true
   contentDescription="نقاط ترند الغرفة، اضغط لعرض قائمة المستخدمين المشهورين"
   setOnClickListener{showTrendingRooms()}
  }
  trendButton=label(String.format(java.util.Locale.US,"%,d",trendPoints),13f,Color.WHITE,true).apply{
   includeFontPadding=false
   gravity=Gravity.CENTER
  }
  trendChip.addView(trendButton,LinearLayout.LayoutParams(-2,-2).apply{marginEnd=dp(5)})
  val flame=ImageView(this).apply{
   setImageDrawable(VectorIcon("flame",Color.WHITE,dp(28)))
   scaleType=ImageView.ScaleType.FIT_CENTER
   contentDescription="مؤشر الترند المتحرك"
  }
  trendChip.addView(flame,LinearLayout.LayoutParams(dp(15),dp(18)))
  val flamePulse=android.animation.ValueAnimator.ofFloat(0.9f,1.12f).apply{
   duration=620L
   repeatCount=android.animation.ValueAnimator.INFINITE
   repeatMode=android.animation.ValueAnimator.REVERSE
   addUpdateListener{anim->
    val pulse=anim.animatedValue as Float
    flame.scaleX=pulse;flame.scaleY=pulse
    flame.rotation=(pulse-1f)*28f
   }
  }
  trendChip.addOnAttachStateChangeListener(object:View.OnAttachStateChangeListener{
   override fun onViewAttachedToWindow(v:View){if(!flamePulse.isStarted)flamePulse.start()}
   override fun onViewDetachedFromWindow(v:View){flamePulse.cancel()}
  })
  // Same layout as the reference: viewers on the left, trend points on the right.
  val statsRow=LinearLayout(this).apply{gravity=Gravity.CENTER_VERTICAL;layoutDirection=View.LAYOUT_DIRECTION_LTR}
  statsRow.addView(membersButton,LinearLayout.LayoutParams(-2,dp(34)))
  statsRow.addView(View(this),LinearLayout.LayoutParams(0,1,1f))
  statsRow.addView(trendChip,LinearLayout.LayoutParams(-2,dp(34)))
  top.addView(statsRow,LinearLayout.LayoutParams(-1,dp(36)).apply{topMargin=dp(6)})
  // The owner header and viewer counter are attached to the root below, not the swipeable page.
  // مكان مخصص لمشغل يوتيوب فوق المقاعد: ارتفاعه 0 ويُفتح فقط أثناء المشاهدة (يديره RoomWatchPlayer).
  val watchHost=FrameLayout(this).apply{isClickable=false;isFocusable=false}
  watchLayer=watchHost
  roomPage.addView(watchHost,LinearLayout.LayoutParams(-1,0))
  grid=LinearLayout(this).apply{orientation=1}
  roomPage.addView(grid,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(16)})
  status=label("",11f,Color.rgb(90,105,95)).apply{visibility=View.GONE}
  mic=action("المايك","mic",Color.rgb(83,126,94),Color.rgb(145,174,139)){toggleMic()}
  mic.visibility=View.GONE
  musicButton=action("موسيقى","music",Color.rgb(91,130,94),Color.rgb(157,178,145)){showMusicOptions()}
  musicButton.visibility=View.GONE
  roomPage.addView(buildInlineChat(),LinearLayout.LayoutParams(-1,0,1f).apply{topMargin=dp(4)})
  val roomRoot=FrameLayout(this).apply{setBackgroundColor(Color.rgb(20,18,28))}
  roomOverlayLayer=FrameLayout(this).apply{isClickable=false;isFocusable=false}
  // Single sharp edge-to-edge image. CENTER_CROP preserves proportions on all screens.
  roomBackgroundView=ImageView(this).apply{
   scaleType=ImageView.ScaleType.CENTER_CROP
   background=defaultBackdrop()
   contentDescription="خلفية الغرفة"
   adjustViewBounds=false
  }
  roomBackgroundFillView=ImageView(this).apply{
   visibility=View.GONE
   setImageDrawable(null)
   setBackgroundColor(Color.TRANSPARENT)
  }
  roomRoot.addView(roomBackgroundView,FrameLayout.LayoutParams(-1,-1))
  // Soft top/bottom scrims keep the header and chat readable over any background image.
  roomRoot.addView(View(this).apply{
   background=GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,intArrayOf(
    Color.argb(165,8,6,18),Color.argb(35,8,6,18),Color.argb(30,8,6,18),Color.argb(205,8,6,18)))
  },FrameLayout.LayoutParams(-1,-1))
  roomRoot.addView(roomPage,FrameLayout.LayoutParams(-1,-1))
  roomRoot.addView(roomOverlayLayer,FrameLayout.LayoutParams(-1,-1))
  val pipView=buildPipMiniLayer().apply{visibility=View.GONE}
  pipMiniLayer=pipView
  roomRoot.addView(pipView,FrameLayout.LayoutParams(-1,-1))
  roomTopOverlay=top
  roomRoot.addView(roomTopOverlay,FrameLayout.LayoutParams(-1,-2,Gravity.TOP))
  roomTopOverlay.elevation=dp(24).toFloat()
  setContentView(roomRoot)
  // Pin the owner header and viewer count above the independently swipeable room content.
  roomTopOverlay.setOnApplyWindowInsetsListener{v,insets->
   val topInset=if(Build.VERSION.SDK_INT>=30)insets.getInsets(android.view.WindowInsets.Type.statusBars()).top
    else insets.systemWindowInsetTop
   v.setPadding(dp(12),topInset+dp(8),dp(12),0)
   insets
  }
  roomPage.setOnApplyWindowInsetsListener{v,insets->
   val topInset=if(Build.VERSION.SDK_INT>=30)insets.getInsets(android.view.WindowInsets.Type.statusBars()).top
    else insets.systemWindowInsetTop
   v.setPadding(dp(12),topInset+dp(108),dp(12),dp(10))
   insets
  }
  roomTopOverlay.requestApplyInsets()
  roomPage.requestApplyInsets()
  // Android 11+: move the composer by the exact keyboard inset instead of
  // relying on resize while immersive navigation flags are active.
  if(Build.VERSION.SDK_INT>=30){
   roomRoot.setOnApplyWindowInsetsListener{_,insets->
    val imeVisible=insets.isVisible(android.view.WindowInsets.Type.ime())
    val imeBottom=insets.getInsets(android.view.WindowInsets.Type.ime()).bottom
    roomComposer.translationY= -imeBottom.toFloat()
    if(imeVisible) window.decorView.systemUiVisibility=View.SYSTEM_UI_FLAG_VISIBLE
    else hidePhoneNavigation()
    insets
   }
   roomRoot.requestApplyInsets()
  }
  emptySeats()
  if(roomId.isBlank()||authToken.isBlank()){status.text="بيانات الدخول أو الغرفة غير متوفرة";return}
  room=LiveKit.create(applicationContext);loadIdentity()
  watchLayer?.let{layer->watchPlayer=RoomWatchPlayer(this,layer,{grid},roomId,authToken,{isOwner}).also{it.start()}}
  // New room owners are already members from the create-room transaction.
  // Other entry points must still complete the membership request before receiving a token.
  scope.launch{
   try{
    if(!isOwner){
     val joinStartedAt=android.os.SystemClock.elapsedRealtime()
     val joined=withContext(Dispatchers.IO){
      AuthApi.post("/api/voice-rooms/$roomId/join",JSONObject(),authToken)
     }
     android.util.Log.i("BAK_VOICE_PERF","join_ms=${android.os.SystemClock.elapsedRealtime()-joinStartedAt}")
     if(joined.status !in 200..299){
      val reason=joined.body.optString("error","تعذر دخول الغرفة")
      if(joined.status==403 || joined.status==404 || joined.status==410){
       val prefs=getSharedPreferences("MariamLive",MODE_PRIVATE)
       if(prefs.getString("active_room_id",null)==roomId)prefs.edit().remove("active_room_id").apply()
      }
      status.text=reason
      Toast.makeText(this@RoomActivity,reason,Toast.LENGTH_LONG).show()
      if(joined.status==403 || joined.status==404 || joined.status==410)finish()
      return@launch
     }
    }
    // Membership exists now: load seats, chat and members immediately, in parallel with the audio connection.
    startRoomDataLoading()
    if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED)connect()
    else requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO),4102)
   }catch(e:Exception){
    val reason=e.message?:"تعذر الاتصال بالخادم"
    status.text=reason
    Toast.makeText(this@RoomActivity,reason,Toast.LENGTH_LONG).show()
   }
  }
 }

 private fun minimizeRoomToFloatingWindow(){
  if(!connected || leaving){
   Toast.makeText(this,"انتظر حتى يتم الاتصال بالغرفة",Toast.LENGTH_SHORT).show()
   return
  }
  if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.O){
   try{
    val params=PictureInPictureParams.Builder().setAspectRatio(Rational(16,9)).build()
    enterPictureInPictureMode(params)
   }catch(_:Exception){
    Toast.makeText(this,"تعذر تصغير نافذة البث على هذا الجهاز",Toast.LENGTH_SHORT).show()
   }
  }else{
   Toast.makeText(this,"تصغير نافذة البث متاح على Android 8 وما بعده",Toast.LENGTH_SHORT).show()
  }
 }

 private fun showFloatingRoomOverlay(){
  if(Build.VERSION.SDK_INT<Build.VERSION_CODES.M || !Settings.canDrawOverlays(this))return
  val wm=getSystemService(WINDOW_SERVICE) as WindowManager
  floatingRoomOverlay?.let{try{wm.removeView(it)}catch(_:Exception){}}
  val root=FrameLayout(this).apply{
   background=GradientDrawable().apply{
    setColor(Color.rgb(112,61,205));cornerRadius=dp(12).toFloat()
    setStroke(dp(1),Color.argb(190,225,205,255))
   }
   clipToOutline=true
   elevation=dp(10).toFloat()
  }
  val board=LinearLayout(this).apply{
   orientation=LinearLayout.VERTICAL
   setPadding(dp(5),dp(5),dp(5),dp(5))
  }
  val positions=intArrayOf(0,1,2,3,5,6,7,8)
  for(rowIndex in 0..2){
   val row=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL}
   for(col in 0..2){
    val pos=rowIndex*3+col
    val tile=FrameLayout(this).apply{
     background=GradientDrawable().apply{
      setColor(Color.rgb(128,83,220));cornerRadius=dp(6).toFloat()
      setStroke(dp(1),Color.argb(90,255,255,255))
     }
     clipChildren=false;clipToPadding=false
    }
    if(pos!=4){
     tile.addView(CircularAudioWaveView(this).apply{tag="floating_wave_$pos"},FrameLayout.LayoutParams(-1,-1))
     tile.addView(ImageView(this).apply{
      tag="floating_avatar_$pos";scaleType=ImageView.ScaleType.CENTER_CROP
      clipToOutline=true
      background=GradientDrawable().apply{shape=GradientDrawable.OVAL;setColor(Color.rgb(78,58,120))}
     },FrameLayout.LayoutParams(dp(43),dp(43),Gravity.CENTER))
    }
    row.addView(tile,LinearLayout.LayoutParams(0,dp(54),1f).apply{setMargins(dp(2),dp(2),dp(2),dp(2))})
   }
   board.addView(row,LinearLayout.LayoutParams(-1,dp(58)))
  }
  root.addView(board,FrameLayout.LayoutParams(-1,-1))
  val close=TextView(this).apply{
   text="×";textSize=21f;gravity=Gravity.CENTER;setTextColor(Color.WHITE)
   background=GradientDrawable().apply{shape=GradientDrawable.OVAL;setColor(Color.argb(205,35,22,58))}
   setOnClickListener{removeFloatingRoomOverlay()}
  }
  root.addView(close,FrameLayout.LayoutParams(dp(27),dp(27),Gravity.TOP or Gravity.END).apply{setMargins(0,dp(2),dp(2),0)})
  board.setOnClickListener{
   removeFloatingRoomOverlay()
   startActivity(Intent(this,RoomActivity::class.java).putExtra("room_id",roomId).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP))
  }
  root.setOnClickListener{
   removeFloatingRoomOverlay()
   startActivity(Intent(this,RoomActivity::class.java).putExtra("room_id",roomId).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP))
  }
  val type=if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.O)WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE
  val params=WindowManager.LayoutParams(dp(184),dp(184),type,
   WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
   PixelFormat.TRANSLUCENT).apply{
   gravity=Gravity.TOP or Gravity.END;x=dp(12);y=dp(170)
  }
  try{
   wm.addView(root,params)
   floatingRoomOverlay=root
   renderFloatingRoomOverlay()
  }catch(e:Exception){
   floatingRoomOverlay=null
   Toast.makeText(this,"تعذر إظهار نافذة الغرفة العائمة: ${e.message?: "خطأ"}",Toast.LENGTH_LONG).show()
  }
 }

 private fun renderFloatingRoomOverlay(){
  val root=floatingRoomOverlay?:return
  val positions=intArrayOf(0,1,2,3,5,6,7,8)
  for(index in 0 until 8){
   val seat=seats.optJSONObject(index)?:JSONObject()
   val uid=seat.optString("user_id").takeIf{it.isNotBlank()&&it!="null"}
   val url=resolveSeatAvatarUrl(seat)
   val pos=positions[index]
   val board=root.getChildAt(0) as? LinearLayout?:continue
   val row=board.getChildAt(pos/3) as? LinearLayout?:continue
   val tile=row.getChildAt(pos%3) as? FrameLayout?:continue
   val wave=tile.getChildAt(0) as? CircularAudioWaveView
   val photo=tile.getChildAt(1) as? ImageView?:continue
   val level=if(uid!=null)(activeSpeakerLevels[uid]?:0f) else 0f
   wave?.setLevel(if(level>0.02f)level.coerceAtLeast(0.78f) else 0f)
   if(url.isNotBlank()){
    if(photo.tag!=url){photo.tag=url;photo.setImageDrawable(null)}
    loadAvatarInto(photo,url)
   }else{
    photo.tag="floating_avatar_$pos";photo.setImageDrawable(null)
   }
   tile.background=GradientDrawable().apply{
    setColor(Color.rgb(128,83,220));cornerRadius=dp(6).toFloat()
    setStroke(dp(2),if(level>0.02f)Color.rgb(255,220,95) else Color.argb(90,255,255,255))
   }
  }
 }

 private fun removeFloatingRoomOverlay(){
  val root=floatingRoomOverlay?:return
  try{(getSystemService(WINDOW_SERVICE) as WindowManager).removeView(root)}catch(_:Exception){}
  floatingRoomOverlay=null
 }

 private fun refreshPictureInPictureParams(){
  if(Build.VERSION.SDK_INT<Build.VERSION_CODES.O)return
  try{
   val builder=PictureInPictureParams.Builder().setAspectRatio(Rational(1,1))
   // Android 12+ needs auto-enter armed before the Home gesture starts.
   if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.S){
    builder.setAutoEnterEnabled(connected && !leaving)
    builder.setSeamlessResizeEnabled(true)
   }
   setPictureInPictureParams(builder.build())
  }catch(_:Exception){}
 }

 override fun onResume(){
  super.onResume()
  roomResumed=true
  // Coming back from background: refresh everything immediately instead of waiting for the next slow poll.
  if(roomDataStarted && !leaving){loadSeats();loadRoomMessages();loadRoomMembers()}
  hidePhoneNavigation()
  refreshPictureInPictureParams()
  watchPlayer?.onHostResume()
 }

 @Suppress("DEPRECATION")
 override fun onUserLeaveHint(){
  super.onUserLeaveHint()
  // Keep the manual fallback only for Android 8–11.
  if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.O && Build.VERSION.SDK_INT<Build.VERSION_CODES.S &&
   connected && !leaving && !isInPictureInPictureMode){
   try{enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational(16,9)).build())}catch(_:Exception){}
  }
 }

 override fun onPictureInPictureModeChanged(isInPictureInPictureMode:Boolean,newConfig:android.content.res.Configuration){
  super.onPictureInPictureModeChanged(isInPictureInPictureMode,newConfig)
  pipModeActive=isInPictureInPictureMode
  roomPage.visibility=if(pipModeActive)View.GONE else View.VISIBLE
  if(::roomTopOverlay.isInitialized)roomTopOverlay.visibility=if(pipModeActive)View.GONE else View.VISIBLE
  roomOverlayLayer.visibility=if(pipModeActive)View.GONE else View.VISIBLE
  pipMiniLayer?.visibility=if(pipModeActive)View.VISIBLE else View.GONE
  if(pipModeActive)renderPipMiniLayer() else hidePhoneNavigation()
 }

 private fun buildPipMiniLayer():LinearLayout{
  val root=LinearLayout(this).apply{
   orientation=LinearLayout.VERTICAL
   gravity=Gravity.CENTER
   setPadding(dp(5),dp(5),dp(5),dp(5))
   background=GradientDrawable().apply{
    setColor(Color.rgb(105,54,205))
    cornerRadius=dp(12).toFloat()
    setStroke(dp(1),Color.argb(150,220,190,255))
   }
  }
  // Eight picture-only tiles arranged around an empty center, like the reference.
  for(rowIndex in 0..2){
   val row=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER}
   for(col in 0..2){
    val index=rowIndex*3+col
    val tile=FrameLayout(this).apply{
     background=GradientDrawable().apply{
      cornerRadius=dp(7).toFloat()
      setColor(Color.rgb(125,78,220))
      setStroke(dp(1),Color.argb(85,255,255,255))
     }
     clipChildren=false
     clipToPadding=false
    }
    if(index!=4){
     val wave=CircularAudioWaveView(this@RoomActivity).apply{setLevel(0f)}
     tile.addView(wave,FrameLayout.LayoutParams(-1,-1))
     val photo=ImageView(this).apply{
      scaleType=ImageView.ScaleType.CENTER_CROP
      clipToOutline=true
      background=GradientDrawable().apply{shape=GradientDrawable.OVAL;setColor(Color.rgb(75,55,125))}
      tag="pip_avatar_$index"
     }
     val photoSize=dp(48)
     tile.addView(photo,FrameLayout.LayoutParams(photoSize,photoSize,Gravity.CENTER))
    }
    row.addView(tile,LinearLayout.LayoutParams(0,0,1f).apply{
     width=0;height=0
     setMargins(dp(2),dp(2),dp(2),dp(2))
     weight=1f
    })
   }
   root.addView(row,LinearLayout.LayoutParams(-1,0,1f))
  }
  return root
 }

 private fun renderPipMiniLayer(){
  val root=pipMiniLayer?:return
  val positions=intArrayOf(0,1,2,3,5,6,7,8)
  for(index in 0 until 8){
   val seat=seats.optJSONObject(index)?:JSONObject()
   val uid=seat.optString("user_id").takeIf{it.isNotBlank()&&it!="null"}
   val url=resolveSeatAvatarUrl(seat)
   val position=positions[index]
   val row=root.getChildAt(position/3) as? LinearLayout?:continue
   val tile=row.getChildAt(position%3) as? FrameLayout?:continue
   val wave=tile.getChildAt(0) as? CircularAudioWaveView
   val photo=tile.getChildAt(1) as? ImageView?:continue
   val speaking=uid!=null && (activeSpeakerLevels[uid]?:0f)>0.02f
   wave?.setLevel(if(speaking)(activeSpeakerLevels[uid]?:0.7f).coerceAtLeast(0.72f) else 0f)
   if(url.isNotBlank()){
    if(photo.tag!=url){photo.tag=url;photo.setImageDrawable(null)}
    loadAvatarInto(photo,url)
   }else{
    photo.tag="pip_avatar_$index"
    photo.setImageDrawable(null)
   }
   tile.background=GradientDrawable().apply{
    cornerRadius=dp(7).toFloat()
    setColor(Color.rgb(125,78,220))
    setStroke(dp(2),if(speaking)Color.rgb(255,220,95) else Color.argb(85,255,255,255))
   }
  }
 }
 override fun onPause(){
  roomResumed=false
  watchPlayer?.onHostPause()
  window.decorView.systemUiVisibility =
   View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
  super.onPause()
 }

 private fun hidePhoneNavigation(){
  window.decorView.systemUiVisibility =
   View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
   View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
   View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
   View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
 }

 private fun switchLiveRoom(direction:Int){
  // Room owners must stay in their own room; only regular viewers can swipe between live rooms.
  if(isOwner || switchingRoom || leaving || roomId.isBlank())return
  switchingRoom=true
  Toast.makeText(this,if(direction>0)"جارٍ الانتقال إلى البث التالي..." else "جارٍ الرجوع إلى البث السابق...",Toast.LENGTH_SHORT).show()
  scope.launch{
   try{
    val response=withContext(Dispatchers.IO){AuthApi.get("/api/voice-rooms",authToken)}
    if(response.status !in 200..299)throw Exception(response.body.optString("error","تعذر تحميل الغرف"))
    val array=response.body.optJSONArray("rooms")?:JSONArray()
    val active=ArrayList<Pair<String,String>>()
    for(i in 0 until array.length()){
     val item=array.optJSONObject(i)?:continue
     val id=item.optString("id")
     val name=item.optString("name","غرفة صوتية")
     val count=item.optInt("member_count",0)
     if(id.isNotBlank())active.add(id to name)
    }
    val currentIndex=active.indexOfFirst{it.first==roomId}
    // The current room may be omitted by the API in some configurations; use the
    // returned active-room order and choose the first/last available destination.
    val targetIndex=if(currentIndex<0){if(direction>0)0 else active.lastIndex}
      else currentIndex+direction
    if(targetIndex !in active.indices){
     Toast.makeText(this@RoomActivity,"لا توجد غرف أخرى بهذا الاتجاه",Toast.LENGTH_SHORT).show()
     switchingRoom=false
     return@launch
    }
    val target=active[targetIndex]
    val joined=withContext(Dispatchers.IO){
     AuthApi.post("/api/voice-rooms/${target.first}/join",JSONObject(),authToken)
    }
    if(joined.status !in 200..299)throw Exception(joined.body.optString("error","تعذر دخول البث الجديد"))
    try{
     stopRoomMusic(restoreMic=false)
     if(connected)room.disconnect()
     connected=false
     withContext(Dispatchers.IO){
      AuthApi.post("/api/voice-rooms/$roomId/leave",JSONObject().put("keep_open",true),authToken)
     }
     val next=Intent(this@RoomActivity,RoomActivity::class.java)
      .putExtra("room_id",target.first)
      .putExtra("room_name",target.second)
     startActivity(next)
     finish()
    }catch(e:Exception){
     withContext(Dispatchers.IO){
      AuthApi.post("/api/voice-rooms/${target.first}/leave",JSONObject().put("keep_open",true),authToken)
     }
     throw e
    }
   }catch(e:Exception){
    switchingRoom=false
    Toast.makeText(this@RoomActivity,e.message?:"تعذر الانتقال بين الغرف",Toast.LENGTH_LONG).show()
   }
  }
 }

 override fun dispatchTouchEvent(event:MotionEvent):Boolean{
  val screenHeight=resources.displayMetrics.heightPixels.toFloat()
  when(event.actionMasked){
   MotionEvent.ACTION_DOWN->{
    dismissComposerFromOutsideTap(event.rawX,event.rawY)
    swipeDownX=event.rawX
    swipeDownY=event.rawY
    // Room switching is allowed only when the gesture starts above the chat panel.
    // A touch that starts on a comment is always owned by the chat ScrollView.
    val chatTop=if(::chatPanel.isInitialized){
     val location=IntArray(2);chatPanel.getLocationOnScreen(location);location[1].toFloat()
    }else screenHeight
    roomSwipeGestureEligible=!isOwner && !switchingRoom && !composerExpanded && swipeDownY<chatTop &&
     watchPlayer?.containsTouch(swipeDownX,swipeDownY)!=true
    if(roomSwipeGestureEligible){
     roomPage.animate().cancel()
     roomPage.setLayerType(View.LAYER_TYPE_HARDWARE,null)
     roomPage.translationY=0f
    }
   }
   MotionEvent.ACTION_MOVE->{
    if(roomSwipeGestureEligible){
     val dx=event.rawX-swipeDownX
     val dy=event.rawY-swipeDownY
     if(kotlin.math.abs(dy)>dp(12) && kotlin.math.abs(dy)>kotlin.math.abs(dx)*1.35f){
      roomPage.translationY=dy*0.72f
      return true
     }
    }
   }
   MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL->{
    if(roomSwipeGestureEligible){
     val dx=event.rawX-swipeDownX
     val dy=event.rawY-swipeDownY
     val isVertical=kotlin.math.abs(dy)>kotlin.math.abs(dx)*1.35f
     if(isVertical && (roomPage.translationY!=0f || kotlin.math.abs(dy)>dp(18))){
      val commit=event.actionMasked==MotionEvent.ACTION_UP && kotlin.math.abs(dy)>dp(145)
      roomPage.animate().cancel()
      if(commit && !switchingRoom){
       val direction=if(dy<0)1 else -1
       roomPage.animate()
        .translationY(if(direction>0)-screenHeight else screenHeight)
        .setDuration(190)
        .setInterpolator(android.view.animation.DecelerateInterpolator(1.2f))
        .withEndAction{
         roomPage.translationY=0f
         roomPage.setLayerType(View.LAYER_TYPE_NONE,null)
         switchLiveRoom(direction)
        }.start()
      }else{
       roomPage.animate().translationY(0f)
        .setDuration(190)
        .setInterpolator(android.view.animation.DecelerateInterpolator(1.4f))
        .withEndAction{roomPage.setLayerType(View.LAYER_TYPE_NONE,null)}
        .start()
      }
      roomSwipeGestureEligible=false
      return true
     }
     roomPage.setLayerType(View.LAYER_TYPE_NONE,null)
    }
    roomSwipeGestureEligible=false
   }
  }
  return super.dispatchTouchEvent(event)
 }

 private fun buildPremiumRoomHeader():View{
   // Small transparent owner card: avatar + name + ID + tiny translucent follow button.
   val card=LinearLayout(this).apply{
    orientation=LinearLayout.HORIZONTAL
    layoutDirection=View.LAYOUT_DIRECTION_LTR
    gravity=Gravity.CENTER_VERTICAL
    setPadding(dp(14),dp(3),dp(5),dp(3))
    background=GradientDrawable().apply{cornerRadius=dp(27).toFloat();setColor(Color.argb(85,0,0,0))}
   }
   val avatarFrame=FrameLayout(this).apply{
    setPadding(dp(2),dp(2),dp(2),dp(2))
    background=GradientDrawable().apply{shape=GradientDrawable.OVAL;setColor(Color.TRANSPARENT);setStroke(dp(2),Color.argb(235,255,196,64))}
   }
   ownerAvatarView=ImageView(this).apply{
    scaleType=ImageView.ScaleType.CENTER_CROP
    background=GradientDrawable().apply{shape=GradientDrawable.OVAL;setColor(Color.rgb(48,48,52))}
    clipToOutline=true
    setImageDrawable(VectorIcon("user",Color.WHITE,dp(24)))
   }
   avatarFrame.addView(ownerAvatarView,FrameLayout.LayoutParams(-1,-1,Gravity.CENTER))
   val details=LinearLayout(this).apply{
    orientation=LinearLayout.VERTICAL
    gravity=Gravity.CENTER_VERTICAL or Gravity.RIGHT
    layoutDirection=View.LAYOUT_DIRECTION_RTL
   }