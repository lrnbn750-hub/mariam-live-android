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
import io.livekit.android.room.track.screencapture.ScreenCaptureParams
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
import android.app.ActivityManager
import android.content.Context
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.ViewGroup
import android.widget.FrameLayout
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import java.io.BufferedOutputStream
import java.io.FileOutputStream
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import java.util.zip.InflaterInputStream

class RoomActivity : Activity() {
 private lateinit var room: Room
 private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main)
 private var connected=false; private var leaving=false; private var microphoneEnabled=true; private var isSeated=false
 private var canPublishVideo=false; private var cameraEnabled=false
 private var screenShareActive=false
 private var screenShareHeartbeatJob:Job?=null
 private val screenShareRequestCode=8213
 // Screen-share stage (BIGO-style): one renderer shared by all viewers, including the sharer.
 private val screenTracks=HashMap<String,VideoTrack>()
 private var screenRenderer:TextureViewRenderer?=null
 private var screenRendererTrack:VideoTrack?=null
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
 private var roomCoverUrl=""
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
 private var musicSlot:FrameLayout?=null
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
 // SVGA gifts are played by GiftAnimationPlayer: single queue, disk cache, one decode at a time,
 // decoded entities are never retained. It is isolated from LiveKit/seats/chat.
 private var giftPlayerInstance:GiftAnimationPlayer?=null
 // Re-compressed gift files bundled in the APK (instant, offline). Remote URLs are used for gifts not listed here.
 private val giftSvgaAssets=mapOf(
  "boss_lighter_entry" to "gifts/boss_lighter_entry.svga",
  "gift_106" to "gifts/gift_106.svga",
  "golden_mandala_goddess_entry" to "gifts/golden_mandala_goddess_entry.svga",
  "ice_wolf_entry" to "gifts/ice_wolf_entry.svga",
  "proud_lion_cliff_entry" to "gifts/proud_lion_cliff_entry.svga",
  "red_romance_entry" to "gifts/red_romance_entry.svga"
 )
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
 private data class RoomJoinNotice(val name:String,val level:Int,val userId:String,val avatarUrl:String="",val createdAt:Long=System.currentTimeMillis(),val vipLevel:Int=0,val svipLevel:Int=0,val svipEntryEffectUrl:String="",val anchorKey:String="")
 private val joinNotices=ArrayList<RoomJoinNotice>()
 private var lastChatMessageKey=""
 private fun chatMessageKey(m:JSONObject):String=m.optString("id").takeIf{it.isNotBlank()&&it!="null"}
  ?:(m.optString("user_id")+"|"+m.optString("created_at")+"|"+m.optString("message"))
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
  statsRow.addView(membersButton,LinearLayout.LayoutParams(-2,dp(34)).apply{marginEnd=dp(8)})
  // Keep a visible gap between viewers and trend, even on narrow screens.
  musicSlot=FrameLayout(this).also{it.minimumWidth=dp(12);statsRow.addView(it,LinearLayout.LayoutParams(0,-1,1f))}
  statsRow.addView(trendChip,LinearLayout.LayoutParams(-2,dp(34)).apply{marginStart=dp(8)})
  top.addView(statsRow,LinearLayout.LayoutParams(-1,dp(36)).apply{topMargin=dp(2)})
  // The owner header and viewer counter are attached to the root below, not the swipeable page.
  // مكان مخصص لمشغل يوتيوب فوق المقاعد: ارتفاعه 0 ويُفتح فقط أثناء المشاهدة (يديره RoomWatchPlayer).
  val watchHost=FrameLayout(this).apply{isClickable=false;isFocusable=false}
  watchLayer=watchHost
  roomPage.addView(watchHost,LinearLayout.LayoutParams(-1,0))
  grid=LinearLayout(this).apply{orientation=1}
  roomPage.addView(grid,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(ROOM_SEAT_GRID_TOP_MARGIN_DP)})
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
   v.setPadding(dp(12),topInset+dp(122),dp(12),dp(10))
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
    roomComposer.translationY=if(imeVisible) -imeBottom.toFloat() else 0f
    // Restore immersive room mode after the keyboard has fully closed.
    if(!imeVisible) roomRoot.post { if(!isFinishing && !pipModeActive) hidePhoneNavigation() }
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
   ownerNameView=label("صاحب البث",12.5f,Color.WHITE,true).apply{
    maxWidth=dp(150)
    gravity=Gravity.RIGHT or Gravity.CENTER_VERTICAL
    textDirection=View.TEXT_DIRECTION_RTL
    maxLines=1
    ellipsize=android.text.TextUtils.TruncateAt.END
    includeFontPadding=false
   }
   details.addView(ownerNameView,LinearLayout.LayoutParams(-2,dp(17)))
   ownerIdView=label("ID: ...",9f,Color.argb(190,255,255,255),false).apply{
    gravity=Gravity.RIGHT or Gravity.CENTER_VERTICAL
    textDirection=View.TEXT_DIRECTION_LTR
    maxLines=1
    includeFontPadding=false
   }
   details.addView(ownerIdView,LinearLayout.LayoutParams(-2,dp(13)))
   val follow=TextView(this).apply{
    text="+ متابعة";textSize=10f;gravity=Gravity.CENTER
    setTextColor(Color.WHITE);typeface=android.graphics.Typeface.DEFAULT_BOLD
    includeFontPadding=false
    setPadding(dp(8),0,dp(8),0)
    background=GradientDrawable().apply{cornerRadius=dp(11).toFloat();setColor(Color.argb(55,255,255,255));setStroke(dp(1),Color.argb(110,255,255,255))}
    contentDescription="حالة متابعة صاحب البث"
    setOnClickListener{toggleOwnerFollow(this)}
   }
   ownerFollowButton=follow
   card.addView(follow,LinearLayout.LayoutParams(-2,dp(22)).apply{marginEnd=dp(5)})
   card.addView(details,LinearLayout.LayoutParams(-2,-1))
   card.addView(avatarFrame,LinearLayout.LayoutParams(dp(46),dp(46)).apply{marginStart=dp(6)})
   card.isClickable=true
   card.isFocusable=true
   card.contentDescription="فتح معلومات صاحب الغرفة ومستوى الغرفة"
   card.setOnClickListener{showOwnerRoomProfile()}
   return card
  }
  private fun renderOwnerFollowState(button:TextView,following:Boolean){
  followRequestSent=following
  button.text=if(following)"✓ متابَع" else "+ متابعة"
  button.contentDescription=if(following)"إلغاء متابعة صاحب البث" else "متابعة صاحب البث"
  button.background=if(following)GradientDrawable().apply{
   cornerRadius=dp(11).toFloat();setColor(Color.argb(30,255,255,255));setStroke(dp(1),Color.argb(80,255,255,255))
  } else GradientDrawable().apply{cornerRadius=dp(11).toFloat();setColor(Color.argb(55,255,255,255));setStroke(dp(1),Color.argb(110,255,255,255))}
  button.isEnabled=true
 }
 private fun loadOwnerFollowState(){
  val userId=roomOwnerUserId
  val button=ownerFollowButton?:return
  if(userId.isBlank() || userId=="null")return
  if(userId==currentUserId){button.visibility=View.GONE;return}
  button.visibility=View.VISIBLE
  button.isEnabled=false
  scope.launch{
   try{
    val result=withContext(Dispatchers.IO){AuthApi.get("/api/follows/status/$userId",authToken)}
    if(result.status in 200..299 && roomOwnerUserId==userId){
     renderOwnerFollowState(button,result.body.optBoolean("following",false))
    }else button.isEnabled=true
   }catch(_:Exception){button.isEnabled=true}
  }
 }
 private fun toggleOwnerFollow(button:TextView){
  if(roomOwnerUserId.isBlank() || roomOwnerUserId=="null" || roomOwnerUserId==currentUserId){
   Toast.makeText(this,"لا يمكنك متابعة نفسك",Toast.LENGTH_SHORT).show();return
  }
  button.isEnabled=false
  scope.launch{
   try{
    val wasFollowing=followRequestSent
    val result=withContext(Dispatchers.IO){
     if(wasFollowing)AuthApi.delete("/api/follows/$roomOwnerUserId",authToken)
     else AuthApi.post("/api/follows/$roomOwnerUserId",JSONObject(),authToken)
    }
    if(result.status in 200..299){
     renderOwnerFollowState(button,!wasFollowing)
     Toast.makeText(this@RoomActivity,if(wasFollowing)"تم إلغاء المتابعة" else "أصبحت تتابع صاحب الغرفة",Toast.LENGTH_SHORT).show()
    }else{
     button.isEnabled=true
     Toast.makeText(this@RoomActivity,result.body.optString("error","تعذر تحديث المتابعة"),Toast.LENGTH_SHORT).show()
    }
   }catch(_:Exception){
    button.isEnabled=true
    Toast.makeText(this@RoomActivity,"تعذر الاتصال بالخادم",Toast.LENGTH_SHORT).show()
   }
  }
 }

 private fun updatePremiumOwnerHeader(owner:JSONObject?){
  if(!::ownerNameView.isInitialized || owner==null)return

  // Resolve the owner's internal user key only for API lookups. Never display it:
  // the visible ID must always be the public account ID (public_id/account_id).
  val ownerProfile=owner.optJSONObject("user") ?: owner.optJSONObject("profile")
  val ownerUserId=owner.optString("user_id").takeIf{it.isNotBlank()&&it!="null"}
   ?:owner.optString("owner_id").takeIf{it.isNotBlank()&&it!="null"}
   ?:ownerProfile?.optString("user_id")?.takeIf{it.isNotBlank()&&it!="null"}
   ?:ownerProfile?.optString("id")?.takeIf{it.isNotBlank()&&it!="null"}
   ?:owner.optString("id").takeIf{it.isNotBlank()&&it!="null"}
   ?:return

  val ownerChanged=roomOwnerUserId!=ownerUserId
  roomOwnerUserId=ownerUserId
  if(ownerChanged){
   ownerIdView.text="ID: ..."
   ownerProfileRequestedForUser=""
   loadOwnerFollowState()
  }

  val name=owner.optString("display_name").takeIf{it.isNotBlank()&&it!="null"}
   ?:owner.optString("username").takeIf{it.isNotBlank()&&it!="null"}
   ?:ownerProfile?.optString("display_name")?.takeIf{it.isNotBlank()&&it!="null"}
   ?:ownerProfile?.optString("username")?.takeIf{it.isNotBlank()&&it!="null"}
  if(!name.isNullOrBlank())ownerNameView.text=name

  val accountId=owner.optString("public_id").takeIf{it.isNotBlank()&&it!="null"}
   ?:owner.optString("account_id").takeIf{it.isNotBlank()&&it!="null"}
   ?:ownerProfile?.optString("public_id")?.takeIf{it.isNotBlank()&&it!="null"}
   ?:ownerProfile?.optString("account_id")?.takeIf{it.isNotBlank()&&it!="null"}
  if(!accountId.isNullOrBlank())ownerIdView.text="ID: $accountId"

  if(accountId.isNullOrBlank() && ownerProfileRequestedForUser!=ownerUserId){
   ownerProfileRequestedForUser=ownerUserId
   scope.launch{
    try{
     val response=withContext(Dispatchers.IO){
      if(ownerUserId==currentUserId)AuthApi.get("/api/profile",authToken)
      else AuthApi.get("/api/users/$ownerUserId",authToken)
     }
     if(response.status in 200..299 && roomOwnerUserId==ownerUserId){
      val profile=response.body.optJSONObject("user")
       ?:response.body.optJSONObject("profile")
       ?:response.body
      val nested=profile.optJSONObject("profile")
      val publicId=profile.optString("public_id").takeIf{it.isNotBlank()&&it!="null"}
       ?:profile.optString("account_id").takeIf{it.isNotBlank()&&it!="null"}
       ?:nested?.optString("public_id")?.takeIf{it.isNotBlank()&&it!="null"}
       ?:nested?.optString("account_id")?.takeIf{it.isNotBlank()&&it!="null"}
      if(publicId!=null)ownerIdView.text="ID: $publicId"

      val profileName=profile.optString("display_name").takeIf{it.isNotBlank()&&it!="null"}
       ?:nested?.optString("display_name")?.takeIf{it.isNotBlank()&&it!="null"}
      if(profileName!=null)ownerNameView.text=profileName

      val profileAvatar=profile.optString("avatar_url").takeIf{it.isNotBlank()&&it!="null"}
       ?:nested?.optString("avatar_url")?.takeIf{it.isNotBlank()&&it!="null"}
      if(!profileAvatar.isNullOrBlank() && ownerAvatarView.tag!=profileAvatar){
       ownerAvatarView.tag=profileAvatar
       loadAvatarInto(ownerAvatarView,profileAvatar)
      }
     }
    }catch(_:Exception){
     // Keep the room snapshot visible; never substitute an internal UUID for an account ID.
    }
   }
  }

  val avatarUrl=owner.optString("avatar_url").takeIf{it.isNotBlank()&&it!="null"}
   ?:ownerProfile?.optString("avatar_url")?.takeIf{it.isNotBlank()&&it!="null"}
  if(!avatarUrl.isNullOrBlank() && ownerAvatarView.tag!=avatarUrl){
   ownerAvatarView.tag=avatarUrl
   loadAvatarInto(ownerAvatarView,avatarUrl)
  }
 }

 private fun action(title:String,icon:String,color:Int,accent:Int,click:()->Unit)=LinearLayout(this).apply{
  orientation=1;gravity=Gravity.CENTER;isClickable=true;isFocusable=true
  elevation=dp(5).toFloat()
  val base=Color.rgb(
   (Color.red(color)*0.82f+Color.red(accent)*0.18f).toInt(),
   (Color.green(color)*0.82f+Color.green(accent)*0.18f).toInt(),
   (Color.blue(color)*0.82f+Color.blue(accent)*0.18f).toInt())
  background=GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,intArrayOf(
   Color.rgb(
    (Color.red(base)*0.78f+255*0.22f).toInt(),
    (Color.green(base)*0.78f+255*0.22f).toInt(),
    (Color.blue(base)*0.78f+255*0.22f).toInt()),base)).apply{
    cornerRadius=dp(21).toFloat()
    setStroke(dp(1),Color.argb(150,Color.red(accent),Color.green(accent),Color.blue(accent)))
  }
  val iconWrap=FrameLayout(this@RoomActivity).apply{
   background=GradientDrawable().apply{
    shape=GradientDrawable.OVAL
    setColor(Color.argb(48,255,255,255))
    setStroke(dp(1),Color.argb(155,255,255,255))
  }
   val iv=ImageView(this@RoomActivity).apply{
    setImageDrawable(VectorIcon(icon,Color.rgb(247,247,242),dp(20)))
    setColorFilter(Color.rgb(247,247,242),PorterDuff.Mode.SRC_IN)
    scaleType=ImageView.ScaleType.FIT_CENTER
   }
   addView(iv,FrameLayout.LayoutParams(dp(22),dp(22),Gravity.CENTER))
  }
  addView(iconWrap,LinearLayout.LayoutParams(dp(38),dp(38)).apply{bottomMargin=dp(4)})
  addView(label(title,11f,Color.rgb(247,247,242),true))
  setOnClickListener{click()}
 }

 private fun buildInlineChat()=LinearLayout(this).apply{
   orientation=1
   setPadding(0,dp(2),0,0)
   background=null
   chatPanel=this
   chatMessages=LinearLayout(this@RoomActivity).apply{orientation=1;gravity=Gravity.BOTTOM;setPadding(0,0,0,dp(5))}
   chatScroll=ScrollView(this@RoomActivity).apply{
    isFillViewport=true
    overScrollMode=View.OVER_SCROLL_NEVER
    isVerticalScrollBarEnabled=false
    isVerticalFadingEdgeEnabled=true
    setFadingEdgeLength(dp(28))
    addView(chatMessages,android.widget.FrameLayout.LayoutParams(-1,-2))
   }
   // Pinned welcome notice (dismissible). Lives outside chatMessages so chat reloads never remove it.
   val welcomeCard=LinearLayout(this@RoomActivity).apply{
    orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL
    layoutDirection=View.LAYOUT_DIRECTION_RTL
    setPadding(dp(12),dp(8),dp(8),dp(8))
    background=GradientDrawable().apply{cornerRadius=dp(14).toFloat();setColor(Color.argb(95,0,0,0));setStroke(dp(1),Color.argb(70,255,196,64))}
   }
   welcomeCard.addView(label("📌 أهلاً بك! احترم الجميع واستمتع بالصوت والهدايا 🎁",11.5f,Color.rgb(255,226,150),false).apply{
    gravity=Gravity.CENTER_VERTICAL or Gravity.RIGHT;includeFontPadding=false
   },LinearLayout.LayoutParams(0,-2,1f))
   welcomeCard.addView(label("✕",12f,Color.argb(170,255,255,255),true).apply{
    setPadding(dp(8),dp(2),dp(4),dp(2))
    contentDescription="إخفاء رسالة الترحيب"
    setOnClickListener{(welcomeCard.parent as? android.view.ViewGroup)?.removeView(welcomeCard)}
   })
   addView(welcomeCard,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(4)})
   addView(chatScroll,LinearLayout.LayoutParams(-1,0,1f).apply{topMargin=dp(2)})
   val composer=LinearLayout(this@RoomActivity).apply{
    orientation=0
    gravity=Gravity.CENTER_VERTICAL
    layoutDirection=View.LAYOUT_DIRECTION_LTR
   }
   roomComposer=composer
   micControl=ImageView(this@RoomActivity).apply{
    setImageDrawable(VectorIcon("mic",Color.WHITE,dp(18)))
    scaleType=ImageView.ScaleType.CENTER_INSIDE
    setPadding(dp(9),dp(9),dp(9),dp(9))
    background=ctrlBg()
    contentDescription="تشغيل أو إيقاف المايك"
    setOnClickListener{toggleMic();refreshMicControl()}
   }
   composer.addView(micControl,LinearLayout.LayoutParams(dp(36),dp(36)).apply{marginEnd=dp(5)})
   cameraControl=ImageView(this@RoomActivity).apply{
    setImageDrawable(VectorIcon("camera",Color.WHITE,dp(18)))
    scaleType=ImageView.ScaleType.CENTER_INSIDE
    setPadding(dp(9),dp(9),dp(9),dp(9))
    background=ctrlBg()
    contentDescription="تشغيل الكاميرا"
    visibility=View.GONE
    setOnClickListener{toggleCamera()}
   }
   composer.addView(cameraControl,LinearLayout.LayoutParams(dp(36),dp(36)).apply{marginEnd=dp(5)})
   chatInput=EditText(this@RoomActivity).apply{
    hint="اكتب تعليقاً...";textSize=14f;maxLines=1;setSingleLine(true)
    imeOptions=EditorInfo.IME_ACTION_SEND
    inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
    gravity=Gravity.CENTER_VERTICAL or Gravity.END
    setOnEditorActionListener{_,actionId,event->
     val enterPressed=event?.keyCode==android.view.KeyEvent.KEYCODE_ENTER && event.action==android.view.KeyEvent.ACTION_DOWN
     if(actionId==EditorInfo.IME_ACTION_SEND || enterPressed){sendRoomMessage();true}else false
    }
    setTextColor(Color.WHITE);setHintTextColor(Color.argb(150,255,255,255))
    setPadding(dp(14),0,dp(14),0)
    background=GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,intArrayOf(Color.argb(215,44,44,44),Color.argb(215,21,21,21))).apply{
     cornerRadius=dp(24).toFloat()
     setStroke(dp(1),Color.argb(150,255,92,170))
    }
    minHeight=dp(38)
    includeFontPadding=false
   }
   chatInput.visibility=View.GONE
   chatIcon=ImageView(this@RoomActivity).apply{
    setImageDrawable(VectorIcon("chat",Color.WHITE,dp(19)))
    setColorFilter(Color.WHITE,PorterDuff.Mode.SRC_IN)
    scaleType=ImageView.ScaleType.CENTER_INSIDE
    background=null
    contentDescription="فتح كتابة تعليق"
    setOnClickListener{expandRoomComposer()}
   }

   roomGiftButton=FrameLayout(this@RoomActivity).apply{
    isClickable=true;isFocusable=true
    background=null
    addView(object:View(this@RoomActivity){
     private var phase=0f
     private val motion=android.animation.ValueAnimator.ofFloat(0f,1f).apply{
      duration=1800L
      repeatCount=android.animation.ValueAnimator.INFINITE
      interpolator=android.view.animation.LinearInterpolator()
      addUpdateListener{phase=it.animatedValue as Float;invalidate()}
     }
     private fun paint(color:Int,style:android.graphics.Paint.Style=android.graphics.Paint.Style.FILL)=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply{this.color=color;this.style=style;strokeWidth=1.8f;strokeCap=android.graphics.Paint.Cap.ROUND;strokeJoin=android.graphics.Paint.Join.ROUND}
     override fun onAttachedToWindow(){super.onAttachedToWindow();if(!motion.isStarted)motion.start()}
     override fun onDetachedFromWindow(){motion.cancel();super.onDetachedFromWindow()}
     override fun onDraw(canvas:android.graphics.Canvas){
      super.onDraw(canvas)
      val d=resources.displayMetrics.density
      canvas.save();canvas.scale(d,d)
      val w=width/d;val h=height/d;val cx=w/2f;val cy=h/2f
      val bob=kotlin.math.sin(phase*6.2831853f).toFloat()*1.1f
      canvas.save();canvas.translate(cx,cy+bob)
      val glow=paint(android.graphics.Color.argb((35+20*kotlin.math.sin(phase*6.2831853f)).toInt(),255,93,174))
      glow.setShadowLayer(8f,0f,2f,android.graphics.Color.argb(100,255,80,170))
      canvas.drawCircle(0f,0f,19f,glow)
      val box=android.graphics.RectF(-13f,-5f,13f,14f)
      val body=paint(android.graphics.Color.WHITE)
      body.shader=android.graphics.LinearGradient(-13f,-5f,13f,14f,intArrayOf(android.graphics.Color.rgb(255,91,164),android.graphics.Color.rgb(255,140,60),android.graphics.Color.rgb(91,132,255)),null,android.graphics.Shader.TileMode.CLAMP)
      canvas.drawRoundRect(box,4f,4f,body)
      val lid=android.graphics.RectF(-15f,-11f,15f,-4f)
      canvas.drawRoundRect(lid,3.5f,3.5f,body)
      val ribbon=paint(android.graphics.Color.rgb(255,224,137))
      canvas.drawRoundRect(android.graphics.RectF(-2.3f,-10f,2.3f,13f),2f,2f,ribbon)
      canvas.drawRoundRect(android.graphics.RectF(-14f,-8.2f,14f,-5.7f),1.2f,1.2f,ribbon)
      val bow=paint(android.graphics.Color.rgb(255,232,165),android.graphics.Paint.Style.STROKE)
      bow.strokeWidth=2.5f
      val left=android.graphics.Path().apply{moveTo(0f,-10f);cubicTo(-15f,-23f,-18f,-7f,-3f,-7f)}
      val right=android.graphics.Path().apply{moveTo(0f,-10f);cubicTo(15f,-23f,18f,-7f,3f,-7f)}
      canvas.drawPath(left,bow);canvas.drawPath(right,bow)
      canvas.drawCircle(0f,-9f,2.1f,ribbon)
      val sparkle=paint(android.graphics.Color.WHITE)
      sparkle.alpha=(125+110*(0.5f+0.5f*kotlin.math.sin(phase*6.2831853f))).toInt()
      val angle=phase*6.2831853f
      for(i in 0..2){
       val a=angle+i*2.094f
       val x=kotlin.math.cos(a)*21f;val y=kotlin.math.sin(a)*17f-2f
       canvas.drawCircle(x,y,if(i==0)1.7f else 1.1f,sparkle)
       if(i==0){canvas.drawLine(x-3f,y,x+3f,y,sparkle);canvas.drawLine(x,y-3f,x,y+3f,sparkle)}
      }
      canvas.restore();canvas.restore()
     }
    },FrameLayout.LayoutParams(-1,-1,Gravity.CENTER))
    contentDescription="فتح الهدايا"
    setOnClickListener{showRoomGiftPicker()}
    val pulse=android.view.animation.ScaleAnimation(
     1f,1.10f,1f,1.10f,
     android.view.animation.Animation.RELATIVE_TO_SELF,0.5f,
     android.view.animation.Animation.RELATIVE_TO_SELF,0.5f
    ).apply{
     duration=850
     repeatCount=android.view.animation.Animation.INFINITE
     repeatMode=android.view.animation.Animation.REVERSE
     interpolator=android.view.animation.AccelerateDecelerateInterpolator()
    }
    startAnimation(pulse)
   }
   composer.addView(roomGiftButton,LinearLayout.LayoutParams(dp(44),dp(44)).apply{marginEnd=dp(5)})
   // Flexible gap keeps mic + gift anchored on the left and menu + chat anchored on the right.
   // The flexible middle area is now a "say something" pill that opens the composer.
   controlsSpacer=TextView(this@RoomActivity).apply{
    text="قل شيئاً..."
    textSize=12f
    gravity=Gravity.CENTER_VERTICAL or Gravity.END
    setTextColor(Color.argb(215,255,255,255))
    setPadding(dp(14),0,dp(14),0)
    includeFontPadding=false
    background=pillBg(18,150)
    contentDescription="فتح كتابة تعليق"
    isClickable=true;isFocusable=true
    setOnClickListener{expandRoomComposer()}
   }
   composer.addView(controlsSpacer,LinearLayout.LayoutParams(0,dp(36),1f).apply{marginEnd=dp(5)})
   composer.addView(chatInput,LinearLayout.LayoutParams(0,dp(40),1f).apply{marginEnd=dp(6)})
   sendButton=TextView(this@RoomActivity).apply{
    text="إرسال";textSize=12f;gravity=Gravity.CENTER
    typeface=android.graphics.Typeface.DEFAULT_BOLD
    setTextColor(Color.WHITE);setPadding(dp(16),0,dp(16),0)
    background=GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,intArrayOf(Color.rgb(255,64,140),Color.rgb(255,140,60))).apply{cornerRadius=dp(19).toFloat()}
    visibility=View.GONE
    setOnClickListener{sendRoomMessage()}
   }
   composer.addView(sendButton,LinearLayout.LayoutParams(-2,dp(38)))
   roomToolsButton=ImageView(this@RoomActivity).apply{
    setImageDrawable(VectorIcon("grid",Color.WHITE,dp(20)))
    scaleType=ImageView.ScaleType.CENTER_INSIDE
    setPadding(dp(9),dp(9),dp(9),dp(9))
    contentDescription="إعدادات الغرفة"
    background=ctrlBg()
    isClickable=true
    isFocusable=true
    setOnClickListener{showRoomTools()}
   }
   composer.addView(roomToolsButton,LinearLayout.LayoutParams(dp(36),dp(36)).apply{marginStart=dp(2)})
   // chatIcon stays as an object (visibility toggles use it) but the pill above replaces it visually.
   addView(composer,LinearLayout.LayoutParams(-1,dp(46)).apply{topMargin=dp(2);bottomMargin=dp(0)})

  }

 private fun expandRoomComposer(){
  if(composerExpanded){
   chatInput.requestFocus()
   val imm=getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
   imm.showSoftInput(chatInput,android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
   return
  }
  composerExpanded=true
  // Keep immersive mode while typing; the IME inset listener moves the composer.
  window.setSoftInputMode(if(Build.VERSION.SDK_INT>=30) android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING else android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
  chatIcon.visibility=View.GONE
  micControl.visibility=View.GONE
  cameraControl.visibility=View.GONE
  roomGiftButton.visibility=View.GONE
  roomToolsButton.visibility=View.GONE
  controlsSpacer.visibility=View.GONE
  chatInput.visibility=View.VISIBLE
  sendButton.visibility=View.VISIBLE
  chatInput.requestFocus()
  chatInput.post{
   val imm=getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
   imm.showSoftInput(chatInput,android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
  }
 }
 private fun collapseRoomComposer(){
  composerExpanded=false
  chatInput.setText("")
  chatInput.clearFocus()
  chatInput.visibility=View.GONE
  sendButton.visibility=View.GONE
  chatIcon.visibility=View.VISIBLE
  micControl.visibility=View.VISIBLE
  cameraControl.visibility=if(roomMode=="camera" && isSeated && canPublishVideo)View.VISIBLE else View.GONE
  roomGiftButton.visibility=View.VISIBLE
  roomToolsButton.visibility=View.VISIBLE
  controlsSpacer.visibility=View.VISIBLE
  val imm=getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
  imm.hideSoftInputFromWindow(chatInput.windowToken,0)
 }

 // Close the keyboard when the user taps the room outside the message field.
 // Keep the unsent draft and never trigger the send action from this path.
 private fun dismissComposerFromOutsideTap(rawX:Float,rawY:Float){
  if(!composerExpanded || !::chatInput.isInitialized)return
  fun contains(view:View):Boolean{
   if(view.visibility!=View.VISIBLE)return false
   val p=IntArray(2);view.getLocationOnScreen(p)
   return rawX>=p[0] && rawX<=p[0]+view.width && rawY>=p[1] && rawY<=p[1]+view.height
  }
  if(contains(chatInput) || (::sendButton.isInitialized && contains(sendButton)))return
  composerExpanded=false
  chatInput.clearFocus()
  chatInput.visibility=View.GONE
  sendButton.visibility=View.GONE
  chatIcon.visibility=View.VISIBLE
  micControl.visibility=if(isSeated)View.VISIBLE else View.GONE
  cameraControl.visibility=if(roomMode=="camera" && isSeated && canPublishVideo)View.VISIBLE else View.GONE
  roomGiftButton.visibility=View.VISIBLE
  roomToolsButton.visibility=View.VISIBLE
  controlsSpacer.visibility=View.VISIBLE
  val imm=getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
  imm.hideSoftInputFromWindow(chatInput.windowToken,0)
 }
 private fun loadRoomMessages(){
  if(!isActiveChat())return
  if(messagesInFlight){messagesPending=true;return}
  messagesInFlight=true
  scope.launch{
   try{
    val result=withContext(Dispatchers.IO){
     AuthApi.get("/api/voice-rooms/$roomId/messages",authToken)
    }
    if(result.status !in 200..299){
     if(chatMessages.childCount==0){
      chatMessages.addView(label(result.body.optString("error","تعذر تحميل الرسائل"),13f,Color.rgb(100,116,104)))
     }
     return@launch
    }
    val messages=result.body.optJSONArray("messages")?:JSONArray()
     // Fetch SVIP assets for the four visible chat senders once per room session.
     val svipStart=(messages.length()-8).coerceAtLeast(0)
     for(index in svipStart until messages.length()){
      val msg=messages.optJSONObject(index)?:continue
      val sender=msg.optString("user_id").ifBlank{msg.optString("sender_id").ifBlank{(msg.optJSONObject("user")?:msg.optJSONObject("sender"))?.optString("id").orEmpty()}}
      if(sender.isNotBlank() && sender!="null" && !svipProfileLoaded.contains(sender) && svipProfileLoading.add(sender))scope.launch{loadSvipPublicProfile(sender)}
     }
    // Refresh the equipped bubble skins for visible senders at most every 15 seconds.
    val nowForBubbleSync=System.currentTimeMillis()
    if(nowForBubbleSync-chatBubbleSelectionRefreshAt>15000L && messages.length()>0){
     val senderIds=LinkedHashSet<String>()
     for(index in (messages.length()-8).coerceAtLeast(0) until messages.length()){
      val senderId=messages.optJSONObject(index)?.let { msg -> msg.optString("user_id").ifBlank { msg.optString("sender_id").ifBlank { (msg.optJSONObject("user") ?: msg.optJSONObject("sender"))?.optString("id").orEmpty() } } }.orEmpty()
      if(senderId.isNotBlank())senderIds.add(senderId)
     }
     if(senderIds.isNotEmpty()){
      try{
       val selectionResult=withContext(Dispatchers.IO){
        AuthApi.get("/api/chat-bubbles/selected?user_ids="+senderIds.joinToString(","),authToken)
       }
       if(selectionResult.status in 200..299){
        val selections=selectionResult.body.optJSONArray("selections")?:JSONArray()
        val selectedUserIds=HashSet<String>()
        for(index in 0 until selections.length()){
         val selected=selections.optJSONObject(index)?:continue
         val userId=selected.optString("user_id")
         val itemId=selected.optString("item_id")
         if(userId.isNotBlank() && itemId.startsWith("chat-bubble-")){          chatBubbleStylesByUser[userId]=itemId
          selectedUserIds.add(userId)
         }
        }
        for(userId in senderIds)if(!selectedUserIds.contains(userId))chatBubbleStylesByUser.remove(userId)
        chatBubbleSelectionRefreshAt=nowForBubbleSync
       }
      }catch(_:Exception){ /* Keep the last known skin if the optional lookup is unavailable. */ }
     }
    }
    lastChatMessageKey=messages.optJSONObject(messages.length()-1)?.let{chatMessageKey(it)}.orEmpty()
    val activeJoinNotices=joinNotices.takeLast(12)
    val chatRenderSignature=buildString{
     append(messages.toString())
     append('|')
     append(chatBubbleStylesByUser.toSortedMap().entries.joinToString(";"){it.key+":"+it.value})
     append("|svip:").append(svipLevelsByUser.toSortedMap().entries.joinToString(";"){it.key+":"+it.value})
     append('|')
     activeJoinNotices.forEach{append(it.userId).append(':').append(it.createdAt/1000L).append(':').append(it.anchorKey).append(';')}
    }
    // Polling should not tear down and recreate identical chat bubbles every 3 seconds.
    if(chatRenderSignature==lastRenderedChatSignature)return@launch
    // Preserve the reader's position during polling; only follow new messages
    // automatically when they were already at the bottom.
    val previousScrollY=chatScroll.scrollY
    val wasAtBottom=chatScroll.getChildAt(0)?.let{
     chatScroll.scrollY+chatScroll.height>=it.height-dp(28)
    }?:true
    chatMessages.removeAllViews()
    // Show the latest eight chat messages in the room overlay.
    val visibleMessageStart=(messages.length()-8).coerceAtLeast(0)
    // A join notice is a comment: it is rendered right after the message that was last in the chat when the person joined,
    // so later comments appear BELOW it and it moves up like any other comment.
    fun addJoinNoticeView(notice:RoomJoinNotice){
     val noticeSvip=notice.svipLevel.coerceIn(0,7)
     val noticeTheme=chatBubbleTheme(noticeSvip)
     val noticeMine=notice.userId==currentUserId
     // Same bubble, fonts and spacing as a normal comment: "level  SVIP  name :  لقد انضممت"
     val joinBubble=FrameLayout(this@RoomActivity).apply{
      layoutDirection=View.LAYOUT_DIRECTION_LTR
      background=ChatFrameDrawable(noticeTheme,dp(12).toFloat(),dp(1).toFloat())
      elevation=dp(2).toFloat()
     }
     val joinRow=LinearLayout(this@RoomActivity).apply{
      orientation=LinearLayout.HORIZONTAL
      gravity=Gravity.CENTER_VERTICAL or Gravity.RIGHT
      layoutDirection=View.LAYOUT_DIRECTION_LTR
     }
     // inserted at index 0 => visually: "لقد انضممت", name :, SVIP, level (level on the right)
     joinRow.addView(chatLevelBadge(notice.level.coerceIn(1,100),16,10f),0,LinearLayout.LayoutParams(-2,dp(16)).apply{marginStart=dp(4)})
     if(noticeSvip>0){
      joinRow.addView(svipBadge(noticeSvip,8.5f,16,false),0,LinearLayout.LayoutParams(-2,dp(16)).apply{marginStart=dp(4)})
     }
     joinRow.addView(TextView(this@RoomActivity).apply{
      text="${notice.name} :"
      textSize=12.5f
      setTextColor(CHAT_NAME_COLOR)
      typeface=android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.BOLD)
      maxLines=1
      ellipsize=android.text.TextUtils.TruncateAt.END
      maxWidth=(resources.displayMetrics.widthPixels*0.36f).toInt()
      includeFontPadding=false
      setShadowLayer(2.5f,0f,1f,Color.argb(200,0,0,0))
     },0,LinearLayout.LayoutParams(-2,-2).apply{marginStart=dp(4)})
     joinRow.addView(TextView(this@RoomActivity).apply{
      text="لقد انضممت"
      textSize=14f
      setTextColor(Color.WHITE)
      typeface=android.graphics.Typeface.create("sans-serif",android.graphics.Typeface.NORMAL)
      includeFontPadding=false
      setShadowLayer(2f,0f,1f,Color.argb(190,0,0,0))
     },0,LinearLayout.LayoutParams(-2,-2).apply{marginStart=dp(1)})
     joinBubble.addView(joinRow,FrameLayout.LayoutParams(-2,-2,Gravity.CENTER).apply{
      leftMargin=dp(11);rightMargin=dp(11);topMargin=dp(5);bottomMargin=dp(6)
     })
     val joinLine=LinearLayout(this@RoomActivity).apply{
      orientation=LinearLayout.HORIZONTAL
      gravity=if(noticeMine)Gravity.END else Gravity.START
      setPadding(dp(8),dp(2),dp(12),dp(2))
      addView(joinBubble,LinearLayout.LayoutParams(-2,-2).apply{marginStart=dp(2);marginEnd=dp(2)})
     }
     chatMessages.addView(joinLine,LinearLayout.LayoutParams(-1,-2))
    }
    if(visibleMessageStart==0)joinNotices.filter{it.anchorKey.isBlank()}.takeLast(12).forEach{addJoinNoticeView(it)}
    for(i in visibleMessageStart until messages.length()){
     val item=messages.optJSONObject(i)?:continue
     val sender=item.optString("display_name").ifBlank{item.optString("username","مستخدم")}
     val body=item.optString("message")
     val mine=item.optString("user_id")==currentUserId
     // Read level when the chat API supplies it, including nested user payloads.
     val senderUser=item.optJSONObject("user")?:item.optJSONObject("sender")
     val senderId=item.optString("user_id").ifBlank { item.optString("sender_id").ifBlank { senderUser?.optString("id").orEmpty() } }
     val senderLevel=if(senderId.isNotBlank() && senderId==currentUserId) currentUserLevel
      else (if(item.has("level"))item.optInt("level",1) else
       if(item.has("user_level"))item.optInt("user_level",1) else senderUser?.optInt("level",1)?:1).coerceIn(1,100)
     val senderSvipLevel=(if(item.has("svip_level"))item.optInt("svip_level",0) else senderUser?.optInt("svip_level",0)?:0)
      .coerceIn(0,7).takeIf{it>0} ?: (svipLevelsByUser[senderId]?:0)
     val isMaxLevel=senderLevel>=100
     val maxBubbleWidth=(resources.displayMetrics.widthPixels*0.72f).toInt()
     val selectedBubbleStyle=chatBubbleStylesByUser[senderId]
     val svipBubbleUrl=svipChatBubbleUrlsByUser[senderId]
     val hasSvip=senderSvipLevel in 1..7
     val skinUrl=if(USE_SERVER_BUBBLE_SKINS)svipBubbleUrl?.takeIf{it.isNotBlank()} else null
     val skinStyle=if(USE_SERVER_BUBBLE_SKINS)selectedBubbleStyle?.takeIf{it.isNotBlank()} else null
     val legacySvip1=LEGACY_SVIP1_ASSET && senderSvipLevel==1
     // Purchased / server skins keep priority; everyone else gets the new tiered frame.
     val usesAssetSkin=skinUrl!=null || skinStyle!=null || legacySvip1
     val theme=chatBubbleTheme(if(hasSvip)senderSvipLevel else 0)
     val bubble=FrameLayout(this@RoomActivity).apply{
      layoutDirection=View.LAYOUT_DIRECTION_LTR
      tag=skinUrl
      background=when{
       skinUrl!=null->null
       skinStyle!=null->ChatBubbleStyleDrawable(skinStyle)
       legacySvip1->getDrawable(R.drawable.svip1_gold_chat_bubble)
       else->ChatFrameDrawable(theme,dp(12).toFloat(),dp(1).toFloat())
      }
      if(usesAssetSkin)background?.mutate()?.alpha=220
      elevation=dp(2).toFloat()
     }
     if(skinUrl!=null)loadSvipChatBubbleBackground(bubble,skinUrl)
     // Compact layout: short messages sit on the same row as the badges and name ("level svip name : message"),
     // long ones wrap onto a second row. Widths are measured so the bubble stays as small as the content.
     val nameSp=12.5f
     val msgSp=14f
     fun spPx(v:Float)=android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,v,resources.displayMetrics)
     val nameTypeface=android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.BOLD)
     val msgTypeface=android.graphics.Typeface.create("sans-serif",if(isMaxLevel)android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
     val measurer=android.text.TextPaint(Paint.ANTI_ALIAS_FLAG)
     measurer.typeface=nameTypeface;measurer.textSize=spPx(nameSp)
     val headerWidth=dp(38)+(if(hasSvip)dp(64) else 0)+measurer.measureText("$sender :")+dp(12)
     measurer.typeface=msgTypeface;measurer.textSize=spPx(msgSp)
     val messageWidth=measurer.measureText(body)
     val inlineMessage=!body.contains('\n') && headerWidth+messageWidth+dp(8)<=maxBubbleWidth-dp(18)
     val content=LinearLayout(this@RoomActivity).apply{
      orientation=LinearLayout.VERTICAL
      gravity=Gravity.RIGHT
      layoutDirection=View.LAYOUT_DIRECTION_LTR
      setPadding(0,0,0,0)
     }
     val senderLine=LinearLayout(this@RoomActivity).apply{
      orientation=LinearLayout.HORIZONTAL
      gravity=Gravity.CENTER_VERTICAL or Gravity.RIGHT
      layoutDirection=View.LAYOUT_DIRECTION_LTR
     }
     val nameView=TextView(this@RoomActivity).apply{
      text=if(inlineMessage)"$sender :" else sender
      textSize=nameSp
      setTextColor(CHAT_NAME_COLOR)
      typeface=nameTypeface
      maxLines=1
      ellipsize=android.text.TextUtils.TruncateAt.END
      maxWidth=(maxBubbleWidth*0.5f).toInt()
      includeFontPadding=false
      setShadowLayer(2.5f,0f,1f,Color.argb(200,0,0,0))
     }
     val messageView=TextView(this@RoomActivity).apply{
      text=body
      textSize=msgSp
      setTextColor(Color.WHITE)
      typeface=msgTypeface
      gravity=Gravity.RIGHT
      textAlignment=View.TEXT_ALIGNMENT_GRAVITY
      textDirection=View.TEXT_DIRECTION_FIRST_STRONG_RTL
      maxWidth=if(inlineMessage)maxBubbleWidth else (maxBubbleWidth*0.8f).toInt()
      maxLines=if(inlineMessage)1 else 5
      ellipsize=android.text.TextUtils.TruncateAt.END
      includeFontPadding=false
      setLineSpacing(dp(1).toFloat(),1f)
      setShadowLayer(2f,0f,1f,Color.argb(190,0,0,0))
     }
     // Children are inserted at index 0, so visually (left to right): [message :] name, SVIP, level -> level sits on the right edge.
     senderLine.addView(chatLevelBadge(senderLevel,16,10f),0,LinearLayout.LayoutParams(-2,dp(16)).apply{marginStart=dp(4)})
     if(hasSvip){
      senderLine.addView(svipBadge(senderSvipLevel,8.5f,16,false),0,LinearLayout.LayoutParams(-2,dp(16)).apply{marginStart=dp(4)})
     }
     senderLine.addView(nameView,0,LinearLayout.LayoutParams(-2,-2).apply{if(inlineMessage)marginStart=dp(4)})
     if(inlineMessage){
      senderLine.addView(messageView,0,LinearLayout.LayoutParams(-2,-2).apply{marginStart=dp(1)})
      content.addView(senderLine,LinearLayout.LayoutParams(-2,-2))
     }else{
      content.addView(senderLine,LinearLayout.LayoutParams(-2,-2))
      content.addView(messageView,LinearLayout.LayoutParams(-2,-2).apply{topMargin=dp(2)})
     }
     val contentParams=if(usesAssetSkin)FrameLayout.LayoutParams(-2,-2,Gravity.CENTER).apply{
       leftMargin=dp(if(legacySvip1)56 else 10);rightMargin=dp(10);topMargin=dp(2);bottomMargin=dp(2)
      } else FrameLayout.LayoutParams(-2,-2,Gravity.CENTER).apply{
       leftMargin=dp(11);rightMargin=dp(11);topMargin=dp(5);bottomMargin=dp(6)
      }
     bubble.addView(content,contentParams)
     val line=LinearLayout(this@RoomActivity).apply{
      orientation=LinearLayout.HORIZONTAL
      gravity=if(mine)Gravity.END else Gravity.START
      setPadding(dp(8),dp(2),dp(12),dp(2))
       addView(bubble,LinearLayout.LayoutParams(-2,-2).apply{
       marginStart=dp(2);marginEnd=dp(2)
      })
     }
     chatMessages.addView(line,LinearLayout.LayoutParams(-1,-2))
     val thisKey=chatMessageKey(item)
     joinNotices.filter{it.anchorKey==thisKey}.forEach{addJoinNoticeView(it)}
     if(i==messages.length()-1){
      val newestKey="$senderId|${item.optString("id")}|${item.optString("created_at")}|$body"
      if(newestKey!=lastAnimatedChatKey){
       lastAnimatedChatKey=newestKey
       line.alpha=0f;line.translationY=dp(14).toFloat();line.scaleX=0.96f;line.scaleY=0.96f
       line.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f).setDuration(300).setInterpolator(android.view.animation.DecelerateInterpolator()).start()
      }
     }
    }
     chatScroll.post{
     if(wasAtBottom)chatScroll.fullScroll(View.FOCUS_DOWN)
     else chatScroll.scrollTo(0,previousScrollY.coerceAtMost(chatMessages.height-chatScroll.height).coerceAtLeast(0))
    }
    lastRenderedChatSignature=chatRenderSignature
   }catch(_:Exception){
    if(chatMessages.childCount==0)chatMessages.addView(label("تعذر الاتصال بالدردشة",13f,Color.LTGRAY))
   }finally{
    messagesInFlight=false
    if(messagesPending){messagesPending=false;loadRoomMessages()}
   }
  }
 }

 private fun sendRoomMessage(){
  val message=chatInput.text.toString().trim()
  if(message.isEmpty())return
  if(message.length>500){
   Toast.makeText(this,"الحد الأقصى 500 حرف",Toast.LENGTH_SHORT).show()
   return
  }
  chatInput.setText("")
  collapseRoomComposer()
  scope.launch{
   try{
    val result=withContext(Dispatchers.IO){
     AuthApi.post("/api/voice-rooms/$roomId/messages",
      JSONObject().put("message",message),authToken)
    }
    if(result.status in 200..299){
     loadRoomMessages()
     broadcastRoomSync("chat")
    }else{
     lastRenderedChatSignature=""
     loadRoomMessages()
     Toast.makeText(this@RoomActivity,result.body.optString("error","تعذر إرسال الرسالة"),Toast.LENGTH_SHORT).show()
    }
   }catch(_:Exception){
    lastRenderedChatSignature=""
    loadRoomMessages()
    Toast.makeText(this@RoomActivity,"تعذر الاتصال بالخادم؛ لم تُرسل الرسالة",Toast.LENGTH_SHORT).show()
   }
  }
 }

 private fun isActiveChat()=::chatPanel.isInitialized && roomId.isNotBlank() && authToken.isNotBlank()

 /** Starts seats / chat / members loading once. Called as soon as the join request succeeds. */
 private fun startRoomDataLoading(){
  if(roomDataStarted || leaving)return
  roomDataStarted=true
  // All three requests run at the same time instead of one after another.
  loadSeats()
  loadRoomMessages()
  scope.launch{
   // Members need currentUserId only for the own-join banner: wait briefly for it, never block the rest.
   var waited=0
   while(currentUserId.isBlank() && waited<40){delay(50);waited++}
   loadRoomMembers()
  }
  chatPoll?.cancel()
  chatPoll=scope.launch{
   while(isActive){delay(roomPollDelay());loadRoomMessages()}
  }
  seatRefreshJob?.cancel()
  seatRefreshJob=scope.launch{
   while(isActive && !leaving){
    delay(roomPollDelay())
    loadSeats()
   }
  }
 }
 private fun loadIdentity(){
  // Each identity request applies its result as soon as it arrives. Nothing waits for the slowest one
  // (/api/inventory used to hold back the seats, chat and members for the whole room).
  val prefs=getSharedPreferences("MariamLive",MODE_PRIVATE)
  val key=authToken.takeLast(16)
  fun refreshChatIdentity(){
   if(roomDataStarted){lastRenderedChatSignature="";loadRoomMessages()}
  }
  scope.launch{
   val r=withContext(Dispatchers.IO){runCatching{AuthApi.get("/api/auth/me",authToken)}.getOrNull()}
   if(r!=null && r.status in 200..299){
    val id=(r.body.optJSONObject("user")?:r.body).optString("id")
    if(id.isNotBlank() && id!="null"){
     currentUserId=id
     prefs.edit().putString("cached_uid_$key",id).apply()
    }
   }
  }
  scope.launch{
   val r=withContext(Dispatchers.IO){runCatching{AuthApi.get("/api/levels/me",authToken)}.getOrNull()}
   if(r!=null && r.status in 200..299){
    val lv=r.body.optInt("level",1).coerceIn(1,100)
    val changed=lv!=currentUserLevel
    currentUserLevel=lv
    prefs.edit().putInt("cached_level_$key",lv).apply()
    if(changed)refreshChatIdentity()
   }
  }
  scope.launch{
   val r=withContext(Dispatchers.IO){runCatching{AuthApi.get("/api/vip/me",authToken)}.getOrNull()}
   if(r!=null && r.status in 200..299){
    currentUserVipLevel=readActiveVipLevel(r.body)
    prefs.edit().putInt("cached_vip_$key",currentUserVipLevel).apply()
   }
  }
  scope.launch{
   val r=withContext(Dispatchers.IO){runCatching{AuthApi.get("/api/inventory",authToken)}.getOrNull()}
   if(r!=null && r.status in 200..299){
    val items=r.body.optJSONArray("items")?:JSONArray()
    for(i in 0 until items.length()){
     val item=items.optJSONObject(i)?:continue
     if(item.optString("item_type")=="frame" && item.optBoolean("owned") && item.optBoolean("equipped")){
      currentUserEquippedFrameUrl=item.optString("asset_url").takeIf{it.startsWith("https://")}.orEmpty()
      break
     }
    }
   }
  }
 }
 private fun emptySeats(){seats=JSONArray();for(i in 1..8)seats.put(JSONObject().put("seat_number",i));drawSeats()}
 private var seatsInFlight=false;private var seatsPending=false
 private var messagesInFlight=false;private var messagesPending=false
 private fun loadSeats(){
  if(roomId.isBlank())return
  if(seatsInFlight){seatsPending=true;return}
  seatsInFlight=true
  scope.launch{
   try{
    val r=withContext(Dispatchers.IO){AuthApi.get("/api/voice-rooms/$roomId/seats",authToken)}
    if(r.status==403 || r.status==404){
     // A seats endpoint denial alone is NOT proof that the room was closed.
     // Re-check the authoritative room membership before ending the LiveKit session.
     val membership=withContext(Dispatchers.IO){
      runCatching{AuthApi.get("/api/voice-rooms/$roomId/members",authToken)}.getOrNull()
     }
     if(membership==null || membership.status !in 200..299 || currentUserId.isBlank()){
      // Identity may still be loading: never treat that as "removed from the room".
      status.text="تعذر تحديث المقاعد مؤقتاً؛ اتصالك بالغرفة مستمر"
      return@launch
     }
     val members=membership.body.optJSONArray("members")?:JSONArray()
     val stillMember=currentUserId.isNotBlank() && (0 until members.length()).any{index->
      members.optJSONObject(index)?.optString("user_id")==currentUserId
     }
     if(stillMember){
      // The user is still in the room; ignore this stale/temporary 403 or 404.
      status.text="تعذر تحديث المقاعد مؤقتاً؛ اتصالك بالغرفة مستمر"
      return@launch
     }
     // Membership is now authoritatively absent. This can mean a moderator
     // removed the user or the room ended; do not falsely blame the room owner.
     if(!leaving){
      leaving=true
      chatPoll?.cancel()
      membershipWatch?.cancel()
      seatRefreshJob?.cancel()
      try{if(connected)room.disconnect()}catch(_:Exception){}
      connected=false
      stopService(Intent(this@RoomActivity,VoiceForegroundService::class.java))
      val prefs=getSharedPreferences("MariamLive",MODE_PRIVATE)
      if(prefs.getString("active_room_id",null)==roomId)prefs.edit().remove("active_room_id").apply()
      AlertDialog.Builder(this@RoomActivity,android.R.style.Theme_DeviceDefault_Dialog_Alert)
       .setTitle("انتهى اتصالك بالغرفة")
       .setMessage("لم تعد عضويتك فعّالة في هذه الغرفة. ربما أُغلقت الغرفة أو أزالك المشرف.")
       .setPositiveButton("العودة للرئيسية"){_,_->finish()}
       .setCancelable(false).show()
     }
     return@launch
    }
    if(r.status !in 200..299){status.text=r.body.optString("error","تعذر تحميل المقاعد");return@launch}
    seats=r.body.optJSONArray("seats")?:JSONArray()
    seatsLoaded=true
    cameraSeats=r.body.optJSONArray("cameraSeats")?:JSONArray()
     for(source in listOf(seats,cameraSeats)){
      for(index in 0 until source.length()){
       val member=source.optJSONObject(index)?:continue
       val uid=member.optString("user_id")
       if(uid.isBlank() || uid=="null")continue
   val level=member.optInt("svip_level",0).coerceIn(0,7)
       if(level>0)svipLevelsByUser[uid]=level
       val bubble=member.optString("svip_chat_bubble_asset_url");if(bubble.startsWith("https://"))svipChatBubbleUrlsByUser[uid]=bubble
       val entry=member.optString("svip_entry_effect_asset_url");if(entry.startsWith("https://"))svipEntryEffectsByUser[uid]=entry
      }
     }
    roomMode=r.body.optString("roomMode","audio").lowercase()
    currentRoomLevel=r.body.optInt("roomLevel",1).coerceIn(1,100)
    // Room picture (separate from the owner's avatar). Field names are tried in order.
    roomCoverUrl=sequenceOf("coverUrl","cover_url","roomImageUrl","room_image_url","roomImage","imageUrl","image_url","thumbnailUrl","thumbnail_url")
     .map{r.body.optString(it)}.firstOrNull{it.startsWith("https://")}.orEmpty()
    cameraSeatCount=r.body.optInt("cameraSeatCount",if(cameraSeats.length()>0)cameraSeats.length() else 0)
    cameraMainUserId=r.body.optString("cameraMainUserId").takeIf{it.isNotBlank()&&it!="null"}.orEmpty()
    hands=r.body.optJSONArray("handRaises")?:JSONArray()
    // The seat endpoint is polled every 5 seconds. Avoid rebuilding the video
    // hierarchy when nothing visual changed; rebuilding TextureViews causes
    // the camera preview to blink like it is refreshing.
    val seatRenderSignature=listOf(
     roomMode,cameraSeatCount,cameraMainUserId,
     seats.toString(),cameraSeats.toString()
    ).joinToString("|")
    val seatsNeedRedraw=seatRenderSignature!=lastSeatRenderSignature
    if(currentUserId.isNotBlank())isOwner=currentUserId==r.body.optString("ownerId")
    val backgroundUrl=r.body.optString("backgroundUrl").takeIf{it.isNotBlank() && it!="null"}.orEmpty()
    // The room background is shared by audio and camera modes.
    // An uploaded background always wins; rooms without one get the default room artwork
    // (R.drawable.bg_voice_room_gold) instead of the plain dark gradient.
    val effectiveBackground=if(backgroundUrl.isBlank())"__fixed_audio_backdrop__" else backgroundUrl
    if(effectiveBackground!=loadedBackgroundUrl){
     if(backgroundUrl.isBlank())applyAudioRoomBackdrop() else applyRoomBackground(backgroundUrl)
    }
    isSeated=if(roomMode=="camera") (0 until cameraSeats.length()).any{cameraSeats.optJSONObject(it)?.optString("user_id")==currentUserId&&currentUserId.isNotBlank()} else (0 until seats.length()).any{seats.optJSONObject(it)?.optString("user_id")==currentUserId&&currentUserId.isNotBlank()}
    // Enforce server moderation on the local publisher as soon as the seat snapshot changes.
    // A database mute alone does not stop an already-published LiveKit microphone track.
    val mySeatMuted=if(roomMode=="camera"){
     (0 until cameraSeats.length()).mapNotNull{cameraSeats.optJSONObject(it)}
      .firstOrNull{it.optString("user_id")==currentUserId}?.optBoolean("is_muted",false)==true
    }else{
     (0 until seats.length()).mapNotNull{seats.optJSONObject(it)}
      .firstOrNull{it.optString("user_id")==currentUserId}?.optBoolean("is_muted",false)==true
    }
    if(!isOwner && connected && (mySeatMuted || !isSeated) && microphoneEnabled){
     microphoneEnabled=false
     try{room.localParticipant.setMicrophoneEnabled(false)}catch(_:Exception){}
     refreshMicControl()
     status.text=if(mySeatMuted)"تم كتم صوتك من إدارة الغرفة" else "تم إنزالك من المقعد؛ أنت الآن مستمع"
    }
    // Owner identity comes from the room record, never from seat 1.
    // This keeps the creator's profile visible even after they leave the room or seat.
    val roomOwner=r.body.optJSONObject("owner")
    updatePremiumOwnerHeader(roomOwner)
    val ownerSeat=seats.optJSONObject(0)
    val ownerSeatUser=ownerSeat?.optString("user_id").orEmpty()
    if(roomMode=="audio" && isOwner && !ownerSeatSetupDone){
     ownerSeatSetupDone=true
     if(ownerSeatUser.isBlank() || ownerSeatUser=="null"){
      val claim=withContext(Dispatchers.IO){AuthApi.post("/api/voice-rooms/$roomId/seats/1/claim",JSONObject(),authToken)}
      if(claim.status in 200..299){
       isSeated=true
       if(connected){try{room.disconnect()}catch(_:Exception){};connected=false;connect()}
       else if(!connected && checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED) connect()
      }else{
       ownerSeatSetupDone=false
       Toast.makeText(this@RoomActivity,claim.body.optString("error","تعذر حجز المقعد الأول للمالك"),Toast.LENGTH_LONG).show()
      }
     }else if(ownerSeatUser==currentUserId){
      isSeated=true
     }else{
      Toast.makeText(this@RoomActivity,"المقعد الأول محجوز؛ يرجى مراجعة حالة الغرفة",Toast.LENGTH_LONG).show()
     }
    }
    mic.visibility=View.GONE
    if(::micControl.isInitialized){micControl.visibility=if(isSeated)View.VISIBLE else View.GONE;refreshMicControl()}
    if(::cameraControl.isInitialized)cameraControl.visibility=if(roomMode=="camera" && isSeated && canPublishVideo)View.VISIBLE else View.GONE
    musicButton.visibility=if(isOwner && connected)View.VISIBLE else View.GONE
    if(seatsNeedRedraw){
     lastSeatRenderSignature=seatRenderSignature
     drawSeats()
    }
    if(pipModeActive)renderPipMiniLayer()
   }catch(_:Exception){status.text="تعذر تحديث الغرفة"}
   finally{
    seatsInFlight=false
    if(seatsPending){seatsPending=false;loadSeats()}
   }
  }
 }

 private fun applyAudioRoomBackdrop(){
  loadedBackgroundUrl="__fixed_audio_backdrop__"
  roomBackgroundView.scaleType=ImageView.ScaleType.CENTER_CROP
  roomBackgroundView.setImageResource(R.drawable.bg_voice_room_gold)
 }

 private fun applyRoomBackground(url:String){
  loadedBackgroundUrl=url
  if(url.isBlank()){
   roomBackgroundView.setImageDrawable(null)
   roomBackgroundView.background=defaultBackdrop()
   return
  }
  scope.launch{
   try{    val bitmap=withContext(Dispatchers.IO){
     val connection=java.net.URL(url).openConnection()
     connection.connectTimeout=10000
     connection.readTimeout=15000
     connection.getInputStream().use{android.graphics.BitmapFactory.decodeStream(it)}
    }
    if(bitmap!=null && loadedBackgroundUrl==url){
     // Keep the uploaded original crisp and proportionally cropped edge-to-edge.     roomBackgroundView.scaleType=ImageView.ScaleType.CENTER_CROP
     roomBackgroundView.setImageBitmap(bitmap)
    }
   }catch(_:Exception){
    if(loadedBackgroundUrl==url){
     roomBackgroundView.setImageDrawable(null)
     roomBackgroundView.background=defaultBackdrop()
    }
   }
  }
 }

 // Normalize VIP membership payloads returned by both seat and /api/vip/me endpoints.
 private fun readActiveVipLevel(payload:JSONObject?):Int{
  if(payload==null)return 0
  val nested=payload.optJSONObject("membership")
   ?:payload.optJSONObject("vip_membership")
   ?:payload.optJSONObject("vip")
  val source=nested?:payload
  val active=source.optBoolean("active",source.optBoolean("vip_active",payload.optBoolean("vip_active",true)))
  if(!active)return 0
  return source.optInt("vip_level",source.optInt("vipLevel",payload.optInt("vip_level",payload.optInt("vipLevel",0))))
   .coerceIn(0,12)
 }

 private fun drawSeats(){
  releaseCameraRenderers()
  grid.removeAllViews()
  speakerWaveViews.clear()
  val cameraMode=roomMode=="camera"
  if(cameraMode){drawCameraSeats();return}
  val screenTrack=activeScreenShareTrack()
  if(screenTrack==null)disposeScreenRenderer()
  // With a screen share: seats go in a 2-column strip on the left, the shared screen fills the right.
  val seatsHost=if(screenTrack!=null)LinearLayout(this).apply{orientation=LinearLayout.VERTICAL} else grid
  val visibleSeats=if(cameraMode)cameraSeats else seats
  // Render the authoritative audio-seat array returned by the server.
  // This preserves legacy 4/6/8-seat rooms and supports 15-seat rooms.
  val visibleCount=if(cameraMode)cameraSeatCount.coerceIn(4,6) else visibleSeats.length().coerceIn(2,15)
  val columns=if(screenTrack!=null)2 else if(cameraMode && visibleCount==4)2 else if(cameraMode)3 else if(visibleCount>8)5 else 4
  val rows=(visibleCount+columns-1)/columns
  for(row in 0 until rows){
   val line=LinearLayout(this).apply{
    orientation=LinearLayout.HORIZONTAL
    gravity=Gravity.CENTER
     layoutDirection=View.LAYOUT_DIRECTION_RTL
   }
   for(col in 0 until columns){
    // Keep seat 1 (room owner) on the visual right; server seat numbers remain unchanged.
     val rowStart=row*columns
     val rowCount=minOf(columns,visibleCount-rowStart)
     val i=rowStart+(rowCount-1-col)
     if(i>=visibleCount) continue
    val seat=visibleSeats.optJSONObject(i)?:JSONObject()
    val seatNumber=seat.optInt("seat_number",i+1)
    val uid=seat.optString("user_id").takeIf{it.isNotBlank()&&it!="null"}
    val occupied=uid!=null
    val seatMuted=seat.optBoolean("is_muted",false)
    val seatLocked=!cameraMode && seat.optBoolean("is_locked",false)
    val isHost=if(cameraMode)false else i==0
    val name=seat.optString("display_name").takeIf{it.isNotBlank()&&it!="null"}
     ?:if(occupied)"متحدث" else "مقعد فارغ"
    val seatScale=ROOM_SEAT_SCALE
    fun sd(v:Int)=dp((v*seatScale).toInt())
    val tile=LinearLayout(this).apply{
     orientation=LinearLayout.VERTICAL
     gravity=Gravity.CENTER_HORIZONTAL
      layoutDirection=View.LAYOUT_DIRECTION_LTR
     setPadding(0,0,0,0)
     isClickable=true
     isFocusable=true
     background=null
    }
    val avatar=FrameLayout(this).apply{
     clipChildren=false
     clipToPadding=false
     background=GradientDrawable().apply{shape=GradientDrawable.OVAL;setColor(if(occupied)Color.rgb(41,41,41) else Color.TRANSPARENT)}
     if(occupied){
      addView(label(name.take(1).uppercase(),18f,Color.rgb(205,210,225),true),
       FrameLayout.LayoutParams(-1,-1,Gravity.CENTER))
     }else{
      addView(ImageView(this@RoomActivity).apply{
       setImageDrawable(VectorIcon(if(seatLocked)"lock" else "plus",if(seatLocked)Color.rgb(255,205,105) else Color.argb(215,255,255,255),dp(if(seatLocked)20 else 22)))
       scaleType=ImageView.ScaleType.CENTER
      },FrameLayout.LayoutParams(-1,-1,Gravity.CENTER))
     }
    }
    val avatarUrl=resolveSeatAvatarUrl(seat)
    val seatUser=seat.optJSONObject("user")?:seat.optJSONObject("member")
    val nestedVip=seat.optJSONObject("vip_membership")
      ?:seat.optJSONObject("vip")
      ?:seatUser?.optJSONObject("vip_membership")
      ?:seatUser?.optJSONObject("vip")
      ?:seatUser?.optJSONObject("membership")
    val vipPayload=nestedVip?:seatUser?:seat
    val payloadVipLevel=readActiveVipLevel(vipPayload)
    val seatVipLevel=when {
     uid==currentUserId && currentUserVipLevel>0 -> currentUserVipLevel
     seat.has("vip_active") && !seat.optBoolean("vip_active") -> 0
     payloadVipLevel>0 -> payloadVipLevel
     else -> 0
    }
    if(occupied && avatarUrl.isNotBlank()){
     val photo=ImageView(this).apply{
      scaleType=ImageView.ScaleType.CENTER_CROP
      clipToOutline=true
      background=GradientDrawable().apply{shape=GradientDrawable.OVAL;setColor(Color.TRANSPARENT)}
      tag=avatarUrl
     }
     avatar.addView(photo,FrameLayout.LayoutParams(-1,-1))
     loadAvatarInto(photo,avatarUrl)
    }
    val avatarStage=FrameLayout(this).apply{
     clipChildren=false
     clipToPadding=false
     background=null
     val wave=CircularAudioWaveView(this@RoomActivity)
     if(uid!=null){
      speakerWaveViews[uid]=wave
      wave.setLevel(activeSpeakerLevels[uid]?:0f)
     }
     addView(wave,FrameLayout.LayoutParams(-1,-1))
     val photoFrame=FrameLayout(this@RoomActivity).apply{
      clipChildren=false
      clipToPadding=false
      setPadding(dp(2),dp(2),dp(2),dp(2))
      background=GradientDrawable(GradientDrawable.Orientation.TL_BR,when{
       isHost->intArrayOf(Color.rgb(255,226,138),Color.rgb(240,160,50))
       occupied->intArrayOf(Color.rgb(255,92,170),Color.rgb(255,140,60))
       else->intArrayOf(Color.argb(40,255,255,255),Color.argb(40,255,255,255))
      }).apply{
       shape=GradientDrawable.OVAL
       // Dashed ring invites people to take an empty seat.
       if(!occupied && !seatLocked)setStroke(dp(1),Color.argb(150,255,255,255),dp(4).toFloat(),dp(3).toFloat())
        if(seatLocked)setStroke(dp(1),Color.rgb(255,205,105))
      }
      addView(avatar,FrameLayout.LayoutParams(-1,-1,Gravity.CENTER))
     }
     addView(photoFrame,FrameLayout.LayoutParams(sd(ROOM_SEAT_PHOTO_FRAME_DP),sd(ROOM_SEAT_PHOTO_FRAME_DP),Gravity.CENTER))
     val liveVideoTrack=if(occupied && uid!=null)videoTrackFor(uid) else null
     if(liveVideoTrack!=null){
      avatar.visibility=View.GONE
      val videoRenderer=obtainCameraRenderer(uid!!,liveVideoTrack)
      addView(videoRenderer,FrameLayout.LayoutParams(sd(50),sd(50),Gravity.CENTER))
     }
      val seatSvipLevel=(seat.optInt("svip_level",0).takeIf{it>0}
       ?:seatUser?.optInt("svip_level",0)?.takeIf{it>0}
       ?:uid?.let{svipLevelsByUser[it]}?:0).coerceIn(0,7)
      val svipFrameUrl=if(seatSvipLevel==1)null else seat.optString("svip_frame_asset_url").takeIf{it.startsWith("https://")}
      val frameUrl=svipFrameUrl ?: sequenceOf("equipped_frame_url","avatar_frame_url","frame_url","profile_frame_url")
       .map{seat.optString(it)}.firstOrNull{it.startsWith("https://")}
       ?:if(uid==currentUserId)currentUserEquippedFrameUrl else null
     if(occupied && !frameUrl.isNullOrBlank()){
      val frameView=RoyalGifFrame(this@RoomActivity).apply{
       visibility=View.VISIBLE
       tag=frameUrl
      }
      addView(frameView,FrameLayout.LayoutParams(sd(ROOM_SEAT_DECOR_FRAME_DP),sd(ROOM_SEAT_DECOR_FRAME_DP),Gravity.CENTER))
      seatFrameViews.getOrPut(frameUrl){mutableListOf()}.add(frameView)
      loadSeatFrame(frameView,frameUrl)
     }
     if(occupied && seatSvipLevel==1)addLocalSvipOneFrame(this,sd(ROOM_SEAT_DECOR_FRAME_DP))
     // Place the mute badge INSIDE the avatar image, centered and translucent.
     // All viewers receive the same is_muted state from the shared seat snapshot.
     if(occupied && seatMuted){
      addView(label("🔇",11f,Color.WHITE).apply{
       includeFontPadding=false
       gravity=Gravity.CENTER
       background=GradientDrawable().apply{
        shape=GradientDrawable.OVAL
        setColor(Color.argb(165,0,0,0))
        setStroke(dp(1),Color.argb(105,255,255,255))
       }
      },FrameLayout.LayoutParams(dp(23),dp(23),Gravity.CENTER))
     }
     if(isHost){
      // host seat: no extra label
     }else{
      if(occupied){
       addView(label("جالس",7.5f,Color.rgb(45,34,18),true).apply{
        includeFontPadding=false;gravity=Gravity.CENTER;setPadding(dp(5),0,dp(5),0)
        background=GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,intArrayOf(Color.rgb(255,232,185),Color.rgb(222,184,116))).apply{
         cornerRadius=dp(7).toFloat();setStroke(dp(1),Color.rgb(255,244,211))
        }
       },FrameLayout.LayoutParams(-2,dp(14),Gravity.BOTTOM or Gravity.START).apply{leftMargin=dp(1)})
      }
      addView(label("$seatNumber",9f,Color.WHITE,true).apply{
       includeFontPadding=false
       background=GradientDrawable().apply{shape=GradientDrawable.OVAL;setColor(Color.argb(215,22,14,48));setStroke(dp(1),Color.argb(130,255,255,255))}
      },FrameLayout.LayoutParams(dp(17),dp(17),Gravity.BOTTOM or Gravity.END))
     }
    }
    tile.addView(avatarStage,LinearLayout.LayoutParams(sd(ROOM_SEAT_AVATAR_STAGE_DP),sd(ROOM_SEAT_AVATAR_STAGE_DP)))
    if(occupied){
     val seatLevel=(if(seat.has("level"))seat.optInt("level",1) else seat.optInt("user_level",1)).coerceIn(1,100)
     val nameLine=LinearLayout(this).apply{
      orientation=LinearLayout.HORIZONTAL
      gravity=Gravity.CENTER
      layoutDirection=View.LAYOUT_DIRECTION_LTR
     }
     nameLine.addView(label(name,11.5f,if(seatLevel>=100||isHost)Color.rgb(255,226,150) else Color.WHITE,true).apply{
      maxLines=1
      ellipsize=android.text.TextUtils.TruncateAt.END
      includeFontPadding=false
      setShadowLayer(3f,0f,1f,Color.argb(190,0,0,0))
     },LinearLayout.LayoutParams(0,dp(15),1f))
      val seatSvipLevel=seat.optInt("svip_level",uid?.let{svipLevelsByUser[it]}?:0).coerceIn(0,7)
     if(seatLevel>=100){
      nameLine.addView(label("♛100",8f,Color.rgb(255,224,151),true).apply{
       background=GradientDrawable().apply{
        cornerRadius=dp(7).toFloat()
        setColor(Color.argb(155,95,65,18))
        setStroke(dp(1),Color.rgb(218,174,78))
       }
       setPadding(dp(3),0,dp(3),0)
      },LinearLayout.LayoutParams(-2,dp(14)))
     }
     tile.addView(nameLine,LinearLayout.LayoutParams(-1,dp(15)))
     if(seatSvipLevel in 1..7){
      tile.addView(svipBadge(seatSvipLevel,5.5f,11,false),LinearLayout.LayoutParams(-2,dp(11)).apply{gravity=Gravity.CENTER_HORIZONTAL;topMargin=dp(1)})
     }
    }else{
     tile.addView(label(if(!seatsLoaded)"···" else if(seatLocked)"مقفل" else "اجلس",10f,if(seatLocked)Color.rgb(255,205,105) else Color.argb(170,225,235,245),false).apply{
      includeFontPadding=false
     },LinearLayout.LayoutParams(-1,dp(16)))
    }
    if(occupied){     tile.setOnClickListener{
      if(isOwner)seatClick(seat,seatNumber,uid,name)
      else openSeatProfile(uid!!,seat,name,avatarUrl)
     }
     tile.setOnLongClickListener{
      seatClick(seat,seatNumber,uid,name)
      true
     }
    }else{
     tile.setOnClickListener{if(!seatsLoaded)return@setOnClickListener; if(cameraMode)claimCameraSeat(seatNumber) else if(isOwner)showAudioSeatLockMenu(seatNumber,seatLocked) else if(seatLocked)Toast.makeText(this@RoomActivity,"هذا المقعد مقفل من صاحب الغرفة",Toast.LENGTH_SHORT).show() else claimSeat(seatNumber)}
    }
    line.addView(tile,LinearLayout.LayoutParams(0,dp(ROOM_SEAT_TILE_HEIGHT_DP),1f).apply{
     setMargins(dp(ROOM_SEAT_HORIZONTAL_MARGIN_DP),dp(ROOM_SEAT_VERTICAL_MARGIN_DP),dp(ROOM_SEAT_HORIZONTAL_MARGIN_DP),dp(ROOM_SEAT_VERTICAL_MARGIN_DP))
     })
   }
   seatsHost.addView(line,LinearLayout.LayoutParams(-1,-2))
  }
  if(screenTrack!=null){
   val total=rows*(dp(ROOM_SEAT_TILE_HEIGHT_DP)+2*dp(ROOM_SEAT_VERTICAL_MARGIN_DP))
   val row=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;layoutDirection=View.LAYOUT_DIRECTION_LTR}
   row.addView(seatsHost,LinearLayout.LayoutParams(-2,-1))
   row.addView(buildScreenStage(screenTrack),LinearLayout.LayoutParams(0,-1,1f))
   grid.addView(row,LinearLayout.LayoutParams(-1,total))
  }
 }
 // ===================== Camera rooms: BIGO-style layouts =====================
 // 6 seats: big main camera (right, spans 2 rows) + 2 small seats (left) + 3 seats (bottom row).
 // 4 seats: big main camera (right) + 3 vertical seats (left).
 // All sizes derive from the screen size, so it adapts to any Android device.
 private fun drawCameraSeats(){
  val count=cameraSeatCount.coerceIn(4,6)
  val screen=resources.displayMetrics
  val gridW=(screen.widthPixels-dp(24)).coerceAtLeast(dp(240))
  val totalH=minOf(gridW,(screen.heightPixels*0.43f).toInt()).coerceAtLeast(dp(240))
  val rowH=totalH/3
  val gap=dp(4)
  val seatList=(0 until count).map{cameraSeats.optJSONObject(it)?:JSONObject()}
  // The main (big) camera is the user chosen by the owner; falls back to the first seat.
  var mainIdx=0
  if(cameraMainUserId.isNotBlank()){
   val found=seatList.indexOfFirst{it.optString("user_id")==cameraMainUserId}
   if(found>=0)mainIdx=found
  }
  val others=(0 until count).filter{it!=mainIdx}
  fun lp(w:Int,h:Int,weight:Float)=LinearLayout.LayoutParams(w,h,weight).apply{setMargins(gap,gap,gap,gap)}
  val root=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;layoutDirection=View.LAYOUT_DIRECTION_LTR}
  if(count==4){
   val colW=gridW/4
   val row=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;layoutDirection=View.LAYOUT_DIRECTION_LTR}
   val left=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
   others.forEach{i->left.addView(buildCameraTile(seatList[i],i,false,colW,rowH),lp(-1,0,1f))}
   row.addView(left,LinearLayout.LayoutParams(0,-1,1f))
   row.addView(buildCameraTile(seatList[mainIdx],mainIdx,true,colW*3,totalH),lp(0,-1,3f))
   root.addView(row,LinearLayout.LayoutParams(-1,totalH))
  }else{
   val cell=gridW/3
   val top=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;layoutDirection=View.LAYOUT_DIRECTION_LTR}
   val left=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
   others.take(2).forEach{i->left.addView(buildCameraTile(seatList[i],i,false,cell,rowH),lp(-1,0,1f))}
   top.addView(left,LinearLayout.LayoutParams(0,-1,1f))
   top.addView(buildCameraTile(seatList[mainIdx],mainIdx,true,cell*2,rowH*2),lp(0,-1,2f))
   root.addView(top,LinearLayout.LayoutParams(-1,rowH*2))
   val bottomIds=others.drop(2)
   if(bottomIds.isNotEmpty()){
    val bottom=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;layoutDirection=View.LAYOUT_DIRECTION_LTR}
    val bw=gridW/bottomIds.size
    bottomIds.forEach{i->bottom.addView(buildCameraTile(seatList[i],i,false,bw,rowH),lp(0,-1,1f))}
    root.addView(bottom,LinearLayout.LayoutParams(-1,rowH))
   }
  }
  grid.addView(root,LinearLayout.LayoutParams(-1,-2))
 }

 private fun buildCameraTile(seat:JSONObject,index:Int,isMain:Boolean,tileW:Int,tileH:Int):FrameLayout{
  val seatNumber=seat.optInt("seat_number",index+1)
  val uid=seat.optString("user_id").takeIf{it.isNotBlank()&&it!="null"}
  val occupied=uid!=null
  val name=seat.optString("display_name").takeIf{it.isNotBlank()&&it!="null"}
   ?:if(occupied)"متحدث" else "مقعد فارغ"
  val seatMuted=seat.optBoolean("is_muted",false)
  val seatClosed=!seat.optBoolean("is_open",true)
  val radius=dp(if(isMain)18 else 14).toFloat()
  val tile=FrameLayout(this).apply{
   isClickable=true
   isFocusable=true
   background=GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
    intArrayOf(Color.argb(72,255,255,255),Color.argb(26,255,255,255))).apply{
    cornerRadius=radius
    setStroke(dp(1),if(occupied)Color.argb(125,255,255,255) else Color.argb(60,255,255,255))
   }
   clipToOutline=true
   outlineProvider=object:android.view.ViewOutlineProvider(){
    override fun getOutline(view:View,outline:Outline){outline.setRoundRect(0,0,view.width,view.height,radius)}
   }
  }
  // ---- same data extraction as the audio seats (avatar, VIP, frame) ----
  val avatarUrl=resolveSeatAvatarUrl(seat)
  val seatUser=seat.optJSONObject("user")?:seat.optJSONObject("member")
  val nestedVip=seat.optJSONObject("vip_membership")
   ?:seat.optJSONObject("vip")
   ?:seatUser?.optJSONObject("vip_membership")
   ?:seatUser?.optJSONObject("vip")
   ?:seatUser?.optJSONObject("membership")
  val payloadVipLevel=readActiveVipLevel(nestedVip?:seatUser?:seat)
  val seatVipLevel=when{
   uid==currentUserId && currentUserVipLevel>0->currentUserVipLevel
   seat.has("vip_active") && !seat.optBoolean("vip_active")->0
   payloadVipLevel>0->payloadVipLevel
   else->0
  }
  val seatLevel=(if(seat.has("level"))seat.optInt("level",1) else seat.optInt("user_level",1)).coerceIn(1,100)

  // ---- avatar stage (shown when there is no live video) ----
  val ringPx=(minOf(tileW,tileH)*if(isMain)0.39f else 0.48f).toInt().coerceIn(dp(32),dp(110))
  val stagePx=(ringPx*70f/60f).toInt()
  val innerPx=(ringPx*52f/60f).toInt()
  val avatarInner=FrameLayout(this).apply{
   clipChildren=false
   clipToPadding=false
   if(occupied){
    addView(label(name.take(1).uppercase(),if(isMain)26f else 16f,Color.rgb(205,210,225),true),FrameLayout.LayoutParams(-1,-1,Gravity.CENTER))
   }else{
    addView(label(if(seatClosed)"🔒" else "+",if(isMain)34f else 24f,Color.argb(230,255,255,255),true),FrameLayout.LayoutParams(-1,-1,Gravity.CENTER))
   }
  }
  if(occupied && avatarUrl.isNotBlank()){
   val photo=ImageView(this).apply{
    scaleType=ImageView.ScaleType.CENTER_CROP
    clipToOutline=true
    background=GradientDrawable().apply{shape=GradientDrawable.OVAL;setColor(Color.TRANSPARENT)}
    tag=avatarUrl
   }
   avatarInner.addView(photo,FrameLayout.LayoutParams(-1,-1))
   loadAvatarInto(photo,avatarUrl)
  }
  val stage=FrameLayout(this).apply{
   clipChildren=false
   clipToPadding=false
   val wave=CircularAudioWaveView(this@RoomActivity)
   if(uid!=null){
    speakerWaveViews[uid]=wave
    wave.setLevel(activeSpeakerLevels[uid]?:0f)
   }
   addView(wave,FrameLayout.LayoutParams(-1,-1))
   val ring=FrameLayout(this@RoomActivity).apply{
    clipChildren=false
    clipToPadding=false
    background=GradientDrawable().apply{
     shape=GradientDrawable.OVAL
     if(occupied){
      setColor(Color.argb(40,0,0,0))
      setStroke(dp(2),Color.argb(225,255,255,255))
     }else{
      setColor(Color.argb(40,255,255,255))
      setStroke(dp(1),Color.argb(150,255,255,255),dp(4).toFloat(),dp(3).toFloat())
     }
    }
    addView(avatarInner,FrameLayout.LayoutParams(innerPx,innerPx,Gravity.CENTER))
   }
   addView(ring,FrameLayout.LayoutParams(ringPx,ringPx,Gravity.CENTER))
      val seatSvipLevel=(seat.optInt("svip_level",0).takeIf{it>0}
       ?:seatUser?.optInt("svip_level",0)?.takeIf{it>0}
       ?:uid?.let{svipLevelsByUser[it]}?:0).coerceIn(0,7)
      val svipFrameUrl=if(seatSvipLevel==1)null else seat.optString("svip_frame_asset_url").takeIf{it.startsWith("https://")}
      val frameUrl=svipFrameUrl ?: sequenceOf("equipped_frame_url","avatar_frame_url","frame_url","profile_frame_url")
       .map{seat.optString(it)}.firstOrNull{it.startsWith("https://")}
       ?:if(uid==currentUserId)currentUserEquippedFrameUrl else null
   if(occupied && !frameUrl.isNullOrBlank()){
    val frameView=RoyalGifFrame(this@RoomActivity).apply{visibility=View.VISIBLE;tag=frameUrl}
    addView(frameView,FrameLayout.LayoutParams(stagePx,stagePx,Gravity.CENTER))
    seatFrameViews.getOrPut(frameUrl){mutableListOf()}.add(frameView)
    loadSeatFrame(frameView,frameUrl)
   }
   if(occupied && seatSvipLevel==1)addLocalSvipOneFrame(this,stagePx)
  }
  tile.addView(stage,FrameLayout.LayoutParams(stagePx,stagePx,Gravity.CENTER))

  // ---- live camera video fills the whole tile ----
  val liveVideoTrack=if(occupied && uid!=null)videoTrackFor(uid) else null
  if(liveVideoTrack!=null){
   stage.visibility=View.GONE
   val videoRenderer=obtainCameraRenderer(uid!!,liveVideoTrack)
   tile.addView(videoRenderer,0,FrameLayout.LayoutParams(-1,-1))
  }

  // ---- top-right gift-points chip (reads optional fields, defaults to 0) ----
  val points=seat.optInt("gift_points",seat.optInt("score",0))
  val chip=LinearLayout(this).apply{
   orientation=LinearLayout.HORIZONTAL
   gravity=Gravity.CENTER_VERTICAL
   layoutDirection=View.LAYOUT_DIRECTION_LTR
   setPadding(dp(5),0,dp(5),0)
   background=GradientDrawable().apply{cornerRadius=dp(9).toFloat();setColor(Color.argb(120,0,0,0))}
   addView(label("$points",10f,Color.WHITE,true).apply{includeFontPadding=false})
   addView(View(this@RoomActivity).apply{
    background=GradientDrawable().apply{shape=GradientDrawable.OVAL;setColor(Color.rgb(255,196,40))}
   },LinearLayout.LayoutParams(dp(9),dp(9)).apply{marginStart=dp(3)})
  }
  tile.addView(chip,FrameLayout.LayoutParams(-2,dp(17),Gravity.TOP or Gravity.END).apply{setMargins(dp(4),dp(4),dp(4),dp(4))})

  // ---- muted indicator (top-left) ----
  if(occupied && seatMuted){
   tile.addView(label("🔇",10f,Color.WHITE).apply{
    background=GradientDrawable().apply{shape=GradientDrawable.OVAL;setColor(Color.argb(140,0,0,0))}
   },FrameLayout.LayoutParams(dp(18),dp(18),Gravity.TOP or Gravity.START).apply{setMargins(dp(4),dp(4),dp(4),dp(4))})
  }

  // ---- bottom bar: Host chip, VIP, name, level, seat number ----
  val bar=LinearLayout(this).apply{
   orientation=LinearLayout.HORIZONTAL
   gravity=Gravity.CENTER_VERTICAL
   layoutDirection=View.LAYOUT_DIRECTION_LTR
   setPadding(dp(5),dp(10),dp(5),dp(4))
   background=GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,intArrayOf(Color.TRANSPARENT,Color.argb(170,0,0,0)))
  }
  if(!isMain){
   bar.addView(label("$seatNumber",10f,Color.WHITE,true).apply{
    includeFontPadding=false
    background=GradientDrawable().apply{shape=GradientDrawable.OVAL;setColor(Color.argb(140,0,0,0))}
   },LinearLayout.LayoutParams(dp(17),dp(17)).apply{marginEnd=dp(4)})
  }
  if(occupied){
   bar.addView(label(name,if(isMain)12f else 10f,if(seatLevel>=100)Color.rgb(255,220,142) else Color.WHITE,true).apply{
    maxLines=1
    ellipsize=android.text.TextUtils.TruncateAt.END
    includeFontPadding=false
    gravity=Gravity.CENTER_VERTICAL or Gravity.START
    setShadowLayer(3f,0f,1f,Color.argb(190,0,0,0))
   },LinearLayout.LayoutParams(0,-2,1f))
   if(seatVipLevel>0){
    bar.addView(label("VIP$seatVipLevel",8f,Color.rgb(60,38,4),true).apply{
     includeFontPadding=false
     setPadding(dp(4),dp(1),dp(4),dp(1))
     background=GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,intArrayOf(Color.rgb(255,226,138),Color.rgb(240,172,60))).apply{cornerRadius=dp(7).toFloat()}
    },LinearLayout.LayoutParams(-2,-2).apply{marginStart=dp(3)})
   }
   if(seatLevel>=100){
    bar.addView(label("♛100",8f,Color.rgb(255,224,151),true).apply{
     includeFontPadding=false
     background=GradientDrawable().apply{cornerRadius=dp(7).toFloat();setColor(Color.argb(155,95,65,18));setStroke(dp(1),Color.rgb(218,174,78))}
     setPadding(dp(3),0,dp(3),0)
    },LinearLayout.LayoutParams(-2,dp(14)).apply{marginStart=dp(3)})
   }
   if(isMain){
    bar.addView(label("المضيف",9f,Color.WHITE,true).apply{
     includeFontPadding=false
     setPadding(dp(6),dp(2),dp(6),dp(2))
     background=GradientDrawable().apply{cornerRadius=dp(8).toFloat();setColor(Color.rgb(40,170,110))}
    },LinearLayout.LayoutParams(-2,-2).apply{marginStart=dp(4)})
   }
  }else{
   bar.addView(label(if(seatClosed)"مغلق" else "متاح",if(isMain)12f else 10f,Color.argb(200,225,235,245),false).apply{
    includeFontPadding=false
    gravity=Gravity.CENTER_VERTICAL or Gravity.START
   },LinearLayout.LayoutParams(0,-2,1f))
  }
  tile.addView(bar,FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM))

  // ---- same interactions as before ----
  if(occupied){
   tile.setOnClickListener{
    if(isOwner)seatClick(seat,seatNumber,uid,name)
    else openSeatProfile(uid!!,seat,name,avatarUrl)
   }
   tile.setOnLongClickListener{seatClick(seat,seatNumber,uid,name);true}
  }else{
   tile.setOnClickListener{claimCameraSeat(seatNumber)}
  }
  return tile
 }
 private fun addLocalSvipOneFrame(target:FrameLayout,sizePx:Int){
  val frame=ImageView(this).apply{
   setImageResource(R.drawable.svip1_gold_avatar_frame)
   scaleType=ImageView.ScaleType.FIT_XY
   isClickable=false
   isFocusable=false
   contentDescription="إطار SVIP 1"
  }
  target.addView(frame,FrameLayout.LayoutParams(sizePx,sizePx,Gravity.CENTER))
 }

 private fun loadSeatFrame(view:RoyalGifFrame,url:String){
  val cached=seatFrameBytes[url]
  if(cached!=null){view.setGif(cached);view.startAnimation();return}
  if(!seatFrameLoading.add(url))return
  scope.launch{
   try{
    val bytes=withContext(Dispatchers.IO){
     java.net.URL(url).openConnection().apply{connectTimeout=10000;readTimeout=15000}.getInputStream().use{it.readBytes()}
    }
    if(bytes.isNotEmpty()){
     seatFrameBytes[url]=bytes
     seatFrameViews[url]?.toList()?.forEach{frame->
      if(frame.tag==url && frame.isAttachedToWindow){
       frame.setGif(bytes)
       frame.startAnimation()
      }
     }
    }
   }catch(e:Exception){
    android.util.Log.e("RoomAvatarFrame","Failed to load equipped frame",e)
   }finally{seatFrameLoading.remove(url)}
  }
 }
 private fun resolveSeatAvatarUrl(seat:JSONObject):String{
  fun first(obj:JSONObject?,keys:Array<String>):String{
   if(obj==null)return ""
   for(key in keys){
    val value=obj.optString(key).trim()
    if(value.isNotEmpty() && value!="null" && value!="undefined")return value
   }
   return ""
  }
  val keys=arrayOf("avatar_url","profile_image","avatar","image_url","photo_url","picture","user_avatar","profile_picture")
  val nested=arrayOf("user","member","profile","account")
  first(seat,keys).takeIf{it.isNotBlank()}?.let{return it}
  for(key in nested){
   val obj=seat.optJSONObject(key)?:continue
   first(obj,keys).takeIf{it.isNotBlank()}?.let{return it}
   first(obj.optJSONObject("profile"),keys).takeIf{it.isNotBlank()}?.let{return it}
  }
  return ""
 }

 private fun applyAvatarBitmapToTree(root:View,url:String,bitmap:Bitmap){
  if(root is ImageView && root.tag==url)root.setImageBitmap(bitmap)
  if(root is android.view.ViewGroup){
   for(index in 0 until root.childCount){
    applyAvatarBitmapToTree(root.getChildAt(index),url,bitmap)
   }
  }
 }

 private fun loadAvatarInto(view:ImageView,url:String){
  if(url.isBlank())return
  val cached=avatarBitmaps[url]
  if(cached!=null){
   view.setImageBitmap(cached)
   return
  }
  // A request already in progress will update every currently attached view
  // with this URL when it finishes, including views created by a seat redraw.
  if(!avatarLoading.add(url))return
  scope.launch{
   try{
    val bitmap=withContext(Dispatchers.IO){
     java.net.URL(url).openConnection().apply{
      connectTimeout=10000
      readTimeout=15000
      useCaches=true
     }.getInputStream().use{BitmapFactory.decodeStream(it)}
    }
    if(bitmap!=null){
     avatarBitmaps[url]=bitmap
     if(::grid.isInitialized)applyAvatarBitmapToTree(grid,url,bitmap)
     if(::memberAvatars.isInitialized)applyAvatarBitmapToTree(memberAvatars,url,bitmap)
     if(::ownerAvatarView.isInitialized && ownerAvatarView.tag==url)ownerAvatarView.setImageBitmap(bitmap)
     floatingRoomOverlay?.let{applyAvatarBitmapToTree(it,url,bitmap)}
     pipMiniLayer?.let{applyAvatarBitmapToTree(it,url,bitmap)}
     if(view.tag==url)view.setImageBitmap(bitmap)
    }
   }catch(_:Exception){}finally{avatarLoading.remove(url)}
  }
 }
 private fun openSeatProfile(uid:String,seat:JSONObject,fallbackName:String,fallbackAvatar:String){
  if(uid.isBlank()||uid=="null")return
  val loading=AlertDialog.Builder(this,android.R.style.Theme_DeviceDefault_Dialog_Alert)
   .setMessage("جارٍ تحميل الملف الشخصي...")
   .setNegativeButton("إغلاق",null).create()
  loading.show()
  scope.launch{
   try{
    val response=withContext(Dispatchers.IO){AuthApi.get("/api/users/$uid",authToken)}
    if(response.status !in 200..299)throw Exception(response.body.optString("error","تعذر تحميل الملف الشخصي"))
    val user=response.body.optJSONObject("user")
     ?:response.body.optJSONObject("profile")
     ?:response.body
    val merged=JSONObject(seat.toString())
    merged.put("user_id",uid)
    val keys=listOf(
     "display_name","username","public_id","account_id","avatar_url","profile_image",
     "total_xp","level","user_level","bio","svip_level",
     "fans_count","fans","followers_count","followersCount",
     "following_count","following","follow_count","followings_count",
     "diamonds_sent","total_diamonds_sent","sent_diamonds","total_sent",
     "diamonds_received","total_diamonds_received","received_diamonds","total_received"
    )
    for(key in keys){
     if(user.has(key)&&user.opt(key)!=JSONObject.NULL)merged.put(key,user.opt(key))
    }
    val stats=user.optJSONObject("stats")
     ?:user.optJSONObject("statistics")
     ?:user.optJSONObject("profile_stats")
    if(stats!=null){
     for(key in keys)if(stats.has(key)&&stats.opt(key)!=JSONObject.NULL)merged.put(key,stats.opt(key))
    }
    if(merged.optString("display_name").isBlank()||merged.optString("display_name")=="null")
     merged.put("display_name",fallbackName)
    if(merged.optString("avatar_url").isBlank()||merged.optString("avatar_url")=="null")
     merged.put("avatar_url",fallbackAvatar)
    if(merged.optString("public_id").isBlank()||merged.optString("public_id")=="null"){
     val publicId=seat.optString("public_id").takeIf{it.isNotBlank()&&it!="null"}
      ?:seat.optString("account_id").takeIf{it.isNotBlank()&&it!="null"}
     if(publicId!=null)merged.put("public_id",publicId)
    }
    loading.dismiss()
    renderMemberProfile(merged)
   }catch(e:Exception){
    loading.dismiss()
    Toast.makeText(this@RoomActivity,e.message?:"تعذر تحميل الملف الشخصي",Toast.LENGTH_SHORT).show()
   }
  }
 }
 private fun showAudioSeatLockMenu(seatNumber:Int,isLocked:Boolean){
   if(!isOwner || seatNumber<=1)return
   showActionSheet("إدارة المقعد $seatNumber",listOf(if(isLocked)"فتح المقعد" else "قفل المقعد")){
    scope.launch{
     try{
      val result=withContext(Dispatchers.IO){AuthApi.post("/api/voice-rooms/$roomId/seats/$seatNumber/lock",JSONObject().put("locked",!isLocked),authToken)}
      if(result.status in 200..299){loadSeats();broadcastRoomSync("seats");Toast.makeText(this@RoomActivity,if(isLocked)"تم فتح المقعد" else "تم قفل المقعد",Toast.LENGTH_SHORT).show()}
      else Toast.makeText(this@RoomActivity,result.body.optString("error","تعذر تغيير حالة المقعد"),Toast.LENGTH_SHORT).show()
     }catch(_:Exception){Toast.makeText(this@RoomActivity,"تعذر الاتصال بالخادم",Toast.LENGTH_SHORT).show()}
    }
   }
  }

  private fun seatClick(s:JSONObject,n:Int,uid:String?,name:String){
  if(roomMode=="camera"){cameraSeatClick(s,n,uid,name);return}
  if(uid==null){if(isOwner)showAudioSeatLockMenu(n,s.optBoolean("is_locked",false)) else if(s.optBoolean("is_locked",false))Toast.makeText(this,"هذا المقعد مقفل من صاحب الغرفة",Toast.LENGTH_SHORT).show() else claimSeat(n);return}
  if(uid==currentUserId && isOwner && n==1)return
  if(uid==currentUserId){
   showActionSheet("إدارة مقعدك",listOf(if(microphoneEnabled)"كتم صوت المايك" else "تشغيل المايك","مغادرة المقعد")){which->
    if(which==0)toggleMic() else leaveSeat(n)
   }
   return
  }
  if(!isOwner){
   showMemberProfile(JSONObject(s.toString()).put("user_id",uid).put("display_name",name))
   return
  }
  val muted=s.optBoolean("is_muted")
  showActionSheet(name,listOf(if(muted)"إلغاء الكتم" else "كتم المتحدث","إزالة من المقعد")){which->
    scope.launch {
     try {
      val result=withContext(Dispatchers.IO) {
       if(which==0) AuthApi.post("/api/voice-rooms/$roomId/seats/$n/mute",JSONObject().put("muted",!muted),authToken)
       else AuthApi.delete("/api/voice-rooms/$roomId/seats/$n",authToken)
      }
      if(result.status in 200..299){loadSeats();broadcastRoomSync("seats")}
      else Toast.makeText(this@RoomActivity,result.body.optString("error","تعذر تنفيذ العملية"),Toast.LENGTH_SHORT).show()
     } catch(_:Exception) {
      Toast.makeText(this@RoomActivity,"تعذر الاتصال بالخادم",Toast.LENGTH_SHORT).show()
     }
    }
   }
 }
 private fun leaveSeat(n:Int){
  scope.launch{
   try{
    val result=withContext(Dispatchers.IO){AuthApi.delete("/api/voice-rooms/$roomId/seats/$n",authToken)}
    if(result.status in 200..299){
     try{room.disconnect()}catch(_:Exception){}
     connected=false;isSeated=false;microphoneEnabled=false
     loadSeats();broadcastRoomSync("seats");connect()
     Toast.makeText(this@RoomActivity,"غادرت المقعد، يمكنك البقاء مستمعاً",Toast.LENGTH_SHORT).show()
    }else Toast.makeText(this@RoomActivity,result.body.optString("error","تعذر مغادرة المقعد"),Toast.LENGTH_SHORT).show()
   }catch(_:Exception){
    Toast.makeText(this@RoomActivity,"تعذر الاتصال بالخادم",Toast.LENGTH_SHORT).show()
   }
  }
 }
 private fun cameraSeatClick(s:JSONObject,n:Int,uid:String?,name:String){
  if(uid==null){claimCameraSeat(n);return}
  val muted=s.optBoolean("is_muted",false)
  val isOpen=s.optBoolean("is_open",true)
  if(uid==currentUserId){
   showActionSheet("إدارة مقعد الكاميرا",listOf(if(microphoneEnabled)"كتم صوت المايك" else "تشغيل المايك","إيقاف الكاميرا ومغادرة المقعد")){which->
    if(which==0)toggleMic() else leaveCameraSeat(n)
   }
   return
  }
  if(!isOwner){
   showMemberProfile(JSONObject(s.toString()).put("user_id",uid).put("display_name",name))
   return
  }
  showActionSheet(name,listOf(if(muted)"إلغاء كتم المايك" else "كتم المايك", "إزالة من مقعد الكاميرا", if(isOpen)"إغلاق المقعد" else "فتح المقعد", "تعيين كاميرته رئيسية")){which->
   scope.launch{
    try{
     val result=withContext(Dispatchers.IO){when(which){
      0->AuthApi.post("/api/voice-rooms/$roomId/camera-seats/$n/mute",JSONObject().put("muted",!muted),authToken)
      1->AuthApi.delete("/api/voice-rooms/$roomId/camera-seats/$n",authToken)
      2->AuthApi.put("/api/voice-rooms/$roomId/camera-seats/$n/open",JSONObject().put("isOpen",!isOpen),authToken)
      else->AuthApi.put("/api/voice-rooms/$roomId/camera-main",JSONObject().put("userId",uid),authToken)
     }}
     if(result.status in 200..299){loadSeats();broadcastRoomSync("seats");Toast.makeText(this@RoomActivity,"تم تحديث مقعد الكاميرا",Toast.LENGTH_SHORT).show()}
     else Toast.makeText(this@RoomActivity,result.body.optString("error","تعذر تنفيذ العملية"),Toast.LENGTH_SHORT).show()
    }catch(_:Exception){Toast.makeText(this@RoomActivity,"تعذر الاتصال بالخادم",Toast.LENGTH_SHORT).show()}
   }
  }
 }
 private fun claimCameraSeat(n:Int){
  if(!connected){Toast.makeText(this,"انتظر اتصال الغرفة ثم حاول مجدداً",Toast.LENGTH_SHORT).show();return}
  scope.launch{
   try{
    val r=withContext(Dispatchers.IO){AuthApi.post("/api/voice-rooms/$roomId/camera-seats/$n/claim",JSONObject(),authToken)}
    if(r.status in 200..299){
     try{room.disconnect()}catch(_:Exception){}
     connected=false;isSeated=true;cameraEnabled=false
     connect()
     Toast.makeText(this@RoomActivity,"تم حجز مقعد الكاميرا $n",Toast.LENGTH_SHORT).show()
    }else Toast.makeText(this@RoomActivity,r.body.optString("error","تعذر حجز مقعد الكاميرا"),Toast.LENGTH_SHORT).show()
   }catch(_:Exception){Toast.makeText(this@RoomActivity,"تعذر الاتصال بالخادم",Toast.LENGTH_SHORT).show()}
  }
 }
 private fun leaveCameraSeat(n:Int){
  scope.launch{
   try{
    if(cameraEnabled){try{room.localParticipant.setCameraEnabled(false)}catch(_:Exception){};cameraEnabled=false}
    val result=withContext(Dispatchers.IO){AuthApi.delete("/api/voice-rooms/$roomId/camera-seats/$n",authToken)}
    if(result.status in 200..299){
     try{room.disconnect()}catch(_:Exception){}
     connected=false;isSeated=false;canPublishVideo=false
     loadSeats();broadcastRoomSync("seats");connect()
    }else Toast.makeText(this@RoomActivity,result.body.optString("error","تعذر مغادرة مقعد الكاميرا"),Toast.LENGTH_SHORT).show()
   }catch(_:Exception){Toast.makeText(this@RoomActivity,"تعذر الاتصال بالخادم",Toast.LENGTH_SHORT).show()}
  }
 }
 private fun claimSeat(n:Int){
  if(!connected){Toast.makeText(this,"انتظر اتصال الغرفة ثم حاول مجدداً",Toast.LENGTH_SHORT).show();return}
  scope.launch{
   try{
    val r=withContext(Dispatchers.IO){AuthApi.post("/api/voice-rooms/$roomId/seats/$n/claim",JSONObject(),authToken)}
    if(r.status in 200..299){
     Toast.makeText(this@RoomActivity,"جلست على المقعد $n",Toast.LENGTH_SHORT).show()
     try{room.disconnect()}catch(_:Exception){}
     connected=false
     isSeated=true
     connect()
    }else Toast.makeText(this@RoomActivity,r.body.optString("error","تعذر الجلوس على المقعد"),Toast.LENGTH_SHORT).show()
   }catch(_:Exception){Toast.makeText(this@RoomActivity,"تعذر الاتصال بالخادم",Toast.LENGTH_SHORT).show()}
  }
 }
 private fun requestScreenShare(){
  if(!connected || leaving){
   Toast.makeText(this,"انتظر اتصال الغرفة أولاً",Toast.LENGTH_SHORT).show()
   return
  }
  if(screenShareActive){stopScreenShare();return}
  scope.launch{
   try{
    val lease=withContext(Dispatchers.IO){AuthApi.post("/api/voice-rooms/$roomId/screen-share/start",JSONObject(),authToken)}
    if(lease.status !in 200..299){
     Toast.makeText(this@RoomActivity,lease.body.optString("error","تعذر بدء مشاركة الشاشة"),Toast.LENGTH_LONG).show()
     return@launch
    }
    val manager=getSystemService(android.content.Context.MEDIA_PROJECTION_SERVICE) as android.media.projection.MediaProjectionManager
    val captureIntent=if(Build.VERSION.SDK_INT>=34){
     // Entire default display only: skips the "one app / entire screen" chooser.
     manager.createScreenCaptureIntent(android.media.projection.MediaProjectionConfig.createConfigForDefaultDisplay())
    }else manager.createScreenCaptureIntent()
    @Suppress("DEPRECATION")
    startActivityForResult(captureIntent,screenShareRequestCode)
   }catch(e:Exception){
    releaseScreenShareLease()
    Toast.makeText(this@RoomActivity,e.message?: "تعذر طلب مشاركة الشاشة",Toast.LENGTH_LONG).show()
   }
  }
 }


 private fun startScreenShareHeartbeat(){
  screenShareHeartbeatJob?.cancel()
  screenShareHeartbeatJob=scope.launch{
   while(isActive && screenShareActive && !leaving){
    delay(10000)
    try{
     val response=withContext(Dispatchers.IO){
      AuthApi.post("/api/voice-rooms/$roomId/screen-share/heartbeat",JSONObject(),authToken)
     }
     if(response.status !in 200..299){
      android.util.Log.w("BAK_SCREEN_SHARE","heartbeat rejected: HTTP ${response.status}")
      try{room.localParticipant.setScreenShareEnabled(false)}catch(e:Exception){
       android.util.Log.w("BAK_SCREEN_SHARE","could not disable revoked screen share",e)
      }
      screenShareActive=false
      screenShareHeartbeatJob=null
      withContext(Dispatchers.IO){
       try{AuthApi.post("/api/voice-rooms/$roomId/screen-share/stop",JSONObject(),authToken)}catch(_:Exception){}
      }
      Toast.makeText(this@RoomActivity,"انتهت صلاحية مشاركة الشاشة أو لم تعد مسموحة",Toast.LENGTH_LONG).show()
      break
     }
    }catch(e:CancellationException){throw e}
    catch(e:Exception){android.util.Log.w("BAK_SCREEN_SHARE","heartbeat failed: ${e.message}")}
   }
  }
 }

 private fun releaseScreenShareLease(){
  screenShareHeartbeatJob?.cancel()
  screenShareHeartbeatJob=null
  scope.launch{
   try{withContext(Dispatchers.IO){AuthApi.post("/api/voice-rooms/$roomId/screen-share/stop",JSONObject(),authToken)}}catch(_:Exception){}
  }
 }

 private suspend fun stopScreenShareForExit(){
  screenShareHeartbeatJob?.cancel()
  screenShareHeartbeatJob=null
  if(screenShareActive){
   try{room.localParticipant.setScreenShareEnabled(false)}catch(e:Exception){
    android.util.Log.w("BAK_SCREEN_SHARE","screen share stop during room exit failed",e)
   }
  }
  screenShareActive=false
  try{
   withContext(Dispatchers.IO){
    AuthApi.post("/api/voice-rooms/$roomId/screen-share/stop",JSONObject(),authToken)
   }
  }catch(e:Exception){
   android.util.Log.w("BAK_SCREEN_SHARE","server lease release during room exit failed: ${e.message}")
  }
 }

 private fun stopScreenShare(){
  scope.launch{
   try{room.localParticipant.setScreenShareEnabled(false)}catch(e:Exception){
    android.util.Log.w("BAK_SCREEN_SHARE","stop failed: ${e.message}")
   }finally{
    screenShareActive=false
    releaseScreenShareLease()
    drawSeats()
    Toast.makeText(this@RoomActivity,"تم إيقاف مشاركة الشاشة",Toast.LENGTH_SHORT).show()
   }
  }
 }

 private fun connect(){
  status.text="جارٍ الاتصال بخادم الصوت..."
  val connectStartedAt=android.os.SystemClock.elapsedRealtime()
  scope.launch {
   try {
    val r=withContext(Dispatchers.IO){AuthApi.post("/api/voice-rooms/$roomId/token",JSONObject(),authToken)}
    val tokenReadyAt=android.os.SystemClock.elapsedRealtime()
    android.util.Log.i("BAK_VOICE_PERF","token_ms=${tokenReadyAt-connectStartedAt}")
    if(r.status !in 200..299){
     val detail=r.body.optString("stage")
     val code=r.body.optString("code")
     val reason=r.body.optString("error","تعذر إصدار رمز الصوت")
     throw Exception(reason + if(detail.isNotBlank()) " ($detail/$code)" else " (HTTP ${r.status})")
    }
    val liveKitStartedAt=android.os.SystemClock.elapsedRealtime()
    room.connect(r.body.optString("serverUrl"),r.body.optString("participantToken"))
    val liveKitReadyAt=android.os.SystemClock.elapsedRealtime()
    android.util.Log.i("BAK_VOICE_PERF","livekit_connect_ms=${liveKitReadyAt-liveKitStartedAt}, total_ms=${liveKitReadyAt-connectStartedAt}")
    startSpeakerTracking()
    canPublishVideo=r.body.optBoolean("canPublishVideo",false)
    cameraEnabled=false
    refreshCameraControl()
    microphoneEnabled=r.body.optBoolean("canPublish",false)
    room.localParticipant.setMicrophoneEnabled(microphoneEnabled)
    android.util.Log.i("BAK_VOICE_PERF","mic_ready_total_ms=${android.os.SystemClock.elapsedRealtime()-connectStartedAt}")
    connected=true
    try {
     val service=Intent(this@RoomActivity,VoiceForegroundService::class.java).apply {
      putExtra(VoiceForegroundService.EXTRA_ROOM_ID,roomId)
      putExtra(VoiceForegroundService.EXTRA_AUTH_TOKEN,authToken)
     }
     if(Build.VERSION.SDK_INT>=26) startForegroundService(service) else startService(service)
    } catch(e:Exception) {
     android.util.Log.e("BAK_VOICE","Could not start voice presence service",e)
    }
    refreshPictureInPictureParams()
    status.text=if(isSeated && microphoneEnabled) "متصل • أنت على المقعد والمايك جاهز" else "متصل كمستمع • اضغط على مقعد فارغ للجلوس"
    loadSeats()
    broadcastRoomSync("members")
    startRoomMembershipWatch()
    startAccountBanWatch()
    startRoomGiftWatch()
    preloadRoomGiftAnimations()
    startTrendRefresh()
    startTrendHeartbeat()
   } catch(e:Exception) {
    status.text=e.message?:"تعذر الاتصال"
   }
  }
 }
 private fun startSpeakerTracking(){
  speakerEventsJob?.cancel()
  speakerEventsJob=scope.launch{
   try{
    room.events.collect{event->
     when(event){
      is RoomEvent.TrackSubscribed->{
       val identity=event.participant.identity?.value
       val video=event.track as? VideoTrack
       if(identity!=null && video!=null && event.publication.source==Track.Source.CAMERA){cameraTracks[identity]=video;drawSeats()}
       if(identity!=null && video!=null && event.publication.source==Track.Source.SCREEN_SHARE){screenTracks[identity]=video;drawSeats()}
      }
      is RoomEvent.TrackUnsubscribed->{
       val identity=event.participant.identity?.value
       if(identity!=null && event.track is VideoTrack){
        val unsubscribedTrack=event.track as VideoTrack
        if(cameraTracks[identity] === unsubscribedTrack){cameraTracks.remove(identity)}
        if(screenTracks[identity] === unsubscribedTrack){screenTracks.remove(identity)}
        drawSeats()
       }
      }
      is RoomEvent.DataReceived->{
       if(event.topic=="bak.room.sync"){
        // Another member just changed something: refresh now instead of waiting for the next poll.
        when(try{JSONObject(event.data.toString(Charsets.UTF_8)).optString("k")}catch(_:Exception){""}){
         "chat"->loadRoomMessages()
         "seats"->loadSeats()
         "members"->{loadRoomMembers();loadSeats()}
         else->{loadRoomMessages();loadSeats()}
        }
       }
       if(event.topic=="bak.room.music"){
        try{
         val payload=JSONObject(event.data.toString(Charsets.UTF_8))
         when(payload.optString("action")){
          "play"->{val title=payload.optString("title").ifBlank{"موسيقى الغرفة"};remoteRoomMusicTitle=title;showRoomMusicIndicator(title)}
          "stop"->{remoteRoomMusicTitle=null;hideRoomMusicIndicator()}
         }
        }catch(e:Exception){android.util.Log.w("BAK_ROOM_MUSIC","Invalid room music event",e)}
       }
      }
      is RoomEvent.ActiveSpeakersChanged->{
      val fresh=HashMap<String,Float>()
      for(participant in event.speakers){
       val identity=participant.identity?.value ?: continue
       if(participant.isSpeaking){
        fresh[identity]=participant.audioLevel.toFloat().coerceIn(0f,1f).coerceAtLeast(0.18f)
       }
      }
      activeSpeakerLevels.clear()
      activeSpeakerLevels.putAll(fresh)
      for((userId,wave) in speakerWaveViews){wave.setLevel(activeSpeakerLevels[userId]?:0f)}
      if(pipModeActive)renderPipMiniLayer()
     renderFloatingRoomOverlay()
      }
      else->{ /* Ignore unrelated LiveKit room events. */ }
     }
    }
   }catch(_:CancellationException){}
   catch(_:Exception){}
  }
 }
 private var membershipWatch:Job?=null
 private var accountBanWatch:Job?=null
 private fun showRoomJoinToast(notice:RoomJoinNotice){
  if(!::roomOverlayLayer.isInitialized || isFinishing || leaving)return
  if(notice.svipLevel in 1..7 && notice.svipEntryEffectUrl.startsWith("https://"))playSvipEntryEffect(notice.svipEntryEffectUrl)
  pendingJoinToasts.add(notice)
  if(!joinToastShowing)showNextRoomJoinToast()
 }
 private fun showNextRoomJoinToast(){
  if(joinToastShowing || pendingJoinToasts.isEmpty() || isFinishing || leaving)return
  if(!::roomOverlayLayer.isInitialized || !::grid.isInitialized)return
  joinToastShowing=true
  val notice=pendingJoinToasts.removeAt(0)
  val isLevel100=notice.level>=100
  val card=LinearLayout(this).apply{   orientation=LinearLayout.HORIZONTAL
   gravity=Gravity.CENTER_VERTICAL
   layoutDirection=View.LAYOUT_DIRECTION_RTL
   setPadding(dp(10),dp(8),dp(12),dp(8))
   background=if(isLevel100) GradientDrawable(
    GradientDrawable.Orientation.LEFT_RIGHT,
    intArrayOf(Color.rgb(51,51,51),Color.rgb(31,25,40),Color.rgb(79,53,21))
   ).apply{cornerRadius=dp(17).toFloat();setStroke(dp(1),Color.rgb(231,190,96))}
   else GradientDrawable(
    GradientDrawable.Orientation.LEFT_RIGHT,
    intArrayOf(Color.argb(225,94,94,94),Color.argb(225,255,64,129))
   ).apply{cornerRadius=dp(26).toFloat();setStroke(dp(1),Color.argb(120,255,255,255))}
   elevation=dp(if(isLevel100)7 else 3).toFloat()
   alpha=0f
   translationX=-(resources.displayMetrics.widthPixels.toFloat())
   contentDescription="${notice.name} انضم إلى الغرفة، المستوى ${notice.level}"
  }
  val avatar=ImageView(this).apply{
   scaleType=ImageView.ScaleType.CENTER_CROP
   background=GradientDrawable().apply{
    shape=GradientDrawable.OVAL
    setColor(Color.rgb(48,48,48))
    setStroke(dp(if(isLevel100)2 else 1),if(isLevel100)Color.rgb(244,205,115) else Color.argb(120,255,255,255))
   }
   clipToOutline=true
   if(notice.avatarUrl.isNotBlank()){tag=notice.avatarUrl;loadAvatarInto(this,notice.avatarUrl)}
   else setImageDrawable(VectorIcon("user",Color.LTGRAY,dp(20)))
  }
  card.addView(avatar,LinearLayout.LayoutParams(dp(38),dp(38)).apply{marginEnd=dp(8)})
  val info=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER_VERTICAL}
  val line=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
  line.addView(TextView(this).apply{
   text=notice.name;textSize=12.5f;maxLines=1
   ellipsize=android.text.TextUtils.TruncateAt.END
   setTextColor(if(isLevel100)Color.rgb(255,224,160) else Color.WHITE)
   typeface=android.graphics.Typeface.create("sans-serif",android.graphics.Typeface.BOLD)
  },LinearLayout.LayoutParams(0,dp(21),1f))
  line.addView(TextView(this).apply{
   text="LV ${notice.level}";textSize=9.5f;gravity=Gravity.CENTER
   setTextColor(if(isLevel100)Color.rgb(255,228,166) else Color.rgb(224,224,224))
   typeface=android.graphics.Typeface.create("sans-serif",android.graphics.Typeface.BOLD)
   setPadding(dp(7),dp(3),dp(7),dp(3))
   background=GradientDrawable().apply{
    cornerRadius=dp(9).toFloat()
    setColor(if(isLevel100)Color.argb(105,214,164,57) else Color.argb(85,130,130,130))
    setStroke(dp(1),if(isLevel100)Color.rgb(230,187,93) else Color.argb(110,202,202,202))
   }
  },LinearLayout.LayoutParams(-2,dp(21)))
  if(notice.svipLevel in 1..7){
   line.addView(TextView(this).apply{
    text="SVIP ${notice.svipLevel}";textSize=8.5f;gravity=Gravity.CENTER;setTextColor(Color.rgb(255,226,151))
    typeface=android.graphics.Typeface.create("sans-serif",android.graphics.Typeface.BOLD);setPadding(dp(5),dp(3),dp(5),dp(3))
    background=GradientDrawable().apply{cornerRadius=dp(8).toFloat();setColor(Color.argb(100,125,83,24));setStroke(dp(1),Color.rgb(226,184,91))}
   },LinearLayout.LayoutParams(-2,dp(21)).apply{marginStart=dp(4)})
  }
  info.addView(line)
  info.addView(TextView(this).apply{
   text=if(isLevel100)"انضم إلى الغرفة" else "دخل الغرفة"
   textSize=10f
   setTextColor(if(isLevel100)Color.rgb(244,211,153) else Color.rgb(210,204,222))
   setPadding(0,dp(1),0,0)
  })
  card.addView(info,LinearLayout.LayoutParams(0,-2,1f))
  val width=resources.displayMetrics.widthPixels-dp(42)
  val params=FrameLayout.LayoutParams(width,-2,Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply{
   marginStart=dp(21);marginEnd=dp(21)
  }
  roomOverlayLayer.addView(card,params)
  // Anchor the flying banner just below the seats, not over the chat messages.
  roomOverlayLayer.post{
   if(card.parent==null)return@post
   val seatPos=IntArray(2);val overlayPos=IntArray(2)
   grid.getLocationOnScreen(seatPos);roomOverlayLayer.getLocationOnScreen(overlayPos)
   params.topMargin=(seatPos[1]-overlayPos[1]+(grid.height*grid.scaleY).toInt()+dp(7)).coerceAtLeast(dp(110))
   card.layoutParams=params
   card.animate().alpha(1f).translationX(0f).setDuration(430)
    .setInterpolator(android.view.animation.DecelerateInterpolator(1.4f))
    .withEndAction{
     card.postDelayed({
      if(card.parent==null)return@postDelayed
      card.animate().alpha(0f).translationX(-width.toFloat()).setDuration(430)
       .setInterpolator(android.view.animation.AccelerateInterpolator())
       .withEndAction{
        roomOverlayLayer.removeView(card)
        joinToastShowing=false
        showNextRoomJoinToast()
       }.start()
     },1500)
    }.start()
  }
 }
 private fun showRoomGiftPicker(){
  if(roomId.isBlank() || authToken.isBlank()){Toast.makeText(this,"تعذر التحقق من الغرفة أو تسجيل الدخول",Toast.LENGTH_SHORT).show();return}
  val recipients=(0 until roomMembers.length()).mapNotNull{roomMembers.optJSONObject(it)}
   .filter{it.optString("user_id").isNotBlank() && it.optString("user_id")!="null" && it.optString("user_id")!=currentUserId}
  if(recipients.isEmpty()){loadRoomMembers();Toast.makeText(this,"لا يوجد أعضاء آخرون في الغرفة حالياً",Toast.LENGTH_SHORT).show();return}
  val names=recipients.map{it.optString("display_name").ifBlank{it.optString("username","مستخدم")}}.toTypedArray()
  showActionSheet("إلى من ترسل الهدية؟",names.toList()){which->
   val selected=recipients[which];loadGiftCatalogAndChoose(selected.optString("user_id"),names[which])
  }
 }
 private fun loadGiftCatalogAndChoose(recipientId:String,recipientName:String){
  scope.launch{try{
   val response=withContext(Dispatchers.IO){giftRepository.loadCatalog(authToken)}
   if(response.status !in 200..299){Toast.makeText(this@RoomActivity,response.body.optString("error","تعذر تحميل الهدايا"),Toast.LENGTH_LONG).show();return@launch}
   val gifts=giftRepository.getGifts()
   if(gifts.isEmpty()){Toast.makeText(this@RoomActivity,"لا توجد هدايا متاحة حالياً",Toast.LENGTH_SHORT).show();return@launch}
   val walletResult=withContext(Dispatchers.IO){AuthApi.get("/api/wallet",authToken)}
   val wallet=if(walletResult.status in 200..299) walletResult.body.optJSONObject("wallet")?:walletResult.body else null
   val coins=wallet?.optLong("recharge_coins")
   showGiftCatalogDialog(gifts,recipientId,recipientName,coins)
  }catch(_:Exception){Toast.makeText(this@RoomActivity,"تعذر الاتصال بخادم الهدايا",Toast.LENGTH_LONG).show()}}
 }
 private fun giftArtwork(gift:Gift):Int=when(gift.id.lowercase()){
  "butterfly","crystal_butterfly"->R.drawable.gift_crystal_butterfly
  "rose","golden_rose","rose_bouquet"->R.drawable.gift_rose_bouquet
  "donut"->R.drawable.gift_donut
  "magic_star"->R.drawable.gift_magic_star
  "pink_kiss"->R.drawable.gift_pink_kiss
  "magic_lantern"->R.drawable.gift_magic_lantern
  "ruby_ring"->R.drawable.gift_ruby_ring
  "royal_crown"->R.drawable.gift_royal_crown
  else->0 }
 private fun showGiftCatalogDialog(gifts:List<Gift>,recipientId:String,recipientName:String,coins:Long?){
  val ink=Color.argb(30,255,255,255)
  val purple=Color.rgb(255,64,129)
  val muted=Color.rgb(160,151,170)
  val gold=Color.rgb(255,196,49)
  val root=LinearLayout(this).apply{
   orientation=LinearLayout.VERTICAL
   setPadding(dp(14),dp(10),dp(14),dp(14))
   background=sheetBg()
   addView(View(this@RoomActivity).apply{
    background=GradientDrawable().apply{cornerRadius=dp(3).toFloat();setColor(Color.argb(90,255,255,255))}
   },LinearLayout.LayoutParams(dp(40),dp(4)).apply{gravity=Gravity.CENTER_HORIZONTAL;bottomMargin=dp(8)})
  }
  val heading=LinearLayout(this).apply{gravity=Gravity.CENTER_VERTICAL;layoutDirection=View.LAYOUT_DIRECTION_RTL}
  heading.addView(label("هدايا الغرفة",16f,Color.WHITE,true),LinearLayout.LayoutParams(0,dp(34),1f))
  heading.addView(label("إلى "+recipientName,11f,muted),LinearLayout.LayoutParams(-2,dp(34)))
  root.addView(heading)
  val tabs=LinearLayout(this).apply{gravity=Gravity.CENTER_VERTICAL;layoutDirection=View.LAYOUT_DIRECTION_LTR;setPadding(0,dp(4),0,dp(8))}
  val all=TextView(this).apply{text="ALL";textSize=11f;gravity=Gravity.CENTER;setTextColor(Color.WHITE);background=GradientDrawable().apply{shape=GradientDrawable.OVAL;setColor(Color.rgb(25,25,25));setStroke(dp(2),purple)}}
  tabs.addView(all,LinearLayout.LayoutParams(dp(42),dp(42)).apply{marginEnd=dp(10)})
  tabs.addView(label("الكل",12f,Color.WHITE,true),LinearLayout.LayoutParams(0,dp(42),1f))
  tabs.addView(label("🪙  "+(coins?.let{String.format(java.util.Locale.US,"%,d",it)}?:"—"),12f,gold,true),LinearLayout.LayoutParams(-2,dp(42)))
  root.addView(tabs)
  val grid=android.widget.GridLayout(this).apply{columnCount=4;useDefaultMargins=false;alignmentMode=android.widget.GridLayout.ALIGN_BOUNDS}
  var selected=gifts.first()
  var quantity=1
  val total=label(String.format(java.util.Locale.US,"%,d",selected.price)+ " 🪙",12f,gold,true).apply{gravity=Gravity.END or Gravity.CENTER_VERTICAL}
  val cards=ArrayList<LinearLayout>()
  val giftImages=ArrayList<ImageView>()
  val updateSelection:(Gift)->Unit={chosen->
   selected=chosen
   cards.forEachIndexed{index,card->
    val active=gifts[index].id==chosen.id
    card.background=GradientDrawable().apply{setColor(if(active)Color.argb(80,255,64,129) else ink);cornerRadius=dp(14).toFloat();if(active)setStroke(dp(2),purple) else setStroke(dp(1),Color.argb(30,255,255,255))}
    val art=giftImages.getOrNull(index)
    art?.animate()?.cancel()
    if(active && art!=null){
     art.animate().scaleX(1.12f).scaleY(1.12f).rotation(-4f).setDuration(150)
      .withEndAction{art.animate().scaleX(1f).scaleY(1f).rotation(0f).setDuration(180).start()}.start()
     card.animate().scaleX(1.025f).scaleY(1.025f).setDuration(150)
      .withEndAction{card.animate().scaleX(1f).scaleY(1f).setDuration(180).start()}.start()
    }else{
     art?.animate()?.scaleX(1f)?.scaleY(1f)?.rotation(0f)?.setDuration(120)?.start()
     card.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
    }
   }
   total.text=String.format(java.util.Locale.US,"%,d",selected.price*quantity)+" 🪙"
  }
  gifts.forEachIndexed{index,gift->
   val card=LinearLayout(this).apply{
    orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER;setPadding(dp(3),dp(5),dp(3),dp(4))
    background=GradientDrawable().apply{setColor(if(index==0)Color.argb(80,255,64,129) else ink);cornerRadius=dp(14).toFloat();setStroke(dp(if(index==0)2 else 1),if(index==0)purple else Color.argb(30,255,255,255))}
    isClickable=true;isFocusable=true
   }
   val image=ImageView(this).apply{
    val art=giftArtwork(gift)
    if(art!=0)setImageResource(art) else setImageDrawable(VectorIcon("gift",Color.rgb(222,222,222),dp(42)))
    scaleType=ImageView.ScaleType.FIT_CENTER;contentDescription=gift.name
   }
   giftImages.add(image)
   card.addView(image,LinearLayout.LayoutParams(-1,dp(76)))
   card.addView(label(gift.name,11f,Color.WHITE,true),LinearLayout.LayoutParams(-1,dp(24)))
   val price=LinearLayout(this).apply{gravity=Gravity.CENTER;layoutDirection=View.LAYOUT_DIRECTION_LTR}
   price.addView(label(String.format(java.util.Locale.US,"%,d",gift.price),10f,muted),LinearLayout.LayoutParams(-2,dp(18)))
   price.addView(label(" 🪙",10f,gold,true),LinearLayout.LayoutParams(-2,dp(18)))
   card.addView(price)
   card.setOnClickListener{updateSelection(gift)}
   cards.add(card)
   val params=android.widget.GridLayout.LayoutParams().apply{width=0;height=dp(132);columnSpec=android.widget.GridLayout.spec(index%4,1f);rowSpec=android.widget.GridLayout.spec(index/4);setMargins(dp(2),dp(3),dp(2),dp(3))}
   grid.addView(card,params)
  }
  val scroll=ScrollView(this).apply{isFillViewport=false;overScrollMode=View.OVER_SCROLL_NEVER;addView(grid,android.view.ViewGroup.LayoutParams(-1,-2))}
  root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
  root.addView(View(this).apply{setBackgroundColor(Color.argb(30,255,255,255))},LinearLayout.LayoutParams(-1,dp(1)).apply{topMargin=dp(8);bottomMargin=dp(8)})
  val footer=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;layoutDirection=View.LAYOUT_DIRECTION_LTR}
  val send=TextView(this).apply{text="إرسال";textSize=15f;gravity=Gravity.CENTER;setTextColor(Color.WHITE);typeface=android.graphics.Typeface.DEFAULT_BOLD;background=GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,intArrayOf(Color.rgb(255,64,129),Color.rgb(255,140,60))).apply{cornerRadius=dp(22).toFloat()}}
  footer.addView(send,LinearLayout.LayoutParams(dp(92),dp(44)).apply{marginEnd=dp(8)})
  val qtyBox=LinearLayout(this).apply{gravity=Gravity.CENTER;background=GradientDrawable().apply{setColor(Color.argb(40,255,255,255));cornerRadius=dp(22).toFloat();setStroke(dp(1),Color.argb(90,255,255,255))}}
  val minus=TextView(this).apply{text="−";textSize=21f;gravity=Gravity.CENTER;setTextColor(Color.WHITE)}
  val qtyText=TextView(this).apply{text="1";textSize=15f;gravity=Gravity.CENTER;setTextColor(Color.WHITE);typeface=android.graphics.Typeface.DEFAULT_BOLD}
  val plus=TextView(this).apply{text="+";textSize=20f;gravity=Gravity.CENTER;setTextColor(Color.WHITE)}
  qtyBox.addView(minus,LinearLayout.LayoutParams(dp(34),dp(42)));qtyBox.addView(qtyText,LinearLayout.LayoutParams(dp(28),dp(42)));qtyBox.addView(plus,LinearLayout.LayoutParams(dp(34),dp(42)))
  footer.addView(qtyBox,LinearLayout.LayoutParams(-2,dp(44)))
  footer.addView(total,LinearLayout.LayoutParams(0,dp(44),1f).apply{marginStart=dp(8)})
  fun refreshTotal(){total.text=String.format(java.util.Locale.US,"%,d",selected.price*quantity)+" 🪙";qtyText.text=quantity.toString()}
  minus.setOnClickListener{if(quantity>1){quantity--;refreshTotal()}}
  plus.setOnClickListener{if(quantity<99){quantity++;refreshTotal()}}
  var giftDialog:android.app.Dialog?=null
  send.setOnClickListener{
   if(selected.price*quantity>=10000L)confirmGiftSend(selected,recipientId,recipientName,quantity)
   else sendRoomGift(selected,recipientId,quantity)
   giftDialog?.dismiss()
  }
  root.addView(footer)
  val dialog=AlertDialog.Builder(this,android.R.style.Theme_DeviceDefault_Dialog_Alert).setView(root).create()
  giftDialog=dialog
  dialog.show()
  dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
  dialog.window?.setLayout(-1,(resources.displayMetrics.heightPixels*0.60f).toInt())
  dialog.window?.setGravity(Gravity.BOTTOM)
  dialog.window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
  val lp=dialog.window?.attributes
  if(lp!=null){lp.dimAmount=0.62f;dialog.window?.attributes=lp}
 }
 private fun showGiftQuantityDialog(gift:Gift,recipientId:String,recipientName:String){
  val quantityInput=EditText(this).apply{inputType=android.text.InputType.TYPE_CLASS_NUMBER;setText("1");gravity=Gravity.CENTER;textSize=20f;setTextColor(Color.WHITE);setSelectAllOnFocus(true);filters=arrayOf(android.text.InputFilter.LengthFilter(2));background=GradientDrawable().apply{cornerRadius=dp(12).toFloat();setColor(Color.rgb(49,49,49));setStroke(dp(1),Color.rgb(114,114,114))}}
  val wrapper=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(22),dp(8),dp(22),dp(4));addView(label("الهدية: ${gift.name}",14f,Color.WHITE,true),LinearLayout.LayoutParams(-1,dp(32)));addView(label("السعر: ${gift.price} عملة للواحدة",12f,Color.rgb(255,213,145)),LinearLayout.LayoutParams(-1,dp(28)));addView(quantityInput,LinearLayout.LayoutParams(-1,dp(52)))}
  AlertDialog.Builder(this,android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("كمية الهدية").setView(wrapper).setPositiveButton("متابعة"){_,_->val quantity=quantityInput.text.toString().toIntOrNull()?:0;if(quantity !in 1..99)Toast.makeText(this,"اختر كمية من 1 إلى 99",Toast.LENGTH_SHORT).show() else confirmGiftSend(gift,recipientId,recipientName,quantity)}.setNegativeButton("إلغاء",null).show()
 }
 private fun confirmGiftSend(gift:Gift,recipientId:String,recipientName:String,quantity:Int){
  val total=gift.price*quantity
  showChoiceSheet("تأكيد إرسال الهدية","الهدية: ${gift.name}\nالمستلم: $recipientName\nالكمية: $quantity\nالإجمالي: $total عملة\n\nهل تريد الإرسال؟",listOf(
   SheetOption("إرسال",0){sendRoomGift(gift,recipientId,quantity)},
   SheetOption("رجوع",2){}))
 }
 private fun sendRoomGift(gift:Gift,recipientId:String,quantity:Int,fromCombo:Boolean=false){
  scope.launch{
   try{
    val response=withContext(Dispatchers.IO){giftRepository.sendGift(roomId,recipientId,gift.id,quantity,authToken)}
    if(response.status in 200..299){
     // Gift is committed before the API responds; fetch the authoritative room score now.
     loadTrendScore()
     showGiftCombo(gift,recipientId,quantity)
    }else{
     if(fromCombo)hideGiftCombo()
     Toast.makeText(this@RoomActivity,response.body.optString("error","تعذر إرسال الهدية"),Toast.LENGTH_LONG).show()
    }
   }catch(_:Exception){
    if(fromCombo)hideGiftCombo()
    Toast.makeText(this@RoomActivity,"تعذر الاتصال بالخادم، لم نؤكد إرسال الهدية",Toast.LENGTH_LONG).show()
   }
  }
 }

 // ================= Gift combo (sender side) =================
 private fun buildComboButton():FrameLayout{
  val size=dp(86)
  val btn=FrameLayout(this).apply{
   background=GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(Color.rgb(255,64,129),Color.rgb(255,140,60))).apply{shape=GradientDrawable.OVAL}
   elevation=dp(10).toFloat();isClickable=true;isFocusable=true
   contentDescription="كومبو الهدية"
  }
  val ring=ComboRingView(this)
  btn.addView(ring,FrameLayout.LayoutParams(-1,-1))
  val col=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER}
  val count=label("×1",22f,Color.WHITE,true)
  col.addView(count,LinearLayout.LayoutParams(-2,-2))
  col.addView(label("كومبو",10f,Color.WHITE,true),LinearLayout.LayoutParams(-2,-2))
  btn.addView(col,FrameLayout.LayoutParams(-1,-1))
  btn.setOnClickListener{onComboTap()}
  roomOverlayLayer.addView(btn,FrameLayout.LayoutParams(size,size,Gravity.BOTTOM or Gravity.RIGHT).apply{bottomMargin=dp(130);rightMargin=dp(14)})
  btn.alpha=0f;btn.scaleX=0.5f;btn.scaleY=0.5f
  btn.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(220).setInterpolator(android.view.animation.OvershootInterpolator(1.4f)).start()
  comboView=btn;comboRing=ring;comboCountText=count
  return btn
 }
 private fun showGiftCombo(gift:Gift,recipientId:String,qty:Int){
  if(!::roomOverlayLayer.isInitialized||isFinishing||isDestroyed)return
  val alive=comboView?.parent!=null
  val same=alive&&comboGift?.id==gift.id&&comboRecipientId==recipientId
  comboGift=gift;comboRecipientId=recipientId;comboQty=qty
  comboCount=if(same)comboCount+qty else qty
  if(!alive)buildComboButton()
  comboCountText?.text="×$comboCount"
  comboView?.let{v->
   v.animate().cancel()
   v.scaleX=0.86f;v.scaleY=0.86f;v.alpha=1f
   v.animate().scaleX(1f).scaleY(1f).setDuration(160).setInterpolator(android.view.animation.OvershootInterpolator(2f)).start()
  }
  restartComboTimer()
 }
 private fun onComboTap(){
  val g=comboGift?:return
  comboView?.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
  restartComboTimer()
  sendRoomGift(g,comboRecipientId,comboQty,true)
 }
 private fun restartComboTimer(){
  comboTimer?.removeAllListeners();comboTimer?.cancel()
  val a=android.animation.ValueAnimator.ofFloat(1f,0f).apply{
   duration=comboWindowMs
   interpolator=android.view.animation.LinearInterpolator()
   addUpdateListener{comboRing?.progress=it.animatedValue as Float}
   addListener(object:android.animation.AnimatorListenerAdapter(){
    override fun onAnimationEnd(animation:android.animation.Animator){hideGiftCombo()}
   })
  }
  comboTimer=a;a.start()
 }
 private fun hideGiftCombo(){
  comboTimer?.removeAllListeners();comboTimer?.cancel();comboTimer=null
  val v=comboView
  comboView=null;comboRing=null;comboCountText=null;comboGift=null;comboCount=0
  v?.animate()?.alpha(0f)?.scaleX(0.6f)?.scaleY(0.6f)?.setDuration(200)?.withEndAction{(v.parent as? android.view.ViewGroup)?.removeView(v)}?.start()
 }
 /** Poll the authenticated room gift feed and animate only newly committed events. */
 private fun startRoomGiftWatch(){
  giftPoll?.cancel()
  giftFeedInitialized=false
  lastGiftEventId=0L
  giftPoll=scope.launch{
   while(isActive && connected && !leaving){
    try{
     val (response,events)=withContext(Dispatchers.IO){
      giftRepository.loadRoomEvents(roomId,lastGiftEventId,authToken)
     }
     if(response.status in 200..299){
      // The gift feed also carries the live decaying score, so every room
      // member sees the 5-second cooldown without an extra polling request.
      applyAuthoritativeTrendScore(response.body.optLong("trend_points",trendPoints))
      if(!giftFeedInitialized){
       // Establish a cursor without replaying gifts sent before this viewer joined.
       lastGiftEventId=events.maxOfOrNull{it.id}?:lastGiftEventId
       giftFeedInitialized=true
      }else{
       var receivedNewGift=false
       events.sortedBy{it.id}.forEach{event->
        if(event.id>lastGiftEventId){
         lastGiftEventId=event.id
         receivedNewGift=true
         showReceivedGiftAnimation(event)
        }
       }
       // Gift feed confirms a committed gift; refresh the room score for every viewer.
       if(receivedNewGift)loadTrendScore()
      }
     }
    }catch(_:CancellationException){break}
     catch(_:Exception){/* Retry next interval; room audio remains independent. */}
    // Gift events need a shorter visible-room interval than seats/chat polling.
      // Keep background polling slower to avoid unnecessary network traffic.
      delay(if(roomResumed||pipModeActive||floatingRoomOverlay!=null)1_000L else ROOM_POLL_BG_MS)
   }
  }
 }

 /** Warms the disk cache only (no decoding, no RAM): bundled files first, then a few remote ones. */
 private fun preloadRoomGiftAnimations(){
  giftPlayer().warmBundled()
  scope.launch{
   try{
    val response=withContext(Dispatchers.IO){giftRepository.loadCatalog(authToken)}
    if(response.status !in 200..299)return@launch
    if(!isActive || leaving || isFinishing || isDestroyed)return@launch
    giftPlayer().prefetchCatalog(giftRepository.getGifts())
   }catch(error:CancellationException){throw error}
   catch(error:Exception){
    android.util.Log.w("BAK_GIFT_PERF","gift animation preload failed: ${error.message}")
   }
  }
 }

 /** Native animated overlay using artwork already included in this app. */
 private fun releaseGiftLottieView(view:LottieAnimationView){
  try{
   view.cancelAnimation()
   (view.parent as? ViewGroup)?.removeView(view)
   view.setImageDrawable(null)
  }catch(_:Exception){}
 }
 private fun showReceivedGiftAnimation(event:GiftRepository.GiftEvent){
  if(!::roomOverlayLayer.isInitialized || isFinishing || isDestroyed)return
  val imageRes=when(event.giftId.lowercase()){
   "butterfly","crystal_butterfly"->R.drawable.gift_crystal_butterfly
   "rose","rose_bouquet"->R.drawable.gift_rose_bouquet
   "donut"->R.drawable.gift_donut
   "magic_star"->R.drawable.gift_magic_star
   "pink_kiss"->R.drawable.gift_pink_kiss
   "magic_lantern"->R.drawable.gift_magic_lantern
   "ruby_ring"->R.drawable.gift_ruby_ring
   "royal_crown"->R.drawable.gift_royal_crown
   else->0
  }
  val animationUrl=event.animationUrl.trim()
  val isSvga=animationUrl.substringBefore("?").endsWith(".svga",true)
  val animationView=if(animationUrl.isNotBlank() && !isSvga && animationUrl.substringBefore("?").endsWith(".json",true)){
   LottieAnimationView(this).apply{
    scaleType=ImageView.ScaleType.FIT_CENTER
    contentDescription="هدية ${event.name}"
    repeatCount=0
    alpha=0f
    addLottieOnCompositionLoadedListener{
     if(parent===roomOverlayLayer && !isFinishing && !isDestroyed){
      animate().alpha(1f).setDuration(160).start()
      playAnimation()
     }
    }
    addAnimatorListener(object:android.animation.Animator.AnimatorListener{
     override fun onAnimationStart(animation:android.animation.Animator){}
     override fun onAnimationEnd(animation:android.animation.Animator){releaseGiftLottieView(this@apply)}
     override fun onAnimationCancel(animation:android.animation.Animator){releaseGiftLottieView(this@apply)}
     override fun onAnimationRepeat(animation:android.animation.Animator){}
    })
    setAnimationFromUrl(AuthApi.absoluteUrl(animationUrl))
   }
  }else null
  if(animationView!=null){
   roomOverlayLayer.addView(animationView,FrameLayout.LayoutParams(dp(280),dp(280),Gravity.CENTER))
  }
  if(isSvga) showSvgaGiftOverlay(event.id,animationUrl,event.name,event.giftId)
  val comboKey="${event.senderName}|${event.giftId}|${event.recipientName}"
  val existing=comboBanners[comboKey]
  if(existing!=null&&existing.card.parent!=null){
   existing.count+=event.quantity
   existing.sub.text="إلى ${event.recipientName}  •  ×${existing.count}"
   existing.sub.animate().cancel()
   existing.sub.scaleX=1.5f;existing.sub.scaleY=1.5f
   existing.sub.animate().scaleX(1f).scaleY(1f).setDuration(220).setInterpolator(android.view.animation.OvershootInterpolator(2f)).start()
   existing.card.removeCallbacks(existing.dismiss)
   existing.card.postDelayed(existing.dismiss,2600)
   return
  }
  val card=LinearLayout(this).apply{
   orientation=LinearLayout.HORIZONTAL
   gravity=Gravity.CENTER_VERTICAL
   layoutDirection=View.LAYOUT_DIRECTION_LTR
   setPadding(dp(16),dp(12),dp(16),dp(12))
   background=GradientDrawable().apply{
    cornerRadius=dp(22).toFloat()
    setColor(Color.argb(238,28,24,39))
    setStroke(dp(1),Color.rgb(226,190,105))
   }
   alpha=0f
   scaleX=0.72f
   scaleY=0.72f
   elevation=dp(12).toFloat()
  }
  val icon=ImageView(this).apply{
   if(imageRes!=0)setImageResource(imageRes) else setImageDrawable(VectorIcon("gift",Color.WHITE,dp(34)))
   scaleType=ImageView.ScaleType.FIT_CENTER
  }
  card.addView(icon,LinearLayout.LayoutParams(dp(64),dp(64)).apply{marginEnd=dp(12)})
  val details=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER_VERTICAL}
  details.addView(label("🎁 ${event.senderName} أرسل ${event.name}",15f,Color.WHITE,true))
  val subLabel=label("إلى ${event.recipientName}  •  ×${event.quantity}",12f,Color.rgb(255,218,151),true)
  details.addView(subLabel)
  card.addView(details,LinearLayout.LayoutParams(0,-2,1f))
  val params=FrameLayout.LayoutParams((resources.displayMetrics.widthPixels-dp(36)).coerceAtLeast(dp(240)),-2,Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply{
   bottomMargin=dp(105)
  }
  roomOverlayLayer.addView(card,params)
  val dismissBanner=Runnable{
   if(card.parent==null)return@Runnable
   comboBanners.remove(comboKey)
   card.animate().alpha(0f).scaleX(0.82f).scaleY(0.82f).setDuration(260)
    .withEndAction{roomOverlayLayer.removeView(card)}.start()
   animationView?.animate()?.alpha(0f)?.setDuration(300)?.withEndAction{
    if(animationView.parent===roomOverlayLayer)roomOverlayLayer.removeView(animationView)
   }?.start()
  }
  comboBanners[comboKey]=ComboBanner(card,subLabel,event.quantity,dismissBanner)
  // Native fallback motion when no licensed SVGA/Lottie animation is configured.
  // This animates the selected gift artwork itself without downloading third-party assets.
  icon.alpha=0f
  icon.scaleX=0.35f
  icon.scaleY=0.35f
  icon.rotation=-18f
  icon.translationY=dp(18).toFloat()
  icon.animate().alpha(1f).scaleX(1.16f).scaleY(1.16f).rotation(8f)
   .translationY(0f).setDuration(420)
   .setInterpolator(android.view.animation.OvershootInterpolator(1.1f))
   .withEndAction{icon.animate().scaleX(1f).scaleY(1f).rotation(0f).setDuration(220).start()}
   .start()
  card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(360)
   .setInterpolator(android.view.animation.OvershootInterpolator(0.8f))
   .withEndAction{card.postDelayed(dismissBanner,2600)}.start()
 }
 
 /** Queues an SVGA gift. Never decodes on the UI thread and never plays two heavy files at once. */
 private fun showSvgaGiftOverlay(eventId:Long,path:String,giftName:String,giftId:String){
  if(!::roomOverlayLayer.isInitialized || isFinishing || isDestroyed)return
  giftPlayer().enqueue(GiftAnimationPlayer.Request(eventId,giftId,giftName,path))
 }
 private fun giftPlayer():GiftAnimationPlayer{
  giftPlayerInstance?.let{return it}
  return GiftAnimationPlayer(this,giftSvgaAssets){
   if(::roomOverlayLayer.isInitialized && !isFinishing && !isDestroyed)roomOverlayLayer else null
  }.also{giftPlayerInstance=it}
 }
 override fun onTrimMemory(level:Int){
  super.onTrimMemory(level)
  if(level>=android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)giftPlayerInstance?.onLowMemory()
 }

private suspend fun loadSvipPublicProfile(userId:String){
  try{
   val response=withContext(Dispatchers.IO){AuthApi.get("/api/users/$userId",authToken)}
   if(response.status in 200..299){
    val user=response.body.optJSONObject("user")?:response.body
    val level=user.optInt("svip_level",0).coerceIn(0,7);if(level>0)svipLevelsByUser[userId]=level
    val bubble=user.optString("svip_chat_bubble_asset_url");if(bubble.startsWith("https://"))svipChatBubbleUrlsByUser[userId]=bubble
    val entry=user.optString("svip_entry_effect_asset_url");if(entry.startsWith("https://"))svipEntryEffectsByUser[userId]=entry
    lastRenderedChatSignature="";loadRoomMessages()
   }
  }catch(_:Exception){}finally{svipProfileLoading.remove(userId);svipProfileLoaded.add(userId)}
 }

 private fun playSvipEntryEffect(url:String){
  if(!::roomOverlayLayer.isInitialized || !url.startsWith("https://"))return
  val effect=LottieAnimationView(this).apply{repeatCount=0;scaleType=ImageView.ScaleType.FIT_CENTER;setAnimationFromUrl(url);isClickable=false;isFocusable=false}
  roomOverlayLayer.addView(effect,FrameLayout.LayoutParams(dp(240),dp(240),Gravity.CENTER))
  effect.addLottieOnCompositionLoadedListener{effect.playAnimation()}
  effect.addAnimatorListener(object:android.animation.AnimatorListenerAdapter(){override fun onAnimationEnd(animation:android.animation.Animator){effect.post{if(effect.parent===roomOverlayLayer)roomOverlayLayer.removeView(effect)}}})
 }

 private fun loadSvipChatBubbleBackground(view:FrameLayout,url:String){
  val cached=svipChatBubbleBitmaps[url];if(cached!=null){view.background=BitmapDrawable(resources,cached).mutate().apply{alpha=220};return}
  if(!svipChatBubbleLoading.add(url))return
  scope.launch{try{
   val bitmap=withContext(Dispatchers.IO){val connection=URL(url).openConnection().apply{connectTimeout=10000;readTimeout=15000};connection.getInputStream().use{BitmapFactory.decodeStream(it)}}
   if(bitmap!=null){svipChatBubbleBitmaps[url]=bitmap;if(view.tag==url && view.isAttachedToWindow)view.background=BitmapDrawable(resources,bitmap).mutate().apply{alpha=220}}
  }catch(_:Exception){}finally{svipChatBubbleLoading.remove(url)}}
 }

 private fun loadRoomMembers(){
  if(roomId.isBlank() || authToken.isBlank() || roomMembersLoadInFlight)return
  roomMembersLoadInFlight=true
  scope.launch{
   try{
    val response=withContext(Dispatchers.IO){AuthApi.get("/api/voice-rooms/$roomId/members",authToken)}
    if(response.status !in 200..299)return@launch
    val fresh=response.body.optJSONArray("members")?:JSONArray()
    // Ignore a transient empty snapshot if we already have a valid member list.
    if(fresh.length()==0 && roomMembers.length()>0)return@launch
    val current=LinkedHashSet<String>()
    for(i in 0 until fresh.length()){
     val member=fresh.optJSONObject(i)?:continue
     val id=member.optString("user_id")
     if(id.isNotBlank() && id!="null")current.add(id)
    }
    val previous=previousMemberIds
    if(previous==null && currentUserId.isNotBlank() && current.contains(currentUserId)){
     val me=(0 until fresh.length()).mapNotNull{fresh.optJSONObject(it)}
      .firstOrNull{it.optString("user_id")==currentUserId}
     val myName=me?.optString("display_name").orEmpty().ifBlank{me?.optString("username").orEmpty()}.ifBlank{"مستخدم"}
     val myLevel=me?.optInt("level",currentUserLevel)?:currentUserLevel
     val myNotice=RoomJoinNotice(myName,myLevel.coerceIn(1,100),currentUserId,me?.optString("avatar_url").orEmpty(),vipLevel=(me?.optInt("vip_level",0)?:0).coerceIn(0,12),svipLevel=me?.optInt("svip_level",0)?.coerceIn(0,7)?:0,svipEntryEffectUrl=me?.optString("svip_entry_effect_asset_url").orEmpty())
     joinNotices.add(myNotice.copy(anchorKey=lastChatMessageKey))
     // Show the entrance banner for the current user too; initial membership
     // is the first observed state, so it must not be treated as a silent baseline.
     showRoomJoinToast(myNotice)
    }
    if(previous!=null){
     for(i in 0 until fresh.length()){
      val member=fresh.optJSONObject(i)?:continue
      val id=member.optString("user_id")
      if(id.isNotBlank() && id!="null" && !previous.contains(id)){
       val name=member.optString("display_name").ifBlank{member.optString("username","مستخدم")}
       val nested=member.optJSONObject("user")?:member.optJSONObject("profile")
       val level=(if(member.has("level"))member.optInt("level",1) else
        if(member.has("user_level"))member.optInt("user_level",1) else nested?.optInt("level",1)?:1).coerceIn(1,100)
       val avatarUrl=member.optString("avatar_url").takeIf{it.isNotBlank()&&it!="null"}
        ?:nested?.optString("avatar_url").orEmpty()
       val notice=RoomJoinNotice(name,level,id,avatarUrl,vipLevel=(if(member.has("vip_level"))member.optInt("vip_level",0) else nested?.optInt("vip_level",0)?:0).coerceIn(0,12),svipLevel=member.optInt("svip_level",svipLevelsByUser[id]?:0).coerceIn(0,7),svipEntryEffectUrl=member.optString("svip_entry_effect_asset_url").ifBlank{svipEntryEffectsByUser[id].orEmpty()})
       joinNotices.add(notice.copy(anchorKey=lastChatMessageKey))
       showRoomJoinToast(notice)
      }
     }
     while(joinNotices.size>12)joinNotices.removeAt(0)
    }
    previousMemberIds=current
    roomMembers=fresh
    if(::membersButton.isInitialized){
     val count=fresh.length()
     (membersButton.getChildAt(0) as? TextView)?.text=count.toString()
     if(::memberAvatars.isInitialized){
      for(index in 0 until memberAvatars.childCount){
       val thumb=memberAvatars.getChildAt(index) as? ImageView ?: continue
       val member=fresh.optJSONObject(index)
       val nested=member?.optJSONObject("user")?:member?.optJSONObject("profile")
       val avatarUrl=member?.optString("avatar_url")?.takeIf{!it.isNullOrBlank()&&it!="null"}
         ?:member?.optString("profile_image")?.takeIf{!it.isNullOrBlank()&&it!="null"}
         ?:nested?.optString("avatar_url")?.takeIf{!it.isNullOrBlank()&&it!="null"}
         ?:nested?.optString("profile_image")?.takeIf{!it.isNullOrBlank()&&it!="null"}
       thumb.setImageDrawable(VectorIcon("user",Color.rgb(255,190,220),dp(13)))
       thumb.tag=avatarUrl.orEmpty()
       if(!avatarUrl.isNullOrBlank())loadAvatarInto(thumb,avatarUrl)
       thumb.visibility=if(member!=null)View.VISIBLE else View.INVISIBLE
      }
     }
    }
   }catch(_:Exception){}finally{
    roomMembersLoadInFlight=false
   }
  }
 }
 private fun showRoomMembers(){
   val dialog=android.app.Dialog(this)
   val root=whiteSheetRoot()
   val titleColor=Color.rgb(34,39,45)
   val secondaryColor=Color.rgb(122,130,138)
   val cardColor=Color.rgb(247,248,250)
   val borderColor=Color.rgb(230,233,237)
   val heading=LinearLayout(this).apply{gravity=Gravity.CENTER_VERTICAL;layoutDirection=View.LAYOUT_DIRECTION_RTL}
   heading.addView(label("الموجودون في الغرفة",17f,titleColor,true),LinearLayout.LayoutParams(0,dp(34),1f))
   heading.addView(label(roomMembers.length().toString(),12f,Color.WHITE,true).apply{
    background=GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,intArrayOf(Color.rgb(255,64,129),Color.rgb(255,140,60))).apply{cornerRadius=dp(14).toFloat()}
    setPadding(dp(12),dp(5),dp(12),dp(5))
   })
   root.addView(heading,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(12)})
   root.addView(View(this).apply{setBackgroundColor(borderColor)},LinearLayout.LayoutParams(-1,dp(1)).apply{bottomMargin=dp(12)})
   val list=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
   if(roomMembers.length()==0)list.addView(label("لا يوجد أعضاء لعرضهم حالياً",13f,secondaryColor))
   for(i in 0 until roomMembers.length()){
    val member=roomMembers.optJSONObject(i)?:continue
    val name=member.optString("display_name").ifBlank{member.optString("username","مستخدم")}
    val account=member.optString("public_id").takeIf{it.isNotBlank()&&it!="null"}?:"—"
    val isOwnerMember=member.optBoolean("is_owner")
    val seat=member.optInt("seat_number",0)
    val role=if(isOwnerMember)"صاحب الغرفة" else if(seat>0)"متحدث • مقعد $seat" else "مستمع"
    val roleColor=if(isOwnerMember)Color.rgb(176,130,36) else if(seat>0)Color.rgb(27,139,166) else Color.rgb(111,119,128)
    val roleBg=if(isOwnerMember)Color.rgb(255,247,224) else if(seat>0)Color.rgb(230,247,251) else Color.rgb(241,243,245)
    val row=LinearLayout(this).apply{
     orientation=LinearLayout.HORIZONTAL
     gravity=Gravity.CENTER_VERTICAL
     layoutDirection=View.LAYOUT_DIRECTION_LTR
     setPadding(dp(11),dp(10),dp(11),dp(10))
     background=GradientDrawable().apply{
      cornerRadius=dp(17).toFloat()
      setColor(cardColor)
      setStroke(dp(1),borderColor)
     }
     isClickable=true
     isFocusable=true
    }
    val avatarFrame=FrameLayout(this).apply{
     background=GradientDrawable().apply{shape=GradientDrawable.OVAL;setColor(Color.rgb(241,243,245));setStroke(dp(1),roleColor)}
     clipToOutline=true
    }
    val avatar=ImageView(this).apply{
     scaleType=ImageView.ScaleType.CENTER_CROP
     setImageDrawable(VectorIcon("user",Color.rgb(150,158,166),dp(22)))
    }
    avatarFrame.addView(avatar,FrameLayout.LayoutParams(dp(42),dp(42),Gravity.CENTER))
    row.addView(avatarFrame,LinearLayout.LayoutParams(dp(46),dp(46)).apply{marginEnd=dp(11)})
    val nested=member.optJSONObject("user")?:member.optJSONObject("profile")
    val url=member.optString("avatar_url").takeIf{it.isNotBlank()&&it!="null"}
     ?:member.optString("profile_image").takeIf{it.isNotBlank()&&it!="null"}
     ?:nested?.optString("avatar_url")?.takeIf{it.isNotBlank()&&it!="null"}
     ?:nested?.optString("profile_image")?.takeIf{it.isNotBlank()&&it!="null"}
    if(!url.isNullOrBlank())loadAvatarInto(avatar,url)
    val info=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER_VERTICAL}
    info.addView(label(name,14f,titleColor,true).apply{gravity=Gravity.START;maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END})
    info.addView(label("ID: $account",10f,secondaryColor).apply{gravity=Gravity.START;maxLines=1})
    row.addView(info,LinearLayout.LayoutParams(0,-2,1f))
    row.addView(label(role,10f,roleColor,true).apply{
     background=GradientDrawable().apply{cornerRadius=dp(10).toFloat();setColor(roleBg);setStroke(dp(1),Color.argb(110,Color.red(roleColor),Color.green(roleColor),Color.blue(roleColor)))}
     setPadding(dp(9),dp(6),dp(9),dp(6))
    })
    row.setOnClickListener{
     dialog.dismiss()
     if(isOwner && !isOwnerMember) showMemberModeration(member)
     else showMemberProfile(member)
    }
    list.addView(row,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(8)})
   }
   val scroll=ScrollView(this).apply{isFillViewport=false;overScrollMode=View.OVER_SCROLL_NEVER;addView(list)}
   root.addView(scroll,LinearLayout.LayoutParams(-1,dp(330)))
   val close=TextView(this).apply{
    text="إغلاق";textSize=14f;gravity=Gravity.CENTER
    setTextColor(Color.rgb(52,62,69));typeface=android.graphics.Typeface.DEFAULT_BOLD
    background=GradientDrawable().apply{cornerRadius=dp(22).toFloat();setColor(Color.rgb(246,247,249));setStroke(dp(1),borderColor)}
    setPadding(0,dp(11),0,dp(11))
    isClickable=true
    setOnClickListener{dialog.dismiss()}
   }
   root.addView(close,LinearLayout.LayoutParams(-1,dp(46)).apply{topMargin=dp(10)})
   presentSheet(dialog,root)
  }
 private fun showMemberModeration(member:JSONObject){
   if(!isOwner)return
   val userId=member.optString("user_id")
   if(userId.isBlank() || userId=="null" || userId==currentUserId)return
   val name=member.optString("display_name").ifBlank{member.optString("username","مستخدم")}
   scope.launch{
    try{
     val response=withContext(Dispatchers.IO){AuthApi.get("/api/voice-rooms/$roomId/moderation",authToken)}
     if(response.status !in 200..299)throw Exception(response.body.optString("error","تعذر تحميل حالة العضو"))
     val restrictions=response.body.optJSONArray("restrictions")?:JSONArray()
     var chatBanned=false
     var roomBanned=false
     for(i in 0 until restrictions.length()){
      val item=restrictions.optJSONObject(i)?:continue
      if(item.optString("user_id")!=userId)continue
      when(item.optString("action_type")){"chat_ban"->chatBanned=true;"room_ban"->roomBanned=true}
     }
     showChoiceSheet("إدارة العضو",name,listOf(
      SheetOption("عرض الملف الشخصي",2){showMemberProfile(member)},
      SheetOption(if(chatBanned)"إلغاء حظر التعليقات" else "حظر التعليقات",if(chatBanned)2 else 0){applyRoomModeration(userId,"chat_ban",chatBanned)},
      SheetOption(if(roomBanned)"إلغاء الطرد من الغرفة" else "طرد من الغرفة",1){applyRoomModeration(userId,"room_ban",roomBanned)}
     ))
    }catch(e:Exception){Toast.makeText(this@RoomActivity,e.message?:"تعذر تحميل خيارات الإدارة",Toast.LENGTH_LONG).show()}
   }
  }

  private fun applyRoomModeration(userId:String,actionType:String,currentlyActive:Boolean){
   if(!isOwner || userId.isBlank() || userId==currentUserId)return
   scope.launch{
    try{
     val result=withContext(Dispatchers.IO){
      if(currentlyActive)AuthApi.delete("/api/voice-rooms/$roomId/moderation/$userId/$actionType",authToken)
      else AuthApi.post("/api/voice-rooms/$roomId/moderation",JSONObject().put("userId",userId).put("actionType",actionType),authToken)
     }
     if(result.status !in 200..299)throw Exception(result.body.optString("error","تعذر تنفيذ الإجراء"))
     val message=when(actionType){
      "chat_ban"->if(currentlyActive)"تم إلغاء حظر التعليقات" else "تم حظر العضو من التعليقات"
      else->if(currentlyActive)"تم إلغاء الطرد" else "تم طرد العضو من الغرفة"
     }
     Toast.makeText(this@RoomActivity,message,Toast.LENGTH_LONG).show()
     loadRoomMembers()
    }catch(e:Exception){Toast.makeText(this@RoomActivity,e.message?:"تعذر الاتصال بالخادم",Toast.LENGTH_LONG).show()}
   }
  }

  private fun showRoomModerationList(){
   if(!isOwner)return
   scope.launch{
    try{
     val response=withContext(Dispatchers.IO){AuthApi.get("/api/voice-rooms/$roomId/moderation",authToken)}
     if(response.status !in 200..299)throw Exception(response.body.optString("error","تعذر تحميل قائمة القيود"))
     val restrictions=response.body.optJSONArray("restrictions")?:JSONArray()
     val dialog=android.app.Dialog(this@RoomActivity)
     val root=sheetRoot()
     root.addView(label("المحظورون والمطرودون",18f,Color.WHITE,true),LinearLayout.LayoutParams(-1,dp(34)))
     val list=LinearLayout(this@RoomActivity).apply{orientation=1}
     if(restrictions.length()==0)list.addView(label("لا توجد قيود على أعضاء هذه الغرفة",13f,Color.LTGRAY).apply{setPadding(0,dp(20),0,dp(20))})
     for(i in 0 until restrictions.length()){
      val item=restrictions.optJSONObject(i)?:continue
      val userId=item.optString("user_id")
      val actionType=item.optString("action_type")
      val displayName=item.optString("display_name").ifBlank{item.optString("username","مستخدم")}
      val isChat=actionType=="chat_ban"
      val row=LinearLayout(this@RoomActivity).apply{
       orientation=0;gravity=Gravity.CENTER_VERTICAL;layoutDirection=View.LAYOUT_DIRECTION_RTL
       setPadding(dp(12),dp(10),dp(12),dp(10));background=glassBg(48,15,55);isClickable=true
      }
      val info=LinearLayout(this@RoomActivity).apply{orientation=1;gravity=Gravity.CENTER_VERTICAL}
      info.addView(label(displayName,13.5f,Color.WHITE,true).apply{gravity=Gravity.START})
      info.addView(label(if(isChat)"حظر التعليقات" else "طرد من الغرفة",10.5f,if(isChat)Color.rgb(255,205,120) else Color.rgb(255,130,145)).apply{gravity=Gravity.START})
      row.addView(info,LinearLayout.LayoutParams(0,-2,1f))
      row.addView(label("إلغاء",12f,Color.WHITE,true).apply{
       background=GradientDrawable().apply{setColor(Color.argb(70,90,190,130));cornerRadius=dp(14).toFloat()}
       setPadding(dp(12),dp(7),dp(12),dp(7))
      })
      row.setOnClickListener{
       dialog.dismiss()
       showChoiceSheet("إلغاء القيد","هل تريد إزالة هذا القيد عن $displayName؟",listOf(
        SheetOption("تأكيد الإلغاء",0){applyRoomModeration(userId,actionType,true)},
        SheetOption("رجوع",2){}
       ))
      }
      list.addView(row,LinearLayout.LayoutParams(-1,dp(58)).apply{bottomMargin=dp(7)})
     }
     root.addView(ScrollView(this@RoomActivity).apply{overScrollMode=View.OVER_SCROLL_NEVER;addView(list)},LinearLayout.LayoutParams(-1,dp(340)))
     root.addView(label("إغلاق",13f,Color.WHITE,true).apply{
      background=glassBg(40,20,60);setPadding(0,dp(10),0,dp(10));setOnClickListener{dialog.dismiss()}
     },LinearLayout.LayoutParams(-1,dp(42)).apply{topMargin=dp(8)})
     presentSheet(dialog,root)
    }catch(e:Exception){Toast.makeText(this@RoomActivity,e.message?:"تعذر تحميل قائمة القيود",Toast.LENGTH_LONG).show()}
   }
  }

private fun memberLevelColors(level:Int):IntArray = when(level){
  in 1..10 -> intArrayOf(Color.rgb(54,37,25),Color.rgb(112,75,43),Color.rgb(43,29,22),Color.rgb(218,157,91),Color.rgb(255,220,174),Color.rgb(226,173,113),Color.rgb(88,61,39))
  in 11..20 -> intArrayOf(Color.rgb(37,43,55),Color.rgb(104,116,133),Color.rgb(34,39,51),Color.rgb(192,205,221),Color.rgb(245,249,255),Color.rgb(218,228,241),Color.rgb(91,103,122))
  in 21..30 -> intArrayOf(Color.rgb(55,39,10),Color.rgb(150,105,20),Color.rgb(64,43,10),Color.rgb(255,207,70),Color.rgb(255,239,164),Color.rgb(255,218,105),Color.rgb(111,76,16))
  in 31..40 -> intArrayOf(Color.rgb(9,55,43),Color.rgb(17,119,83),Color.rgb(8,45,39),Color.rgb(72,222,164),Color.rgb(190,255,225),Color.rgb(102,238,184),Color.rgb(20,105,78))
  in 41..50 -> intArrayOf(Color.rgb(9,35,75),Color.rgb(22,91,160),Color.rgb(8,29,67),Color.rgb(83,174,255),Color.rgb(196,231,255),Color.rgb(112,190,255),Color.rgb(26,87,145))
  in 51..60 -> intArrayOf(Color.rgb(33,33,33),Color.rgb(81,81,81),Color.rgb(27,27,27),Color.rgb(166,166,166),Color.rgb(221,221,221),Color.rgb(180,180,180),Color.rgb(72,72,72))
  in 61..70 -> intArrayOf(Color.rgb(75,12,28),Color.rgb(164,31,59),Color.rgb(58,10,27),Color.rgb(255,105,132),Color.rgb(255,204,213),Color.rgb(255,137,157),Color.rgb(130,27,57))
  in 71..80 -> intArrayOf(Color.rgb(13,48,61),Color.rgb(34,133,151),Color.rgb(9,37,53),Color.rgb(105,231,245),Color.rgb(213,255,255),Color.rgb(135,239,247),Color.rgb(38,119,139))
  in 81..90 -> intArrayOf(Color.rgb(31,31,31),Color.rgb(69,69,69),Color.rgb(23,16,61),Color.rgb(164,164,164),Color.rgb(228,228,228),Color.rgb(180,180,180),Color.rgb(75,75,75))
  in 91..99 -> intArrayOf(Color.rgb(67,13,24),Color.rgb(151,28,44),Color.rgb(42,12,28),Color.rgb(255,180,83),Color.rgb(255,235,187),Color.rgb(255,197,112),Color.rgb(154,48,51))
  else -> intArrayOf(Color.rgb(24,24,24),Color.rgb(126,25,91),Color.rgb(27,27,27),Color.rgb(255,210,92),Color.rgb(255,245,190),Color.rgb(255,221,128),Color.rgb(190,53,112))
 }
 private fun profileValue(item:JSONObject,keys:List<String>):String{
  for(key in keys){
   val value=item.opt(key)
   if(value!=null && value!=JSONObject.NULL){
    val text=value.toString()
    if(text.isNotBlank() && text!="null")return text
   }
  }
  return "0"
 }
 private fun compactProfileCount(raw:String):String{
  val value=raw.replace(",","").toDoubleOrNull() ?: return raw
  return when{
   value>=1_000_000_000 -> String.format(java.util.Locale.US,"%.1fB",value/1_000_000_000.0).replace(".0B","B")
   value>=1_000_000 -> String.format(java.util.Locale.US,"%.1fM",value/1_000_000.0).replace(".0M","M")
   value>=1_000 -> String.format(java.util.Locale.US,"%.1fK",value/1_000.0).replace(".0K","K")
   else -> String.format(java.util.Locale.US,"%.0f",value)
  }
 }
 private fun showMemberProfile(member:JSONObject){
  val uid=member.optString("user_id").takeIf{it.isNotBlank()&&it!="null"}?:return
  scope.launch{
   try{
    val response=withContext(Dispatchers.IO){AuthApi.get("/api/users/$uid",authToken)}
    if(response.status !in 200..299)throw Exception(response.body.optString("error","تعذر تحديث بيانات الملف"))
    val full=response.body.optJSONObject("user")?:response.body.optJSONObject("profile")?:response.body
    val merged=JSONObject(member.toString())
    val keys=listOf("user_id","display_name","username","public_id","account_id","avatar_url","profile_image","total_xp","level","bio","svip_level","svip_chat_bubble_asset_url","svip_entry_effect_asset_url","fans_count","fans","followers_count","followersCount","following_count","following","follow_count","followings_count","diamonds_sent","total_diamonds_sent","sent_diamonds","total_sent","diamonds_received","total_diamonds_received","received_diamonds","total_received")
    for(key in keys)if(full.has(key)&&full.opt(key)!=JSONObject.NULL)merged.put(key,full.opt(key))
    val nested=full.optJSONObject("stats")?:full.optJSONObject("statistics")?:full.optJSONObject("profile_stats")
    if(nested!=null)for(key in keys)if(nested.has(key)&&nested.opt(key)!=JSONObject.NULL)merged.put(key,nested.opt(key))
    // Some room member snapshots omit SVIP fields; fall back to the cached seat membership.
    val profileSvip=merged.optInt("svip_level",0).coerceIn(0,7)
    val cachedSvip=svipLevelsByUser[uid]?:0
    if(profileSvip<=0 && cachedSvip>0)merged.put("svip_level",cachedSvip)
    renderMemberProfile(merged)
   }catch(_:Exception){renderMemberProfile(member)}
  }
 }
 private fun showOwnerRoomProfile(){
  val uid=roomOwnerUserId
  if(uid.isBlank() || uid=="null"){
   Toast.makeText(this,"بيانات صاحب الغرفة غير جاهزة",Toast.LENGTH_SHORT).show()
   return
  }
  scope.launch{
   try{
    val response=withContext(Dispatchers.IO){AuthApi.get("/api/users/$uid",authToken)}
    if(response.status !in 200..299)throw Exception(response.body.optString("error","تعذر تحميل معلومات صاحب الغرفة"))
    val owner=response.body.optJSONObject("user")?:response.body.optJSONObject("profile")?:response.body
    showRoomInfoSheet(owner)
   }catch(e:Exception){
    Toast.makeText(this@RoomActivity,e.message?:"تعذر تحميل معلومات الغرفة",Toast.LENGTH_SHORT).show()
   }
  }
 }

 // Room info sheet - replica of the reference card: full-width bottom sheet, peach->white gradient,
 // labels on the right / values on the left, drag-down to dismiss, rows scroll if they overflow.
 private fun showRoomInfoSheet(owner:JSONObject){
  val uid=roomOwnerUserId
  val name=owner.optString("display_name").takeIf{it.isNotBlank()&&it!="null"}
   ?:owner.optString("username").takeIf{it.isNotBlank()&&it!="null"}?:ownerNameView.text.toString()
  val publicId=owner.optString("public_id").takeIf{it.isNotBlank()&&it!="null"}
   ?:owner.optString("account_id").takeIf{it.isNotBlank()&&it!="null"}
   ?:ownerIdView.text.toString().removePrefix("ID: ").ifBlank{"—"}
  val avatarUrl=owner.optString("avatar_url").takeIf{it.isNotBlank()&&it!="null"}.orEmpty()
  val roomTitle=intent.getStringExtra("room_name").orEmpty().ifBlank{name}
  val level=currentRoomLevel.coerceIn(1,100)
  val grayText=Color.rgb(140,142,150)
  val dialog=android.app.Dialog(this)
  val root=FrameLayout(this).apply{setBackgroundColor(Color.TRANSPARENT)}
  val card=LinearLayout(this).apply{
   orientation=LinearLayout.VERTICAL
   layoutDirection=View.LAYOUT_DIRECTION_LTR
   setPadding(dp(22),0,dp(22),dp(18))
   background=GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
    intArrayOf(Color.rgb(255,228,190),Color.rgb(255,243,226),Color.WHITE)).apply{
     val r=dp(28).toFloat();cornerRadii=floatArrayOf(r,r,r,r,0f,0f,0f,0f)
    }
  }
  root.addView(card,FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM))

  // ---- drag down to dismiss (handle + header) ----
  val startY=floatArrayOf(0f)
  val dragListener=View.OnTouchListener{_,e->
   when(e.actionMasked){
    android.view.MotionEvent.ACTION_DOWN->{startY[0]=e.rawY;true}
    android.view.MotionEvent.ACTION_MOVE->{card.translationY=(e.rawY-startY[0]).coerceAtLeast(0f);true}
    android.view.MotionEvent.ACTION_UP,android.view.MotionEvent.ACTION_CANCEL->{
     if(card.translationY>dp(90))dialog.dismiss()
     else card.animate().translationY(0f).setDuration(180).start()
     true
    }
    else->false
   }
  }
  val handleBox=FrameLayout(this)
  handleBox.addView(View(this).apply{
   background=GradientDrawable().apply{cornerRadius=dp(3).toFloat();setColor(Color.argb(130,170,165,160))}
  },FrameLayout.LayoutParams(dp(36),dp(4),Gravity.CENTER))
  handleBox.setOnTouchListener(dragListener)
  card.addView(handleBox,LinearLayout.LayoutParams(-1,dp(28)))

  // ---- header: [title/id column][square avatar]  ----
  val header=LinearLayout(this).apply{
   orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL
   layoutDirection=View.LAYOUT_DIRECTION_LTR
  }
  header.setOnTouchListener(dragListener)
  val titleCol=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;gravity=Gravity.END;layoutDirection=View.LAYOUT_DIRECTION_LTR}
  val titleRow=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;layoutDirection=View.LAYOUT_DIRECTION_LTR}
  titleRow.addView(TextView(this).apply{text="⏰";textSize=13f;gravity=Gravity.CENTER;alpha=0.45f},
   LinearLayout.LayoutParams(dp(24),dp(24)).apply{marginEnd=dp(6)})
  titleRow.addView(label(roomTitle,20f,Color.rgb(34,34,40),true).apply{
   gravity=Gravity.END or Gravity.CENTER_VERTICAL;maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END
   textDirection=View.TEXT_DIRECTION_RTL
  },LinearLayout.LayoutParams(-2,-2))
  titleCol.addView(titleRow,LinearLayout.LayoutParams(-2,-2))
  val idRow=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;layoutDirection=View.LAYOUT_DIRECTION_LTR}
  idRow.addView(TextView(this).apply{
   text="⧉";textSize=16f;gravity=Gravity.CENTER;setTextColor(grayText)
   setOnClickListener{
    val cm=getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
    cm.setPrimaryClip(android.content.ClipData.newPlainText("room_id",publicId))
    Toast.makeText(this@RoomActivity,"تم نسخ المعرّف",Toast.LENGTH_SHORT).show()
   }
  },LinearLayout.LayoutParams(dp(28),dp(26)).apply{marginEnd=dp(8)})
  idRow.addView(label("المعزّف: $publicId",15f,grayText).apply{
   gravity=Gravity.END or Gravity.CENTER_VERTICAL;textDirection=View.TEXT_DIRECTION_RTL
  },LinearLayout.LayoutParams(-2,-2))
  titleCol.addView(idRow,LinearLayout.LayoutParams(-2,-2).apply{topMargin=dp(6)})
  header.addView(View(this),LinearLayout.LayoutParams(0,1,1f))
  header.addView(titleCol,LinearLayout.LayoutParams(-2,-2).apply{marginEnd=dp(12)})
  val roomAvatar=ImageView(this).apply{
   scaleType=ImageView.ScaleType.CENTER_CROP
   background=GradientDrawable().apply{setColor(Color.rgb(242,243,245));cornerRadius=dp(16).toFloat()}
   clipToOutline=true
   outlineProvider=object:android.view.ViewOutlineProvider(){
    override fun getOutline(v:View,o:android.graphics.Outline){o.setRoundRect(0,0,v.width,v.height,dp(16).toFloat())}
   }
   setImageDrawable(VectorIcon("user",Color.GRAY,dp(26)))
  }
  val roomImageUrl=roomCoverUrl.ifBlank{avatarUrl}
  if(roomImageUrl.isNotBlank())loadAvatarInto(roomAvatar,roomImageUrl)
  header.addView(roomAvatar,LinearLayout.LayoutParams(dp(74),dp(74)))
  card.addView(header,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(14)})

  // ---- rows live in a height-capped ScrollView ----
  val rowsBox=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;layoutDirection=View.LAYOUT_DIRECTION_LTR}
  val maxRowsHeight=(resources.displayMetrics.heightPixels*0.46f).toInt()
  val scroll=object:android.widget.ScrollView(this){
   override fun onMeasure(w:Int,h:Int){super.onMeasure(w,View.MeasureSpec.makeMeasureSpec(maxRowsHeight,View.MeasureSpec.AT_MOST))}
  }.apply{isVerticalScrollBarEnabled=false;overScrollMode=View.OVER_SCROLL_NEVER}
  scroll.addView(rowsBox,FrameLayout.LayoutParams(-1,-2))
  card.addView(scroll,LinearLayout.LayoutParams(-1,-2))

  fun infoRow(title:String,chevron:Boolean,divider:Boolean,onClick:(()->Unit)?=null,valueBuilder:(LinearLayout)->Unit){
   val row=LinearLayout(this).apply{
    orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL
    layoutDirection=View.LAYOUT_DIRECTION_LTR
    if(onClick!=null)setOnClickListener{onClick()}
   }
   val valueBox=LinearLayout(this).apply{
    orientation=LinearLayout.HORIZONTAL;gravity=Gravity.START or Gravity.CENTER_VERTICAL
    layoutDirection=View.LAYOUT_DIRECTION_LTR
   }
   if(chevron)valueBox.addView(TextView(this).apply{
    text="›";textSize=30f;gravity=Gravity.CENTER;setTextColor(Color.rgb(120,122,130));rotation=180f
    includeFontPadding=false
   },LinearLayout.LayoutParams(dp(22),-1).apply{marginEnd=dp(8)})
   valueBuilder(valueBox)
   row.addView(valueBox,LinearLayout.LayoutParams(0,-1,1f))
   row.addView(label(title,16.5f,grayText).apply{gravity=Gravity.END or Gravity.CENTER_VERTICAL;textDirection=View.TEXT_DIRECTION_RTL},
    LinearLayout.LayoutParams(-2,-1).apply{marginStart=dp(10)})
   rowsBox.addView(row,LinearLayout.LayoutParams(-1,dp(46)))
   if(divider)rowsBox.addView(View(this).apply{setBackgroundColor(Color.rgb(234,234,238))},    LinearLayout.LayoutParams(-1,dp(1)).apply{topMargin=dp(4);bottomMargin=dp(4)})
  }
  fun plainValue(box:LinearLayout,text:String){
   if(text.isBlank())return
   box.addView(label(text,16f,grayText).apply{gravity=Gravity.START or Gravity.CENTER_VERTICAL;maxLines=1
    ellipsize=android.text.TextUtils.TruncateAt.END;textDirection=View.TEXT_DIRECTION_RTL},LinearLayout.LayoutParams(-2,-2))
  }
  val family=owner.optString("family_name").takeIf{it.isNotBlank()&&it!="null"}
   ?:owner.optString("family").takeIf{it.isNotBlank()&&it!="null"}
  // level: plain "Lv.N" followed by a small gem emblem (as in the reference)
  infoRow("مستوى الغرفة",true,false){box->
   box.addView(label("Lv.$level",22f,Color.rgb(40,40,46)).apply{gravity=Gravity.CENTER_VERTICAL;includeFontPadding=false},
    LinearLayout.LayoutParams(-2,-2).apply{marginEnd=dp(6)})
   box.addView(TextView(this).apply{
    text="◆";textSize=11f;gravity=Gravity.CENTER;setTextColor(Color.WHITE)
    background=GradientDrawable(GradientDrawable.Orientation.TL_BR,
     intArrayOf(Color.rgb(255,214,110),Color.rgb(240,150,50))).apply{shape=GradientDrawable.OVAL;setStroke(dp(3),Color.rgb(140,200,240))}
    contentDescription="مستوى الغرفة $level"
   },LinearLayout.LayoutParams(dp(32),dp(32)))
  }
  infoRow("العائلة",true,true){box->
   if(family==null)plainValue(box,"غير منضم إلى عائلة")
   else box.addView(TextView(this).apply{
    text=family;textSize=14f;gravity=Gravity.CENTER;setTextColor(Color.WHITE)
    typeface=android.graphics.Typeface.DEFAULT_BOLD;maxLines=1;setPadding(dp(26),0,dp(26),0)
    background=GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
     intArrayOf(Color.rgb(112,128,212),Color.rgb(150,160,232))).apply{cornerRadius=dp(6).toFloat()}
   },LinearLayout.LayoutParams(-2,dp(30)))
  }
  val ownerMember=JSONObject(owner.toString()).apply{put("user_id",uid)}
  infoRow("صانع محتوى",true,false,{dialog.dismiss();showMemberProfile(ownerMember)}){box->
   val smallAvatar=ImageView(this).apply{
    scaleType=ImageView.ScaleType.CENTER_CROP
    background=GradientDrawable().apply{shape=GradientDrawable.OVAL;setColor(Color.rgb(242,243,245))}
    clipToOutline=true;setImageDrawable(VectorIcon("user",Color.GRAY,dp(16)))
   }
   if(avatarUrl.isNotBlank())loadAvatarInto(smallAvatar,avatarUrl)
   box.addView(smallAvatar,LinearLayout.LayoutParams(dp(40),dp(40)).apply{marginEnd=dp(8)})
   box.addView(label(name,16f,Color.rgb(50,52,60)).apply{maxLines=1;maxWidth=dp(170)
    ellipsize=android.text.TextUtils.TruncateAt.END;textDirection=View.TEXT_DIRECTION_RTL},LinearLayout.LayoutParams(-2,-2))
  }
  // moderators row (inside the scroll area)
  val moderators=JSONArray()
  infoRow("المشرف",true,false,{
   if(moderators.length()==0)Toast.makeText(this,"لا يوجد مشرفون في هذه الغرفة",Toast.LENGTH_SHORT).show()
   else if(moderators.length()==1){dialog.dismiss();moderators.optJSONObject(0)?.let{showMemberProfile(it)}}
   else{dialog.dismiss();showModeratorsSheet(moderators)}
  }){box->
   scope.launch{
    try{
     val resp=withContext(Dispatchers.IO){AuthApi.get("/api/voice-rooms/$roomId/members",authToken)}
     val arr=resp.body.optJSONArray("members")?:JSONArray()
     for(i in 0 until arr.length()){
      val m=arr.optJSONObject(i)?:continue
      val role=m.optString("role").lowercase()
      if(!m.optBoolean("is_owner") && (m.optBoolean("is_moderator")||m.optBoolean("is_admin")||m.optBoolean("is_mod")||role=="moderator"||role=="admin"||role=="mod"))moderators.put(m)
     }
     if(!dialog.isShowing)return@launch
     if(moderators.length()==0)plainValue(box,"لا يوجد مشرفون")
     else for(i in 0 until minOf(moderators.length(),4)){
      val m=moderators.optJSONObject(i)?:continue
      val img=ImageView(this@RoomActivity).apply{
       scaleType=ImageView.ScaleType.CENTER_CROP
       background=GradientDrawable().apply{shape=GradientDrawable.OVAL;setColor(Color.rgb(242,243,245));setStroke(dp(2),Color.WHITE)}
       clipToOutline=true;setImageDrawable(VectorIcon("user",Color.GRAY,dp(16)))
      }
      m.optString("avatar_url").takeIf{it.isNotBlank()&&it!="null"}?.let{loadAvatarInto(img,it)}
      box.addView(img,LinearLayout.LayoutParams(dp(40),dp(40)).apply{if(i>0)marginStart=dp(-10)})
     }
    }catch(_:Exception){if(dialog.isShowing)plainValue(box,"لا يوجد مشرفون")}
   }
  }

  // ---- actions: [share (left)] [follow (right)] ----
  val actions=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER;layoutDirection=View.LAYOUT_DIRECTION_LTR}
  val share=TextView(this).apply{
   text="مشاركة";textSize=16.5f;gravity=Gravity.CENTER;setTextColor(Color.rgb(30,30,36))
   typeface=android.graphics.Typeface.DEFAULT_BOLD;compoundDrawablePadding=dp(8);textDirection=View.TEXT_DIRECTION_RTL
   val ic=VectorIcon("share",Color.rgb(30,30,36),dp(18));ic.setBounds(0,0,dp(18),dp(18))
   setCompoundDrawables(null,null,ic,null);setPadding(dp(20),0,dp(20),0)
   background=GradientDrawable().apply{setColor(Color.WHITE);cornerRadius=dp(24).toFloat();setStroke(dp(1),Color.rgb(205,207,212))}
   setOnClickListener{
    val send=Intent(Intent.ACTION_SEND).apply{type="text/plain";putExtra(Intent.EXTRA_TEXT,"تعال إلى غرفتي في BAK LIVE: $roomTitle")}
    startActivity(Intent.createChooser(send,"مشاركة الغرفة"))
   }
  }
  actions.addView(share,LinearLayout.LayoutParams(0,dp(48),1f).apply{marginEnd=dp(14)})
  val follow=TextView(this).apply{
   text=if(followRequestSent)"✓  متابَع" else "＋  تابع";textSize=16.5f;gravity=Gravity.CENTER;setTextColor(Color.WHITE)
   typeface=android.graphics.Typeface.DEFAULT_BOLD;textDirection=View.TEXT_DIRECTION_RTL
   background=GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
    intArrayOf(Color.rgb(44,224,204),Color.rgb(4,200,235))).apply{cornerRadius=dp(24).toFloat()}
   setOnClickListener{toggleOwnerFollow(this)}
  }
  if(uid==currentUserId){follow.text="صاحب الغرفة";follow.isEnabled=false}
  else scope.launch{
   try{
    val state=withContext(Dispatchers.IO){AuthApi.get("/api/follows/status/$uid",authToken)}
    if(state.status in 200..299 && dialog.isShowing){
     followRequestSent=state.body.optBoolean("following",false)
     follow.text=if(followRequestSent)"✓  متابَع" else "＋  تابع"
    }
   }catch(_:Exception){}
  }
  actions.addView(follow,LinearLayout.LayoutParams(0,dp(48),1f))
  card.addView(actions,LinearLayout.LayoutParams(-1,dp(48)).apply{topMargin=dp(12)})
  presentSheet(dialog,root)
 }
 private fun showModeratorsSheet(moderators:JSONArray){
  val dialog=android.app.Dialog(this)
  val root=whiteSheetRoot()
  root.addView(label("المشرفون",17f,Color.rgb(30,31,35),true),LinearLayout.LayoutParams(-1,dp(40)))
  for(i in 0 until moderators.length()){
   val m=moderators.optJSONObject(i)?:continue
   val mName=m.optString("display_name").ifBlank{m.optString("username","مستخدم")}
   val row=LinearLayout(this).apply{
    orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;layoutDirection=View.LAYOUT_DIRECTION_LTR
    setPadding(dp(4),dp(6),dp(4),dp(6))
    setOnClickListener{dialog.dismiss();showMemberProfile(m)}
   }
   row.addView(View(this),LinearLayout.LayoutParams(0,1,1f))
   row.addView(label(mName,15f,Color.rgb(40,42,48),true).apply{maxLines=1;textDirection=View.TEXT_DIRECTION_RTL},LinearLayout.LayoutParams(-2,-2).apply{marginEnd=dp(10)})
   val img=ImageView(this).apply{
    scaleType=ImageView.ScaleType.CENTER_CROP
    background=GradientDrawable().apply{shape=GradientDrawable.OVAL;setColor(Color.rgb(242,243,245))}
    clipToOutline=true;setImageDrawable(VectorIcon("user",Color.GRAY,dp(18)))
   }
   m.optString("avatar_url").takeIf{it.isNotBlank()&&it!="null"}?.let{loadAvatarInto(img,it)}
   row.addView(img,LinearLayout.LayoutParams(dp(44),dp(44)))
   root.addView(row,LinearLayout.LayoutParams(-1,dp(56)))
  }
  presentSheet(dialog,root)
 }
 private fun renderMemberProfile(member:JSONObject,roomLevelOverride:Int?=null){
  val uid=member.optString("user_id")
  if(uid.isBlank() || uid=="null")return
  val name=member.optString("display_name").ifBlank{member.optString("username","مستخدم")}
  val account=member.optString("public_id").ifBlank{member.optString("account_id","—")}
  val avatarUrl=member.optString("avatar_url").takeIf{it.isNotBlank()&&it!="null"}.orEmpty()
  val xp=member.optLong("total_xp",0L).coerceAtLeast(0L)
  val level=roomLevelOverride?.coerceIn(1,100) ?: member.optInt("level",0).takeIf{it>0} ?: run {
   var calculated=1
   var threshold=100L
   while(calculated<100 && xp>=threshold){
    calculated++
    threshold=calculated.toLong()*calculated.toLong()*100L
   }
   calculated
  }
  val fans=profileValue(member,listOf("fans_count","fans","followers_count","followersCount"))
  val followers=profileValue(member,listOf("following_count","following","follow_count","followings_count"))
  val sent=profileValue(member,listOf("diamonds_sent","total_diamonds_sent","sent_diamonds","total_sent"))
  val received=profileValue(member,listOf("diamonds_received","total_diamonds_received","received_diamonds","total_received"))
  val dialog=android.app.Dialog(this)
  val root=FrameLayout(this).apply{
   setBackgroundColor(Color.TRANSPARENT)
   clipChildren=false
   clipToPadding=false
  }
  val card=LinearLayout(this).apply{
   orientation=LinearLayout.VERTICAL
   gravity=Gravity.CENTER_HORIZONTAL
   layoutDirection=View.LAYOUT_DIRECTION_RTL
   setPadding(dp(18),dp(12),dp(18),dp(20))
   background=GradientDrawable().apply{
    setColor(Color.WHITE)
    val radius=dp(28).toFloat()
    cornerRadii=floatArrayOf(radius,radius,radius,radius,0f,0f,0f,0f)
    setStroke(dp(1),Color.rgb(235,237,240))
   }
   clipChildren=true
   clipToPadding=true
   elevation=dp(8).toFloat()
  }
  root.addView(card,FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM).apply{topMargin=dp(54)})
  val header=FrameLayout(this).apply{layoutDirection=View.LAYOUT_DIRECTION_LTR}
  val close=ImageView(this).apply{
   setImageResource(R.drawable.ic_profile_close)
   setColorFilter(Color.rgb(65,68,74),PorterDuff.Mode.SRC_IN)
   setPadding(dp(8),dp(8),dp(8),dp(8))
   contentDescription="إغلاق الملف الشخصي"
   setOnClickListener{dialog.dismiss()}
  }
  header.addView(close,FrameLayout.LayoutParams(dp(34),dp(34),Gravity.START or Gravity.TOP))
  val reportChip=LinearLayout(this).apply{
   orientation=LinearLayout.HORIZONTAL
   gravity=Gravity.CENTER
   layoutDirection=View.LAYOUT_DIRECTION_RTL
   setPadding(dp(9),dp(5),dp(9),dp(5))
   background=GradientDrawable().apply{
    setColor(Color.rgb(248,249,251))
    cornerRadius=dp(16).toFloat()
    setStroke(dp(1),Color.rgb(226,229,234))
   }
   isClickable=true
   isFocusable=true
   contentDescription="إبلاغ عن المستخدم"
   addView(ImageView(this@RoomActivity).apply{
    setImageDrawable(VectorIcon("flag",Color.rgb(70,74,82),dp(14)))
   },LinearLayout.LayoutParams(dp(16),dp(16)).apply{marginEnd=dp(4)})
   addView(label("إبلاغ",11f,Color.rgb(70,74,82),true))
   setOnClickListener{reportRoomMember(uid,name,dialog)}
  }
  header.addView(reportChip,FrameLayout.LayoutParams(-2,dp(30),Gravity.END or Gravity.TOP))
  card.addView(header,LinearLayout.LayoutParams(-1,dp(32)))
  val avatar=ImageView(this).apply{
   scaleType=ImageView.ScaleType.CENTER_CROP
   background=GradientDrawable().apply{shape=GradientDrawable.OVAL;setColor(Color.WHITE);setStroke(dp(3),Color.WHITE)}
   clipToOutline=true
   elevation=dp(8).toFloat()
   setImageDrawable(VectorIcon("user",Color.rgb(130,137,145),dp(28)))
  }
  if(avatarUrl.isNotBlank())loadAvatarInto(avatar,avatarUrl)
  avatar.isClickable=true
  avatar.isFocusable=true
  avatar.contentDescription="فتح الملف الشخصي الكامل"
  avatar.setOnClickListener{
   if(uid.isBlank() || uid=="null"){
    Toast.makeText(this@RoomActivity,"معرّف المستخدم غير متوفر",Toast.LENGTH_SHORT).show()
    return@setOnClickListener
   }
   try{
    // Launch first while the mini-profile is still attached. The room Activity stays
    // underneath in the same task, preserving its LiveKit room and seat.
    startActivity(
     Intent(this@RoomActivity,ProfileActivity::class.java)
      .putExtra("profile_user_id",uid)
      .putExtra("room_profile_source",true)
    )
    dialog.dismiss()
   }catch(e:Exception){
    android.util.Log.e("BAK_ROOM_PROFILE","Unable to open full profile for $uid",e)
    Toast.makeText(this@RoomActivity,"تعذر فتح الملف الشخصي",Toast.LENGTH_SHORT).show()
   }
  }
  root.addView(avatar,FrameLayout.LayoutParams(dp(104),dp(104),Gravity.TOP or Gravity.CENTER_HORIZONTAL))
  if(member.optInt("svip_level",svipLevelsByUser[uid]?:0)==1){
   root.addView(ImageView(this).apply{
    setImageResource(R.drawable.svip1_gold_avatar_frame)
    scaleType=ImageView.ScaleType.FIT_XY
    isClickable=false
    isFocusable=false
    contentDescription="إطار SVIP 1"
   },FrameLayout.LayoutParams(dp(124),dp(124),Gravity.TOP or Gravity.CENTER_HORIZONTAL))
  }
  val nameLabel=label(name,21f,Color.rgb(28,29,33),true).apply{gravity=Gravity.CENTER}
  val accountLabel=label("ID: $account",13f,Color.rgb(137,140,146)).apply{gravity=Gravity.CENTER}
  card.addView(View(this),LinearLayout.LayoutParams(1,dp(48)))
  card.addView(nameLabel,LinearLayout.LayoutParams(-1,dp(36)))
  card.addView(accountLabel,LinearLayout.LayoutParams(-1,dp(28)))
  val svipLevel=member.optInt("svip_level",0).coerceIn(0,7)
  val levelColors=memberLevelColors(level)
  val badges=LinearLayout(this).apply{gravity=Gravity.CENTER;layoutDirection=View.LAYOUT_DIRECTION_LTR}
  val levelBadge=LinearLayout(this).apply{
   orientation=0;gravity=Gravity.CENTER
   setPadding(dp(16),dp(7),dp(16),dp(7))
   background=GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(levelColors[0],levelColors[1],levelColors[2])).apply{
    cornerRadius=dp(18).toFloat()
    setStroke(dp(1),levelColors[3])
   }
   val levelIcon=ImageView(this@RoomActivity).apply{
    setImageResource(R.drawable.ic_profile_level)
    setColorFilter(levelColors[4],PorterDuff.Mode.SRC_IN)
   }
   addView(levelIcon,LinearLayout.LayoutParams(dp(18),dp(18)).apply{marginEnd=dp(7)})
   addView(label(if(roomLevelOverride!=null) "Lv.$level" else "LV $level",14f,levelColors[4],true))
   if(roomLevelOverride!=null) contentDescription="مستوى الغرفة $level"
  }
  badges.addView(levelBadge)
  if(svipLevel in 1..7){
   // Same badge as chat and seats: metal pill + round "S" emblem, colour by SVIP tier.
   badges.addView(svipBadge(svipLevel,13f,32,false),LinearLayout.LayoutParams(-2,dp(32)).apply{marginStart=dp(8)})
  }
  card.addView(badges,LinearLayout.LayoutParams(-1,dp(42)).apply{topMargin=dp(2);bottomMargin=dp(10)})
  val stats=LinearLayout(this).apply{
    orientation=LinearLayout.HORIZONTAL
    gravity=Gravity.CENTER
    // Same physical column positions as the full profile page.
    layoutDirection=View.LAYOUT_DIRECTION_LTR
    clipChildren=false
   }
   fun metric(value:String,title:String){
    val col=LinearLayout(this@RoomActivity).apply{orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER;setPadding(dp(4),0,dp(4),0)}
    col.addView(label(value,17f,Color.rgb(27,29,34),true),LinearLayout.LayoutParams(-2,dp(27)))
    col.addView(label(title,10f,Color.rgb(151,153,158)),LinearLayout.LayoutParams(-2,dp(21)))
    stats.addView(col,LinearLayout.LayoutParams(0,dp(52),1f))
   }
   // Match the full profile statistics order exactly (left to right).
   metric(compactProfileCount(sent),"ألماس مرسل")
   metric(compactProfileCount(received),"ألماس مستلم")
   metric(compactProfileCount(followers),"متابعون")
   metric(compactProfileCount(fans),"معجبين")
   card.addView(stats,LinearLayout.LayoutParams(-1,dp(58)).apply{topMargin=dp(6);bottomMargin=dp(14)})
   val actions=LinearLayout(this).apply{gravity=Gravity.CENTER;layoutDirection=View.LAYOUT_DIRECTION_LTR}
  fun actionButton(title:String,color:Int,textColor:Int=Color.WHITE,click:(TextView)->Unit):TextView{
   return label(title,14f,textColor,true).apply{
    gravity=Gravity.CENTER
    background=GradientDrawable().apply{setColor(color);cornerRadius=dp(26).toFloat()}
    setPadding(dp(10),dp(11),dp(10),dp(11));isClickable=true;setOnClickListener{click(this)}
   }
  }
  val message=actionButton("مراسلة",Color.rgb(235,236,239),Color.rgb(45,48,54)){openMemberConversation(uid,name)}
  actions.addView(message,LinearLayout.LayoutParams(0,dp(50),1f).apply{marginEnd=dp(6)})
  val gift=FrameLayout(this).apply{
   background=GradientDrawable().apply{setColor(Color.rgb(255,137,47));cornerRadius=dp(25).toFloat()}
   val giftIcon=ImageView(this@RoomActivity).apply{
    setImageResource(R.drawable.ic_profile_gift)
    setColorFilter(Color.WHITE,PorterDuff.Mode.SRC_IN)
    setPadding(dp(14),dp(12),dp(14),dp(12))
    contentDescription="هدية"
   }
   addView(giftIcon,FrameLayout.LayoutParams(-1,-1))
   setOnClickListener{
    if(uid==currentUserId){Toast.makeText(this@RoomActivity,"لا يمكنك إرسال هدية لنفسك",Toast.LENGTH_SHORT).show()}
    else{dialog.dismiss();loadGiftCatalogAndChoose(uid,name)}
   }
  }
  actions.addView(gift,LinearLayout.LayoutParams(dp(58),dp(50)).apply{marginEnd=dp(6)})
  val follow=actionButton("جارٍ التحقق...",Color.rgb(31,169,132)){toggleMemberFollow(uid,name,it)}
  follow.isEnabled=false
  actions.addView(follow,LinearLayout.LayoutParams(0,dp(50),1f))
  loadMemberFollowState(uid,follow)
  card.addView(actions,LinearLayout.LayoutParams(-1,dp(52)).apply{topMargin=dp(5)})
  presentSheet(dialog,root)
 }
 private fun reportRoomMember(reportedUserId:String,reportedName:String,profileDialog:android.app.Dialog){
  if(reportedUserId.isBlank() || reportedUserId==currentUserId){
   Toast.makeText(this,"لا يمكنك الإبلاغ عن حسابك",Toast.LENGTH_SHORT).show()
   return
  }
  val labels=listOf("إساءة أو ألفاظ غير لائقة","محتوى غير مناسب","انتحال شخصية","احتيال أو نصب","مضايقة أو تحرش","غش أو مخالفة القوانين","سبب آخر")
  val keys=listOf("abuse","inappropriate_content","impersonation","fraud","harassment","cheating","other")
  val details=EditText(this).apply{hint="تفاصيل إضافية (اختياري، وإلزامي عند اختيار سبب آخر)";minLines=2;maxLines=4;setTextColor(Color.WHITE);setHintTextColor(Color.LTGRAY)}
  var selected=0
  val content=LinearLayout(this).apply{
   orientation=LinearLayout.VERTICAL
   setPadding(dp(18),dp(8),dp(18),0)
   val group=android.widget.RadioGroup(this@RoomActivity).apply{
    orientation=android.widget.RadioGroup.VERTICAL
    labels.forEachIndexed{index,labelText->
     addView(android.widget.RadioButton(this@RoomActivity).apply{text=labelText;setTextColor(Color.WHITE);id=View.generateViewId();if(index==0)isChecked=true;tag=index})
    }
    setOnCheckedChangeListener{g,checkedId->
     selected=(0 until g.childCount).mapNotNull{g.getChildAt(it) as? android.widget.RadioButton}.firstOrNull{it.id==checkedId}?.tag as? Int ?: 0
    }
   }
   addView(group)
   addView(details,LinearLayout.LayoutParams(-1,dp(92)).apply{topMargin=dp(8)})
  }
  val reportDialog=AlertDialog.Builder(this,android.R.style.Theme_DeviceDefault_Dialog_Alert)
   .setTitle("إبلاغ عن $reportedName").setView(content).setNegativeButton("إلغاء",null).setPositiveButton("إرسال البلاغ",null).create()
  reportDialog.setOnShowListener{
   reportDialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener{
    val note=details.text.toString().trim()
    if(keys[selected]=="other" && note.length<5){details.error="اكتب تفاصيل السبب (5 أحرف على الأقل)";return@setOnClickListener}
    reportDialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled=false
    scope.launch{
     try{
      // Room member IDs may be public IDs/identifiers; resolve the canonical users.id UUID first.
      val profileResponse=withContext(Dispatchers.IO){AuthApi.get("/api/users/$reportedUserId",authToken)}
      if(profileResponse.status !in 200..299)throw Exception(profileResponse.body.optString("error","تعذر التحقق من حساب المستخدم"))
      val profile=profileResponse.body.optJSONObject("user")?:profileResponse.body
      val canonicalUserId=sequenceOf("id","user_id","uuid").map{profile.optString(it)}.firstOrNull{it.matches(Regex("(?i)^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$"))}
       ?:throw Exception("لم يعثر التطبيق على المعرّف الداخلي الصحيح لهذا الحساب")
      val payload=JSONObject().put("reportedUserId",canonicalUserId).put("roomId",roomId).put("reason",keys[selected]).put("details",note)
      val response=withContext(Dispatchers.IO){AuthApi.post("/api/reports",payload,authToken)}
      if(response.status !in 200..299)throw Exception(response.body.optString("error","تعذر إرسال البلاغ"))
      reportDialog.dismiss();profileDialog.dismiss()
      Toast.makeText(this@RoomActivity,"تم إرسال البلاغ بنجاح",Toast.LENGTH_LONG).show()
     }catch(e:Exception){
      reportDialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled=true
      Toast.makeText(this@RoomActivity,e.message?:"تعذر إرسال البلاغ",Toast.LENGTH_LONG).show()
     }
    }
   }
  }
  reportDialog.show()
 }
 private fun renderMemberFollowState(userId:String,button:TextView,following:Boolean){
  memberFollowStates[userId]=following
  button.text=if(following)"✓ تتابعه" else "＋ متابعة"
  button.background=GradientDrawable().apply{setColor(if(following)Color.argb(210,60,170,120) else Color.rgb(254,44,85));cornerRadius=dp(24).toFloat()}
  button.isEnabled=true
 }
 private fun loadMemberFollowState(userId:String,button:TextView){
  if(userId==currentUserId){button.text="حسابك";button.isEnabled=false;return}
  button.isEnabled=false
  scope.launch{
   try{
    val result=withContext(Dispatchers.IO){AuthApi.get("/api/follows/status/$userId",authToken)}
    if(result.status in 200..299)renderMemberFollowState(userId,button,result.body.optBoolean("following",false))
    else{memberFollowStates.remove(userId);button.text="＋ متابعة";button.isEnabled=true}
   }catch(_:Exception){memberFollowStates.remove(userId);button.text="＋ متابعة";button.isEnabled=true}
  }
 }
 private fun toggleMemberFollow(userId:String,name:String,button:TextView){
   if(userId==currentUserId){Toast.makeText(this,"لا يمكنك متابعة نفسك",Toast.LENGTH_SHORT).show();return}
   val wasFollowing=memberFollowStates[userId] ?: button.text.toString().contains("تتابعه")
   if(wasFollowing){
    AlertDialog.Builder(this,android.R.style.Theme_Material_Light_Dialog_Alert)
     .setTitle("تأكيد إلغاء المتابعة")
     .setMessage("هل تريد إلغاء متابعة $name؟")
     .setNegativeButton("إبقاء المتابعة",null)
     .setPositiveButton("إلغاء المتابعة"){_,_->submitMemberFollowChange(userId,false,button)}
     .show()
   }else submitMemberFollowChange(userId,true,button)
  }
  private fun submitMemberFollowChange(userId:String,shouldFollow:Boolean,button:TextView){
   button.isEnabled=false
   scope.launch{
    try{
     val result=withContext(Dispatchers.IO){
      if(shouldFollow)AuthApi.post("/api/follows/$userId",JSONObject(),authToken)
      else AuthApi.delete("/api/follows/$userId",authToken)
     }
     if(result.status in 200..299){
      renderMemberFollowState(userId,button,shouldFollow)
      Toast.makeText(this@RoomActivity,if(shouldFollow)"تمت المتابعة بنجاح" else "تم إلغاء المتابعة",Toast.LENGTH_SHORT).show()
     }else{
      button.isEnabled=true
      Toast.makeText(this@RoomActivity,result.body.optString("error","تعذر تحديث المتابعة"),Toast.LENGTH_SHORT).show()
     }
    }catch(_:Exception){
     button.isEnabled=true
     Toast.makeText(this@RoomActivity,"تعذر الاتصال بالخادم",Toast.LENGTH_SHORT).show()
    }
   }
  }
  private fun openMemberConversation(userId:String,name:String){
  if(userId==currentUserId){
   Toast.makeText(this,"هذا حسابك",Toast.LENGTH_SHORT).show()
   return
  }
  scope.launch{
   try{
    val result=withContext(Dispatchers.IO){
     AuthApi.post("/api/messages/conversations",JSONObject().put("friendId",userId),authToken)
    }
    if(result.status !in 200..299){
     throw Exception(result.body.optString("error","تعذر إنشاء المحادثة"))
    }
    val conversation=result.body.optJSONObject("conversation")
    val conversationId=result.body.optString("conversationId")
     .ifBlank{conversation?.optString("id").orEmpty()}
     .ifBlank{conversation?.optString("conversation_id").orEmpty()}
    if(conversationId.isBlank()){
     throw Exception("الخادم لم يُرجع رقم المحادثة")
    }
    startActivity(Intent(this@RoomActivity,DirectChatActivity::class.java)
     .putExtra("conversation_id",conversationId)
     .putExtra("other_name",name)
     .putExtra("other_user_id",userId))
   }catch(e:Exception){
    Toast.makeText(this@RoomActivity,e.message?:"تعذر فتح المحادثة",Toast.LENGTH_LONG).show()
   }
  }
 }
 private fun startRoomMembershipWatch(){
  membershipWatch?.cancel()
  membershipWatch=scope.launch{
   while(isActive && connected && !leaving){
    delay(roomPollDelay())
    loadRoomMembers()
   }
  }
 }


 private fun startAccountBanWatch(){
  accountBanWatch?.cancel()
  accountBanWatch=scope.launch{
   while(isActive && connected && !leaving){
    delay(10000)
    try{
     val response=withContext(Dispatchers.IO){AuthApi.get("/api/auth/me",authToken)}
     val banned=response.body.optBoolean("banned") ||
      response.body.optString("code")=="ACCOUNT_BANNED"
     if((response.status==401 || response.status==403) && banned){
      leaving=true
      membershipWatch?.cancel()
      seatRefreshJob?.cancel()
      chatPoll?.cancel()
      try{
       withContext(Dispatchers.IO){
        AuthApi.post("/api/voice-rooms/$roomId/leave",JSONObject().put("keep_open",true),authToken)
       }
      }catch(_:Exception){}
      try{if(connected)room.disconnect()}catch(_:Exception){}
      connected=false
      microphoneEnabled=false
      stopService(Intent(this@RoomActivity,VoiceForegroundService::class.java))
      val prefs=getSharedPreferences("MariamLive",MODE_PRIVATE)
      if(prefs.getString("active_room_id",null)==roomId)prefs.edit().remove("active_room_id").apply()
      startActivity(Intent(this@RoomActivity,AccountBannedActivity::class.java).apply{
       putExtra("reason",response.body.optString("reason"))
       putExtra("ban_type",response.body.optString("ban_type"))
       putExtra("started_at",response.body.optString("created_at"))
       putExtra("expires_at",response.body.optString("expires_at"))
       flags=Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
      })
      finish()
      break
     }
    }catch(_:CancellationException){break}catch(_:Exception){}
   }
  }
 }
 private fun showRoomTools(){
  val dialog=android.app.Dialog(this)
  val root=whiteSheetRoot()
  root.addView(label("أدوات الغرفة",18f,Color.rgb(28,30,36),true),LinearLayout.LayoutParams(-1,dp(30)))
  root.addView(label("تحكم سريع بالصوت والموسيقى ومظهر الغرفة",11f,Color.rgb(132,136,144)),LinearLayout.LayoutParams(-1,dp(22)).apply{bottomMargin=dp(14)})
  class RoomTool(val title:String,val icon:String,val accent:Int,val action:()->Unit)
  val tools=ArrayList<RoomTool>()
  fun addTool(title:String,subtitle:String,icon:String,accent:Int,action:()->Unit){tools.add(RoomTool(title,icon,accent,action))}
  if(isSeated)addTool(if(microphoneEnabled)"كتم المايك" else "تشغيل المايك",
   if(microphoneEnabled)"إيقاف صوتك مع البقاء داخل المقعد" else "السماح للآخرين بسماعك",
   "mic",Color.rgb(64,224,255)){toggleMic()}
  if(isOwner)addTool("موسيقى الغرفة","اختيار وتشغيل موسيقى يسمعها أعضاء الغرفة","music",Color.rgb(244,201,105)){showMusicOptions()}
  if(isOwner)addTool(
   if(roomMode=="camera")"غرفة صوتية" else "غرفة كاميرا",
   if(roomMode=="camera")"تغيير الغرفة من كاميرا إلى صوت فقط" else "تفعيل وضع الكاميرا ومقاعد البث",
   "camera",Color.rgb(111,198,232)
  ){confirmRoomModeSwitch()}
  addTool("مشاهدة جماعية","ابحث عن فيديو YouTube وشاهده مع أعضاء الغرفة","play",Color.rgb(255,75,90)){
   watchPlayer?.open()
  }
  addTool(if(screenShareActive)"إيقاف مشاركة الشاشة" else "مشاركة الشاشة",
   if(screenShareActive)"إنهاء عرض شاشة هاتفك للأعضاء" else "اعرض شاشة هاتفك على أعضاء الغرفة",
   "screen-share",Color.rgb(72,170,220)){requestScreenShare()}
  if(isOwner)addTool("خلفية الغرفة","تغيير الصورة والخلفية الظاهرة للجميع","image",Color.rgb(111,198,232)){openRoomBackgroundEditor()}
  addTool("الأعضاء","عرض المستمعين والمتحدثين وملفاتهم الشخصية","users",Color.rgb(255,120,180)){loadRoomMembers();showRoomMembers()}
  if(isOwner)addTool("المحظورون","إدارة قيود التعليقات والطرد وإلغائها","ban",Color.rgb(255,92,110)){showRoomModerationList()}
  val columns=4
  var rowLayout:LinearLayout?=null
  tools.forEachIndexed{i,t->
   if(i%columns==0){
    rowLayout=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;layoutDirection=View.LAYOUT_DIRECTION_RTL}
    root.addView(rowLayout,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(14)})
   }
   val r=Color.red(t.accent);val g=Color.green(t.accent);val b=Color.blue(t.accent)
   val cell=LinearLayout(this).apply{
    orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER_HORIZONTAL
    isClickable=true;isFocusable=true
    setOnClickListener{dialog.dismiss();t.action()}
   }
   val iconColor=Color.rgb((r*0.78f).toInt(),(g*0.78f).toInt(),(b*0.78f).toInt())
   val box=FrameLayout(this).apply{
    background=GradientDrawable().apply{
     cornerRadius=dp(18).toFloat();setColor(Color.argb(40,r,g,b))
    }
    addView(ImageView(this@RoomActivity).apply{
     setImageDrawable(VectorIcon(t.icon,iconColor,dp(28)))
     scaleType=ImageView.ScaleType.CENTER
    },FrameLayout.LayoutParams(-1,-1))
   }
   cell.addView(box,LinearLayout.LayoutParams(dp(58),dp(58)))
   cell.addView(label(t.title,10.5f,Color.rgb(52,56,64),false).apply{
    maxLines=2;setPadding(dp(2),dp(6),dp(2),0)
   },LinearLayout.LayoutParams(-1,-2))
   rowLayout!!.addView(cell,LinearLayout.LayoutParams(0,-2,1f))
  }
  val remainder=tools.size%columns
  if(remainder!=0)repeat(columns-remainder){rowLayout!!.addView(View(this),LinearLayout.LayoutParams(0,1,1f))}
  val close=TextView(this).apply{
   text="إغلاق";textSize=13f;gravity=Gravity.CENTER
   setTextColor(Color.rgb(52,56,64));typeface=android.graphics.Typeface.DEFAULT_BOLD
   background=GradientDrawable().apply{cornerRadius=dp(22).toFloat();setColor(Color.rgb(240,241,244))}
   setOnClickListener{dialog.dismiss()}
  }
  root.addView(close,LinearLayout.LayoutParams(-1,dp(44)).apply{topMargin=dp(2)})
  presentSheet(dialog,root)
 }

  private fun confirmRoomModeSwitch(){
   if(!isOwner || !connected){
    Toast.makeText(this,"تغيير وضع الغرفة متاح لصاحب الغرفة بعد الاتصال",Toast.LENGTH_SHORT).show()
    return
   }
   if(roomMode=="camera"){
    confirmRoomModeSwitch("audio",null)
    return
   }
   showChoiceSheet(
    "اختيار عدد مقاعد الكاميرا",
    "اختر عدد المقاعد التي تريد إتاحتها في الغرفة قبل التحويل.",
    listOf(
     SheetOption("4 مقاعد كاميرا",0){confirmRoomModeSwitch("camera",4)},
     SheetOption("6 مقاعد كاميرا",0){confirmRoomModeSwitch("camera",6)},
     SheetOption("إلغاء",2){}
    )
   )
  }

  private fun confirmRoomModeSwitch(targetMode:String,selectedCameraSeatCount:Int?){
   val targetLabel=if(targetMode=="camera")"غرفة كاميرا بـ $selectedCameraSeatCount مقاعد" else "غرفة صوتية"
   showChoiceSheet(
    "تأكيد تغيير نوع الغرفة",
    "هل تريد تحويل الغرفة الحالية إلى $targetLabel؟ سيتم تحديث وضع البث لجميع الموجودين.",
    listOf(
     SheetOption("تأكيد التحويل",0){applyRoomModeSwitch(targetMode,selectedCameraSeatCount)},
     SheetOption("رجوع",2){confirmRoomModeSwitch()}
    )
   )
  }

  private fun applyRoomModeSwitch(targetMode:String,selectedCameraSeatCount:Int?){
   if(!isOwner || !connected)return
   scope.launch{
    try{
     val payload=JSONObject().put("mode",targetMode)
     if(targetMode=="camera"){
      val count=selectedCameraSeatCount?.takeIf{it==4 || it==6}
       ?: throw Exception("اختر 4 أو 6 مقاعد للكاميرا")
      payload.put("camera_seat_count",count)
     }
     val response=withContext(Dispatchers.IO){
      AuthApi.put("/api/voice-rooms/$roomId/mode",payload,authToken)
     }
     if(response.status !in 200..299){
      throw Exception(response.body.optString("error","تعذر تغيير وضع الغرفة"))
     }

     stopRoomMusic(restoreMic=false)
     if(cameraEnabled){      try{room.localParticipant.setCameraEnabled(false)}catch(_:Exception){}
     }
     try{room.disconnect()}catch(_:Exception){}
     connected=false
     cameraEnabled=false
     canPublishVideo=false
     lastSeatRenderSignature=""
     if(targetMode=="audio")ownerSeatSetupDone=false
     connect()
     Toast.makeText(
      this@RoomActivity,
      if(targetMode=="camera")"تم تحويل الغرفة إلى وضع الكاميرا" else "تم تحويل الغرفة إلى الوضع الصوتي",
      Toast.LENGTH_LONG
     ).show()
    }catch(e:Exception){
     Toast.makeText(this@RoomActivity,e.message?:"تعذر تغيير وضع الغرفة",Toast.LENGTH_LONG).show()
    }
   }
  }

  private fun openRoomBackgroundEditor(){
  if(!isOwner){Toast.makeText(this,"تغيير الخلفية متاح لصاحب الغرفة فقط",Toast.LENGTH_SHORT).show();return}
  startActivityForResult(Intent(this,RoomBackgroundEditorActivity::class.java).putExtra("room_id",roomId),4302)
 }

 private fun chooseRoomBackground(){
  if(!isOwner){
   Toast.makeText(this,"تغيير الخلفية متاح لصاحب الغرفة فقط",Toast.LENGTH_SHORT).show()
   return
  }
  val picker=Intent(Intent.ACTION_OPEN_DOCUMENT).apply{
   addCategory(Intent.CATEGORY_OPENABLE)
   type="image/*"
  }
  try{startActivityForResult(picker,4202)}
  catch(_:Exception){Toast.makeText(this,"تعذر فتح الصور",Toast.LENGTH_SHORT).show()}
 }

 private fun uploadRoomBackground(uri:Uri){
  if(!isOwner){
   Toast.makeText(this,"تغيير الخلفية متاح لصاحب الغرفة فقط",Toast.LENGTH_SHORT).show()
   return
  }
  status.text="جارٍ تجهيز الخلفية ورفعها..."
  scope.launch{
   try{
    val payload=withContext(Dispatchers.IO){
     val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
     contentResolver.openInputStream(uri)?.use{BitmapFactory.decodeStream(it,null,bounds)}
     if(bounds.outWidth<=0 || bounds.outHeight<=0)throw Exception("تعذر قراءة أبعاد الصورة")
     var sample=1
     while(bounds.outWidth/sample>2048 || bounds.outHeight/sample>2048)sample*=2
     val options=BitmapFactory.Options().apply{inSampleSize=sample}
     val bitmap=contentResolver.openInputStream(uri)?.use{BitmapFactory.decodeStream(it,null,options)}
      ?:throw Exception("تعذر قراءة الصورة")
     try{
      var bytes=ByteArrayOutputStream()
      var quality=88
      do{
       bytes=ByteArrayOutputStream()
       bitmap.compress(Bitmap.CompressFormat.JPEG,quality,bytes)
       quality-=8
      }while(bytes.size()>3*1024*1024 && quality>=56)
      if(bytes.size()>4*1024*1024)throw Exception("حجم الصورة كبير، اختر صورة أصغر")
      JSONObject()
       .put("background_base64",Base64.encodeToString(bytes.toByteArray(),Base64.NO_WRAP))
       .put("image_mime","image/jpeg")
     }finally{bitmap.recycle()}
    }
    val response=withContext(Dispatchers.IO){
     AuthApi.put("/api/voice-rooms/$roomId/background",payload,authToken)
    }
    if(response.status in 200..299){
     Toast.makeText(this@RoomActivity,"تم حفظ خلفية الغرفة للجميع",Toast.LENGTH_LONG).show()
     loadSeats();broadcastRoomSync("seats")
    }else{
     Toast.makeText(this@RoomActivity,response.body.optString("error","تعذر حفظ الخلفية"),Toast.LENGTH_LONG).show()
    }
   }catch(e:Exception){
    Toast.makeText(this@RoomActivity,e.message?:"تعذر رفع الخلفية",Toast.LENGTH_LONG).show()
   }finally{status.text=""}
  }
 }

 /** Returns the active screen-share track (local or remote) or null. */
 private fun activeScreenShareTrack():VideoTrack?{
  if(!::room.isInitialized || !connected)return null
  (room.localParticipant.getTrackPublication(Track.Source.SCREEN_SHARE)?.track as? VideoTrack)?.let{return it}
  for(p in room.remoteParticipants.values){
   val t=p.getTrackPublication(Track.Source.SCREEN_SHARE)?.track as? VideoTrack
   if(t!=null)return t
  }
  return screenTracks.values.firstOrNull()
 }

 private fun obtainScreenRenderer(track:VideoTrack):TextureViewRenderer{
  var r=screenRenderer
  if(r==null){
   r=TextureViewRenderer(this)
   room.initVideoRenderer(r)
   // FIT keeps the whole phone screen visible without cropping.
   r.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FIT)
   screenRenderer=r
  }
  if(screenRendererTrack!==track){
   try{screenRendererTrack?.removeRenderer(r)}catch(_:Exception){}
   track.addRenderer(r)
   screenRendererTrack=track
  }
  (r.parent as? android.view.ViewGroup)?.removeView(r)
  return r
 }

 private fun disposeScreenRenderer(){
  val r=screenRenderer?:return
  try{screenRendererTrack?.removeRenderer(r)}catch(_:Exception){}
  try{r.release()}catch(_:Exception){}
  screenRenderer=null;screenRendererTrack=null
 }

 private fun buildScreenStage(track:VideoTrack):View{
  val stage=FrameLayout(this).apply{
   setBackgroundColor(Color.BLACK)
   clipToOutline=true
  }
  stage.addView(obtainScreenRenderer(track),FrameLayout.LayoutParams(-1,-1))
  if(screenShareActive){
   stage.addView(TextView(this).apply{
    text="أنت تشارك شاشتك"
    setTextColor(Color.WHITE);textSize=11f
    setPadding(dp(8),dp(3),dp(8),dp(3))
    background=GradientDrawable().apply{cornerRadius=dp(10).toFloat();setColor(Color.argb(150,0,0,0))}
   },FrameLayout.LayoutParams(-2,-2,Gravity.TOP or Gravity.START).apply{setMargins(dp(6),dp(6),0,0)})
  }
  return stage
 }

 private fun videoTrackFor(userId:String):VideoTrack?{
  if(!::room.isInitialized || !connected)return null
  // A locally disabled camera must immediately reveal the profile avatar.
  // LiveKit may keep the last camera publication object briefly after disable.
  if(userId==currentUserId){
   if(!cameraEnabled)return null
   return room.localParticipant.getTrackPublication(Track.Source.CAMERA)?.track as? VideoTrack
  }
  cameraTracks[userId]?.let{return it}
  val participant=room.remoteParticipants.values.firstOrNull{it.identity?.value==userId}?:return null
  return participant.getTrackPublication(Track.Source.CAMERA)?.track as? VideoTrack
 }

 // Reuse one TextureView/EGL renderer per participant across seat redraws.
 private fun obtainCameraRenderer(userId:String,track:VideoTrack):TextureViewRenderer{
  var renderer=cameraRenderers[userId]
  if(renderer==null){
   renderer=TextureViewRenderer(this)
   room.initVideoRenderer(renderer)
   renderer.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
   cameraRenderers[userId]=renderer
  }
  val previous=cameraRendererTracks[userId]
  if(previous!==track){
   try{previous?.removeRenderer(renderer)}catch(_:Exception){}
   track.addRenderer(renderer)
   cameraRendererTracks[userId]=track
  }
  renderer.setMirror(userId==currentUserId)
  return renderer
 }

 private fun releaseCameraRenderers(){
  for(renderer in cameraRenderers.values.toList()){
   (renderer.parent as? android.view.ViewGroup)?.removeView(renderer)
  }
 }

 private fun disposeCameraRenderers(){
  for((userId,renderer) in cameraRenderers.toMap()){
   try{cameraRendererTracks[userId]?.removeRenderer(renderer)}catch(_:Exception){}
   try{renderer.release()}catch(_:Exception){}
  }
  cameraRenderers.clear()
  cameraRendererTracks.clear()
 }

 private fun refreshCameraControl(){
  if(!::cameraControl.isInitialized)return
  cameraControl.setImageDrawable(VectorIcon(if(cameraEnabled)"camera_off" else "camera",Color.WHITE,dp(18)))
  cameraControl.background=if(cameraEnabled)ctrlBg(danger=true) else ctrlBg()
  cameraControl.contentDescription=if(cameraEnabled)"إيقاف الكاميرا" else "تشغيل الكاميرا"
 }

 private fun toggleCamera(){
  if(!connected || !isSeated || !canPublishVideo){Toast.makeText(this,"الكاميرا متاحة للأعضاء الجالسين فقط",Toast.LENGTH_SHORT).show();return}
  if(!cameraEnabled && checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){requestPermissions(arrayOf(Manifest.permission.CAMERA),4103);return}
  scope.launch{
   try{
    val enabled=!cameraEnabled
    room.localParticipant.setCameraEnabled(enabled)
    cameraEnabled=enabled
    if(enabled){val track=room.localParticipant.getTrackPublication(Track.Source.CAMERA)?.track as? VideoTrack;if(track!=null)cameraTracks[currentUserId]=track}
    else cameraTracks.remove(currentUserId)
    refreshCameraControl()
    drawSeats()
   }catch(e:Exception){Toast.makeText(this@RoomActivity,e.message?:"تعذر تشغيل الكاميرا",Toast.LENGTH_LONG).show()}
  }
 }

 private fun toggleMic(){
  if(!connected)return
  microphoneEnabled=!microphoneEnabled
  val mixer=musicMixer
  if(mixer!=null){
   mixer.microphoneEnabled=microphoneEnabled
   status.text=if(microphoneEnabled)"المايك يعمل مع الموسيقى" else "المايك مكتوم والموسيقى مستمرة"
   refreshMicControl()
   syncMySeatMuteState(!microphoneEnabled)
   return
  }
  refreshMicControl()
  scope.launch{
   try{
    room.localParticipant.setMicrophoneEnabled(microphoneEnabled)
    status.text=if(microphoneEnabled)"المايك يعمل" else "المايك متوقف"
    syncMySeatMuteState(!microphoneEnabled)
   }catch(_:Exception){}
  }
 }

 private fun syncMySeatMuteState(muted:Boolean){
  if(roomMode!="audio" || !isSeated || roomId.isBlank())return
  val mySeat=(0 until seats.length()).mapNotNull{seats.optJSONObject(it)}
   .firstOrNull{it.optString("user_id")==currentUserId} ?: return
  val seatNumber=mySeat.optInt("seat_number",0)
  if(seatNumber<1)return
  scope.launch{
   try{
    val result=withContext(Dispatchers.IO){
     AuthApi.post("/api/voice-rooms/$roomId/seats/$seatNumber/mute",JSONObject().put("muted",muted),authToken)
    }
    if(result.status in 200..299){
     // Refresh the shared seat snapshot so every viewer sees the mute badge.
     loadSeats();broadcastRoomSync("seats")
    }else{
     android.util.Log.w("BAK_LIVE_MUTE","Could not sync seat mute state: ${result.status}")
    }
   }catch(e:Exception){
    android.util.Log.w("BAK_LIVE_MUTE","Seat mute sync failed",e)
   }
  }
 }

 private fun refreshMicControl(){
  if(!::micControl.isInitialized)return
  micControl.setImageDrawable(VectorIcon(if(microphoneEnabled)"mic" else "mic_off",Color.WHITE,dp(18)))
  micControl.background=if(microphoneEnabled)ctrlBg() else ctrlBg(danger=true)
  micControl.contentDescription=if(microphoneEnabled)"إيقاف المايك" else "تشغيل المايك"
 }
 private fun showMusicOptions(){
  if(!isOwner || !connected){
   Toast.makeText(this,"الموسيقى متاحة لصاحب الغرفة بعد الاتصال",Toast.LENGTH_SHORT).show()
   return
  }
  val dialog=android.app.Dialog(this)
  val root=sheetRoot()
  root.addView(label("استوديو موسيقى الغرفة",19f,Color.WHITE,true),LinearLayout.LayoutParams(-1,dp(30)))
  root.addView(label("الموسيقى تُرسل داخل الغرفة عبر اتصال الصوت الحالي",11f,Color.argb(170,255,255,255)),LinearLayout.LayoutParams(-1,dp(24)))
  val mixer=musicMixer
  if(mixer==null){chooseRoomMusic();return}
  val playing=mixer!=null
  val statusCard=LinearLayout(this).apply{
   orientation=0;gravity=Gravity.CENTER_VERTICAL;setPadding(dp(12),dp(10),dp(12),dp(10))
   background=GradientDrawable().apply{cornerRadius=dp(15).toFloat();setColor(Color.argb(30,255,255,255));setStroke(dp(1),Color.argb(40,255,255,255))}
  }
  statusCard.addView(label(if(playing)"● الموسيقى تعمل" else "○ لا توجد موسيقى تعمل",13f,
   if(playing)Color.rgb(132,231,174) else Color.argb(210,255,255,255),true),LinearLayout.LayoutParams(0,dp(28),1f))
  statusCard.addView(label(if(playing)"متصلة بالغرفة" else "اختر ملفاً من جهازك",10f,Color.argb(160,255,255,255)))
  root.addView(statusCard,LinearLayout.LayoutParams(-1,dp(49)).apply{topMargin=dp(12);bottomMargin=dp(10)})
  fun option(title:String,detail:String,icon:String,accent:Int,action:()->Unit){
   val row=LinearLayout(this).apply{
    orientation=0;gravity=Gravity.CENTER_VERTICAL;layoutDirection=View.LAYOUT_DIRECTION_LTR
    setPadding(dp(12),dp(9),dp(12),dp(9))
    background=GradientDrawable().apply{cornerRadius=dp(15).toFloat();setColor(Color.argb(30,255,255,255));setStroke(dp(1),Color.argb(95,Color.red(accent),Color.green(accent),Color.blue(accent)))}
    isClickable=true;isFocusable=true
   }
   val iconBox=FrameLayout(this).apply{
    background=GradientDrawable().apply{shape=GradientDrawable.OVAL;setColor(Color.argb(35,Color.red(accent),Color.green(accent),Color.blue(accent)))}
    addView(ImageView(this@RoomActivity).apply{setImageDrawable(VectorIcon(icon,accent,dp(21)));scaleType=ImageView.ScaleType.CENTER},FrameLayout.LayoutParams(-1,-1))
   }
   row.addView(iconBox,LinearLayout.LayoutParams(dp(40),dp(40)).apply{marginEnd=dp(10)})
   val labels=LinearLayout(this).apply{orientation=1;gravity=Gravity.CENTER_VERTICAL}
   labels.addView(label(title,13.5f,Color.WHITE,true),LinearLayout.LayoutParams(-1,dp(21)))
   labels.addView(label(detail,10f,Color.argb(160,255,255,255)),LinearLayout.LayoutParams(-1,dp(17)))
   row.addView(labels,LinearLayout.LayoutParams(0,-2,1f))
   row.setOnClickListener{dialog.dismiss();action()}
   root.addView(row,LinearLayout.LayoutParams(-1,dp(60)).apply{bottomMargin=dp(7)})
  }
  if(mixer==null){
   option("اختيار أغنية","اختر ملفاً صوتياً من الهاتف","music",Color.rgb(242,205,117)){chooseRoomMusic()}
  }else{
   option(if(mixer.paused)"استئناف الموسيقى" else "إيقاف مؤقت",
    if(mixer.paused)"متابعة تشغيل المقطع الحالي" else "إيقاف مؤقت دون إنهاء المقطع",
    if(mixer.paused)"play" else "pause",Color.rgb(132,224,171)){
     mixer.paused=!mixer.paused
     Toast.makeText(this,if(mixer.paused)"تم إيقاف الموسيقى مؤقتاً" else "استؤنفت الموسيقى",Toast.LENGTH_SHORT).show()
    }
   option("مستوى الصوت","تعديل مستوى الموسيقى المرسلة للغرفة","volume-2",Color.rgb(111,198,232)){showMusicVolume(mixer)}
   option("اختيار أغنية أخرى","استبدال المقطع الحالي بملف جديد","music",Color.rgb(242,205,117)){chooseRoomMusic()}
   option("إيقاف الموسيقى","إنهاء مشاركة الموسيقى في الغرفة","square",Color.rgb(239,132,132)){stopRoomMusic()}
  }
  val close=TextView(this).apply{
   text="إغلاق";textSize=13f;gravity=Gravity.CENTER;setTextColor(Color.WHITE)
   background=GradientDrawable().apply{cornerRadius=dp(14).toFloat();setColor(Color.argb(45,255,255,255))}
   setPadding(0,dp(10),0,dp(10));setOnClickListener{dialog.dismiss()}
  }
  root.addView(close,LinearLayout.LayoutParams(-1,dp(42)).apply{topMargin=dp(4)})
  presentSheet(dialog,root)
 }

  private fun showMusicVolume(mixer:RoomMusicMixer){
  val seek=SeekBar(this).apply{
   max=100
   progress=(mixer.volume*100f).toInt().coerceIn(0,100)
   setPadding(dp(22),dp(12),dp(22),dp(12))
  }
  AlertDialog.Builder(this,android.R.style.Theme_DeviceDefault_Dialog_Alert)
   .setTitle("مستوى صوت الموسيقى")
   .setView(seek)
   .setPositiveButton("حفظ"){_,_->mixer.volume=seek.progress/100f}
   .setNegativeButton("إلغاء",null)
   .show()
 }

 private data class RoomAudioItem(val title:String,val artist:String,val duration:String,val uri:Uri)
 private fun chooseRoomMusic(){
  if(!isOwner||!connected)return
  val permission=if(Build.VERSION.SDK_INT>=33)"android.permission.READ_MEDIA_AUDIO" else Manifest.permission.READ_EXTERNAL_STORAGE
  if(Build.VERSION.SDK_INT>=23&&checkSelfPermission(permission)!=PackageManager.PERMISSION_GRANTED){requestPermissions(arrayOf(permission),4203);return}
  showRoomAudioLibrary()
 }
 private fun showRoomAudioLibrary(){
  val dialog=android.app.Dialog(this)
  val root=LinearLayout(this).apply{orientation=1;layoutDirection=View.LAYOUT_DIRECTION_RTL;setPadding(dp(18),dp(12),dp(18),dp(16));background=GradientDrawable().apply{setColor(Color.WHITE);cornerRadius=dp(24).toFloat();setStroke(dp(1),Color.rgb(225,227,233))}}
  root.addView(label("موسيقى الغرفة",19f,Color.rgb(28,30,38),true),LinearLayout.LayoutParams(-1,dp(34)))
  root.addView(label("كل الملفات الصوتية الموجودة على جهازك",11f,Color.rgb(110,114,124)),LinearLayout.LayoutParams(-1,dp(25)))
  val search=EditText(this).apply{hint="ابحث عن أغنية أو فنان";setHintTextColor(Color.rgb(145,148,157));setTextColor(Color.rgb(28,30,38));textSize=13f;setSingleLine(true);setPadding(dp(13),0,dp(13),0);background=GradientDrawable().apply{setColor(Color.rgb(246,247,249));cornerRadius=dp(13).toFloat();setStroke(dp(1),Color.rgb(225,227,233))}}
  root.addView(search,LinearLayout.LayoutParams(-1,dp(46)).apply{topMargin=dp(12);bottomMargin=dp(8)})
  val status=label("جارٍ تحميل الملفات الصوتية…",13f,Color.rgb(105,109,118));root.addView(status,LinearLayout.LayoutParams(-1,dp(42)))
  val list=ListView(this).apply{divider=android.graphics.drawable.ColorDrawable(Color.rgb(235,236,240));dividerHeight=dp(1);isFastScrollEnabled=true;cacheColorHint=Color.WHITE;setBackgroundColor(Color.WHITE)}
  root.addView(list,LinearLayout.LayoutParams(-1,0,1f))
  val close=TextView(this).apply{text="إغلاق";textSize=13f;gravity=Gravity.CENTER;setTextColor(Color.rgb(45,48,57));background=GradientDrawable().apply{setColor(Color.rgb(242,243,246));cornerRadius=dp(13).toFloat()};setOnClickListener{dialog.dismiss()}}
  root.addView(close,LinearLayout.LayoutParams(-1,dp(43)).apply{topMargin=dp(9)})
  dialog.setContentView(root);dialog.show();dialog.window?.setBackgroundDrawableResource(android.R.color.transparent);dialog.window?.setLayout(resources.displayMetrics.widthPixels-dp(28),(resources.displayMetrics.heightPixels*.78f).toInt())
  scope.launch(Dispatchers.IO){
   val songs=loadRoomAudioItems()
   withContext(Dispatchers.Main){
    if(isFinishing||isDestroyed||!dialog.isShowing)return@withContext
    if(songs.isEmpty()){status.text="ما لقينا ملفات صوتية على الجهاز";return@withContext}
    val filtered=songs.toMutableList();status.text="تم العثور على \${songs.size} ملف صوتي"
    val adapter=object:android.widget.BaseAdapter(){
     override fun getCount()=filtered.size
     override fun getItem(position:Int)=filtered[position]
     override fun getItemId(position:Int)=position.toLong()
     override fun getView(position:Int,convertView:View?,parent:android.view.ViewGroup):View{
      val item=getItem(position);val row=LinearLayout(this@RoomActivity).apply{orientation=0;gravity=Gravity.CENTER_VERTICAL;layoutDirection=View.LAYOUT_DIRECTION_RTL;setPadding(dp(10),dp(7),dp(10),dp(7))}
      row.addView(label("♫",22f,Color.rgb(191,145,42),true),LinearLayout.LayoutParams(dp(42),dp(42)))
      val texts=LinearLayout(this@RoomActivity).apply{orientation=1;gravity=Gravity.CENTER_VERTICAL}
      texts.addView(label(item.title,13f,Color.rgb(28,30,38),true).apply{gravity=Gravity.RIGHT;maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END},LinearLayout.LayoutParams(-1,dp(23)))
      texts.addView(label(item.artist+" • "+item.duration,10.5f,Color.rgb(112,116,126)).apply{gravity=Gravity.RIGHT;maxLines=1},LinearLayout.LayoutParams(-1,dp(20)))
      row.addView(texts,LinearLayout.LayoutParams(0,-2,1f));return row
     }
    }
    list.adapter=adapter
    list.setOnItemClickListener{_,_,position,_->val song=filtered[position];dialog.dismiss();startRoomMusic(song.uri)}
    search.addTextChangedListener(object:android.text.TextWatcher{
     override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){}
     override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){val q=s?.toString()?.trim().orEmpty();filtered.clear();filtered.addAll(if(q.isBlank())songs else songs.filter{it.title.contains(q,true)||it.artist.contains(q,true)});adapter.notifyDataSetChanged();status.text=if(filtered.isEmpty())"لا توجد نتائج مطابقة" else "\${filtered.size} أغنية"}     override fun afterTextChanged(s:android.text.Editable?){}
    })
   }
  }
 }
 private fun loadRoomAudioItems():List<RoomAudioItem>{
  val result=ArrayList<RoomAudioItem>();val uri=MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
  val cols=arrayOf(MediaStore.Audio.Media._ID,MediaStore.Audio.Media.TITLE,MediaStore.Audio.Media.ARTIST,MediaStore.Audio.Media.DURATION)
  try{contentResolver.query(uri,cols,null,null,MediaStore.Audio.Media.TITLE+" COLLATE NOCASE ASC")?.use{cur->
   val id=cur.getColumnIndexOrThrow(MediaStore.Audio.Media._ID);val title=cur.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE);val artist=cur.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST);val duration=cur.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
   while(cur.moveToNext()){val songId=cur.getLong(id);val name=cur.getString(title).orEmpty().ifBlank{"مقطع صوتي"};val by=cur.getString(artist).orEmpty().let{if(it.isBlank()||it=="<unknown>")"فنان غير معروف" else it};val ms=cur.getLong(duration).coerceAtLeast(0L);val time=String.format(Locale.getDefault(),"%d:%02d",ms/60000,(ms/1000)%60);result.add(RoomAudioItem(name,by,time,Uri.withAppendedPath(uri,songId.toString())))}
  }}catch(e:Exception){android.util.Log.e("BAK_ROOM_MUSIC","Audio query failed",e)}
  return result
 }

 private fun showRoomMusicIndicator(songTitle:String){
  val slot=musicSlot?:return
  hideRoomMusicIndicator()
  val displayTitle=songTitle.ifBlank{"موسيقى الغرفة"}
  val chip=LinearLayout(this).apply{
   orientation=LinearLayout.HORIZONTAL
   gravity=Gravity.CENTER_VERTICAL
   layoutDirection=View.LAYOUT_DIRECTION_LTR
   setPadding(dp(5),dp(3),dp(8),dp(3))
   background=GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,intArrayOf(Color.rgb(25,48,39),Color.rgb(75,25,39))).apply{
    cornerRadius=dp(20).toFloat()
    setStroke(dp(1),Color.rgb(119,76,70))
   }
   elevation=dp(5).toFloat()
  }
  val disc=FrameLayout(this).apply{
   background=GradientDrawable().apply{
    shape=GradientDrawable.OVAL
    setColor(Color.rgb(31,68,51))
    setStroke(dp(1),Color.rgb(139,76,81))
   }
  }
  val grooves=TextView(this).apply{
   text="♫";textSize=15f;gravity=Gravity.CENTER
   setTextColor(Color.rgb(205,226,190))
  }
  disc.addView(grooves,FrameLayout.LayoutParams(-1,-1))
  val name=TextView(this).apply{
   text=displayTitle;textSize=10f;setTextColor(Color.WHITE);typeface=android.graphics.Typeface.DEFAULT_BOLD
   maxWidth=dp(74);maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.MARQUEE
   marqueeRepeatLimit=-1;isSingleLine=true;isSelected=true
  }
  // LTR ordering keeps the song title on the left and the rotating disc on the right.
  chip.addView(name,LinearLayout.LayoutParams(dp(74),dp(22)).apply{marginEnd=dp(6)})
  chip.addView(disc,LinearLayout.LayoutParams(dp(26),dp(26)))
  slot.addView(chip,FrameLayout.LayoutParams(-2,dp(30),Gravity.CENTER))
  roomMusicIndicator=chip
  roomMusicDiscAnimator=android.animation.ObjectAnimator.ofFloat(disc,View.ROTATION,0f,360f).apply{
   duration=3200L;repeatCount=android.animation.ValueAnimator.INFINITE;interpolator=android.view.animation.LinearInterpolator();start()
  }
 }
 private fun readRoomMusicTitle(uri:Uri):String{
  return try{contentResolver.query(uri,arrayOf(MediaStore.Audio.Media.TITLE),null,null,null)?.use{cur->if(cur.moveToFirst())cur.getString(0).orEmpty() else ""}.orEmpty().ifBlank{"موسيقى الغرفة"}}catch(_:Exception){"موسيقى الغرفة"}
 }
 /** Tells every other member to refresh right now (chat / seats / members). Best effort: polling is the fallback. */
 private fun broadcastRoomSync(kind:String){
  if(!::room.isInitialized||!connected||leaving)return
  scope.launch{
   try{
    val payload=JSONObject().put("k",kind).toString()
    room.localParticipant.publishData(payload.toByteArray(Charsets.UTF_8),DataPublishReliability.RELIABLE,"bak.room.sync").getOrThrow()
   }catch(_:Exception){}
  }
 }
 private fun broadcastRoomMusic(action:String,title:String=""){
  if(!::room.isInitialized||!connected||!isOwner)return
  scope.launch{
   try{
    val payload=JSONObject().put("action",action).put("title",title).toString()
    room.localParticipant.publishData(payload.toByteArray(Charsets.UTF_8),DataPublishReliability.RELIABLE,"bak.room.music").getOrThrow()
   }catch(e:Exception){android.util.Log.w("BAK_ROOM_MUSIC","Could not sync room music state",e)}
  }
 }
 private fun startRoomMusicHeartbeat(){
  roomMusicSyncJob?.cancel()
  roomMusicSyncJob=scope.launch{
   while(isActive&&musicMixer!=null){delay(8000);val title=remoteRoomMusicTitle?:continue;broadcastRoomMusic("play",title)}
  }
 }
 private fun hideRoomMusicIndicator(){
  roomMusicDiscAnimator?.cancel();roomMusicDiscAnimator=null
  roomMusicIndicator?.let{(it.parent as? android.view.ViewGroup)?.removeView(it)}
  roomMusicIndicator=null
 }
 private fun startRoomMusic(uri:Uri){
  if(!isOwner || !connected)return
  scope.launch{
   try{
    stopRoomMusic(restoreMic=false)
    // Keep the published audio track alive even when the owner has muted their microphone.
    room.localParticipant.setMicrophoneEnabled(true)
    val track=room.localParticipant.getTrackPublication(Track.Source.MICROPHONE)?.track as? LocalAudioTrack
    if(track==null){
     Toast.makeText(this@RoomActivity,"مسار الصوت غير جاهز، أعد المحاولة",Toast.LENGTH_LONG).show()
     if(!microphoneEnabled)room.localParticipant.setMicrophoneEnabled(false)
     return@launch
    }
    val mixer=RoomMusicMixer(
     this@RoomActivity,uri,
     onError={message->runOnUiThread{
      stopRoomMusic()
      Toast.makeText(this@RoomActivity,message,Toast.LENGTH_LONG).show()
     }},
     onEnded={runOnUiThread{
      stopRoomMusic()
      Toast.makeText(this@RoomActivity,"انتهت الأغنية",Toast.LENGTH_SHORT).show()
     }}
    )
    mixer.microphoneEnabled=microphoneEnabled
    musicMixer=mixer
    val songTitle=readRoomMusicTitle(uri)
    remoteRoomMusicTitle=songTitle
    showRoomMusicIndicator(songTitle)
    broadcastRoomMusic("play",songTitle)
    startRoomMusicHeartbeat()
    track.setAudioBufferCallback(mixer)
    mixer.start()
    Toast.makeText(this@RoomActivity,"بدأ إرسال الموسيقى إلى الغرفة",Toast.LENGTH_SHORT).show()
   }catch(_:Exception){
    stopRoomMusic()
    Toast.makeText(this@RoomActivity,"تعذر تشغيل الموسيقى",Toast.LENGTH_LONG).show()
   }
  }
 }

 private fun stopRoomMusic(restoreMic:Boolean=true){
  val mixer=musicMixer
  musicMixer=null
  roomMusicSyncJob?.cancel();roomMusicSyncJob=null
  if(mixer!=null){broadcastRoomMusic("stop");remoteRoomMusicTitle=null}
  hideRoomMusicIndicator()
  try{
   val track=if(::room.isInitialized) room.localParticipant.getTrackPublication(Track.Source.MICROPHONE)?.track as? LocalAudioTrack else null
   track?.setAudioBufferCallback(null)
  }catch(_:Exception){}
  mixer?.stop()
  if(restoreMic && connected && !microphoneEnabled){
   scope.launch{try{room.localParticipant.setMicrophoneEnabled(false)}catch(_:Exception){}}
  }
 }

 @Deprecated("Deprecated in Android")
 override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?){
  super.onActivityResult(requestCode,resultCode,data)
  if(requestCode==screenShareRequestCode){
   if(resultCode!=Activity.RESULT_OK || data==null){
    releaseScreenShareLease()
    Toast.makeText(this,"تم إلغاء مشاركة الشاشة",Toast.LENGTH_SHORT).show()
    return
   }
   scope.launch{
    try{
     val started=room.localParticipant.setScreenShareEnabled(true,ScreenCaptureParams(data))
     if(!started)throw Exception("تعذر نشر الشاشة إلى الغرفة")
     screenShareActive=true
     startScreenShareHeartbeat()
     drawSeats()
     Toast.makeText(this@RoomActivity,"بدأت مشاركة الشاشة",Toast.LENGTH_SHORT).show()
    }catch(e:Exception){
     releaseScreenShareLease()
     Toast.makeText(this@RoomActivity,e.message?: "فشل تشغيل مشاركة الشاشة",Toast.LENGTH_LONG).show()
    }
   }
   return
  }
  if(resultCode!=Activity.RESULT_OK)return
  if(requestCode==4302){
   loadSeats();broadcastRoomSync("seats")
   return
  }
  val uri=data?.data?:return
  try{
   contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)
  }catch(_:Exception){}
  if(requestCode==4201){
   startRoomMusic(uri)
  }else if(requestCode==4202){
   uploadRoomBackground(uri)
  }
 }
 @Deprecated("Deprecated in Android") override fun onRequestPermissionsResult(requestCode:Int,permissions:Array<out String>,grantResults:IntArray){super.onRequestPermissionsResult(requestCode,permissions,grantResults);if(requestCode==4102){if(grantResults.firstOrNull()==PackageManager.PERMISSION_GRANTED)connect() else status.text="يجب السماح باستخدام المايك"}else if(requestCode==4103){if(grantResults.firstOrNull()==PackageManager.PERMISSION_GRANTED)toggleCamera() else Toast.makeText(this,"يجب السماح باستخدام الكاميرا",Toast.LENGTH_SHORT).show()}else if(requestCode==4203){if(grantResults.firstOrNull()==PackageManager.PERMISSION_GRANTED)showRoomAudioLibrary() else Toast.makeText(this,"اسمح بالوصول إلى الملفات الصوتية لعرض مكتبة الموسيقى",Toast.LENGTH_LONG).show()}}
 private fun shareRoom(){
  if(roomId.isBlank())return
  val roomName=intent.getStringExtra("room_name").orEmpty().ifBlank{"غرفة صوتية"}
  val shareText="تعال انضم إلينا في $roomName على BAK LIVE\nمعرّف الغرفة: $roomId"
  val send=Intent(Intent.ACTION_SEND).apply{
   type="text/plain"
   putExtra(Intent.EXTRA_TEXT,shareText)
  }
  startActivity(Intent.createChooser(send,"مشاركة البث"))
 }
 private fun leaveRoom(){
  if(leaving)return
  if(isOwner){
   showChoiceSheet("إدارة الغرفة","يمكنك العودة إلى الصفحة الرئيسية من زر البيت مع استمرار الغرفة، أو إغلاقها نهائياً.",listOf(
    SheetOption("إغلاق الغرفة نهائياً",1){closeRoomNow()},
    SheetOption("إلغاء",2){}))
  }else{
   showChoiceSheet("مغادرة الغرفة","هل تريد الخروج من الغرفة؟",listOf(
    SheetOption("مغادرة",1){leaveRoomNow(false)},
    SheetOption("إلغاء",2){}))
  }
 }
 private fun leaveRoomNow(closeRoom:Boolean){
  if(leaving)return
  leaving=true
  scope.launch{
   try{
    stopRoomMusic(restoreMic=false)
    stopScreenShareForExit()
    if(connected)room.disconnect()
    withContext(Dispatchers.IO){
     AuthApi.post("/api/voice-rooms/$roomId/leave",JSONObject().put("keep_open",!closeRoom),authToken)
    }
    stopService(Intent(this@RoomActivity,VoiceForegroundService::class.java))
   }catch(_:Exception){
    stopService(Intent(this@RoomActivity,VoiceForegroundService::class.java))
   }
   finally{
    val prefs=getSharedPreferences("MariamLive",MODE_PRIVATE)
    if(prefs.getString("active_room_id",null)==roomId)prefs.edit().remove("active_room_id").apply()
    finish()
   }
  }
 }
 private fun closeRoomNow(){
  if(leaving)return
  showChoiceSheet("إغلاق الغرفة نهائياً؟","سيتم إنهاء البث وإخراج جميع الموجودين. لا يمكن إعادة فتح هذه الجلسة.",listOf(
   SheetOption("تأكيد الإغلاق",1){
    leaving=true
    scope.launch{
     try{
      stopRoomMusic(restoreMic=false)
      stopScreenShareForExit()
      if(connected)room.disconnect()
      val result=withContext(Dispatchers.IO){
       AuthApi.delete("/api/voice-rooms/$roomId",authToken)
      }
      if(result.status !in 200..299){
       leaving=false
       Toast.makeText(this@RoomActivity,result.body.optString("error","خادم الغرف لا يدعم الإغلاق النهائي بعد"),Toast.LENGTH_LONG).show()
       if(!isFinishing)connect()
       return@launch
      }
     }catch(_:Exception){
      leaving=false
      Toast.makeText(this@RoomActivity,"تعذر إغلاق الغرفة من الخادم",Toast.LENGTH_LONG).show()
      if(!isFinishing)connect()
      return@launch
     }
     stopService(Intent(this@RoomActivity,VoiceForegroundService::class.java))
     val prefs=getSharedPreferences("MariamLive",MODE_PRIVATE)
     if(prefs.getString("active_room_id",null)==roomId)prefs.edit().remove("active_room_id").apply()
     finish()
    }
   },
   SheetOption("رجوع",2){}))
 }

 override fun onBackPressed(){leaveRoom()}

 private fun startTrendHeartbeat(){
  trendHeartbeatJob?.cancel()
  trendHeartbeatJob=scope.launch{
   while(isActive && connected && !leaving){
    try{
     val response=withContext(Dispatchers.IO){
      AuthApi.post("/api/voice-rooms/$roomId/trend/heartbeat",JSONObject(),authToken)
     }
     if(response.status in 200..299 && response.body.optBoolean("credited"))loadTrendScore()
    }catch(_:CancellationException){break}catch(_:Exception){}
    // Check frequently; the server still awards only after 55 seconds of verified seating.
    delay(15000)
   }
  }
 }
 private fun animateTrendPoints(target:Long){
  val start=trendPoints
  if(start==target){
   trendButton?.text=String.format(java.util.Locale.US,"%,d",target)
   return
  }
  trendAnimator?.cancel()
  val distance=if(target>=start)target-start else start-target
  // The score is refreshed every second; finish each transition before the next sample.
  val animationDuration=900L
  trendAnimator=android.animation.ValueAnimator.ofFloat(0f,1f).apply{
   duration=animationDuration
   interpolator=android.view.animation.LinearInterpolator()
   addUpdateListener{anim->
    val fraction=anim.animatedValue as Float
    val value=(start.toDouble()+(target.toDouble()-start.toDouble())*fraction).toLong()
    trendButton?.text=String.format(java.util.Locale.US,"%,d",value)
   }
   addListener(object:android.animation.AnimatorListenerAdapter(){
    override fun onAnimationEnd(animation:android.animation.Animator){
     trendPoints=target
     trendButton?.text=String.format(java.util.Locale.US,"%,d",target)
    }
   })
   start()
  }
 }
 private fun applyAuthoritativeTrendScore(latestValue:Long){
  val latest=latestValue.coerceAtLeast(0L)
  if(!trendScoreLoaded){
   // First room load: show the server's real score immediately, never count up from zero.
   trendAnimator?.cancel()
   trendPoints=latest
   trendButton?.text=String.format(java.util.Locale.US,"%,d",latest)
   trendScoreLoaded=true
  }else{
   animateTrendPoints(latest)
  }
 }
 private fun startTrendRefresh(){
   trendRefreshJob?.cancel()
   trendRefreshJob=scope.launch{
    while(isActive && connected && !leaving){
     refreshTrendScoreOnce()
     delay(roomPollDelay())
    }
   }
  }
  private suspend fun refreshTrendScoreOnce(){
   if(trendRequestInFlight || !connected || leaving)return
   trendRequestInFlight=true
   try{
    val response=withContext(Dispatchers.IO){
     AuthApi.get("/api/voice-rooms/trending",authToken)
    }
    if(response.status in 200..299){
     val rooms=response.body.optJSONArray("rooms")?:JSONArray()
     for(i in 0 until rooms.length()){
      val item=rooms.optJSONObject(i)?:continue
      if(item.optString("id")==roomId){
       applyAuthoritativeTrendScore(item.optLong("trend_points"))
       break
      }
     }
    }
   }catch(e:CancellationException){
    throw e
   }catch(_:Exception){
    // Keep the last confirmed score; retry on the next one-second cycle.
   }finally{
    trendRequestInFlight=false
   }
  }
  private fun loadTrendScore(){
   scope.launch{refreshTrendScoreOnce()}
  }
  private fun openTrendingRoom(targetRoomId:String){
  if(switchingRoom||leaving||targetRoomId.isBlank()||targetRoomId==roomId)return
  switchingRoom=true
  scope.launch{
   try{
    // Leave the current room completely before opening the selected trend room.
    stopRoomMusic(restoreMic=false)
    if(connected){
     room.disconnect()
     connected=false
    }
    val left=withContext(Dispatchers.IO){
     AuthApi.post("/api/voice-rooms/$roomId/leave",JSONObject().put("keep_open",true),authToken)
    }
    if(left.status !in 200..299)throw Exception(left.body.optString("error","تعذر مغادرة البث الحالي"))
    val prefs=getSharedPreferences("MariamLive",MODE_PRIVATE)
    if(prefs.getString("active_room_id",null)==roomId)prefs.edit().remove("active_room_id").apply()
    val next=Intent(this@RoomActivity,RoomActivity::class.java)
     .putExtra("room_id",targetRoomId)
    startActivity(next)
    finish()
   }catch(e:Exception){
    switchingRoom=false
    Toast.makeText(this@RoomActivity,e.message?:"تعذر الانتقال إلى البث المحدد",Toast.LENGTH_LONG).show()
    if(!isFinishing&&!isDestroyed&&!connected){
     try{connect()}catch(_:Exception){}
    }
   }
  }
 }

 private fun showTrendingRooms(){
  // Native views: RoomActivity extends android.app.Activity, so ComposeView is not available.
  scope.launch{
   try{
    val response=withContext(Dispatchers.IO){AuthApi.get("/api/voice-rooms/trending",authToken)}
    if(response.status !in 200..299){
     Toast.makeText(this@RoomActivity,"تعذر تحميل قائمة المستخدمين المشهورين",Toast.LENGTH_SHORT).show()
     return@launch
    }
    val rooms=response.body.optJSONArray("rooms")?:JSONArray()
    val items=ArrayList<JSONObject>()
    for(i in 0 until rooms.length()){
     val item=rooms.optJSONObject(i)?:continue
     if(item.optString("id").isNotBlank())items.add(item)
    }
    if(items.isEmpty()){
     Toast.makeText(this@RoomActivity,"لا توجد بثوث نشطة حالياً",Toast.LENGTH_SHORT).show()
     return@launch
    }
    val dialog=android.app.Dialog(this@RoomActivity)
    val density=resources.displayMetrics.density
    fun px(value:Int)=(value*density).toInt()
    val ink=Color.rgb(30,32,38)
    val soft=Color.rgb(140,144,152)
    fun text(value:String,size:Float,color:Int,bold:Boolean=false)=TextView(this@RoomActivity).apply{
     text=value;textSize=size;setTextColor(color);gravity=Gravity.CENTER
     typeface=android.graphics.Typeface.create("sans-serif",if(bold)android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
    }
    fun ownerTitle(item:JSONObject):String=item.optString("owner_name").ifBlank{item.optString("name","مستخدم")}
    fun avatarUrl(item:JSONObject):String{
     val nested=item.optJSONObject("owner")?:item.optJSONObject("user")?:item.optJSONObject("profile")
     return item.optString("avatar_url").takeIf{it.isNotBlank()&&it!="null"}
      ?:item.optString("owner_avatar_url").takeIf{it.isNotBlank()&&it!="null"}
      ?:nested?.optString("avatar_url")?.takeIf{it.isNotBlank()&&it!="null"}
      ?: ""
    }
    fun compact(value:Long):String=if(value>=1000L)String.format(java.util.Locale.US,"%.1fk",value/1000.0) else value.toString()
    fun makeAvatar(item:JSONObject?,ring:Int,ringWidth:Int):FrameLayout{
     val frame=FrameLayout(this@RoomActivity).apply{
      background=GradientDrawable().apply{
       shape=GradientDrawable.OVAL
       setColor(Color.rgb(236,238,242))
       if(ringWidth>0)setStroke(px(ringWidth),ring)
      }
      setPadding(px(ringWidth+1),px(ringWidth+1),px(ringWidth+1),px(ringWidth+1))
     }
     val photo=ImageView(this@RoomActivity).apply{
      scaleType=ImageView.ScaleType.CENTER_CROP
      background=GradientDrawable().apply{shape=GradientDrawable.OVAL;setColor(Color.TRANSPARENT)}
      clipToOutline=true
      setImageDrawable(VectorIcon("user",Color.rgb(170,174,184),dp(24)))
     }
     frame.addView(photo,FrameLayout.LayoutParams(-1,-1))
     val url=if(item!=null)avatarUrl(item) else ""
     if(url.isNotBlank()){photo.tag=url;loadAvatarInto(photo,url)}
     return frame
    }
    fun pointsRow(value:Long,size:Float):LinearLayout{
     val row=LinearLayout(this@RoomActivity).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER;layoutDirection=View.LAYOUT_DIRECTION_LTR}
     row.addView(text(compact(value),size,Color.rgb(54,57,66),false),LinearLayout.LayoutParams(-2,-2).apply{marginEnd=px(4)})
     row.addView(ImageView(this@RoomActivity).apply{
      setImageDrawable(VectorIcon("flame",Color.WHITE,px(28)))
      scaleType=ImageView.ScaleType.FIT_CENTER
     },LinearLayout.LayoutParams(px(15),px(18)))
     return row
    }
    fun openItem(item:JSONObject){
     val selectedId=item.optString("id")
     dialog.dismiss()
     if(selectedId.isNotBlank()&&selectedId!=roomId)openTrendingRoom(selectedId)
    }
    val root=LinearLayout(this@RoomActivity).apply{
     orientation=LinearLayout.VERTICAL
     layoutDirection=View.LAYOUT_DIRECTION_RTL
     background=GradientDrawable().apply{setColor(Color.WHITE);val r=px(24).toFloat();cornerRadii=floatArrayOf(r,r,r,r,0f,0f,0f,0f)}
    }
    // ---- header: close (left) + title with animated blue bars ----
    val header=FrameLayout(this@RoomActivity)
    val titleRow=LinearLayout(this@RoomActivity).apply{
     orientation=LinearLayout.HORIZONTAL
     gravity=Gravity.CENTER
     layoutDirection=View.LAYOUT_DIRECTION_LTR
    }
    titleRow.addView(text("قائمة المستخدمين المشهورين",16f,ink,true).apply{maxLines=1},LinearLayout.LayoutParams(-2,-2))
    titleRow.addView(EqualizerBarsView(this@RoomActivity),LinearLayout.LayoutParams(px(16),px(16)).apply{marginStart=px(6)})
    header.addView(titleRow,FrameLayout.LayoutParams(-2,-1,Gravity.CENTER))
    header.addView(ImageView(this@RoomActivity).apply{
     setImageDrawable(VectorIcon("close",Color.rgb(60,62,70),px(18)))
     scaleType=ImageView.ScaleType.CENTER
     isClickable=true
     contentDescription="إغلاق"
     setOnClickListener{dialog.dismiss()}
    },FrameLayout.LayoutParams(px(38),px(38),Gravity.LEFT or Gravity.CENTER_VERTICAL).apply{leftMargin=px(12)})
    root.addView(header,LinearLayout.LayoutParams(-1,px(54)).apply{topMargin=px(6)})
    root.addView(View(this@RoomActivity).apply{
     background=GradientDrawable().apply{cornerRadius=px(2).toFloat();setColor(ink)}
    },LinearLayout.LayoutParams(px(16),px(3)).apply{gravity=Gravity.CENTER_HORIZONTAL;bottomMargin=px(12)})
    // ---- scrollable ranking ----
    val scroll=ScrollView(this@RoomActivity).apply{isFillViewport=false;overScrollMode=View.OVER_SCROLL_NEVER}
    val content=LinearLayout(this@RoomActivity).apply{orientation=LinearLayout.VERTICAL;setPadding(px(14),px(4),px(14),px(8))}
    val podium=LinearLayout(this@RoomActivity).apply{
     orientation=LinearLayout.HORIZONTAL
     gravity=Gravity.BOTTOM
     layoutDirection=View.LAYOUT_DIRECTION_RTL
    }
    val podiumIndexes=listOf(1,0,2)
    val heights=listOf(196,226,196)
    val ringColors=listOf(Color.rgb(255,196,40),Color.rgb(150,178,232),Color.rgb(218,142,104))
    val topColors=listOf(Color.rgb(255,230,138),Color.rgb(214,227,255),Color.rgb(255,222,210))
    val bottomColors=listOf(Color.rgb(255,249,222),Color.rgb(244,247,255),Color.rgb(255,244,240))
    for((slot,index) in podiumIndexes.withIndex()){
     val item=items.getOrNull(index)
     val card=LinearLayout(this@RoomActivity).apply{
      orientation=LinearLayout.VERTICAL
      gravity=Gravity.CENTER_HORIZONTAL
      setPadding(px(4),px(14),px(4),px(10))
      background=GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,intArrayOf(topColors[index],bottomColors[index])).apply{cornerRadius=px(16).toFloat()}
     }
     if(item!=null){
      val badge=if(index==0)30 else 26
      card.addView(text((index+1).toString(),if(index==0)15f else 13f,Color.WHITE,true).apply{
       background=GradientDrawable().apply{shape=GradientDrawable.OVAL;setColor(ringColors[index])}
      },LinearLayout.LayoutParams(px(badge),px(badge)).apply{bottomMargin=px(8)})
      val size=if(index==0)78 else 64
      card.addView(makeAvatar(item,ringColors[index],3),LinearLayout.LayoutParams(px(size),px(size)).apply{gravity=Gravity.CENTER_HORIZONTAL})
      card.addView(text(ownerTitle(item),13f,ink,true).apply{maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END;setPadding(px(2),0,px(2),0)},LinearLayout.LayoutParams(-1,px(30)).apply{topMargin=px(6)})
      card.addView(pointsRow(item.optLong("trend_points"),12.5f),LinearLayout.LayoutParams(-1,px(22)))
      card.setOnClickListener{openItem(item)}
     }else{
      card.addView(text("—",20f,soft),LinearLayout.LayoutParams(-1,px(70)))
     }
     podium.addView(card,LinearLayout.LayoutParams(0,px(heights[slot]),if(index==0)1.1f else 1f).apply{
      if(slot>0)marginStart=px(8)
     })
    }
    content.addView(podium,LinearLayout.LayoutParams(-1,px(226)).apply{bottomMargin=px(6)})
    for(index in 3 until items.size){
     val item=items[index]
     val isCurrent=item.optString("id")==roomId
     val row=LinearLayout(this@RoomActivity).apply{
      orientation=LinearLayout.HORIZONTAL
      gravity=Gravity.CENTER_VERTICAL
      layoutDirection=View.LAYOUT_DIRECTION_RTL
      setPadding(px(4),px(6),px(4),px(6))
      isClickable=true
      background=GradientDrawable().apply{cornerRadius=px(14).toFloat();setColor(if(isCurrent)Color.rgb(255,246,222) else Color.WHITE)}
     }
     row.addView(text((index+1).toString(),15f,soft,false),LinearLayout.LayoutParams(px(40),px(52)))
     row.addView(makeAvatar(item,Color.TRANSPARENT,0),LinearLayout.LayoutParams(px(48),px(48)))
     row.addView(text(ownerTitle(item),14.5f,ink,false).apply{
      gravity=Gravity.CENTER_VERTICAL or Gravity.RIGHT;maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END
     },LinearLayout.LayoutParams(0,px(52),1f).apply{marginStart=px(10);marginEnd=px(10)})
     row.addView(pointsRow(item.optLong("trend_points"),13.5f),LinearLayout.LayoutParams(-2,px(52)))
     row.setOnClickListener{openItem(item)}
     content.addView(row,LinearLayout.LayoutParams(-1,px(62)).apply{bottomMargin=px(6)})
    }
    scroll.addView(content)
    root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
    // ---- fixed bottom bar: this room (rank + points) ----
    val myIndex=items.indexOfFirst{it.optString("id")==roomId}
    val myItem=items.getOrNull(myIndex)
    root.addView(View(this@RoomActivity).apply{setBackgroundColor(Color.rgb(236,238,242))},LinearLayout.LayoutParams(-1,px(1)))
    val bottom=LinearLayout(this@RoomActivity).apply{
     orientation=LinearLayout.HORIZONTAL
     gravity=Gravity.CENTER_VERTICAL
     layoutDirection=View.LAYOUT_DIRECTION_RTL
     setPadding(px(18),0,px(18),0)
     setBackgroundColor(Color.WHITE)
    }
    bottom.addView(text(if(myIndex>=0)(myIndex+1).toString() else "+999",14f,soft,true),LinearLayout.LayoutParams(px(52),-1))
    bottom.addView(makeAvatar(myItem,Color.TRANSPARENT,0),LinearLayout.LayoutParams(px(44),px(44)))
    bottom.addView(text(myItem?.let{ownerTitle(it)}?:ownerNameView.text.toString(),14.5f,ink,true).apply{
     gravity=Gravity.CENTER_VERTICAL or Gravity.RIGHT;maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END
    },LinearLayout.LayoutParams(0,-1,1f).apply{marginStart=px(10);marginEnd=px(10)})
    bottom.addView(pointsRow(if(myItem!=null)myItem.optLong("trend_points") else trendPoints,14f),LinearLayout.LayoutParams(-2,-1))
    root.addView(bottom,LinearLayout.LayoutParams(-1,px(66)))
    dialog.setContentView(root)
    dialog.setCanceledOnTouchOutside(true)
    dialog.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
    dialog.window?.setDimAmount(0.45f)
    dialog.show()
    dialog.window?.setLayout(-1,(resources.displayMetrics.heightPixels*0.80f).toInt())
    dialog.window?.setGravity(Gravity.BOTTOM)
   }catch(e:Exception){
    android.util.Log.e("BAK_TREND","Failed to open trend ranking",e)
    Toast.makeText(this@RoomActivity,"تعذر تحميل الترند، حاول مرة أخرى",Toast.LENGTH_SHORT).show()
   }
  }
 }

 override fun onDestroy(){comboTimer?.removeAllListeners();comboTimer?.cancel();comboBanners.clear();removeFloatingRoomOverlay();trendRefreshJob?.cancel();trendRefreshJob=null;trendHeartbeatJob?.cancel();trendHeartbeatJob=null;trendAnimator?.cancel();trendAnimator=null;
  stopRoomMusic(restoreMic=false)
  watchPlayer?.release();watchPlayer=null
  speakerEventsJob?.cancel()
  accountBanWatch?.cancel()
  accountBanWatch=null
  activeSpeakerLevels.clear()
  speakerWaveViews.clear()
  disposeCameraRenderers()
  disposeScreenRenderer()
  cameraTracks.clear()
  seatRefreshJob?.cancel()
  giftPoll?.cancel()
  giftPlayerInstance?.release();giftPlayerInstance=null
  // Navigation or Activity recreation must never be treated as an explicit room leave.
  // Keep the LiveKit session and server membership independent from this screen lifecycle.
  scope.cancel()
  super.onDestroy()
 }
}

/** موجة صوتية دائرية بنفسجية حول صورة المتحدث، تتفاعل مع مستوى الصوت القادم من LiveKit. */
private class CircularAudioWaveView(context:android.content.Context):View(context){
 private val density=resources.displayMetrics.density
 private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply{
  color=Color.rgb(64,224,255)
  style=Paint.Style.STROKE
  strokeCap=Paint.Cap.ROUND
  strokeWidth=2.1f*density
 }
 private var level=0f
 private var startedAt=android.os.SystemClock.uptimeMillis()
 fun setLevel(value:Float){
  val next=value.coerceIn(0f,1f)
  if(kotlin.math.abs(level-next)<0.025f)return
  level=next
  if(level>0.02f)postInvalidateOnAnimation() else invalidate()
 }
 override fun onDraw(canvas:Canvas){
  super.onDraw(canvas)
  val strength=level
  if(strength<=0.02f)return
  val cx=width/2f
  val cy=height/2f
  val base=minOf(width,height)*0.405f
  val phase=(android.os.SystemClock.uptimeMillis()-startedAt)/175.0
  paint.alpha=(150+strength*105).toInt().coerceIn(0,255)
  paint.strokeWidth=2.0f*density
  for(i in 0 until 48){
   val angle=(Math.PI*2.0*i/48.0)-Math.PI/2.0
   val pulse=(kotlin.math.sin(phase+i*0.58)+1.0)/2.0
   val length=((2.0+strength*5.0+pulse*strength*3.0)*density).toFloat()
   val r1=base
   val r2=base+length
   val x1=cx+kotlin.math.cos(angle).toFloat()*r1
   val y1=cy+kotlin.math.sin(angle).toFloat()*r1
   val x2=cx+kotlin.math.cos(angle).toFloat()*r2
   val y2=cy+kotlin.math.sin(angle).toFloat()*r2
   canvas.drawLine(x1,y1,x2,y2,paint)
  }
  postInvalidateOnAnimation()
 }
}

/** أيقونات Vector مخصصة مرسومة على Canvas بدون رموز Emoji. */
private class VectorIcon(private val kind:String,private val tint:Int,private val size:Int):Drawable(){
 // All glyphs are drawn on a 32x32 grid and scaled to the drawable bounds.
 private val p=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=tint;style=Paint.Style.STROKE;strokeWidth=2.6f;strokeCap=Paint.Cap.ROUND;strokeJoin=Paint.Join.ROUND}
 private val f=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=tint;style=Paint.Style.FILL}
 private val s=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=Color.argb(105,Color.red(tint),Color.green(tint),Color.blue(tint));style=Paint.Style.FILL}
 override fun draw(c:Canvas){
  val b=bounds
  if(b.width()<=0||b.height()<=0)return
  val save=c.save()
  c.translate(b.left.toFloat(),b.top.toFloat())
  c.scale(b.width().toFloat()/32f,b.height().toFloat()/32f)
  val m=16f
  fun rr(l:Float,t:Float,r:Float,bt:Float,rad:Float)=Path().apply{addRoundRect(RectF(l,t,r,bt),rad,rad,Path.Direction.CW)}
  fun oval(cx:Float,cy:Float,r:Float)=Path().apply{addCircle(cx,cy,r,Path.Direction.CW)}
  val pw=Paint(p).apply{strokeWidth=3.4f}
  when(kind){
   "flame"->{
    val glow=Paint(Paint.ANTI_ALIAS_FLAG).apply{style=Paint.Style.FILL;color=Color.argb(55,255,120,40)}
    c.drawCircle(m,20f,13f,glow)
    val outer=Path().apply{
     moveTo(m,1.5f)
     cubicTo(m+3f,7f,m+10f,11f,m+10f,19.5f)
     cubicTo(m+10f,26.5f,m+5f,31f,m,31f)
     cubicTo(m-5f,31f,m-10f,26.5f,m-10f,19.5f)
     cubicTo(m-10f,15f,m-7f,12f,m-5f,9f)
     cubicTo(m-4f,12.5f,m-2.5f,14f,m-1f,14.5f)
     cubicTo(m-2f,10f,m-1f,5f,m,1.5f)
     close()
    }
    val fill=Paint(Paint.ANTI_ALIAS_FLAG).apply{
     style=Paint.Style.FILL
     shader=LinearGradient(0f,1.5f,0f,31f,intArrayOf(Color.rgb(255,196,60),Color.rgb(255,96,40),Color.rgb(214,32,70)),floatArrayOf(0f,0.5f,1f),Shader.TileMode.CLAMP)
    }
    c.drawPath(outer,fill)
    val mid=Path().apply{
     moveTo(m,12f)
     cubicTo(m+2f,15f,m+6.5f,18f,m+6.5f,23f)
     cubicTo(m+6.5f,27.5f,m+3.5f,30f,m,30f)
     cubicTo(m-3.5f,30f,m-6.5f,27.5f,m-6.5f,23f)
     cubicTo(m-6.5f,19f,m-3f,17f,m,12f)
     close()
    }
    fill.shader=LinearGradient(0f,12f,0f,30f,Color.rgb(255,226,110),Color.rgb(255,140,40),Shader.TileMode.CLAMP)
    c.drawPath(mid,fill)
    val core=Path().apply{
     moveTo(m,19f)
     cubicTo(m+1.8f,21.5f,m+3.6f,23f,m+3.6f,25.5f)
     cubicTo(m+3.6f,28f,m+2f,29.5f,m,29.5f)
     cubicTo(m-2f,29.5f,m-3.6f,28f,m-3.6f,25.5f)
     cubicTo(m-3.6f,23f,m-1.8f,21.5f,m,19f)
     close()
    }
    fill.shader=LinearGradient(0f,19f,0f,29.5f,Color.rgb(255,255,225),Color.rgb(255,226,120),Shader.TileMode.CLAMP)
    c.drawPath(core,fill)
   }
   "crown"->{
    val crown=Path().apply{moveTo(4f,25f);lineTo(3f,10f);lineTo(10f,16f);lineTo(m,5f);lineTo(22f,16f);lineTo(29f,10f);lineTo(28f,25f);close()}
    val cf=Paint(Paint.ANTI_ALIAS_FLAG).apply{style=Paint.Style.FILL;shader=LinearGradient(0f,5f,0f,26f,Color.rgb(255,236,150),Color.rgb(240,160,50),Shader.TileMode.CLAMP)}
    c.drawPath(crown,cf)
    cf.shader=null;cf.color=Color.rgb(255,248,210)
    c.drawCircle(m,9.5f,1.6f,cf);c.drawCircle(5f,12.5f,1.3f,cf);c.drawCircle(27f,12.5f,1.3f,cf)
   }
   "user"->{
    c.drawCircle(m,10.5f,5.5f,f)
    c.drawPath(Path().apply{moveTo(5f,28f);quadTo(5f,18.5f,m,18.5f);quadTo(27f,18.5f,27f,28f);close()},f)
   }
   "users"->{
    c.drawCircle(22.5f,10.5f,3.8f,s)
    c.drawPath(Path().apply{moveTo(16.5f,26.5f);quadTo(16.5f,18f,22.5f,18f);quadTo(29f,18f,29f,26.5f);close()},s)
    c.drawCircle(12.5f,10f,4.8f,f)
    c.drawPath(Path().apply{moveTo(3f,27f);quadTo(3f,17.5f,12.5f,17.5f);quadTo(22f,17.5f,22f,27f);close()},f)
   }   "mic"->{
    c.drawRoundRect(RectF(11f,2.5f,21f,18.5f),5f,5f,f)
    c.drawArc(RectF(6.5f,8f,25.5f,25f),0f,180f,false,p)
    c.drawLine(m,25f,m,29f,p);c.drawLine(11f,29.5f,21f,29.5f,p)
   }
   "mic_off"->{
    c.drawRoundRect(RectF(11f,2.5f,21f,18.5f),5f,5f,s)
    c.drawArc(RectF(6.5f,8f,25.5f,25f),0f,180f,false,p)
    c.drawLine(m,25f,m,29f,p);c.drawLine(11f,29.5f,21f,29.5f,p)
    c.drawLine(5f,4f,27f,28.5f,pw)
   }
   "camera"->{
    val body=rr(2.5f,9f,29.5f,27f,5.5f).apply{op(rr(10.5f,5f,21.5f,11f,2.5f),Path.Op.UNION);op(oval(m,18f,6.3f),Path.Op.DIFFERENCE)}
    c.drawPath(body,f);c.drawCircle(m,18f,3.4f,f)
   }
   "camera_off"->{
    val body=rr(2.5f,9f,29.5f,27f,5.5f).apply{op(rr(10.5f,5f,21.5f,11f,2.5f),Path.Op.UNION);op(oval(m,18f,6.3f),Path.Op.DIFFERENCE)}
    c.drawPath(body,s);c.drawCircle(m,18f,3.4f,s)
    c.drawLine(5f,4f,27f,29f,pw)
   }
   "grid"->{
    c.drawRoundRect(RectF(4.5f,4.5f,15f,15f),3.2f,3.2f,f)
    c.drawRoundRect(RectF(17f,4.5f,27.5f,15f),3.2f,3.2f,s)
    c.drawRoundRect(RectF(4.5f,17f,15f,27.5f),3.2f,3.2f,s)
    c.drawRoundRect(RectF(17f,17f,27.5f,27.5f),3.2f,3.2f,f)
   }
   "share"->{
    c.drawLine(7f,16f,25f,7f,p);c.drawLine(7f,16f,25f,25f,p)
    c.drawCircle(7f,16f,4f,f);c.drawCircle(25f,7f,4f,f);c.drawCircle(25f,25f,4f,f)
   }
   "leave"->{
    c.drawPath(Path().apply{moveTo(13f,5f);lineTo(7f,5f);quadTo(4.5f,5f,4.5f,7.5f);lineTo(4.5f,24.5f);quadTo(4.5f,27f,7f,27f);lineTo(13f,27f)},p)
    c.drawLine(12f,16f,23f,16f,p)
    c.drawPath(Path().apply{moveTo(21.5f,9.5f);lineTo(29.5f,16f);lineTo(21.5f,22.5f);close()},f)
   }
   "gift"->{
    val box=Path().apply{addPath(rr(5f,14.5f,27f,28.5f,3f));addPath(rr(3f,9.5f,29f,15.5f,2.5f))}
    box.op(Path().apply{addRect(14.4f,9f,17.6f,29f,Path.Direction.CW)},Path.Op.DIFFERENCE)
    c.drawPath(box,f)
    c.drawPath(Path().apply{moveTo(m,9.5f);quadTo(9f,0.5f,8.5f,5.5f);quadTo(8.5f,9.5f,m,9.5f)},p)
    c.drawPath(Path().apply{moveTo(m,9.5f);quadTo(23f,0.5f,23.5f,5.5f);quadTo(23.5f,9.5f,m,9.5f)},p)
   }
   "music"->{
    c.drawPath(Path().apply{moveTo(12f,6f);lineTo(27f,3f);lineTo(27f,10f);lineTo(12f,13f);close()},f)
    c.drawRoundRect(RectF(10.5f,6f,13.5f,23.5f),1.5f,1.5f,f)
    c.drawRoundRect(RectF(24.5f,3f,27.5f,20.5f),1.5f,1.5f,f)
    c.drawOval(RectF(4.5f,20.5f,13.5f,28f),f)
    c.drawOval(RectF(18.5f,17.5f,27.5f,25f),f)
   }
   "play"->{
    val tv=rr(2.5f,6.5f,29.5f,25.5f,6.5f)
    tv.op(Path().apply{moveTo(13f,11f);lineTo(22.5f,16f);lineTo(13f,21f);close()},Path.Op.DIFFERENCE)
    c.drawPath(tv,f)
    c.drawRoundRect(RectF(10f,27.5f,22f,29.5f),1f,1f,s)
   }
   "image"->{
    c.drawRoundRect(RectF(3.5f,5f,28.5f,27f),5.5f,5.5f,p)
    c.drawCircle(21.5f,12f,2.8f,f)
    c.drawPath(Path().apply{moveTo(6f,25f);lineTo(12f,16.5f);lineTo(17f,22f);lineTo(20.5f,18.5f);lineTo(26f,25f);close()},f)
   }
   "chat"->{
    val bub=rr(3f,4.5f,29f,23f,7f).apply{op(Path().apply{moveTo(9f,21f);lineTo(8f,29.5f);lineTo(17f,22.5f);close()},Path.Op.UNION)}
    for(x in listOf(10f,16f,22f))bub.op(oval(x,13.7f,1.8f),Path.Op.DIFFERENCE)
    c.drawPath(bub,f)
   }
   "pause"->{c.drawRoundRect(RectF(9f,6f,14f,26f),2f,2f,f);c.drawRoundRect(RectF(18f,6f,23f,26f),2f,2f,f)}
   "volume-2"->{
    c.drawPath(Path().apply{moveTo(4f,12f);lineTo(10f,12f);lineTo(17f,6f);lineTo(17f,26f);lineTo(10f,20f);lineTo(4f,20f);close()},f)
    c.drawArc(RectF(12f,10f,24f,22f),-50f,100f,false,p)
    c.drawArc(RectF(10f,5f,28f,27f),-50f,100f,false,p)
   }
   "square"->{c.drawRoundRect(RectF(8f,8f,24f,24f),3.5f,3.5f,f)}
   "plus"->{c.drawLine(m,6f,m,26f,pw);c.drawLine(6f,m,26f,m,pw)}
   "close"->{c.drawLine(8f,8f,24f,24f,pw);c.drawLine(24f,8f,8f,24f,pw)}
   "ban"->{c.drawCircle(m,m,11f,pw);c.drawLine(8.3f,8.3f,23.7f,23.7f,pw)}
   "hand"->{
    c.drawRoundRect(RectF(8f,14f,24f,29f),5f,5f,f)
    for((i,x) in listOf(8f,12.5f,17f,21.5f).withIndex())c.drawRoundRect(RectF(x,if(i==1||i==2)4f else 7f,x+3f,17f),1.5f,1.5f,f)
   }
   else->{c.drawArc(RectF(5f,5f,27f,27f),30f,290f,false,p);c.drawLine(21f,5f,28f,6f,p);c.drawLine(28f,6f,27f,13f,p)}
  }
  c.restoreToCount(save)
 }
 override fun setAlpha(a:Int){p.alpha=a;f.alpha=a;s.alpha=a*105/255}
 override fun setColorFilter(cf:ColorFilter?){p.colorFilter=cf;f.colorFilter=cf;s.colorFilter=cf}
 @Deprecated("Deprecated in Android")
 override fun getOpacity()=PixelFormat.TRANSLUCENT
 override fun getIntrinsicWidth()=size
 override fun getIntrinsicHeight()=size
}


/** Animated red chat bubble background; message text is drawn by live TextViews above it. */
private class ChatBubbleGifDrawable(
 private val context:android.content.Context,
 resourceId:Int
):Drawable(){
 private val movie:Movie?=try{
  context.resources.openRawResource(resourceId).use{Movie.decodeStream(it)}
 }catch(_:Exception){null}
 private val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
 private var startedAt=0L
 private val frame=Runnable{invalidateSelf()}
 override fun draw(canvas:Canvas){
  val gif=movie?:return
  val b=bounds
  if(b.width()<=0||b.height()<=0)return
  if(startedAt==0L)startedAt=android.os.SystemClock.uptimeMillis()
  val duration=gif.duration().takeIf{it>0}?:1000
  gif.setTime(((android.os.SystemClock.uptimeMillis()-startedAt)%duration).toInt())
  val sx=b.width().toFloat()/gif.width().coerceAtLeast(1)
  val sy=b.height().toFloat()/gif.height().coerceAtLeast(1)
  val scale=maxOf(sx,sy)
  val save=canvas.save()
  canvas.clipRect(b)
  canvas.translate(b.left+(b.width()-gif.width()*scale)/2f,b.top+(b.height()-gif.height()*scale)/2f)
  canvas.scale(scale,scale)
  gif.draw(canvas,0f,0f,paint)
  canvas.restoreToCount(save)
  scheduleSelf(frame,android.os.SystemClock.uptimeMillis()+33L)
 }
 override fun setAlpha(alpha:Int){paint.alpha=alpha}
 override fun setColorFilter(colorFilter:ColorFilter?){paint.colorFilter=colorFilter}
 @Deprecated("Deprecated in Android")
 override fun getOpacity()=PixelFormat.TRANSLUCENT
 override fun getIntrinsicWidth()=movie?.width()?:-1
 override fun getIntrinsicHeight()=movie?.height()?:-1
 override fun setVisible(visible:Boolean,restart:Boolean):Boolean{
  if(visible&&restart)startedAt=android.os.SystemClock.uptimeMillis()
  if(!visible)unscheduleSelf(frame)
  return super.setVisible(visible,restart)
 }
}

/** إطار GIF الملكي لمقعد صاحب المستوى 100. */
private class RoyalSeatGifView(context:android.content.Context):View(context){
 private val movie:Movie?=try{
  context.resources.openRawResource(R.drawable.royal100).use{Movie.decodeStream(it)}
 }catch(_:Exception){null}
 private var started=0L
 private var active=false
 fun start(){if(movie==null)return;active=true;started=android.os.SystemClock.uptimeMillis();postInvalidateOnAnimation()}
 override fun onDraw(canvas:Canvas){
  super.onDraw(canvas)
  val gif=movie?:return
  if(!active)return
  val duration=gif.duration().takeIf{it>0}?:1000
  gif.setTime(((android.os.SystemClock.uptimeMillis()-started)%duration).toInt())
  val scale=minOf(width.toFloat()/gif.width(),height.toFloat()/gif.height())
  val save=canvas.save()
  canvas.translate((width-gif.width()*scale)/2f,(height-gif.height()*scale)/2f)
  canvas.scale(scale,scale)
  gif.draw(canvas,0f,0f)
  canvas.restoreToCount(save)
  postInvalidateOnAnimation()
 }
}

/** Three animated blue bars (equalizer) shown next to the trending users title. */
private class EqualizerBarsView(context:android.content.Context):View(context){
 private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=Color.rgb(0,170,255);style=Paint.Style.FILL}
 private var phase=0f
 private val animator=android.animation.ValueAnimator.ofFloat(0f,1f).apply{
  duration=1000L
  repeatCount=android.animation.ValueAnimator.INFINITE
  interpolator=android.view.animation.LinearInterpolator()
  addUpdateListener{phase=it.animatedValue as Float;invalidate()}
 }
 override fun onAttachedToWindow(){super.onAttachedToWindow();if(!animator.isStarted)animator.start()}
 override fun onDetachedFromWindow(){animator.cancel();super.onDetachedFromWindow()}
 override fun onDraw(canvas:Canvas){
  super.onDraw(canvas)
  val w=width.toFloat();val h=height.toFloat()
  if(w<=0f||h<=0f)return
  val barW=w*0.22f
  val gap=(w-barW*3f)/2f
  for(i in 0 until 3){
   val wave=(Math.sin(phase*2.0*Math.PI+i*2.1)*0.5+0.5).toFloat()
   val barH=h*(0.35f+0.65f*wave)
   val left=i*(barW+gap)
   canvas.drawRoundRect(RectF(left,h-barH,left+barW,h),barW/2f,barW/2f,paint)
  }
 }
}

/** Countdown ring drawn around the gift-combo button (1f = full, 0f = empty). */
private class ComboRingView(context:android.content.Context):View(context){
 var progress:Float=1f
  set(value){field=value.coerceIn(0f,1f);invalidate()}
 private val track=Paint(Paint.ANTI_ALIAS_FLAG).apply{style=Paint.Style.STROKE;color=Color.argb(70,255,255,255)}
 private val arc=Paint(Paint.ANTI_ALIAS_FLAG).apply{style=Paint.Style.STROKE;strokeCap=Paint.Cap.ROUND;color=Color.WHITE}
 private val box=RectF()
 override fun onDraw(canvas:Canvas){
  val sw=width*0.07f
  track.strokeWidth=sw;arc.strokeWidth=sw
  box.set(sw/2,sw/2,width-sw/2,height-sw/2)
  canvas.drawOval(box,track)
  canvas.drawArc(box,-90f,360f*progress,false,arc)
 }
}

// ======================= Room layout dimensions (BIGO-style; approved 2026-12-02) =======================
private const val ROOM_SEAT_SCALE=1.0f
private const val ROOM_SEAT_TILE_HEIGHT_DP=100
private const val ROOM_SEAT_HORIZONTAL_MARGIN_DP=3
private const val ROOM_SEAT_VERTICAL_MARGIN_DP=2
private const val ROOM_SEAT_PHOTO_FRAME_DP=54
private const val ROOM_SEAT_AVATAR_STAGE_DP=66
private const val ROOM_SEAT_DECOR_FRAME_DP=65
private const val ROOM_SEAT_GRID_TOP_MARGIN_DP=8

// ======================= Chat bubble / badge theme helpers =======================
/** Set to true to bring back the old drawable/svip1_gold_chat_bubble image for SVIP 1. */
private const val LEGACY_SVIP1_ASSET=false
/** Visible-room polling: reduce chat, seats, members, gifts and trend requests to once every 3 seconds. */
private const val ROOM_POLL_MS=3000L
/** Poll period while the room is not on screen (background, no PiP / floating window). */
private const val ROOM_POLL_BG_MS=5000L
/** One name colour for every member in chat and join lines (not tied to the SVIP tier). */
private val CHAT_NAME_COLOR:Int=Color.WHITE
/** false = every bubble uses the tier-coloured frame (SVIP7 = red). true = purchased / server skins override it. */
private const val USE_SERVER_BUBBLE_SKINS=false

private class ChatBubbleTheme(
 val fillTop:Int,val fillBottom:Int,val strokeA:Int,val strokeB:Int,val glow:Int,val sparkle:Boolean,
 val nameA:Int,val nameB:Int,
 val badgeA:Int,val badgeB:Int,val badgeBorder:Int,val badgeText:Int
)

/** level 0 = normal member, 1..7 = SVIP tiers. Colour families: 1-3 gold/brown, 4-5 purple, 6-7 red. */
private fun chatBubbleTheme(level:Int):ChatBubbleTheme{
 val noGlow=Color.argb(0,0,0,0)
 val badgeText=Color.rgb(255,232,170)
 return when{
  level>=6->ChatBubbleTheme(Color.argb(215,78,12,26),Color.argb(215,38,6,14),Color.rgb(255,226,151),Color.rgb(206,64,40),noGlow,false,
   Color.rgb(255,190,160),Color.rgb(255,232,170), Color.rgb(122,16,42),Color.rgb(206,64,40),Color.rgb(255,226,151),badgeText)
  level>=4->ChatBubbleTheme(Color.argb(215,46,18,92),Color.argb(215,22,8,48),Color.rgb(255,215,120),Color.rgb(146,72,176),noGlow,false,
   Color.rgb(232,196,255),Color.rgb(255,226,150), Color.rgb(78,34,118),Color.rgb(146,72,176),Color.rgb(255,215,120),badgeText)
  level>=1->ChatBubbleTheme(Color.argb(215,58,40,18),Color.argb(215,30,20,9),Color.rgb(218,174,78),Color.rgb(112,76,35),noGlow,false,
   Color.rgb(255,226,150),Color.rgb(255,244,200), Color.rgb(73,52,27),Color.rgb(112,76,35),Color.rgb(218,174,78),badgeText)
  else->ChatBubbleTheme(Color.argb(150,30,24,70),Color.argb(150,16,12,40),Color.argb(110,255,255,255),Color.argb(60,255,255,255),noGlow,false,
   Color.rgb(176,226,255),Color.rgb(176,226,255), Color.rgb(60,60,60),Color.rgb(90,90,90),Color.rgb(200,200,200),Color.WHITE)
 }
}

/** Procedural chat bubble: translucent gradient body, glossy top, gradient border, soft glow and corner sparkles. */
private class ChatFrameDrawable(
 private val theme:ChatBubbleTheme,private val radius:Float,private val strokeW:Float
):Drawable(){
 private val fill=Paint(Paint.ANTI_ALIAS_FLAG)
 private val gloss=Paint(Paint.ANTI_ALIAS_FLAG)
 private val stroke=Paint(Paint.ANTI_ALIAS_FLAG).apply{style=Paint.Style.STROKE}
 private val glowPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply{style=Paint.Style.STROKE}
 private val spark=Paint(Paint.ANTI_ALIAS_FLAG).apply{style=Paint.Style.FILL}
 private val rect=RectF()
 private val star=Path()
 private var a=255
 override fun onBoundsChange(b:Rect){
  val inset=strokeW*2.2f
  rect.set(b.left+inset,b.top+inset,b.right-inset,b.bottom-inset)
  fill.shader=LinearGradient(0f,rect.top,0f,rect.bottom,theme.fillTop,theme.fillBottom,Shader.TileMode.CLAMP)
  gloss.shader=LinearGradient(0f,rect.top,0f,rect.top+rect.height()*0.55f,Color.argb(48,255,255,255),Color.argb(0,255,255,255),Shader.TileMode.CLAMP)
  stroke.strokeWidth=strokeW*1.4f
  stroke.shader=LinearGradient(rect.left,rect.top,rect.right,rect.bottom,
   intArrayOf(theme.strokeA,theme.strokeB,theme.strokeA),floatArrayOf(0f,0.5f,1f),Shader.TileMode.CLAMP)
  glowPaint.strokeWidth=strokeW*3.6f
  glowPaint.color=theme.glow
 }
 private fun drawStar(c:Canvas,cx:Float,cy:Float,r:Float){
  val k=r*0.22f
  star.reset()
  star.moveTo(cx,cy-r);star.lineTo(cx+k,cy-k);star.lineTo(cx+r,cy);star.lineTo(cx+k,cy+k)
  star.lineTo(cx,cy+r);star.lineTo(cx-k,cy+k);star.lineTo(cx-r,cy);star.lineTo(cx-k,cy-k);star.close()
  c.drawPath(star,spark)
 }
 override fun draw(c:Canvas){
  if(rect.isEmpty)return
  fill.alpha=a;gloss.alpha=a;stroke.alpha=a
  if(Color.alpha(theme.glow)>0){glowPaint.alpha=(Color.alpha(theme.glow)*a/255);c.drawRoundRect(rect,radius,radius,glowPaint)}
  c.drawRoundRect(rect,radius,radius,fill)
  c.drawRoundRect(rect,radius,radius,gloss)
  c.drawRoundRect(rect,radius,radius,stroke)
  if(theme.sparkle){
   spark.color=Color.argb(a,255,255,255)
   val r=radius*0.55f
   drawStar(c,rect.right-radius*0.9f,rect.top+strokeW*0.5f,r)
   spark.color=Color.argb(a*170/255,255,255,255)
   drawStar(c,rect.left+radius*0.8f,rect.bottom-strokeW*0.5f,r*0.7f)
  }
 }
 override fun setAlpha(alpha:Int){a=alpha;invalidateSelf()}
 override fun getAlpha():Int=a
 override fun setColorFilter(cf:ColorFilter?){fill.colorFilter=cf;stroke.colorFilter=cf;invalidateSelf()}
 @Suppress("OVERRIDE_DEPRECATION")
 override fun getOpacity():Int=PixelFormat.TRANSLUCENT
}

/** Small faceted gem used inside the level badge. */
private class GemView(context:android.content.Context,private val light:Int,private val dark:Int):View(context){
 private val p=Paint(Paint.ANTI_ALIAS_FLAG)
 private val facet=Paint(Paint.ANTI_ALIAS_FLAG).apply{style=Paint.Style.STROKE;color=Color.argb(150,255,255,255)}
 private val outline=Paint(Paint.ANTI_ALIAS_FLAG).apply{style=Paint.Style.STROKE;color=Color.argb(190,255,255,255)}
 private val path=Path()
 override fun onDraw(c:Canvas){
  val w=width.toFloat();val h=height.toFloat()
  if(w<=0f||h<=0f)return
  path.reset()
  path.moveTo(w*0.24f,h*0.08f);path.lineTo(w*0.76f,h*0.08f);path.lineTo(w*0.98f,h*0.38f)
  path.lineTo(w*0.5f,h*0.96f);path.lineTo(w*0.02f,h*0.38f);path.close()
  p.shader=LinearGradient(0f,0f,w,h,light,dark,Shader.TileMode.CLAMP)
  c.drawPath(path,p)
  val sw=(w*0.07f).coerceAtLeast(1f)
  facet.strokeWidth=sw;outline.strokeWidth=sw
  c.drawLine(w*0.02f,h*0.38f,w*0.98f,h*0.38f,facet)
  c.drawLine(w*0.24f,h*0.08f,w*0.38f,h*0.38f,facet)
  c.drawLine(w*0.76f,h*0.08f,w*0.62f,h*0.38f,facet)
  c.drawLine(w*0.38f,h*0.38f,w*0.5f,h*0.96f,facet)
  c.drawLine(w*0.62f,h*0.38f,w*0.5f,h*0.96f,facet)
  c.drawPath(path,outline)
 }
}

// ===================== Gift animation system (single-file) =====================

/** Pure-JVM rules that decide whether a gift animation may be downloaded and decoded. */
object GiftPolicy {
    const val MAX_BYTES_NORMAL: Long = 32L * 1024 * 1024
    const val MAX_BYTES_LOW_RAM: Long = 12L * 1024 * 1024
    const val MAX_CACHE_BYTES: Long = 200L * 1024 * 1024

    /** Decoding needs several times the file size in heap; refuse when free heap is below this multiple. */
    const val HEAP_FACTOR: Long = 6

    /** Hosts animations may be downloaded from. Add your own CDN host here. */
    val TRUSTED_HOSTS: Set<String> = setOf("nokiraq.duckdns.org", "raw.githubusercontent.com")

    fun maxBytes(lowRam: Boolean): Long = if (lowRam) MAX_BYTES_LOW_RAM else MAX_BYTES_NORMAL

    fun isTrustedHost(host: String?): Boolean {
        val h = host?.lowercase() ?: return false
        return TRUSTED_HOSTS.any { h == it || h.endsWith(".$it") }
    }

    fun isTrustedSvgaUrl(raw: String): Boolean {
        val url = raw.trim()
        if (url.isEmpty() || url.length > 2048) return false
        val uri = try { URI(url) } catch (_: Exception) { return false }
        if (!"https".equals(uri.scheme, ignoreCase = true)) return false
        if (uri.userInfo != null) return false
        if (uri.port != -1 && uri.port != 443) return false
        if (!isTrustedHost(uri.host)) return false
        return (uri.path ?: "").endsWith(".svga", ignoreCase = true)
    }

    /** SVGA 2.x is a zlib stream (0x78 ..), SVGA 1.x is a zip ("PK"). */
    fun hasSvgaMagic(b0: Int, b1: Int): Boolean =
        (b0 == 0x78 && (b1 == 0x01 || b1 == 0x5E || b1 == 0x9C || b1 == 0xDA)) ||
            (b0 == 0x50 && b1 == 0x4B)

    fun fitsInHeap(fileBytes: Long, freeHeapBytes: Long): Boolean =
        fileBytes > 0 && freeHeapBytes >= fileBytes * HEAP_FACTOR

    fun cacheKey(giftId: String, source: String): String =
        MessageDigest.getInstance("SHA-1")
            .digest("$giftId|$source".toByteArray())
            .joinToString("") { "%02x".format(it) }
}

/**
 * Bounded FIFO queue with duplicate-event protection.
 * When full, the OLDEST pending item is dropped so the newest gifts are always shown.
 * Thread-safe; contains no Android classes so it can be unit-tested on the JVM.
 */
class GiftEventQueue<T>(private val capacity: Int = 8, private val seenLimit: Int = 128) {
    enum class Offer { ACCEPTED, ACCEPTED_DROPPED_OLDEST, DUPLICATE }

    private val lock = Any()
    private val items = ArrayDeque<T>()
    private val seen = LinkedHashSet<Long>()

    init { require(capacity >= 1) { "capacity must be >= 1" } }

    /** [eventId] <= 0 means "no id": such items are never treated as duplicates. */
    fun offer(eventId: Long, item: T): Offer = synchronized(lock) {
        if (eventId > 0) {
            if (!seen.add(eventId)) return Offer.DUPLICATE
            while (seen.size > seenLimit) {
                val it = seen.iterator()
                it.next()
                it.remove()
            }
        }
        var dropped = false
        while (items.size >= capacity) {
            items.removeFirst()
            dropped = true
        }
        items.addLast(item)
        if (dropped) Offer.ACCEPTED_DROPPED_OLDEST else Offer.ACCEPTED
    }

    fun poll(): T? = synchronized(lock) { if (items.isEmpty()) null else items.removeFirst() }

    fun size(): Int = synchronized(lock) { items.size }

    fun clear() = synchronized(lock) { items.clear() }
}

/**
 * Plays SVGA gift animations safely:
 *  - ONE consumer: exactly one gift is decoded/played at a time (no parallel heavy decodes).
 *  - Bounded queue + duplicate-event filter (see [GiftEventQueue]).
 *  - Files live on disk (LRU cache); decoded entities are NEVER kept after playback,
 *    so a second gift always gets a fresh entity (the old code reused/cleared shared ones).
 *  - Size / host / type validation before anything is decoded.
 *  - Every failure (including OutOfMemoryError) is contained here: it can never reach
 *    LiveKit, the camera, seats or chat, and never crashes the Activity.
 */
class GiftAnimationPlayer(
    context: Context,
    private val localAssets: Map<String, String>,
    private val hostProvider: () -> FrameLayout?
) {
    data class Request(val eventId: Long, val giftId: String, val name: String, val url: String)

    private class PolicyException(message: String) : Exception(message)

    private val appContext = context.applicationContext
    private val ui = Handler(Looper.getMainLooper())
    private val job = SupervisorJob()
    private val scope = CoroutineScope(
        job + Dispatchers.Main.immediate +
            CoroutineExceptionHandler { _, t -> Log.w(TAG, "gift scope error", t) }
    )
    private val queue = GiftEventQueue<Request>(capacity = 8)
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private val files = ConcurrentHashMap<String, Deferred<File?>>()
    private val rejected: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val downloadGate = Semaphore(2)
    private val cacheDir = File(appContext.cacheDir, "gift_anim").apply { mkdirs() }
    private val lowRam: Boolean = (appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)
        ?.let { it.isLowRamDevice || it.memoryClass <= 96 } ?: false
    private val maxBytes: Long = GiftPolicy.maxBytes(lowRam)

    private val bundled: Map<String, String> by lazy { localAssets.filterValues { assetExists(it) } }
    private val shrinkGate = Semaphore(1)

    @Volatile private var released = false
    private var activeView: SVGAImageView? = null
    private var activeEntity: SVGAVideoEntity? = null

    init {
        scope.launch { consume() }
    }

    private fun assetExists(path: String): Boolean = try {
        appContext.assets.list(path.substringBeforeLast('/', ""))?.contains(path.substringAfterLast('/')) == true
    } catch (_: IOException) {
        false
    }

    private fun isMetered(): Boolean = runCatching {
        (appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).isActiveNetworkMetered
    }.getOrDefault(true)

    // ------------------------------------------------------------------ public API

    /** Called for every committed gift event. Cheap and non-blocking. */
    fun enqueue(req: Request) {
        if (released) return
        val key = keyOf(req) ?: return
        if (key in rejected) return
        if (queue.offer(req.eventId, req) == GiftEventQueue.Offer.DUPLICATE) return
        fileFor(req, key) // start fetching to disk while earlier gifts are still playing
        wake.trySend(Unit)
    }

    /** Warm the disk cache for a few catalog gifts (files only, nothing is decoded). */
    fun prefetchCatalog(gifts: List<Gift>, limit: Int = 2) {
        if (released || isMetered()) return // never burn mobile data in the background
        var n = 0
        for (g in gifts) {
            if (n >= limit) break
            if (bundled.containsKey(g.id)) continue
            val url = g.animationUrl.trim()
            if (!GiftPolicy.isTrustedSvgaUrl(url)) continue
            val req = Request(0L, g.id, g.name, url)
            val key = keyOf(req) ?: continue
            if (key in rejected) continue
            fileFor(req, key)
            n++
        }
    }

    /** Copies bundled gift files to the disk cache in the background so the first gift has zero I/O. */
    fun warmBundled() {
        if (released) return
        scope.launch(Dispatchers.IO) {
            for ((giftId, asset) in bundled) {
                if (released) return@launch
                val req = Request(0L, giftId, giftId, "")
                val key = keyOf(req) ?: continue
                if (key in rejected) continue
                try {
                    fileFor(req, key).await()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                }
            }
        }
    }

    /** Drop pending gifts when the system is short on memory. The one playing keeps going. */
    fun onLowMemory() {
        queue.clear()
    }

    /** Must be called from Activity.onDestroy. */
    fun release() {
        if (released) return
        released = true
        queue.clear()
        wake.close()
        val v = activeView
        val e = activeEntity
        job.cancel()
        files.clear()
        if (v != null && e != null) teardown(v, e)
    }

    // ------------------------------------------------------------------ consumer

    private suspend fun consume() {
        while (true) {
            val req = queue.poll()
            if (req == null) {
                wake.receive()
                continue
            }
            try {
                playOne(req)
            } catch (e: CancellationException) {
                throw e
            } catch (e: OutOfMemoryError) {
                Log.e(TAG, "OOM while playing gift ${req.giftId}; skipping", e)
                queue.clear()
                System.gc()
            } catch (t: Throwable) {
                Log.w(TAG, "gift ${req.giftId} failed; skipping", t)
            }
        }
    }

    private suspend fun playOne(req: Request) {
        val key = keyOf(req) ?: return
        if (key in rejected) return
        if (hostProvider() == null) return

        var file = withTimeoutOrNull(FILE_WAIT_MS) { fileFor(req, key).await() }
        if (file != null && !file.isFile) { // trimmed from the LRU cache meanwhile
            files.remove(key)
            file = withTimeoutOrNull(FILE_WAIT_MS) { fileFor(req, key).await() }
        }
        val ready: File = file ?: return
        runCatching { ready.setLastModified(System.currentTimeMillis()) }

        val rt = Runtime.getRuntime()
        val free = rt.maxMemory() - (rt.totalMemory() - rt.freeMemory())
        if (!GiftPolicy.fitsInHeap(ready.length(), free)) {
            Log.w(TAG, "not enough heap for ${req.giftId} (${ready.length()} bytes); skipping")
            System.gc()
            return
        }

        val decoded: SVGAVideoEntity? = try {
            withTimeoutOrNull(DECODE_TIMEOUT_MS) { decode(ready, key) }
        } catch (e: OutOfMemoryError) {
            rejected.add(key) // this device cannot hold it; do not retry on every gift
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ready.delete() // corrupt download: re-fetch next time
            files.remove(key)
            throw e
        }
        val entity: SVGAVideoEntity = decoded ?: return

        val host = hostProvider()
        if (host == null) {
            runCatching { entity.clear() }
            return
        }
        play(entity, req, host)
    }

    // ------------------------------------------------------------------ files

    private fun remoteOf(req: Request): String? =
        req.url.trim().takeIf { GiftPolicy.isTrustedSvgaUrl(it) }

    /** Bundled asset wins over the network: instant and works offline. */
    private fun keyOf(req: Request): String? {
        val asset = bundled[req.giftId]
        if (asset != null) return GiftPolicy.cacheKey(req.giftId, "asset:$asset")
        val remote = remoteOf(req) ?: return null
        return GiftPolicy.cacheKey(req.giftId, remote)
    }

    private fun fileFor(req: Request, key: String): Deferred<File?> {
        val d = scope.async(Dispatchers.IO, start = CoroutineStart.LAZY) {
            val f = try {
                resolveFile(req, key)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.w(TAG, "resolve ${req.giftId} failed", t)
                null
            }
            if (f == null) files.remove(key) // allow a retry on the next gift
            f
        }
        val prev = files.putIfAbsent(key, d)
        return if (prev != null) {
            d.cancel()
            prev
        } else {
            d.start()
            d
        }
    }

    private suspend fun resolveFile(req: Request, key: String): File? {
        val target = File(cacheDir, "$key.svga")
        if (target.isFile && target.length() in 1..maxBytes) return target
        target.delete()

        val asset = bundled[req.giftId]
        if (asset != null) {
            try {
                copyAsset(asset, target)
                shrinkIfNeeded(target, key)
                return target
            } catch (e: PolicyException) {
                Log.w(TAG, "asset ${req.giftId} rejected: ${e.message}")
                rejected.add(key)
                return null
            } catch (e: IOException) {
                Log.w(TAG, "asset ${req.giftId} missing/unreadable, trying remote: ${e.message}")
            }
        }

        val url = remoteOf(req) ?: return null
        var wait = 500L
        for (attempt in 0 until 3) {
            try {
                downloadGate.withPermit { download(url, target) }
                shrinkIfNeeded(target, key)
                trimCache()
                return target
            } catch (e: CancellationException) {
                throw e
            } catch (e: PolicyException) {
                Log.w(TAG, "download ${req.giftId} rejected: ${e.message}")
                rejected.add(key)
                return null
            } catch (t: Throwable) {
                Log.w(TAG, "download ${req.giftId} attempt ${attempt + 1} failed: ${t.message}")
            }
            if (attempt < 2) {
                delay(wait)
                wait *= 3
            }
        }
        return null
    }

    /** Big animations are re-encoded once on the device (smaller frames, fewer frames) and cached. */
    private suspend fun shrinkIfNeeded(file: File, key: String) {
        if (file.length() <= SvgaShrinker.SHRINK_ABOVE) return
        val out = File(cacheDir, "$key.shrunk.tmp")
        try {
            val done = shrinkGate.withPermit {
                val rt = Runtime.getRuntime()
                val free = rt.maxMemory() - (rt.totalMemory() - rt.freeMemory())
                if (free < file.length() * 6) {
                    System.gc()
                    false
                } else {
                    SvgaShrinker.shrink(file, out)
                }
            }
            if (done && out.length() > 0 && out.renameTo(file)) {
                Log.i(TAG, "shrunk gift animation to ${file.length()} bytes")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: OutOfMemoryError) {
            Log.w(TAG, "shrink ran out of memory; keeping original", e)
        } catch (t: Throwable) {
            Log.w(TAG, "shrink failed; keeping original", t)
        } finally {
            if (out.exists()) out.delete()
        }
    }

    private fun copyAsset(asset: String, target: File) {
        val tmp = File(cacheDir, target.name + ".tmp")
        try {
            appContext.assets.open(asset).use { input ->
                tmp.outputStream().use { out -> copyLimited(input, out) }
            }
            if (!hasMagic(tmp)) throw PolicyException("not an svga file")
            if (!tmp.renameTo(target)) throw IOException("rename failed")
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }

    private fun download(url: String, target: File) {
        val tmp = File(cacheDir, target.name + ".tmp")
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 15_000
                instanceFollowRedirects = true
                requestMethod = "GET"
            }
            val code = conn.responseCode
            if (code !in 200..299) throw IOException("HTTP $code")
            // After redirects the final location must still be HTTPS on a trusted host.
            if (conn.url.protocol != "https" || !GiftPolicy.isTrustedHost(conn.url.host)) {
                throw PolicyException("redirected to an untrusted location")
            }
            val declared = conn.contentLengthLong
            if (declared > maxBytes) throw PolicyException("file too large: $declared bytes")
            conn.inputStream.use { input -> tmp.outputStream().use { out -> copyLimited(input, out) } }
            if (!hasMagic(tmp)) throw PolicyException("not an svga file")
            if (!tmp.renameTo(target)) throw IOException("rename failed")
        } finally {
            conn?.disconnect()
            if (tmp.exists()) tmp.delete()
        }
    }

    private fun copyLimited(input: InputStream, out: OutputStream) {
        val buf = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > maxBytes) throw PolicyException("file exceeds $maxBytes bytes")
            out.write(buf, 0, n)
        }
        if (total == 0L) throw PolicyException("empty file")
    }

    private fun hasMagic(f: File): Boolean =
        FileInputStream(f).use { GiftPolicy.hasSvgaMagic(it.read(), it.read()) }

    private fun trimCache() {
        val all = cacheDir.listFiles { f -> f.isFile && f.name.endsWith(".svga") } ?: return
        var total = 0L
        for (f in all) total += f.length()
        if (total <= GiftPolicy.MAX_CACHE_BYTES) return
        for (f in all.sortedBy { it.lastModified() }) {
            if (total <= GiftPolicy.MAX_CACHE_BYTES) break
            total -= f.length()
            f.delete()
        }
    }

    // ------------------------------------------------------------------ decode + play

    private suspend fun decode(file: File, key: String): SVGAVideoEntity =
        suspendCancellableCoroutine { cont ->
            try {
                val stream = BufferedInputStream(FileInputStream(file))
                SVGAParser(appContext).decodeFromInputStream(
                    stream,
                    key,
                    object : SVGAParser.ParseCompletion {
                        override fun onComplete(videoItem: SVGAVideoEntity) {
                            if (cont.isActive) cont.resume(videoItem)
                            else runCatching { videoItem.clear() } // timed out/cancelled: free it
                        }

                        override fun onError() {
                            if (cont.isActive) cont.resumeWithException(IllegalStateException("svga decode failed"))
                        }
                    },
                    true
                )
            } catch (t: Throwable) {
                if (cont.isActive) cont.resumeWithException(t)
            }
        }

    private suspend fun play(entity: SVGAVideoEntity, req: Request, host: FrameLayout) {
        suspendCancellableCoroutine<Unit> { cont ->
            val view = SVGAImageView(host.context)
            var finished = false
            val timeoutRef = arrayOfNulls<Runnable>(1)

            fun finish() {
                if (finished) return
                finished = true
                timeoutRef[0]?.let { ui.removeCallbacks(it) }
                teardown(view, entity)
                if (cont.isActive) cont.resume(Unit)
            }

            try {
                view.apply {
                    loops = 1
                    clearsAfterDetached = false // teardown() is explicit, avoid a double clear
                    setBackgroundColor(Color.TRANSPARENT)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    contentDescription = "هدية متحركة ${req.name}"
                }
                view.callback = object : SVGACallback {
                    override fun onFinished() { ui.post { finish() } }
                    override fun onPause() = Unit
                    override fun onRepeat() = Unit
                    override fun onStep(frame: Int, percentage: Double) = Unit
                }
                val dm = host.resources.displayMetrics
                val w = (dm.widthPixels * 0.88f).toInt().coerceAtMost((440 * dm.density).toInt())
                val h = (dm.heightPixels * 0.58f).toInt().coerceAtMost((520 * dm.density).toInt())
                timeoutRef[0] = Runnable { finish() }
                ui.postDelayed(timeoutRef[0]!!, MAX_PLAY_MS)
                cont.invokeOnCancellation { ui.post { finish() } }

                host.addView(view, FrameLayout.LayoutParams(w, h, Gravity.CENTER))
                activeView = view
                activeEntity = entity
                view.alpha = 0f
                view.setVideoItem(entity)
                view.animate().alpha(1f).setDuration(120).start()
                view.startAnimation()
            } catch (t: Throwable) {
                finish()
                if (cont.isActive) cont.resumeWithException(t)
            }
        }
    }

    /** Stops playback, detaches the view and frees the decoded entity. Safe to call twice. */
    private fun teardown(view: SVGAImageView, entity: SVGAVideoEntity) {
        runCatching { view.callback = null }
        runCatching { view.animate().cancel() }
        runCatching { view.stopAnimation(true) }
        runCatching { (view.parent as? ViewGroup)?.removeView(view) }
        runCatching { view.setImageDrawable(null) }
        runCatching { entity.clear() }
        if (activeView === view) {
            activeView = null
            activeEntity = null
        }
    }

    private companion object {
        const val TAG = "GiftAnimationPlayer"
        const val FILE_WAIT_MS = 8_000L
        const val DECODE_TIMEOUT_MS = 20_000L
        const val MAX_PLAY_MS = 15_000L
    }
}

/**
 * Re-encodes a big SVGA 2.x file (zlib + protobuf) into a lighter one:
 * images are scaled down and, for 25+ fps animations, every 2nd frame is dropped.
 * Visual size on screen is unchanged (SVGA scales each image to its layout rectangle).
 * Audio entries are copied untouched. Any failure is reported to the caller, who keeps the original.
 */
object SvgaShrinker {
    const val SHRINK_ABOVE: Long = 6L * 1024 * 1024

    private class Sprite(val key: String, val frames: List<IntArray>, val mattes: List<IntArray>)

    private inline fun scan(b: ByteArray, from: Int, to: Int, block: (Int, Int, Int, Int, Long) -> Unit) {
        var p = from
        while (p < to) {
            var tag = 0L
            var s = 0
            while (true) {
                val c = b[p++].toInt()
                tag = tag or ((c and 0x7f).toLong() shl s)
                if ((c and 0x80) == 0) break
                s += 7
            }
            val f = (tag shr 3).toInt()
            val w = (tag and 7).toInt()
            when (w) {
                0 -> {
                    var v = 0L
                    var sh = 0
                    while (true) {
                        val c = b[p++].toInt()
                        v = v or ((c and 0x7f).toLong() shl sh)
                        if ((c and 0x80) == 0) break
                        sh += 7
                    }
                    block(f, w, 0, 0, v)
                }
                2 -> {
                    var l = 0
                    var sh = 0
                    while (true) {
                        val c = b[p++].toInt()
                        l = l or ((c and 0x7f) shl sh)
                        if ((c and 0x80) == 0) break
                        sh += 7
                    }
                    block(f, w, p, p + l, 0L)
                    p += l
                }
                5 -> {
                    block(f, w, p, p + 4, 0L)
                    p += 4
                }
                1 -> {
                    block(f, w, p, p + 8, 0L)
                    p += 8
                }
                else -> throw IllegalStateException("bad wire type $w")
            }
        }
    }

    private fun OutputStream.varint(v: Long) {
        var x = v
        while (true) {
            val b = (x and 0x7f).toInt()
            x = x ushr 7
            if (x == 0L) {
                write(b)
                return
            }
            write(b or 0x80)
        }
    }

    private fun OutputStream.tag(f: Int, w: Int) = varint(((f shl 3) or w).toLong())

    private fun OutputStream.bytesField(f: Int, b: ByteArray, off: Int, len: Int) {
        tag(f, 2)
        varint(len.toLong())
        write(b, off, len)
    }

    private fun alphaOf(b: ByteArray, s: Int, e: Int): Float {
        var a = 0f
        scan(b, s, e) { f, w, vs, _, _ ->
            if (f == 1 && w == 5) {
                val bits = (b[vs].toInt() and 0xff) or ((b[vs + 1].toInt() and 0xff) shl 8) or
                    ((b[vs + 2].toInt() and 0xff) shl 16) or ((b[vs + 3].toInt() and 0xff) shl 24)
                a = Float.fromBits(bits)
            }
        }
        return a
    }

    private fun shrinkPng(b: ByteArray, off: Int, len: Int, scale: Float): ByteArray? {
        val bmp = BitmapFactory.decodeByteArray(b, off, len) ?: return null
        try {
            val w = maxOf(1, Math.round(bmp.width * scale))
            val h = maxOf(1, Math.round(bmp.height * scale))
            val scaled = Bitmap.createScaledBitmap(bmp, w, h, true)
            try {
                val bo = ByteArrayOutputStream(16 * 1024)
                scaled.compress(Bitmap.CompressFormat.PNG, 100, bo)
                return bo.toByteArray()
            } finally {
                if (scaled !== bmp) scaled.recycle()
            }
        } finally {
            bmp.recycle()
        }
    }

    /** Writes a lighter copy of [src] to [dst]. Returns false when nothing needed to be done. */
    fun shrink(src: File, dst: File): Boolean {
        if (src.length() <= SHRINK_ABOVE) return false
        val data = InflaterInputStream(BufferedInputStream(FileInputStream(src))).use { it.readBytes() }

        var verS = -1
        var verE = -1
        var parS = -1
        var parE = -1
        val images = ArrayList<IntArray>()
        val spriteRanges = ArrayList<IntArray>()
        val audioRanges = ArrayList<IntArray>()
        scan(data, 0, data.size) { f, w, s, e, _ ->
            if (w == 2) {
                when (f) {
                    1 -> { verS = s; verE = e }
                    2 -> { parS = s; parE = e }
                    3 -> {
                        var ks = 0
                        var ke = 0
                        var vs = 0
                        var ve = 0
                        scan(data, s, e) { f2, w2, s2, e2, _ ->
                            if (w2 == 2) {
                                if (f2 == 1) { ks = s2; ke = e2 } else if (f2 == 2) { vs = s2; ve = e2 }
                            }
                        }
                        images.add(intArrayOf(ks, ke, vs, ve))
                    }
                    4 -> spriteRanges.add(intArrayOf(s, e))
                    5 -> audioRanges.add(intArrayOf(s, e))
                }
            }
        }
        if (parS < 0) return false

        var fps = 0
        scan(data, parS, parE) { f, w, _, _, v -> if (w == 0 && f == 3) fps = v.toInt() }
        val scale: Float
        val dec: Int
        if (src.length() > 15L * 1024 * 1024) {
            scale = 0.5f
            dec = if (fps >= 25) 2 else 1
        } else {
            scale = 0.6f
            dec = 1
        }

        val sprites = ArrayList<Sprite>()
        val matteKeys = HashSet<String>()
        for (r in spriteRanges) {
            var key = ""
            val fr = ArrayList<IntArray>()
            val mt = ArrayList<IntArray>()
            scan(data, r[0], r[1]) { f, w, s, e, _ ->
                if (w == 2) {
                    when (f) {
                        1 -> key = String(data, s, e - s, Charsets.UTF_8)
                        2 -> fr.add(intArrayOf(s, e))
                        3 -> {
                            mt.add(intArrayOf(s, e))
                            matteKeys.add(String(data, s, e - s, Charsets.UTF_8))
                        }
                    }
                }
            }
            sprites.add(Sprite(key, fr, mt))
        }

        val kept = ArrayList<Pair<Sprite, List<IntArray>>>()
        val used = HashSet<String>()
        for (sp in sprites) {
            val fr = if (dec > 1) sp.frames.filterIndexed { i, _ -> i % dec == 0 } else sp.frames
            val visible = dec == 1 || sp.key in matteKeys || fr.any { alphaOf(data, it[0], it[1]) > 0f }
            if (!visible) continue
            kept.add(Pair(sp, fr))
            used.add(sp.key)
            for (m in sp.mattes) used.add(String(data, m[0], m[1] - m[0], Charsets.UTF_8))
        }

        val audioKeys = HashSet<String>()
        for (r in audioRanges) {
            scan(data, r[0], r[1]) { f, w, s, e, _ ->
                if (f == 1 && w == 2) audioKeys.add(String(data, s, e - s, Charsets.UTF_8))
            }
        }

        val deflater = Deflater(6)
        try {
            DeflaterOutputStream(BufferedOutputStream(FileOutputStream(dst), 64 * 1024), deflater).use { out ->
                if (verS >= 0) out.bytesField(1, data, verS, verE - verS)

                val pb = ByteArrayOutputStream()
                scan(data, parS, parE) { f, w, s, e, v ->
                    when (w) {
                        0 -> {
                            val nv = when (f) {
                                3 -> maxOf(1L, v / dec)
                                4 -> (v + dec - 1) / dec
                                else -> v
                            }
                            pb.tag(f, 0)
                            pb.varint(nv)
                        }
                        2 -> pb.bytesField(f, data, s, e - s)
                        else -> {
                            pb.tag(f, w)
                            pb.write(data, s, e - s)
                        }
                    }
                }
                out.bytesField(2, pb.toByteArray(), 0, pb.size())

                for (im in images) {
                    val key = String(data, im[0], im[1] - im[0], Charsets.UTF_8)
                    val isAudio = key in audioKeys
                    if (!isAudio && key !in used) continue
                    var buf = data
                    var off = im[2]
                    var len = im[3] - im[2]
                    val isPng = len > 8 && (data[im[2]].toInt() and 0xff) == 0x89 && data[im[2] + 1].toInt() == 0x50
                    if (!isAudio && isPng) {
                        val small = shrinkPng(data, im[2], len, scale)
                        if (small != null) {
                            buf = small
                            off = 0
                            len = small.size
                        }
                    }
                    val eb = ByteArrayOutputStream(len + 64)
                    eb.bytesField(1, data, im[0], im[1] - im[0])
                    eb.bytesField(2, buf, off, len)
                    out.bytesField(3, eb.toByteArray(), 0, eb.size())
                }

                for ((sp, fr) in kept) {
                    val sb = ByteArrayOutputStream()
                    val kb = sp.key.toByteArray(Charsets.UTF_8)
                    sb.bytesField(1, kb, 0, kb.size)
                    for (f in fr) sb.bytesField(2, data, f[0], f[1] - f[0])
                    for (m in sp.mattes) sb.bytesField(3, data, m[0], m[1] - m[0])
                    out.bytesField(4, sb.toByteArray(), 0, sb.size())
                }

                for (r in audioRanges) {
                    val ab = ByteArrayOutputStream()
                    scan(data, r[0], r[1]) { f, w, s, e, v ->
                        when (w) {
                            0 -> {
                                ab.tag(f, 0)
                                ab.varint(if ((f == 2 || f == 3) && dec > 1) v / dec else v)
                            }
                            2 -> ab.bytesField(f, data, s, e - s)
                            else -> {
                                ab.tag(f, w)
                                ab.write(data, s, e - s)
                            }
                        }
                    }
                    out.bytesField(5, ab.toByteArray(), 0, ab.size())
                }
            }
        } finally {
            deflater.end()
        }
        return true
    }
}