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
import android.graphics.drawable.ColorDrawable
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
 private var missingSeatSnapshots=0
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
 private lateinit var ownerFamilyView:TextView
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
 private var chatOpenButton:View?=null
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
 // A gift is shown in the chat like a comment: it stays in place and moves up as new comments arrive.
 private data class RoomGiftNotice(val senderId:String,val senderName:String,val recipientName:String,val giftId:String,val giftName:String,val quantity:Int,val createdAt:Long=System.currentTimeMillis(),val updatedAt:Long=createdAt,val anchorKey:String="")
 private val giftNotices=ArrayList<RoomGiftNotice>()
 private fun memberJson(userId:String):JSONObject?{
  for(i in 0 until roomMembers.length()){val m=roomMembers.optJSONObject(i)?:continue;if(m.optString("user_id")==userId)return m}
  return null
 }
 private fun memberLevelOf(userId:String):Int=if(userId==currentUserId)currentUserLevel.coerceIn(1,100) else (memberJson(userId)?.optInt("level",1)?:1).coerceIn(1,100)
 private fun memberSvipOf(userId:String):Int=((svipLevelsByUser[userId]?:0).takeIf{it>0}?:(memberJson(userId)?.optInt("svip_level",0)?:0)).coerceIn(0,7)
 private fun addRoomGiftNotice(event:GiftRepository.GiftEvent){
  val now=System.currentTimeMillis()
  val last=giftNotices.lastOrNull()
  if(last!=null && last.anchorKey==lastChatMessageKey && last.senderId==event.senderId && last.giftId==event.giftId && last.recipientName==event.recipientName && now-last.updatedAt<8000L){
   giftNotices[giftNotices.lastIndex]=last.copy(quantity=last.quantity+event.quantity,updatedAt=now)
  }else{
   giftNotices.add(RoomGiftNotice(event.senderId,event.senderName,event.recipientName,event.giftId,event.name,event.quantity,anchorKey=lastChatMessageKey))
   while(giftNotices.size>12)giftNotices.removeAt(0)
  }
  loadRoomMessages()
 }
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
 private fun defaultBackdrop():Drawable=DuskBackdrop()
 private fun glassBg(alpha:Int=110,radius:Int=22,strokeAlpha:Int=60)=GradientDrawable().apply{
  setColor(Color.argb(alpha/3,255,255,255));cornerRadius=dp(radius).toFloat();setStroke(dp(1),Color.argb(strokeAlpha,255,255,255))
 }
 private fun label(s:String,n:Float,c:Int,b:Boolean=false)=TextView(this).apply{text=s;textSize=n;setTextColor(c);gravity=Gravity.CENTER;typeface=android.graphics.Typeface.create("sans-serif",if(b)android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)}
 private fun panel(c:Int,r:Int)=GradientDrawable().apply{setColor(c);cornerRadius=dp(r).toFloat();setStroke(dp(1),Color.rgb(85,85,85))}
 private fun ctrlBg(active:Boolean=false,danger:Boolean=false):Drawable=GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
  if(danger)intArrayOf(Color.rgb(255,92,110),Color.rgb(222,40,80))
  else if(active)intArrayOf(Color.argb(190,46,190,130),Color.argb(190,24,140,110))
  else intArrayOf(Color.argb(60,0,0,0),Color.argb(60,0,0,0))).apply{
  shape=GradientDrawable.OVAL
  setStroke(0,Color.TRANSPARENT)
 }
 private fun pillBg(radius:Int=20,alpha:Int=150):Drawable=GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
  intArrayOf(Color.argb(alpha/3,255,255,255),Color.argb(alpha/5,255,255,255))).apply{
  cornerRadius=dp(radius).toFloat();setStroke(dp(1),Color.argb(45,255,255,255))
 }
 private class SheetOption(val text:String,val style:Int,val action:()->Unit)
 private fun sheetBg()=GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,intArrayOf(Color.argb(235,38,42,50),Color.argb(245,16,18,24))).apply{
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
   setDimAmount(0.4f)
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
    setPadding(dp(7),dp(7),dp(7),dp(7))
    contentDescription=description
   },FrameLayout.LayoutParams(-1,-1,Gravity.CENTER))
   contentDescription=description
   setOnClickListener{onClick()}
  }
  val top=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;layoutDirection=View.LAYOUT_DIRECTION_LTR}
  val topRow=LinearLayout(this).apply{gravity=Gravity.CENTER_VERTICAL;layoutDirection=View.LAYOUT_DIRECTION_LTR}
  topRow.addView(headerIcon("close","إغلاق البث أو الخروج"){leaveRoom()},LinearLayout.LayoutParams(dp(31),dp(31)).apply{marginEnd=dp(8)})
  topRow.addView(headerIcon("minimize","تصغير الغرفة"){
   startActivity(Intent(this@RoomActivity,HomeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
  },LinearLayout.LayoutParams(dp(31),dp(31)).apply{marginEnd=dp(8)})
  topRow.addView(headerIcon("share","مشاركة البث"){shareRoom()},LinearLayout.LayoutParams(dp(31),dp(31)))
  topRow.addView(View(this),LinearLayout.LayoutParams(0,1,1f))
  topRow.addView(buildPremiumRoomHeader(),LinearLayout.LayoutParams(-2,dp(40)).apply{topMargin=dp(5)})
  top.addView(topRow,LinearLayout.LayoutParams(-1,dp(58)))
  // Members pill. Child 0 must stay the counter TextView: loadRoomMembers() updates it.
  membersButton=LinearLayout(this).apply{
   orientation=0;gravity=Gravity.CENTER;layoutDirection=View.LAYOUT_DIRECTION_LTR
   setPadding(dp(10),dp(3),dp(4),dp(3))
   elevation=dp(3).toFloat()
   background=null
   addView(label("0",12.5f,Color.WHITE,true).apply{
    gravity=Gravity.CENTER
    includeFontPadding=false
   },LinearLayout.LayoutParams(-2,dp(30)).apply{marginEnd=dp(6)})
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
    memberAvatars.addView(thumb,LinearLayout.LayoutParams(dp(24),dp(24)).apply{if(index>0)marginStart=dp(4)})
   }
   addView(memberAvatars,LinearLayout.LayoutParams(dp(80),dp(24)))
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
    (roomComposerPanel?:roomComposer).translationY=if(imeVisible) -imeBottom.toFloat() else 0f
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
    setPadding(dp(8),dp(2),dp(3),dp(2))
    background=GradientDrawable().apply{cornerRadius=dp(16).toFloat();setColor(Color.argb(60,0,0,0))}
   }
   val avatarFrame=FrameLayout(this).apply{
    setPadding(dp(2),dp(2),dp(2),dp(2))
     background=GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(Color.TRANSPARENT,Color.TRANSPARENT)).apply{cornerRadius=dp(10).toFloat()}
   }
   ownerAvatarView=ImageView(this).apply{
    scaleType=ImageView.ScaleType.CENTER_CROP
    background=GradientDrawable().apply{cornerRadius=dp(8).toFloat();setColor(Color.rgb(48,48,52))}
    clipToOutline=true
    setImageDrawable(VectorIcon("user",Color.WHITE,dp(24)))
   }
   avatarFrame.addView(ownerAvatarView,FrameLayout.LayoutParams(-1,-1,Gravity.CENTER))
   val details=LinearLayout(this).apply{
    orientation=LinearLayout.VERTICAL
    gravity=Gravity.CENTER_VERTICAL or Gravity.RIGHT
    layoutDirection=View.LAYOUT_DIRECTION_RTL
   }
   ownerNameView=label("صاحب البث",13f,Color.WHITE,true).apply{
    maxWidth=dp(150)
    gravity=Gravity.RIGHT or Gravity.CENTER_VERTICAL
    textDirection=View.TEXT_DIRECTION_RTL
    maxLines=1
    ellipsize=android.text.TextUtils.TruncateAt.END
    includeFontPadding=false
   }
   details.addView(ownerNameView,LinearLayout.LayoutParams(-2,dp(19)))
   ownerFamilyView=label("",9.5f,Color.rgb(255,220,150),true).apply{
    gravity=Gravity.RIGHT or Gravity.CENTER_VERTICAL
    textDirection=View.TEXT_DIRECTION_RTL
    maxLines=1
    maxWidth=dp(150)
    ellipsize=android.text.TextUtils.TruncateAt.END
    includeFontPadding=false
    visibility=View.GONE
   }
   details.addView(ownerFamilyView,LinearLayout.LayoutParams(-2,dp(15)).apply{topMargin=dp(1)})
   ownerIdView=label("ID: ...",9f,Color.argb(190,255,255,255),false).apply{
    gravity=Gravity.RIGHT or Gravity.CENTER_VERTICAL
    textDirection=View.TEXT_DIRECTION_LTR
    maxLines=1
    includeFontPadding=false
       }
   details.addView(ownerIdView,LinearLayout.LayoutParams(-2,dp(15)).apply{topMargin=dp(2)})
   val follow=TextView(this).apply{
    text="+";textSize=18f;gravity=Gravity.CENTER
    setTextColor(Color.WHITE);typeface=android.graphics.Typeface.DEFAULT_BOLD
    includeFontPadding=false
    setPadding(0,0,0,0)
    background=GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,intArrayOf(Color.rgb(0,214,214),Color.rgb(0,186,200))).apply{shape=GradientDrawable.OVAL}
    contentDescription="حالة متابعة صاحب البث"
    setOnClickListener{toggleOwnerFollow(this)}
   }
   ownerFollowButton=follow
   card.addView(follow,LinearLayout.LayoutParams(dp(26),dp(26)).apply{marginEnd=dp(8)})
   details.minimumWidth=dp(118)
   card.addView(details,LinearLayout.LayoutParams(-2,-1))
   card.addView(avatarFrame,LinearLayout.LayoutParams(dp(34),dp(34)).apply{marginStart=dp(6)})
   card.isClickable=true
   card.isFocusable=true
   card.contentDescription="فتح معلومات صاحب الغرفة ومستوى الغرفة"
   card.setOnClickListener{showOwnerRoomProfile()}
   return card
  }
  private fun renderOwnerFollowState(button:TextView,following:Boolean){
  followRequestSent=following
  button.text=if(following)"✓" else "+"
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

  // Show the family name only in the owner header; never show a family role/title.
  val familyObject=owner.optJSONObject("family")?:owner.optJSONObject("family_info")
   ?:owner.optJSONObject("family_data")?:ownerProfile?.optJSONObject("family")
   ?:ownerProfile?.optJSONObject("family_info")
  val familyName=owner.optString("family_name").takeIf{it.isNotBlank()&&it!="null"}
   ?:owner.optString("familyName").takeIf{it.isNotBlank()&&it!="null"}
   ?:familyObject?.optString("name")?.takeIf{it.isNotBlank()&&it!="null"}
   ?:familyObject?.optString("family_name")?.takeIf{it.isNotBlank()&&it!="null"}
  ownerFamilyView.text=familyName.orEmpty()
  ownerFamilyView.visibility=if(familyName.isNullOrBlank())View.GONE else View.VISIBLE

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
   // غلاف يقص الرسائل داخل منطقة الدردشة حتى لا تغطي المقاعد (شريط الكتابة يلغي القص عن الآباء).
   addView(FrameLayout(this@RoomActivity).apply{
    clipChildren=true
    addView(chatScroll,FrameLayout.LayoutParams(-1,-1))
   },LinearLayout.LayoutParams(-1,0,1f).apply{topMargin=dp(2)})
   // Composer accessory strip: camera, private messages (envelope), text effects, and reactions.
   val messagesToolbar=LinearLayout(this@RoomActivity).apply{
    orientation=LinearLayout.HORIZONTAL
    gravity=Gravity.CENTER_VERTICAL or Gravity.RIGHT
    layoutDirection=View.LAYOUT_DIRECTION_LTR
    setPadding(dp(20),dp(4),dp(20),0)
    background=composerPanelBg()
    visibility=View.GONE
    fun tool(kind:String,description:String,onClick:()->Unit)=ComposerIconView(this@RoomActivity,kind).apply{
     contentDescription=description
     isClickable=true;isFocusable=true
     setOnClickListener{onClick()}
    }
    // Compact right-aligned row: image, private messages, and text effects.
    val item=LinearLayout.LayoutParams(dp(48),dp(42))
    addView(tool("image","إرفاق صورة"){},item)
    addView(tool("mail","فتح المحادثات الخاصة"){showRoomMessagesSheet()},item)
    addView(tool("textfx","تنسيق النص"){},item)
   }
   roomMessagesToolbar=messagesToolbar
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
    hint="الدردشة مع الجميع";textSize=14f;maxLines=1;setSingleLine(true)
    imeOptions=EditorInfo.IME_ACTION_SEND
    inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
    gravity=Gravity.CENTER_VERTICAL or Gravity.END
    setOnEditorActionListener{_,actionId,event->
     val enterPressed=event?.keyCode==android.view.KeyEvent.KEYCODE_ENTER && event.action==android.view.KeyEvent.ACTION_DOWN
     if(actionId==EditorInfo.IME_ACTION_SEND || enterPressed){sendRoomMessage();true}else false
    }
    setTextColor(Color.rgb(28,30,36));setHintTextColor(Color.rgb(176,178,186))
    setPadding(dp(12),0,dp(18),0)
    background=GradientDrawable().apply{cornerRadius=dp(26).toFloat();setColor(Color.rgb(242,243,247))}
    val smiley=ComposerSmileyDrawable(dp(26));smiley.setBounds(0,0,dp(26),dp(26))
    setCompoundDrawables(smiley,null,null,null);compoundDrawablePadding=dp(8)
    minHeight=dp(42)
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
      canvas.save();canvas.translate(cx,cy+bob);canvas.scale(0.8f,0.8f)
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
   composer.addView(roomGiftButton,0,LinearLayout.LayoutParams(dp(36),dp(36)).apply{marginEnd=dp(5)})
   // Flexible gap keeps mic + gift anchored on the left and menu + chat anchored on the right.
   // The flexible middle area is now a "say something" pill that opens the composer.
   controlsSpacer=TextView(this@RoomActivity).apply{
    textSize=12f
    gravity=Gravity.CENTER_VERTICAL or Gravity.END
    setTextColor(Color.argb(215,255,255,255))
    setPadding(dp(14),0,dp(14),0)
    includeFontPadding=false
    contentDescription="فتح كتابة تعليق"
    isClickable=true;isFocusable=true
    setOnClickListener{expandRoomComposer()}
   }
   composer.addView(controlsSpacer,LinearLayout.LayoutParams(0,dp(36),1f).apply{marginEnd=dp(5)})
   val planeDrawable=ComposerPlaneDrawable()
   sendButton=TextView(this@RoomActivity).apply{
    background=planeDrawable
    contentDescription="إرسال"
    isClickable=true;isFocusable=true
    visibility=View.GONE
    setOnClickListener{sendRoomMessage()}
   }
   chatInput.addTextChangedListener(object:android.text.TextWatcher{
    override fun beforeTextChanged(t:CharSequence?,a:Int,b:Int,c:Int){}
    override fun onTextChanged(t:CharSequence?,a:Int,b:Int,c:Int){planeDrawable.active=!t.isNullOrBlank()}
    override fun afterTextChanged(e:android.text.Editable?){}
   })
   composer.addView(sendButton,LinearLayout.LayoutParams(dp(40),dp(40)).apply{marginEnd=dp(8)})
   composer.addView(chatInput,LinearLayout.LayoutParams(0,dp(44),1f))
   // Private conversations are opened from the accessory toolbar above, not beside the greeting field.
   startDmWatch()
   roomToolsButton=ImageView(this@RoomActivity).apply{
    setImageDrawable(VectorIcon("menu",Color.WHITE,dp(20)))
    scaleType=ImageView.ScaleType.CENTER_INSIDE
    setPadding(dp(9),dp(9),dp(9),dp(9))
    contentDescription="إعدادات الغرفة"
    background=ctrlBg()
    isClickable=true
    isFocusable=true
    setOnClickListener{showRoomTools()}
   }
   composer.addView(roomToolsButton,LinearLayout.LayoutParams(dp(36),dp(36)).apply{marginStart=dp(2)})
   chatOpenButton=ImageView(this@RoomActivity).apply{
    setImageDrawable(VectorIcon("chat",Color.WHITE,dp(20)))
    scaleType=ImageView.ScaleType.CENTER_INSIDE
    setPadding(dp(8),dp(8),dp(8),dp(8))
    contentDescription="كتابة تعليق"
    background=ctrlBg()
    setOnClickListener{expandRoomComposer()}
   }
   composer.addView(chatOpenButton,LinearLayout.LayoutParams(dp(36),dp(36)).apply{marginStart=dp(8)})
   // chatIcon stays as an object (visibility toggles use it) but the pill above replaces it visually.
   val composerPanel=LinearLayout(this@RoomActivity).apply{orientation=LinearLayout.VERTICAL}
   roomComposerPanel=composerPanel
   composerPanel.addView(messagesToolbar,LinearLayout.LayoutParams(-1,-2))
   composerPanel.addView(composer,LinearLayout.LayoutParams(-1,dp(46)))
   addView(composerPanel,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(2)})

  }

 private fun composerPanelBg():Drawable=GradientDrawable().apply{
  val r=dp(24).toFloat();setColor(Color.WHITE);cornerRadii=floatArrayOf(r,r,r,r,0f,0f,0f,0f)
 }
 /** White full-width sheet (toolbar + input + stickers) while typing, exactly like the reference screenshot. */
 private fun setComposerPanelExpanded(e:Boolean){
  roomMessagesToolbar?.visibility=if(e)View.VISIBLE else View.GONE
  // Apply visibility even if the optional white panel has not been attached yet.
  if(::micControl.isInitialized){micControl.clearAnimation();micControl.visibility=if(e)View.GONE else if(isSeated)View.VISIBLE else View.GONE}
  if(::roomGiftButton.isInitialized){
   roomGiftButton.clearAnimation()
   roomGiftButton.animate().cancel()
   roomGiftButton.isEnabled=!e
   roomGiftButton.alpha=if(e)0f else 1f
   roomGiftButton.visibility=if(e)View.GONE else View.VISIBLE
  }
  if(::cameraControl.isInitialized)cameraControl.visibility=if(e)View.GONE else if(roomMode=="camera" && isSeated && canPublishVideo)View.VISIBLE else View.GONE
  val panel=roomComposerPanel?:return
  var p=panel.parent
  while(p is ViewGroup){p.clipChildren=false;p.clipToPadding=false;p=p.parent}
  (panel.layoutParams as LinearLayout.LayoutParams).apply{
   leftMargin=if(e)-dp(12) else 0;rightMargin=if(e)-dp(12) else 0;bottomMargin=if(e)-dp(10) else 0
  }
  (roomComposer.layoutParams as LinearLayout.LayoutParams).height=dp(if(e)56 else 46)
  roomComposer.setPadding(if(e)dp(12) else 0,0,if(e)dp(12) else 0,0)
  roomComposer.background=if(e)ColorDrawable(Color.WHITE) else null
  panel.requestLayout()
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
  micControl.clearAnimation();micControl.visibility=View.GONE
  cameraControl.visibility=View.GONE
  roomGiftButton.clearAnimation();roomGiftButton.animate().cancel()
  roomGiftButton.isEnabled=false;roomGiftButton.alpha=0f;roomGiftButton.visibility=View.GONE
  roomToolsButton.visibility=View.GONE
  roomMessagesButton?.visibility=View.GONE
  setComposerPanelExpanded(true)
  controlsSpacer.visibility=View.GONE
  chatOpenButton?.visibility=View.GONE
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
  micControl.visibility=if(isSeated)View.VISIBLE else View.GONE
  cameraControl.visibility=if(roomMode=="camera" && isSeated && canPublishVideo)View.VISIBLE else View.GONE
  roomGiftButton.isEnabled=true;roomGiftButton.alpha=1f;roomGiftButton.visibility=View.VISIBLE
  roomToolsButton.visibility=View.VISIBLE
  roomMessagesButton?.visibility=View.VISIBLE
  setComposerPanelExpanded(false)
  controlsSpacer.visibility=View.VISIBLE
  chatOpenButton?.visibility=View.VISIBLE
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
  if(roomComposerPanel?.let{contains(it)}==true)return
  composerExpanded=false
  chatInput.clearFocus()
  chatInput.visibility=View.GONE
  sendButton.visibility=View.GONE
  chatIcon.visibility=View.VISIBLE
  micControl.visibility=if(isSeated)View.VISIBLE else View.GONE
  cameraControl.visibility=if(roomMode=="camera" && isSeated && canPublishVideo)View.VISIBLE else View.GONE
  roomGiftButton.isEnabled=true;roomGiftButton.alpha=1f;roomGiftButton.visibility=View.VISIBLE
  roomToolsButton.visibility=View.VISIBLE
  roomMessagesButton?.visibility=View.VISIBLE
  setComposerPanelExpanded(false)
  controlsSpacer.visibility=View.VISIBLE
  chatOpenButton?.visibility=View.VISIBLE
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
     append("|gifts:")
     giftNotices.takeLast(12).forEach{append(it.senderId).append(':').append(it.createdAt).append(':').append(it.quantity).append(':').append(it.anchorKey).append(';')}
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
      background=ChatFrameDrawable(noticeTheme,dp(16).toFloat(),dp(1).toFloat())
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
    fun addGiftNoticeView(n:RoomGiftNotice){
     val svip=memberSvipOf(n.senderId)
     val theme=chatBubbleTheme(svip)
     val bubble=FrameLayout(this@RoomActivity).apply{
      layoutDirection=View.LAYOUT_DIRECTION_LTR
      background=ChatFrameDrawable(theme,dp(16).toFloat(),dp(1).toFloat())
      elevation=dp(2).toFloat()
     }
     val row=LinearLayout(this@RoomActivity).apply{
      orientation=LinearLayout.HORIZONTAL
      gravity=Gravity.CENTER_VERTICAL or Gravity.RIGHT
      layoutDirection=View.LAYOUT_DIRECTION_LTR
     }
     // children are inserted at index 0, so the first one added is the right-most: level, SVIP, name, text, gift art, gift name, recipient, count
     row.addView(chatLevelBadge(memberLevelOf(n.senderId),16,10f),0,LinearLayout.LayoutParams(-2,dp(16)).apply{marginStart=dp(4)})
     if(svip>0)row.addView(svipBadge(svip,8.5f,16,false),0,LinearLayout.LayoutParams(-2,dp(16)).apply{marginStart=dp(4)})
     row.addView(TextView(this@RoomActivity).apply{
      text="${n.senderName} :";textSize=12.5f;setTextColor(CHAT_NAME_COLOR)
      typeface=android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.BOLD)
      maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END
      maxWidth=(resources.displayMetrics.widthPixels*0.30f).toInt()
      includeFontPadding=false;setShadowLayer(2.5f,0f,1f,Color.argb(200,0,0,0))
     },0,LinearLayout.LayoutParams(-2,-2).apply{marginStart=dp(4)})
     row.addView(TextView(this@RoomActivity).apply{
      text="أرسل";textSize=13.5f;setTextColor(Color.WHITE);includeFontPadding=false;setShadowLayer(2f,0f,1f,Color.argb(190,0,0,0))
     },0,LinearLayout.LayoutParams(-2,-2).apply{marginStart=dp(1)})
     row.addView(ImageView(this@RoomActivity).apply{
      scaleType=ImageView.ScaleType.FIT_CENTER
      GiftThumbs.bind(this,giftRepository.findGift(n.giftId)?:Gift(id=n.giftId,name=n.giftName),scope,cacheDir){setImageDrawable(VectorIcon("gift",Color.rgb(255,196,120),dp(18)))}
     },0,LinearLayout.LayoutParams(dp(24),dp(24)).apply{marginStart=dp(4)})
     row.addView(TextView(this@RoomActivity).apply{
      text=n.giftName;textSize=13.5f;setTextColor(Color.rgb(255,213,145));typeface=android.graphics.Typeface.DEFAULT_BOLD
      maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END;maxWidth=(resources.displayMetrics.widthPixels*0.26f).toInt()
      includeFontPadding=false;setShadowLayer(2f,0f,1f,Color.argb(190,0,0,0))
     },0,LinearLayout.LayoutParams(-2,-2).apply{marginStart=dp(3)})
     row.addView(TextView(this@RoomActivity).apply{
      text="إلى ${n.recipientName}";textSize=12.5f;setTextColor(Color.WHITE)
      maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END;maxWidth=(resources.displayMetrics.widthPixels*0.26f).toInt()
      includeFontPadding=false;setShadowLayer(2f,0f,1f,Color.argb(190,0,0,0))
     },0,LinearLayout.LayoutParams(-2,-2).apply{marginStart=dp(4)})
     if(n.quantity>1)row.addView(TextView(this@RoomActivity).apply{
      text="×${n.quantity}";textSize=14f;setTextColor(Color.rgb(255,196,49));typeface=android.graphics.Typeface.DEFAULT_BOLD
      includeFontPadding=false;setShadowLayer(2f,0f,1f,Color.argb(190,0,0,0))
     },0,LinearLayout.LayoutParams(-2,-2).apply{marginStart=dp(4)})
     bubble.addView(row,FrameLayout.LayoutParams(-2,-2,Gravity.CENTER).apply{leftMargin=dp(11);rightMargin=dp(11);topMargin=dp(4);bottomMargin=dp(5)})
     val line=LinearLayout(this@RoomActivity).apply{
      orientation=LinearLayout.HORIZONTAL
      gravity=if(n.senderId==currentUserId)Gravity.END else Gravity.START
      setPadding(dp(8),dp(2),dp(12),dp(2))
      addView(bubble,LinearLayout.LayoutParams(-2,-2).apply{marginStart=dp(2);marginEnd=dp(2)})
     }
     chatMessages.addView(line,LinearLayout.LayoutParams(-1,-2))
    }
    // join notices and gift notices that share an anchor are shown in the order they happened
    fun addNoticesAt(key:String,blankOnly:Boolean){
     val joins=if(blankOnly)joinNotices.filter{it.anchorKey.isBlank()}.takeLast(12) else joinNotices.filter{it.anchorKey==key}
     val gifts=if(blankOnly)giftNotices.filter{it.anchorKey.isBlank()}.takeLast(12) else giftNotices.filter{it.anchorKey==key}
     val all=ArrayList<Pair<Long,()->Unit>>()
     joins.forEach{n->all.add(Pair(n.createdAt,{addJoinNoticeView(n)}))}
     gifts.forEach{n->all.add(Pair(n.createdAt,{addGiftNoticeView(n)}))}
     all.sortedBy{it.first}.forEach{it.second()}
    }
    if(visibleMessageStart==0)addNoticesAt("",true)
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
       else->ChatFrameDrawable(theme,dp(16).toFloat(),dp(1).toFloat())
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
     addNoticesAt(thisKey,false)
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
   if(roomDataStarted){lastRenderedChatSignature="";loadRoomMessages()}  }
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
     if(isSeated)missingSeatSnapshots=0 else missingSeatSnapshots++
    // Enforce server moderation on the local publisher as soon as the seat snapshot changes.
    // A database mute alone does not stop an already-published LiveKit microphone track.
    val mySeatMuted=if(roomMode=="camera"){
     (0 until cameraSeats.length()).mapNotNull{cameraSeats.optJSONObject(it)}
      .firstOrNull{it.optString("user_id")==currentUserId}?.optBoolean("is_muted",false)==true
    }else{
     (0 until seats.length()).mapNotNull{seats.optJSONObject(it)}
      .firstOrNull{it.optString("user_id")==currentUserId}?.optBoolean("is_muted",false)==true
    }
    // Ignore one stale seat snapshot after claiming; stop publishing after two confirmed missing-seat snapshots.
    if(!isOwner && connected && (mySeatMuted || missingSeatSnapshots>=2) && microphoneEnabled){
     microphoneEnabled=false
     try{room.localParticipant.setMicrophoneEnabled(false)}catch(_:Exception){}
     refreshMicControl()
     status.text="تم كتم صوتك من إدارة الغرفة"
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
    if(::micControl.isInitialized){micControl.visibility=if(composerExpanded)View.GONE else if(isSeated)View.VISIBLE else View.GONE;refreshMicControl()}
    if(::roomGiftButton.isInitialized){roomGiftButton.clearAnimation();roomGiftButton.isEnabled=!composerExpanded;roomGiftButton.alpha=if(composerExpanded)0f else 1f;roomGiftButton.visibility=if(composerExpanded)View.GONE else View.VISIBLE}
    if(::cameraControl.isInitialized)cameraControl.visibility=if(!composerExpanded && roomMode=="camera" && isSeated && canPublishVideo)View.VISIBLE else View.GONE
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
  roomBackgroundView.setImageDrawable(null)
  roomBackgroundView.background=defaultBackdrop()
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
  val hostTop=!cameraMode && screenTrack==null
  val perRow=if(hostTop)5 else columns
  val rows=(visibleCount+perRow-1)/perRow
  for(row in 0 until rows){
   val line=LinearLayout(this).apply{
    orientation=LinearLayout.HORIZONTAL
    gravity=Gravity.CENTER
     layoutDirection=View.LAYOUT_DIRECTION_RTL
   }
   val rowStart=row*perRow
   val rowCount=minOf(perRow,visibleCount-rowStart)
   if(hostTop) repeat(perRow-rowCount){line.addView(View(this),LinearLayout.LayoutParams(0,1,1f).apply{setMargins(dp(ROOM_SEAT_HORIZONTAL_MARGIN_DP),0,dp(ROOM_SEAT_HORIZONTAL_MARGIN_DP),0)})}
   for(col in 0 until rowCount){
    // Keep seat 1 (room owner) on the visual right; server seat numbers remain unchanged.
     val i=rowStart+(rowCount-1-col)
     if(i<0||i>=visibleCount) continue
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
     background=GradientDrawable().apply{shape=GradientDrawable.OVAL;setColor(if(occupied)Color.argb(70,255,255,255) else Color.TRANSPARENT)}
     if(occupied){
      addView(label(name.take(1).uppercase(),18f,Color.rgb(205,210,225),true),
       FrameLayout.LayoutParams(-1,-1,Gravity.CENTER))
     }else{
      addView(RoomSofaView(this@RoomActivity,seatLocked),FrameLayout.LayoutParams(-1,-1,Gravity.CENTER))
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
      setPadding(0,0,0,0)
      if(!occupied && cameraMode) background=GradientDrawable(GradientDrawable.Orientation.TL_BR,when{
       isHost->intArrayOf(Color.rgb(255,226,138),Color.rgb(240,160,50))
       occupied->intArrayOf(Color.argb(230,255,255,255),Color.argb(80,255,255,255))
       else->intArrayOf(Color.argb(65,255,255,255),Color.argb(22,255,255,255))
      }).apply{
       shape=GradientDrawable.OVAL
       // Dashed ring invites people to take an empty seat.
       if(!occupied && !seatLocked)setStroke(dp(1),Color.argb(130,255,255,255))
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
     // حلقة أنيقة خارج الصورة لمن ليس لديه إطار
     if(occupied && frameUrl.isNullOrBlank() && seatSvipLevel!=1){
      addView(View(this@RoomActivity).apply{
       background=GradientDrawable().apply{shape=GradientDrawable.OVAL;setColor(Color.TRANSPARENT);setStroke(dp(2),if(isHost)Color.rgb(190,230,230) else Color.argb(220,255,255,255))}
      },FrameLayout.LayoutParams(sd(ROOM_SEAT_PHOTO_FRAME_DP)+dp(6),sd(ROOM_SEAT_PHOTO_FRAME_DP)+dp(6),Gravity.CENTER))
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
     nameLine.addView(label(if(seatMuted)"🔇 $name" else name,10.5f,if(seatLevel>=100||isHost)Color.rgb(255,226,150) else Color.WHITE,true).apply{
      maxLines=1
      ellipsize=android.text.TextUtils.TruncateAt.END
      includeFontPadding=false
      setShadowLayer(3f,0f,1f,Color.argb(190,0,0,0))
     },LinearLayout.LayoutParams(0,dp(15),1f))
      val seatSvipLevel=seat.optInt("svip_level",uid?.let{svipLevelsByUser[it]}?:0).coerceIn(0,7)
     if(seatLevel>=100){
      nameLine.addView(label("100",8f,Color.rgb(255,224,151),true).apply{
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
     tile.addView(label(if(!seatsLoaded)"···" else if(seatLocked)"مقفل" else if(isHost)"المضيف" else "${if(hostTop)seatNumber-1 else seatNumber}",10f,if(seatLocked)Color.rgb(255,205,105) else Color.argb(200,208,236,224),false).apply{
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
    bar.addView(label("100",8f,Color.rgb(255,224,151),true).apply{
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
     // من يجلس حديثاً يبدأ غير مكتوم؛ صاحب اللايف يقدر يكتمه بعدها.
     try{
      val u=withContext(Dispatchers.IO){AuthApi.post("/api/voice-rooms/$roomId/seats/$n/mute",JSONObject().put("muted",false),authToken)}
      if(u.status !in 200..299)Toast.makeText(this@RoomActivity,u.body.optString("error","تعذر فك الكتم")+" (${u.status})",Toast.LENGTH_LONG).show()
     }catch(e:CancellationException){throw e}catch(_:Exception){}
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
   }  }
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
    // Mark the room connected before publishing audio. Publishing immediately
    // after connect() but before the local connection state is committed can leave
    // the participant seated with no active microphone until the user toggles mute.
    connected=true
    microphoneEnabled=r.body.optBoolean("canPublish",false) &&
     checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED
    try{
     room.localParticipant.setMicrophoneEnabled(microphoneEnabled)
     if(microphoneEnabled){
      // Re-assert once after the LiveKit connection settles; this is idempotent
      // and avoids the first-publish race seen when joining a seat.
      delay(250)
      if(connected && microphoneEnabled)room.localParticipant.setMicrophoneEnabled(true)
     }
    }catch(micError:Exception){
     android.util.Log.e("BAK_VOICE","Initial microphone publish failed; retrying",micError)
     if(microphoneEnabled && connected){
      delay(350)
      try{room.localParticipant.setMicrophoneEnabled(true)}
      catch(retryError:Exception){
       microphoneEnabled=false
       android.util.Log.e("BAK_VOICE","Microphone publish retry failed",retryError)
      }
     }
    }
    refreshMicControl()
    android.util.Log.i("BAK_VOICE_PERF","mic_ready_total_ms=${android.os.SystemClock.elapsedRealtime()-connectStartedAt}")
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
  val sheetColor=Color.rgb(37,28,26)
  val muted=Color.rgb(176,163,154)
  val gold=Color.rgb(255,196,49)
  val warnRed=Color.rgb(255,95,95)
  val teal=Color.rgb(0,214,201)
  var selected=gifts.first()
  var quantity=1
  var tab=0
  fun animatedOf(g:Gift)=g.animationUrl.isNotBlank()
  val root=LinearLayout(this).apply{
   orientation=LinearLayout.VERTICAL
   setPadding(dp(12),dp(8),dp(12),dp(12))
   background=GradientDrawable().apply{setColor(sheetColor);val r=dp(26).toFloat();cornerRadii=floatArrayOf(r,r,r,r,0f,0f,0f,0f)}
   addView(View(this@RoomActivity).apply{
    background=GradientDrawable().apply{cornerRadius=dp(3).toFloat();setColor(Color.argb(90,255,255,255))}
   },LinearLayout.LayoutParams(dp(40),dp(4)).apply{gravity=Gravity.CENTER_HORIZONTAL;bottomMargin=dp(10)})
  }
  // ---- header: wallet on the left, recipient on the right
  val header=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;layoutDirection=View.LAYOUT_DIRECTION_LTR}
  val balance=TextView(this).apply{
   text="🪙 "+(coins?.let{String.format(java.util.Locale.US,"%,d",it)}?:"—")+"  ＋"
   textSize=14f;setTextColor(gold);typeface=android.graphics.Typeface.DEFAULT_BOLD;gravity=Gravity.CENTER
   setPadding(dp(12),0,dp(12),0)
   background=GradientDrawable().apply{cornerRadius=dp(18).toFloat();setColor(Color.argb(40,255,255,255))}
   isClickable=true
   setOnClickListener{runCatching{startActivity(Intent(this@RoomActivity,WalletActivity::class.java))}}
  }
  header.addView(balance,LinearLayout.LayoutParams(-2,dp(36)))
  header.addView(View(this),LinearLayout.LayoutParams(0,1,1f))
  val recipientPill=TextView(this).apply{
   text="إلى  $recipientName";textSize=12.5f;setTextColor(Color.WHITE);typeface=android.graphics.Typeface.DEFAULT_BOLD
   gravity=Gravity.CENTER;maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END
   maxWidth=(resources.displayMetrics.widthPixels*0.5f).toInt()
   setPadding(dp(14),0,dp(14),0)
   background=GradientDrawable().apply{cornerRadius=dp(18).toFloat();setColor(Color.argb(30,0,214,201));setStroke(dp(1),teal)}
  }
  header.addView(recipientPill,LinearLayout.LayoutParams(-2,dp(36)))
  root.addView(header,LinearLayout.LayoutParams(-1,-2))
  // ---- shared state used by the tabs, the grid and the bottom bar
  val total=TextView(this).apply{textSize=15f;typeface=android.graphics.Typeface.DEFAULT_BOLD;gravity=Gravity.CENTER}
  val chipViews=ArrayList<Pair<Int,TextView>>()
  val cells=ArrayList<Pair<Gift,LinearLayout>>()
  fun paint(){
   cells.forEach{(g,cell)->
    cell.background=if(g.id==selected.id)GradientDrawable().apply{cornerRadius=dp(16).toFloat();setColor(Color.argb(46,255,255,255));setStroke(dp(1),Color.argb(90,255,255,255))} else null
   }
   val cost=selected.price*quantity
   total.text=String.format(java.util.Locale.US,"%,d",cost)+" 🪙"
   total.setTextColor(if(coins!=null && cost>coins)warnRed else gold)
   chipViews.forEach{(value,chip)->
    val on=value==quantity
    chip.setTextColor(if(on)Color.rgb(37,28,26) else Color.WHITE)
    chip.background=if(on)GradientDrawable().apply{shape=GradientDrawable.OVAL;setColor(Color.WHITE)} else null
   }
  }
  var buildGrid:()->Unit={}
  // ---- category tabs (underline style)
  val tabsRow=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;layoutDirection=View.LAYOUT_DIRECTION_RTL}
  val tabViews=ArrayList<Pair<TextView,View>>()
  fun paintTabs(){
   tabViews.forEachIndexed{i,(t,u)->
    val on=i==tab
    t.setTextColor(if(on)Color.WHITE else muted)
    t.typeface=if(on)android.graphics.Typeface.DEFAULT_BOLD else android.graphics.Typeface.DEFAULT
    t.textSize=if(on)17f else 15f
    u.visibility=if(on)View.VISIBLE else View.INVISIBLE
   }
  }
  listOf("الكل","حركة ✨","كلاسيك").forEachIndexed{i,name->
   val t=TextView(this).apply{text=name;gravity=Gravity.CENTER}
   val u=View(this).apply{background=GradientDrawable().apply{cornerRadius=dp(2).toFloat();setColor(Color.WHITE)}}
   val col=LinearLayout(this).apply{
    orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER_HORIZONTAL
    setPadding(dp(14),dp(6),dp(14),0);isClickable=true
    setOnClickListener{tab=i;paintTabs();buildGrid()}
   }
   col.addView(t,LinearLayout.LayoutParams(-2,-2))
   col.addView(u,LinearLayout.LayoutParams(dp(22),dp(3)).apply{topMargin=dp(4)})
   tabViews.add(Pair(t,u));tabsRow.addView(col)
  }
  root.addView(tabsRow,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(6)})
  // ---- gifts grid: 4 columns, artwork + name + price, no heavy cards
  val grid=GridLayout(this).apply{columnCount=4;layoutDirection=View.LAYOUT_DIRECTION_RTL}
  val scroll=ScrollView(this).apply{isVerticalScrollBarEnabled=false;overScrollMode=View.OVER_SCROLL_NEVER;addView(grid)}
  root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f).apply{topMargin=dp(8)})
  buildGrid={
   grid.removeAllViews();cells.clear()
   val shown=when(tab){1->gifts.filter{animatedOf(it)};2->gifts.filter{!animatedOf(it)};else->gifts}
   if(shown.isNotEmpty() && shown.none{it.id==selected.id})selected=shown.first()
   if(shown.isEmpty()){
    grid.addView(label("لا توجد هدايا في هذا القسم",13f,muted),GridLayout.LayoutParams().apply{columnSpec=GridLayout.spec(0,4);width=resources.displayMetrics.widthPixels-dp(24);topMargin=dp(40)})
   }
   val cellWidth=(resources.displayMetrics.widthPixels-dp(24))/4
   shown.forEach{gift->
    val cell=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER_HORIZONTAL;setPadding(dp(4),dp(8),dp(4),dp(8));isClickable=true;contentDescription=gift.name}
    val image=ImageView(this).apply{
     val art=giftArtwork(gift)
     scaleType=ImageView.ScaleType.FIT_CENTER
     if(art!=0)setImageResource(art)
     else GiftThumbs.bind(this,gift,scope,cacheDir){setImageDrawable(VectorIcon("gift",Color.rgb(255,170,90),dp(42)))}
    }
    val frame=FrameLayout(this).apply{
     addView(image,FrameLayout.LayoutParams(-1,-1))
     if(animatedOf(gift))addView(TextView(this@RoomActivity).apply{text="✨";textSize=9f;gravity=Gravity.CENTER;setPadding(dp(4),0,dp(4),0);background=GradientDrawable().apply{cornerRadius=dp(8).toFloat();setColor(Color.argb(210,255,64,129))}},FrameLayout.LayoutParams(-2,dp(15),Gravity.TOP or Gravity.END))
    }
    cell.addView(frame,LinearLayout.LayoutParams(dp(68),dp(68)))
    cell.addView(TextView(this).apply{
     text=gift.name;textSize=11.5f;setTextColor(Color.rgb(235,228,222));gravity=Gravity.CENTER;maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END
    },LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(6)})
    cell.addView(TextView(this).apply{
     text="🪙 "+String.format(java.util.Locale.US,"%,d",gift.price);textSize=11.5f;setTextColor(gold);gravity=Gravity.CENTER;maxLines=1
    },LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(2)})
    cell.setOnClickListener{
     selected=gift;paint()
     cell.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
     image.animate().cancel();image.scaleX=0.82f;image.scaleY=0.82f
     image.animate().scaleX(1f).scaleY(1f).setDuration(240).setInterpolator(android.view.animation.OvershootInterpolator(2.2f)).start()
    }
    cells.add(Pair(gift,cell))
    grid.addView(cell,GridLayout.LayoutParams().apply{width=cellWidth;height=-2;setMargins(0,0,0,dp(4))})
   }
   paint()
  }
  // ---- bottom bar: send + quantity presets + total
  val footer=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;layoutDirection=View.LAYOUT_DIRECTION_LTR;setPadding(0,dp(8),0,0)}
  val send=TextView(this).apply{
   text="إرسال";textSize=16f;setTextColor(Color.WHITE);typeface=android.graphics.Typeface.DEFAULT_BOLD;gravity=Gravity.CENTER;isClickable=true
   background=GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,intArrayOf(Color.rgb(255,64,129),Color.rgb(255,140,60))).apply{cornerRadius=dp(22).toFloat()}
  }
  footer.addView(send,LinearLayout.LayoutParams(dp(96),dp(44)))
  val qtyPill=LinearLayout(this).apply{
   orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;layoutDirection=View.LAYOUT_DIRECTION_LTR
   setPadding(dp(8),0,dp(8),0)
   background=GradientDrawable().apply{cornerRadius=dp(22).toFloat();setColor(Color.argb(40,255,255,255))}
  }
  val pencil=TextView(this).apply{text="✎";textSize=18f;setTextColor(muted);gravity=Gravity.CENTER;isClickable=true}
  pencil.setOnClickListener{
   val input=EditText(this).apply{inputType=android.text.InputType.TYPE_CLASS_NUMBER;setText(quantity.toString());setSelection(text.length);gravity=Gravity.CENTER}
   AlertDialog.Builder(this,android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("الكمية (1-99)").setView(input)
    .setPositiveButton("تأكيد"){_,_->quantity=(input.text.toString().toIntOrNull()?:quantity).coerceIn(1,99);paint()}
    .setNegativeButton("إلغاء",null).show()
  }
  qtyPill.addView(pencil,LinearLayout.LayoutParams(dp(30),dp(34)))
  listOf(99,33,10,5,1).forEach{value->
   val chip=TextView(this).apply{text="$value";textSize=13f;typeface=android.graphics.Typeface.DEFAULT_BOLD;gravity=Gravity.CENTER;isClickable=true}
   chip.setOnClickListener{quantity=value;paint()}
   chipViews.add(Pair(value,chip))
   qtyPill.addView(chip,LinearLayout.LayoutParams(dp(34),dp(34)).apply{marginStart=dp(2);marginEnd=dp(2)})
  }
  footer.addView(qtyPill,LinearLayout.LayoutParams(-2,dp(44)).apply{marginStart=dp(10)})
  footer.addView(View(this),LinearLayout.LayoutParams(0,1,1f))
  footer.addView(total,LinearLayout.LayoutParams(-2,-2))
  root.addView(footer,LinearLayout.LayoutParams(-1,-2))
  var giftDialog:android.app.Dialog?=null
  send.setOnClickListener{
   val cost=selected.price*quantity
   if(coins!=null && cost>coins){
    send.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
    Toast.makeText(this,"رصيدك غير كافٍ، اشحن العملات أولاً",Toast.LENGTH_SHORT).show()
    return@setOnClickListener
   }
   send.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
   if(cost>=10000L)confirmGiftSend(selected,recipientId,recipientName,quantity)
   else sendRoomGift(selected,recipientId,quantity)
   giftDialog?.dismiss()
  }
  paintTabs();buildGrid()
  val dialog=AlertDialog.Builder(this,android.R.style.Theme_DeviceDefault_Dialog_Alert).setView(root).create()
  giftDialog=dialog
  dialog.show()
  dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
  dialog.window?.setLayout(-1,(resources.displayMetrics.heightPixels*0.62f).toInt())
  dialog.window?.setGravity(Gravity.BOTTOM)
  dialog.window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
  val lp=dialog.window?.attributes
  if(lp!=null){lp.dimAmount=0.55f;dialog.window?.attributes=lp}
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
 private fun releaseGiftLottieView(view:LottieAnimationView){
  try{
   view.cancelAnimation()
   (view.parent as? ViewGroup)?.removeView(view)
   view.setImageDrawable(null)
  }catch(_:Exception){}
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
         addRoomGiftNotice(event)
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
   setPadding(dp(8),dp(5),dp(14),dp(5))
   background=GradientDrawable().apply{
    cornerRadius=dp(18).toFloat()
    setColors(intArrayOf(Color.argb(244,74,34,104),Color.argb(244,28,24,39)));orientation=GradientDrawable.Orientation.LEFT_RIGHT
    setStroke(dp(1),Color.rgb(226,190,105))
   }
   alpha=0f
   scaleX=0.72f
   scaleY=0.72f
   translationX=-dp(120).toFloat()
   elevation=dp(12).toFloat()
  }
  val icon=ImageView(this).apply{
   if(imageRes!=0)setImageResource(imageRes)
   else GiftThumbs.bind(this,giftRepository.findGift(event.giftId)?:Gift(id=event.giftId,name=event.name),scope,cacheDir){setImageDrawable(VectorIcon("gift",Color.rgb(255,196,120),dp(34)))}
   scaleType=ImageView.ScaleType.FIT_CENTER
  }
  card.addView(icon,LinearLayout.LayoutParams(dp(40),dp(40)).apply{marginEnd=dp(8)})
  val details=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER_VERTICAL}
  details.addView(label("${event.senderName} أرسل ${event.name}",12.5f,Color.WHITE,true).apply{maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END;maxWidth=(resources.displayMetrics.widthPixels*0.5f).toInt()})
  val subLabel=label("إلى ${event.recipientName}  •  ×${event.quantity}",11f,Color.rgb(255,218,151),true).apply{maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END;maxWidth=(resources.displayMetrics.widthPixels*0.5f).toInt()}
  details.addView(subLabel)
  card.addView(details,LinearLayout.LayoutParams(-2,-2))
  val params=FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM or Gravity.START).apply{
   bottomMargin=dp(112);marginStart=dp(10)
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
  card.animate().alpha(1f).scaleX(1f).scaleY(1f).translationX(0f).setDuration(420)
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
   heading.addView(LinearLayout(this).apply{
    orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER_HORIZONTAL
    addView(label("مشاهدون ${roomMembers.length()}",17f,titleColor,true))
    addView(View(this@RoomActivity).apply{background=GradientDrawable().apply{cornerRadius=dp(2).toFloat();setColor(titleColor)}},
     LinearLayout.LayoutParams(dp(16),dp(3)).apply{topMargin=dp(4)})
   },LinearLayout.LayoutParams(-2,-2))
   heading.addView(View(this),LinearLayout.LayoutParams(0,1,1f))
   heading.addView(label("✕",18f,titleColor,false).apply{
    gravity=Gravity.CENTER;isClickable=true;setOnClickListener{dialog.dismiss()}
   },LinearLayout.LayoutParams(dp(36),dp(36)))
   root.addView(heading,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(10)})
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
      if(currentlyActive)AuthApi.delete("/api/voice-rooms/$roomId/moderation/$userId/$actionType",authToken)      else AuthApi.post("/api/voice-rooms/$roomId/moderation",JSONObject().put("userId",userId).put("actionType",actionType),authToken)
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
    val keys=listOf("user_id","display_name","username","public_id","account_id","avatar_url","profile_image","total_xp","level","bio","svip_level","svip_chat_bubble_asset_url","svip_entry_effect_asset_url","fans_count","fans","followers_count","followersCount","following_count","following","follow_count","followings_count","diamonds_sent","total_diamonds_sent","sent_diamonds","total_sent","diamonds_received","total_diamonds_received","received_diamonds","total_received","family_name","familyName","family","family_id","familyId","family_info")
    for(key in keys)if(full.has(key)&&full.opt(key)!=JSONObject.NULL)merged.put(key,full.opt(key))
    val nested=full.optJSONObject("stats")?:full.optJSONObject("statistics")?:full.optJSONObject("profile_stats")
    if(nested!=null)for(key in keys)if(nested.has(key)&&nested.opt(key)!=JSONObject.NULL)merged.put(key,nested.opt(key))
    val familyObject=full.optJSONObject("family")?:full.optJSONObject("family_info")?:nested?.optJSONObject("family")?:nested?.optJSONObject("family_info")
    if(familyObject!=null){
     val familyName=familyObject.optString("name").takeIf{it.isNotBlank()&&it!="null"}?:familyObject.optString("family_name").takeIf{it.isNotBlank()&&it!="null"}
     if(familyName!=null)merged.put("family_name",familyName)
    }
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
    intArrayOf(Color.rgb(255,214,196),Color.rgb(255,238,230),Color.WHITE,Color.WHITE,Color.WHITE)).apply{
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
  titleRow.addView(TextView(this).apply{text="🚨";textSize=13f;gravity=Gravity.CENTER;alpha=0.45f},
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
  header.addView(roomAvatar,LinearLayout.LayoutParams(dp(70),dp(70)))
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
  val familyObject=owner.optJSONObject("family")?:owner.optJSONObject("family_info")
   ?:owner.optJSONObject("family_data")?:owner.optJSONObject("family_membership")
  val family=owner.optString("family_name").takeIf{it.isNotBlank()&&it!="null"}
   ?:owner.optString("familyName").takeIf{it.isNotBlank()&&it!="null"}
   ?:familyObject?.optString("name")?.takeIf{it.isNotBlank()&&it!="null"}
   ?:familyObject?.optString("family_name")?.takeIf{it.isNotBlank()&&it!="null"}
   ?:owner.optJSONObject("data")?.optJSONObject("family")?.optString("name")?.takeIf{it.isNotBlank()&&it!="null"}
  val familyRole=(owner.optString("family_role").ifBlank{owner.optString("familyRole")}.ifBlank{owner.optString("role")}.ifBlank{familyObject?.optString("role").orEmpty()}).lowercase()
  val isFamilyLeader=owner.optBoolean("is_family_owner")||owner.optBoolean("is_family_leader")||owner.optBoolean("family_owner")||familyObject?.optBoolean("is_owner")==true||familyObject?.optBoolean("is_leader")==true||familyRole in listOf("owner","leader","founder","admin","captain","قائد","مؤسس","مالك")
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
   else {
    val ribbon=LinearLayout(this).apply{
     orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;layoutDirection=View.LAYOUT_DIRECTION_LTR
     setPadding(dp(7),dp(4),dp(12),dp(4))
     background=GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
      intArrayOf(Color.rgb(255,220,151),Color.rgb(224,137,66),Color.rgb(174,76,57))).apply{
       cornerRadius=dp(7).toFloat();setStroke(dp(1),Color.rgb(205,151,75))
      }
     elevation=dp(2).toFloat()
    }
    ribbon.addView(TextView(this).apply{
     text="♛";textSize=18f;gravity=Gravity.CENTER;setTextColor(Color.rgb(255,246,211))
     background=GradientDrawable().apply{shape=GradientDrawable.OVAL;setColor(Color.rgb(139,62,48));setStroke(dp(1),Color.rgb(255,221,150))}
    },LinearLayout.LayoutParams(dp(27),dp(27)).apply{marginEnd=dp(7)})
    val familyText=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER_VERTICAL}
    familyText.addView(TextView(this).apply{
     text=family;textSize=13f;gravity=Gravity.CENTER_VERTICAL;setTextColor(Color.WHITE)
     typeface=android.graphics.Typeface.create("sans-serif-condensed",android.graphics.Typeface.BOLD)
     maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END
    },LinearLayout.LayoutParams(-2,-2))
    if(isFamilyLeader)familyText.addView(TextView(this).apply{
     text="قائد العائلة";textSize=9f;gravity=Gravity.CENTER_VERTICAL;setTextColor(Color.rgb(255,239,207))
     typeface=android.graphics.Typeface.DEFAULT_BOLD;maxLines=1
    },LinearLayout.LayoutParams(-2,-2))
    ribbon.addView(familyText,LinearLayout.LayoutParams(-2,-2))
    box.addView(ribbon,LinearLayout.LayoutParams(-2,dp(if(isFamilyLeader)40 else 34)))
   }
  }
  infoRow("علامة",false,false){box->plainValue(box,"دون علامة")}
  infoRow("موضوع",false,false){box->plainValue(box,roomTitle)}
  infoRow("إعلان",true,true,{Toast.makeText(this,"لا يوجد إعلان لهذه الغرفة",Toast.LENGTH_SHORT).show()}){_->}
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
  card.addView(header,LinearLayout.LayoutParams(-1,dp(26)))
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
  root.addView(avatar,FrameLayout.LayoutParams(dp(82),dp(82),Gravity.TOP or Gravity.CENTER_HORIZONTAL))
  if(member.optInt("svip_level",svipLevelsByUser[uid]?:0)==1){
   root.addView(ImageView(this).apply{
    setImageResource(R.drawable.svip1_gold_avatar_frame)
    scaleType=ImageView.ScaleType.FIT_XY
    isClickable=false
    isFocusable=false
    contentDescription="إطار SVIP 1"
   },FrameLayout.LayoutParams(dp(98),dp(98),Gravity.TOP or Gravity.CENTER_HORIZONTAL))
  }
  val nameLabel=label(name,18f,Color.rgb(28,29,33),true).apply{gravity=Gravity.CENTER;maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END}
  val accountLabel=label("ID: $account",12f,Color.rgb(137,140,146)).apply{gravity=Gravity.CENTER;includeFontPadding=false}
  card.addView(View(this),LinearLayout.LayoutParams(1,dp(8)))
  card.addView(nameLabel,LinearLayout.LayoutParams(-1,dp(28)))
  card.addView(accountLabel,LinearLayout.LayoutParams(-1,dp(20)))
  val svipLevel=member.optInt("svip_level",0).coerceIn(0,7)
  val levelColors=memberLevelColors(level)
  val badges=LinearLayout(this).apply{gravity=Gravity.CENTER;layoutDirection=View.LAYOUT_DIRECTION_LTR}
  val levelBadge=LinearLayout(this).apply{
   orientation=0;gravity=Gravity.CENTER
   setPadding(dp(12),dp(5),dp(12),dp(5))
   background=GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(levelColors[0],levelColors[1],levelColors[2])).apply{
    cornerRadius=dp(18).toFloat()
    setStroke(dp(1),levelColors[3])
   }
   val levelIcon=ImageView(this@RoomActivity).apply{
    setImageResource(R.drawable.ic_profile_level)
    setColorFilter(levelColors[4],PorterDuff.Mode.SRC_IN)
   }
   addView(levelIcon,LinearLayout.LayoutParams(dp(15),dp(15)).apply{marginEnd=dp(5)})
   addView(label(if(roomLevelOverride!=null) "Lv.$level" else "LV $level",12.5f,levelColors[4],true))
   if(roomLevelOverride!=null) contentDescription="مستوى الغرفة $level"
  }
  badges.addView(levelBadge)
  if(svipLevel in 1..7){
   // Same badge as chat and seats: metal pill + round "S" emblem, colour by SVIP tier.
   badges.addView(svipBadge(svipLevel,11f,27,false),LinearLayout.LayoutParams(-2,dp(27)).apply{marginStart=dp(6)})
  }
  val stats=LinearLayout(this).apply{
    orientation=LinearLayout.HORIZONTAL
    gravity=Gravity.CENTER
    // Same physical column positions as the full profile page.
    layoutDirection=View.LAYOUT_DIRECTION_LTR
    clipChildren=false
   }
   fun metric(value:String,title:String){
    val col=LinearLayout(this@RoomActivity).apply{orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER;setPadding(dp(4),0,dp(4),0)}
    col.addView(label(value,19f,Color.rgb(27,29,34),true).apply{typeface=android.graphics.Typeface.create("sans-serif-condensed",android.graphics.Typeface.BOLD);includeFontPadding=false},LinearLayout.LayoutParams(-2,dp(29)))
    col.addView(label(title,10.5f,Color.rgb(151,153,158)).apply{typeface=android.graphics.Typeface.create("sans-serif",android.graphics.Typeface.NORMAL);includeFontPadding=false},LinearLayout.LayoutParams(-2,dp(20)))
    stats.addView(col,LinearLayout.LayoutParams(0,dp(52),1f))
   }
   // Match the full profile statistics order exactly (left to right).
   metric(compactProfileCount(sent),"ألماس مرسل")
   metric(compactProfileCount(received),"ألماس مستلم")
   metric(compactProfileCount(followers),"متابعون")
   metric(compactProfileCount(fans),"معجبين")
   // Match the reference profile hierarchy: four statistics first, then level and SVIP badges.
   card.addView(stats,LinearLayout.LayoutParams(-1,dp(58)).apply{topMargin=dp(7);bottomMargin=dp(4)})
   card.addView(badges,LinearLayout.LayoutParams(-1,dp(32)).apply{topMargin=dp(3);bottomMargin=dp(5)})
   val familyName=member.optString("family_name").takeIf{it.isNotBlank()&&it!="null"}?:member.optString("familyName").takeIf{it.isNotBlank()&&it!="null"}?:member.optJSONObject("family")?.optString("name")?.takeIf{it.isNotBlank()&&it!="null"}?:member.optJSONObject("family_info")?.optString("name")?.takeIf{it.isNotBlank()&&it!="null"}
   if(familyName!=null){
    val familyTag=LinearLayout(this).apply{gravity=Gravity.CENTER;orientation=LinearLayout.HORIZONTAL;layoutDirection=View.LAYOUT_DIRECTION_RTL;setPadding(dp(12),dp(4),dp(12),dp(4));background=GradientDrawable().apply{setColor(Color.rgb(230,248,243));cornerRadius=dp(14).toFloat();setStroke(dp(1),Color.rgb(185,230,216))}}
    familyTag.addView(ImageView(this@RoomActivity).apply{setImageResource(R.drawable.ic_profile_family_color);scaleType=ImageView.ScaleType.FIT_CENTER},LinearLayout.LayoutParams(dp(15),dp(15)).apply{marginStart=dp(5)})
    familyTag.addView(label(familyName,11.5f,Color.rgb(35,145,111),true).apply{maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END})
    card.addView(familyTag,LinearLayout.LayoutParams(-2,dp(27)).apply{gravity=Gravity.CENTER_HORIZONTAL;bottomMargin=dp(10)})
   }else{card.addView(View(this),LinearLayout.LayoutParams(1,dp(8)))}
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
  val labels=listOf("إساءة أو ألفاظ غير لائقة","محتوى غير مناسب","انتحال شخصية","احتيال أو نصب","مضايقة أو تحرش","غش أو مخالفة القوانين","سلامة الأطفال: استغلال أو تعريض قاصر للخطر","سبب آخر")
  val keys=listOf("abuse","inappropriate_content","impersonation","fraud","harassment","cheating","child_safety","other")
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
    if((keys[selected]=="other" || keys[selected]=="child_safety") && note.length<5){
     details.error=if(keys[selected]=="child_safety")"اذكر تفاصيل مخالفة سلامة الأطفال (5 أحرف على الأقل)" else "اكتب تفاصيل السبب (5 أحرف على الأقل)"
     return@setOnClickListener
    }
    reportDialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled=false
    scope.launch{
     try{
      // Room member IDs may be public IDs/identifiers; resolve the canonical users.id UUID first.
      val profileResponse=withContext(Dispatchers.IO){AuthApi.get("/api/users/$reportedUserId",authToken)}
      if(profileResponse.status !in 200..299)throw Exception(profileResponse.body.optString("error","تعذر التحقق من حساب المستخدم"))
      val profile=profileResponse.body.optJSONObject("user")?:profileResponse.body
      val canonicalUserId=sequenceOf("id","user_id","uuid").map{profile.optString(it)}.firstOrNull{it.matches(Regex("(?i)^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$"))}
       ?:throw Exception("لم يعثر التطبيق على المعرّف الداخلي الصحيح لهذا الحساب")
      // The existing reports API accepts "abuse"; preserve a clear child-safety marker in details.
      val reportReason=if(keys[selected]=="child_safety")"abuse" else keys[selected]
      val reportDetails=if(keys[selected]=="child_safety")"CHILD_SAFETY: $note" else note
      val payload=JSONObject().put("reportedUserId",canonicalUserId).put("roomId",roomId).put("reason",reportReason).put("details",reportDetails)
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
    showRoomMessagesSheet(conversationId,name,userId)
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
 // ===================== In-room private messages =====================
 // A half-screen sheet (conversations list -> chat). The user never leaves the room and voice keeps running.
 private var dmDialog:android.app.Dialog?=null
 private var dmWatchJob:Job?=null
 private var dmUnreadDot:View?=null
 private var roomMessagesButton:View?=null
 private var roomMessagesToolbar:View?=null
 private var roomComposerPanel:LinearLayout?=null
 private fun dmPrefs()=getSharedPreferences("MariamLive",MODE_PRIVATE)
 private fun dmSignature(item:JSONObject):String=item.optString("id").ifBlank{item.optString("conversation_id")}+"|"+item.optString("last_message")
 private fun dmOtherOf(item:JSONObject):JSONObject?{
  val members=item.optJSONArray("members")?:return null
  var other:JSONObject?=null
  var hasMe=false
  for(i in 0 until members.length()){
   val m=members.optJSONObject(i)?:continue
   val uid=m.optString("user_id")
   if(uid==currentUserId)hasMe=true else if(uid.isNotBlank())other=m
  }
  return if(hasMe)other else null
 }
 private suspend fun dmFetchConversations():List<JSONObject>?{
  val result=withContext(Dispatchers.IO){AuthApi.get("/api/messages/conversations",authToken)}
  if(result.status !in 200..299)return null
  val rows=result.body.optJSONArray("conversations")?:return emptyList()
  val out=ArrayList<JSONObject>()
  for(i in 0 until rows.length()){
   val item=rows.optJSONObject(i)?:continue
   if(item.optString("type")!="direct")continue
   if(dmOtherOf(item)==null)continue
   out.add(item)
  }
  return out
 }
 private fun dmSeen():Set<String> = dmPrefs().getStringSet("room_dm_seen",null)?.toSet()?:emptySet()
 private fun dmSaveSeen(rows:List<JSONObject>){
  dmPrefs().edit().putStringSet("room_dm_seen",rows.map{dmSignature(it)}.toSet()).apply()
 }
 /** Red dot on the envelope when a conversation changed since the sheet was last closed. */
 private fun startDmWatch(){
  dmWatchJob?.cancel()
  dmWatchJob=scope.launch{
   while(isActive && !leaving){
    try{
     val rows=dmFetchConversations()
     if(rows!=null && dmDialog==null){
      if(!dmPrefs().contains("room_dm_seen")){
       dmSaveSeen(rows)
      }else{
       val seen=dmSeen()
       val unread=rows.any{val last=it.optString("last_message");last.isNotBlank() && last!="null" && dmSignature(it) !in seen}
       dmUnreadDot?.visibility=if(unread)View.VISIBLE else View.GONE
      }
     }
    }catch(e:CancellationException){throw e}catch(_:Exception){}
    delay(20000)
   }
  }
 }
 private fun dmMarkSeen(){
  scope.launch{
   try{
    val rows=dmFetchConversations()?:return@launch
    dmSaveSeen(rows)
    dmUnreadDot?.visibility=View.GONE
   }catch(e:CancellationException){throw e}catch(_:Exception){}
  }
 }
 private fun showRoomMessagesSheet(openId:String="",openName:String="",openUserId:String=""){
  dmDialog?.dismiss()
  val ink=Color.rgb(28,30,36)
  val muted=Color.rgb(132,136,144)
  val brand=Color.rgb(255,64,129)
  val dialog=android.app.Dialog(this)
  dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
  dmDialog=dialog
  val root=FrameLayout(this).apply{
   background=GradientDrawable().apply{setColor(Color.rgb(250,250,252));val r=dp(24).toFloat();cornerRadii=floatArrayOf(r,r,r,r,0f,0f,0f,0f)}
  }
  val page=FrameLayout(this)
  root.addView(page,FrameLayout.LayoutParams(-1,-1))
  var pageJob:Job?=null
  var showList:()->Unit={}
  var showChat:(String,String,String)->Unit={_,_,_->}
  fun handleBar():View=View(this).apply{background=GradientDrawable().apply{cornerRadius=dp(3).toFloat();setColor(Color.argb(60,0,0,0))}}
  fun sheetHeader(title:String,onBack:(()->Unit)?):LinearLayout{
   val bar=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;layoutDirection=View.LAYOUT_DIRECTION_RTL;setPadding(dp(14),dp(6),dp(14),dp(6))}
   if(onBack!=null)bar.addView(TextView(this).apply{text="→";textSize=22f;setTextColor(ink);gravity=Gravity.CENTER;isClickable=true;setOnClickListener{onBack()}},LinearLayout.LayoutParams(dp(36),dp(36)))
   bar.addView(label(title,17f,ink,true).apply{maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END;gravity=Gravity.CENTER_VERTICAL or Gravity.START},LinearLayout.LayoutParams(0,dp(36),1f).apply{marginStart=dp(6)})
   bar.addView(TextView(this).apply{text="✕";textSize=17f;setTextColor(muted);gravity=Gravity.CENTER;isClickable=true;setOnClickListener{dialog.dismiss()}},LinearLayout.LayoutParams(dp(36),dp(36)))
   return bar
  }
  showList={
   pageJob?.cancel()
   page.removeAllViews()
   val col=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
   col.addView(handleBar(),LinearLayout.LayoutParams(dp(38),dp(4)).apply{gravity=Gravity.CENTER_HORIZONTAL;topMargin=dp(8)})
   col.addView(sheetHeader("الرسائل",null),LinearLayout.LayoutParams(-1,-2))
   val box=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(12),dp(2),dp(12),dp(12))}
   col.addView(ScrollView(this).apply{isVerticalScrollBarEnabled=false;addView(box)},LinearLayout.LayoutParams(-1,0,1f))
   page.addView(col,FrameLayout.LayoutParams(-1,-1))
   box.addView(label("جارٍ التحميل...",13f,muted).apply{setPadding(0,dp(30),0,0)},LinearLayout.LayoutParams(-1,-2))
   pageJob=scope.launch{
    val rows=try{dmFetchConversations()}catch(e:CancellationException){throw e}catch(_:Exception){null}
    box.removeAllViews()
    if(rows==null){
     box.addView(label("تعذر تحميل الرسائل",13f,muted).apply{setPadding(0,dp(30),0,0)},LinearLayout.LayoutParams(-1,-2))
     return@launch
    }
    if(rows.isEmpty()){
     box.addView(label("💬  لا توجد محادثات بعد\nافتح ملف أي عضو واضغط مراسلة",13f,muted).apply{setPadding(0,dp(30),0,0)},LinearLayout.LayoutParams(-1,-2))
     return@launch
    }
    rows.forEach{item->
     val other=dmOtherOf(item)?:return@forEach
     val name=other.optString("display_name").takeIf{it.isNotBlank()&&it!="null"}?:other.optString("username","مستخدم")
     val preview=item.optString("last_message").takeIf{it.isNotBlank()&&it!="null"}?:"ابدأ المحادثة"
     val convId=item.optString("id").ifBlank{item.optString("conversation_id")}
     val userId=other.optString("user_id")
     val row=LinearLayout(this@RoomActivity).apply{
      orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;layoutDirection=View.LAYOUT_DIRECTION_RTL
      setPadding(dp(10),dp(9),dp(10),dp(9));isClickable=true
      background=GradientDrawable().apply{cornerRadius=dp(16).toFloat();setColor(Color.WHITE)}
      setOnClickListener{if(convId.isNotBlank())showChat(convId,name,userId)}
     }
     val avatarFrame=FrameLayout(this@RoomActivity)
     avatarFrame.addView(TextView(this@RoomActivity).apply{
      text=name.take(1).uppercase();textSize=18f;typeface=android.graphics.Typeface.DEFAULT_BOLD;gravity=Gravity.CENTER;setTextColor(Color.WHITE)
      background=GradientDrawable().apply{shape=GradientDrawable.OVAL;setColor(brand)}
     },FrameLayout.LayoutParams(-1,-1))
     val img=ImageView(this@RoomActivity).apply{
      scaleType=ImageView.ScaleType.CENTER_CROP
      background=GradientDrawable().apply{shape=GradientDrawable.OVAL;setColor(Color.TRANSPARENT)}
      clipToOutline=true
     }
     avatarFrame.addView(img,FrameLayout.LayoutParams(-1,-1))
     val avatarUrl=other.optString("avatar_url")
     if(avatarUrl.startsWith("https://"))loadAvatarInto(img,avatarUrl)
     row.addView(avatarFrame,LinearLayout.LayoutParams(dp(46),dp(46)))
     val details=LinearLayout(this@RoomActivity).apply{orientation=LinearLayout.VERTICAL;layoutDirection=View.LAYOUT_DIRECTION_RTL;setPadding(dp(12),0,0,0)}
     details.addView(TextView(this@RoomActivity).apply{text=name;textSize=14.5f;typeface=android.graphics.Typeface.DEFAULT_BOLD;setTextColor(ink);maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END})
     details.addView(TextView(this@RoomActivity).apply{text=preview;textSize=12f;setTextColor(muted);maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END},LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(3)})
     row.addView(details,LinearLayout.LayoutParams(0,-2,1f))
     box.addView(row,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(8)})
    }
   }
  }
  showChat={convId,name,_->
   pageJob?.cancel()
   page.removeAllViews()
   val col=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
   col.addView(handleBar(),LinearLayout.LayoutParams(dp(38),dp(4)).apply{gravity=Gravity.CENTER_HORIZONTAL;topMargin=dp(8)})
   col.addView(sheetHeader(name){showList()},LinearLayout.LayoutParams(-1,-2))
   val msgs=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(12),dp(4),dp(12),dp(8))}
   val sv=ScrollView(this).apply{isVerticalScrollBarEnabled=false;addView(msgs)}
   col.addView(sv,LinearLayout.LayoutParams(-1,0,1f))
   val inputRow=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;layoutDirection=View.LAYOUT_DIRECTION_LTR;setPadding(dp(10),dp(6),dp(10),dp(10))}
   val sendBtn=TextView(this).apply{
    text="➤";textSize=16f;gravity=Gravity.CENTER;setTextColor(Color.WHITE);isClickable=true
    background=GradientDrawable().apply{shape=GradientDrawable.OVAL;setColor(brand)}
   }
   val input=EditText(this).apply{
    hint="اكتب رسالة...";textSize=14f;setTextColor(ink);setHintTextColor(muted);maxLines=4
    setPadding(dp(14),dp(8),dp(14),dp(8))
    background=GradientDrawable().apply{cornerRadius=dp(20).toFloat();setColor(Color.rgb(238,239,243))}
    inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
   }
   inputRow.addView(sendBtn,LinearLayout.LayoutParams(dp(40),dp(40)).apply{marginEnd=dp(8)})
   inputRow.addView(input,LinearLayout.LayoutParams(0,-2,1f))
   col.addView(inputRow,LinearLayout.LayoutParams(-1,-2))
   page.addView(col,FrameLayout.LayoutParams(-1,-1))
   fun addBubble(text:String,mine:Boolean):View{
    val tv=TextView(this).apply{
     this.text=text;textSize=14.5f;setTextColor(if(mine)Color.WHITE else ink)
     setPadding(dp(13),dp(8),dp(13),dp(8));maxWidth=(resources.displayMetrics.widthPixels*0.74f).toInt()
     background=GradientDrawable().apply{cornerRadius=dp(18).toFloat();setColor(if(mine)brand else Color.rgb(236,238,242))}
    }
    val line=LinearLayout(this).apply{layoutDirection=View.LAYOUT_DIRECTION_LTR;gravity=if(mine)Gravity.END else Gravity.START;addView(tv)}
    msgs.addView(line,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(5)})
    return line
   }
   var lastSig=""
   fun render(rows:JSONArray){
    msgs.removeAllViews()
    for(i in 0 until rows.length()){
     val m=rows.optJSONObject(i)?:continue
     addBubble(m.optString("content"),m.optString("sender_id")==currentUserId)
    }
    sv.post{sv.fullScroll(View.FOCUS_DOWN)}
   }
   pageJob=scope.launch{
    while(isActive){
     try{
      val result=withContext(Dispatchers.IO){AuthApi.get("/api/messages/$convId",authToken)}
      if(result.status in 200..299){
       val rows=result.body.optJSONArray("messages")?:JSONArray()
       val sig=rows.toString()
       if(sig!=lastSig){lastSig=sig;render(rows)}
      }
     }catch(e:CancellationException){throw e}catch(_:Exception){}
     delay(3000)
    }
   }
   var sending=false
   sendBtn.setOnClickListener{
    val text=input.text.toString().trim()
    if(text.isBlank() || sending)return@setOnClickListener
    if(text.length>5000){Toast.makeText(this,"الرسالة طويلة جداً",Toast.LENGTH_SHORT).show();return@setOnClickListener}
    val temp=addBubble(text,true)
    sv.post{sv.fullScroll(View.FOCUS_DOWN)}
    input.setText("")
    sending=true
    scope.launch{
     try{
      val r=withContext(Dispatchers.IO){AuthApi.post("/api/messages/$convId",JSONObject().put("content",text),authToken)}
      sending=false
      if(r.status in 200..299){
       val res=withContext(Dispatchers.IO){AuthApi.get("/api/messages/$convId",authToken)}
       if(res.status in 200..299){val rows=res.body.optJSONArray("messages")?:JSONArray();lastSig=rows.toString();render(rows)}
      }else{
       msgs.removeView(temp)
       if(input.text.isNullOrBlank())input.setText(text)
       Toast.makeText(this@RoomActivity,r.body.optString("error","تعذر إرسال الرسالة"),Toast.LENGTH_SHORT).show()
      }
     }catch(e:CancellationException){throw e}
     catch(_:Exception){
      sending=false
      msgs.removeView(temp)
      if(input.text.isNullOrBlank())input.setText(text)
      Toast.makeText(this@RoomActivity,"تعذر الاتصال بالخادم",Toast.LENGTH_SHORT).show()
     }
    }
   }
  }
  dialog.setContentView(root)
  dialog.setOnDismissListener{
   pageJob?.cancel()
   if(dmDialog===dialog)dmDialog=null
   dmMarkSeen()
  }
  if(openId.isNotBlank())showChat(openId,openName,openUserId) else showList()
  dialog.show()
  dialog.window?.apply{
   setBackgroundDrawableResource(android.R.color.transparent)
   setLayout(-1,(resources.displayMetrics.heightPixels*0.5f).toInt())
   setGravity(Gravity.BOTTOM)
   setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
   addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
   attributes=attributes.apply{dimAmount=0.4f}
  }
 }
 private fun showRoomTools(){
  val dialog=android.app.Dialog(this)
  val root=whiteSheetRoot()
  root.addView(label("أدوات الغرفة",18f,Color.rgb(28,30,36),true),LinearLayout.LayoutParams(-1,dp(30)))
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
  if(isOwner)addTool("خلفية الغرفة","تغيير الصورة والخلفية الظاهرة للجميع","image",Color.rgb(111,198,232)){openRoomBackgroundEditor()}
  addTool("الأعضاء","عرض المستمعين والمتحدثين وملفاتهم الشخصية","users",Color.rgb(255,120,180)){loadRoomMembers();showRoomMembers()}
  if(isOwner)addTool("المحظورون","إدارة قيود التعليقات والطرد وإلغائها","ban",Color.rgb(255,92,110)){showRoomModerationList()}
  val others=setOf("users","ban","image")
  fun section(title:String,list:List<RoomTool>){
   if(list.isEmpty())return
   if(title!="أدوات الغرفة")root.addView(label(title,15f,Color.rgb(34,36,42),true).apply{gravity=Gravity.RIGHT},LinearLayout.LayoutParams(-1,dp(32)))
   var line:LinearLayout?=null
   list.forEachIndexed{i,t->
    if(i%5==0){
     line=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;layoutDirection=View.LAYOUT_DIRECTION_RTL}
     root.addView(line,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(14)})
    }
    val cell=LinearLayout(this).apply{
     orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER_HORIZONTAL
     isClickable=true;isFocusable=true
     setOnClickListener{dialog.dismiss();t.action()}
    }
    pressEffect(cell)
    cell.addView(ImageView(this).apply{
     background=GradientDrawable().apply{shape=GradientDrawable.OVAL;setColor(Color.rgb(246,247,249))}
     setImageDrawable(VectorIcon(t.icon,Color.rgb(45,48,56),dp(22)))
     scaleType=ImageView.ScaleType.CENTER
    },LinearLayout.LayoutParams(dp(48),dp(48)))
    cell.addView(label(t.title,11f,Color.rgb(125,129,138),false).apply{maxLines=2;gravity=Gravity.CENTER;setPadding(0,dp(5),0,0)},LinearLayout.LayoutParams(-1,-2))
    line!!.addView(cell,LinearLayout.LayoutParams(0,-2,1f))
   }
   val rest=list.size%5
   if(rest!=0)repeat(5-rest){line!!.addView(View(this),LinearLayout.LayoutParams(0,1,1f))}
  }
  section("أدوات الغرفة",tools.filter{it.icon !in others})
  section("أدوات أخرى",tools.filter{it.icon in others})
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
  // Never let asynchronous room-state refreshes resurrect the mic while typing.
  micControl.visibility=if(composerExpanded)View.GONE else if(isSeated)View.VISIBLE else View.GONE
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
     override fun getView(position:Int,convertView:View?,parent:android.view.ViewGroup?):View{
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
 /** انكماش خفيف عند الضغط، بدون أن يلغي النقرة. */
 private fun pressEffect(v:View){
  v.setOnTouchListener{view,e->
   when(e.actionMasked){
    android.view.MotionEvent.ACTION_DOWN->view.animate().scaleX(0.93f).scaleY(0.93f).setDuration(80).start()
    android.view.MotionEvent.ACTION_UP,android.view.MotionEvent.ACTION_CANCEL->view.animate().scaleX(1f).scaleY(1f).setDuration(140).start()
   }
   false
  }
 }

 private fun showEndLiveDialog(){
  val dialog=android.app.Dialog(this)
  val box=LinearLayout(this).apply{
   orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER_HORIZONTAL
   setPadding(dp(24),dp(28),dp(24),dp(24))
   background=GradientDrawable().apply{cornerRadius=dp(22).toFloat();setColor(Color.WHITE)}
  }
  val faces=LinearLayout(this).apply{gravity=Gravity.CENTER}
  for(i in 0 until minOf(3,roomMembers.length())){
   val m=roomMembers.optJSONObject(i)?:continue
   val face=ImageView(this).apply{
    scaleType=ImageView.ScaleType.CENTER_CROP;clipToOutline=true
    background=GradientDrawable().apply{shape=GradientDrawable.OVAL;setColor(Color.rgb(225,228,233))}
    setImageDrawable(VectorIcon("user",Color.rgb(150,158,166),dp(28)))
   }
   val url=m.optString("avatar_url").ifBlank{m.optString("profile_image")}
   if(url.isNotBlank()&&url!="null")loadAvatarInto(face,url)
   faces.addView(face,LinearLayout.LayoutParams(dp(60),dp(60)).apply{if(i>0)leftMargin=dp(-18)})
  }
  box.addView(faces,LinearLayout.LayoutParams(-1,dp(62)))
  box.addView(label("${roomMembers.length()} مشاهد",13f,Color.rgb(130,134,142),false).apply{gravity=Gravity.CENTER},LinearLayout.LayoutParams(-1,dp(36)))
  box.addView(label("هل أنت متأكد من أنك تريد إنهاء البث؟",15f,Color.rgb(34,36,42),false).apply{gravity=Gravity.CENTER},LinearLayout.LayoutParams(-1,dp(58)))
  fun button(title:String,filled:Boolean,onClick:()->Unit){
   val b=TextView(this).apply{
    text=title;textSize=15f;gravity=Gravity.CENTER
    setTextColor(if(filled)Color.WHITE else Color.rgb(34,36,42))
    background=(if(filled)GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,intArrayOf(Color.rgb(46,230,212),Color.rgb(0,208,228)))
     else GradientDrawable().apply{setStroke(dp(1),Color.rgb(205,208,214))}).apply{cornerRadius=dp(24).toFloat()}
    setOnClickListener{dialog.dismiss();onClick()}
   }
   pressEffect(b)
   box.addView(b,LinearLayout.LayoutParams(-1,dp(48)).apply{topMargin=dp(8)})
  }
  button("استمر",true){}
  button("إنهاء البث",false){closeRoomNow()}
  dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
  dialog.setContentView(box)
  box.alpha=0f;box.scaleX=0.9f;box.scaleY=0.9f
  dialog.show()
  box.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(220).setInterpolator(android.view.animation.DecelerateInterpolator()).start()
  dialog.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
  dialog.window?.setLayout((resources.displayMetrics.widthPixels*0.89f).toInt(),-2)
 }

 private fun leaveRoom(){
  if(leaving)return
  if(isOwner){
   showEndLiveDialog()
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
     // يمسح كل شاشات الغرفة المتراكمة حتى لا يرجع إليها.
     startActivity(Intent(this@RoomActivity,HomeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
     finish()
    }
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
     gravity=Gravity.CENTER_VERTICAL or Gravity.RIGHT;maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END    },LinearLayout.LayoutParams(0,-1,1f).apply{marginStart=px(10);marginEnd=px(10)})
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
  dmWatchJob?.cancel();dmDialog?.dismiss();dmDialog=null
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
   "minimize"->{
    c.drawLine(7f,25f,14f,18f,pw);c.drawLine(8f,18f,14f,18f,pw);c.drawLine(14f,18f,14f,24f,pw)
    c.drawLine(25f,7f,18f,14f,pw);c.drawLine(18f,8f,18f,14f,pw);c.drawLine(18f,14f,24f,14f,pw)
   }
   "menu"->{c.drawLine(7f,9f,25f,9f,pw);c.drawLine(7f,16f,25f,16f,pw);c.drawLine(7f,23f,25f,23f,pw)}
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
private const val ROOM_SEAT_SCALE=0.82f
private const val ROOM_SEAT_TILE_HEIGHT_DP=90
private const val ROOM_SEAT_HORIZONTAL_MARGIN_DP=3
private const val ROOM_SEAT_VERTICAL_MARGIN_DP=2
private const val ROOM_SEAT_PHOTO_FRAME_DP=60
private const val ROOM_SEAT_AVATAR_STAGE_DP=70
private const val ROOM_SEAT_DECOR_FRAME_DP=76
private const val ROOM_SEAT_GRID_TOP_MARGIN_DP=0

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
  level>=6->ChatBubbleTheme(Color.argb(100,0,0,0),Color.argb(100,0,0,0),Color.rgb(255,226,151),Color.rgb(206,64,40),noGlow,false,
   Color.rgb(255,190,160),Color.rgb(255,232,170), Color.rgb(122,16,42),Color.rgb(206,64,40),Color.rgb(255,226,151),badgeText)
  level>=4->ChatBubbleTheme(Color.argb(100,0,0,0),Color.argb(100,0,0,0),Color.rgb(255,215,120),Color.rgb(146,72,176),noGlow,false,
   Color.rgb(232,196,255),Color.rgb(255,226,150), Color.rgb(78,34,118),Color.rgb(146,72,176),Color.rgb(255,215,120),badgeText)
  level>=1->ChatBubbleTheme(Color.argb(100,0,0,0),Color.argb(100,0,0,0),Color.rgb(218,174,78),Color.rgb(112,76,35),noGlow,false,
   Color.rgb(255,226,150),Color.rgb(255,244,200), Color.rgb(73,52,27),Color.rgb(112,76,35),Color.rgb(218,174,78),badgeText)
  else->ChatBubbleTheme(Color.argb(100,0,0,0),Color.argb(100,0,0,0),Color.TRANSPARENT,Color.TRANSPARENT,noGlow,false,
   Color.rgb(96,226,232),Color.rgb(96,226,232), Color.rgb(60,60,60),Color.rgb(90,90,90),Color.rgb(200,200,200),Color.WHITE)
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
  gloss.shader=LinearGradient(0f,rect.top,0f,rect.top+rect.height()*0.55f,Color.argb(24,255,255,255),Color.argb(0,255,255,255),Shader.TileMode.CLAMP)
  stroke.strokeWidth=strokeW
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

    fun isTrustedImageUrl(raw: String): Boolean {
        val url = raw.trim()
        if (url.isEmpty() || url.length > 2048) return false
        val uri = try { URI(url) } catch (_: Exception) { return false }
        if (!"https".equals(uri.scheme, ignoreCase = true) || uri.userInfo != null) return false
        if (uri.port != -1 && uri.port != 443) return false
        if (!isTrustedHost(uri.host)) return false
        val path = (uri.path ?: "").lowercase()
        return path.endsWith(".png") || path.endsWith(".jpg") || path.endsWith(".jpeg") || path.endsWith(".webp")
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

    private suspend fun decode(file: File, key: String): SVGAVideoEntity =        suspendCancellableCoroutine { cont ->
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

/**
 * Real gift artwork for the picker and the room banner.
 * The six current gifts ship their artwork inside this file (small WebP, generated from the animations).
 * Other gifts use their catalog image_url (PNG/JPG/WEBP on a trusted host), cached on disk.
 */
object GiftThumbs {
    private val embedded: Map<String, String> = mapOf(
        "proud_lion_cliff_entry" to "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",
        "red_romance_entry" to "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",
        "ice_wolf_entry" to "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",
        "boss_lighter_entry" to "UklGRrohAABXRUJQVlA4WAoAAAAQAAAAnwAAnwAAQUxQSJoIAAAFDMVt20by/mMnaXP+I2ICyFQKysy5kSeCO0l5J8WSgXIpB4DkSFIiMqt7T0sLeGMCfzzgiwkYwBsLsEFbgAMYwIsfJmi1u92VESey52YX/YsIhgHQpmHuEKG7AXLbRoIkK6XLPzd/brqrXVX7jggIkuTGbTaSDx0JQC6ABUv5AM6b3gZFmKbDgEbRAcBOUQiDRTaKFAiTIiBSAJB0Cq7hysYNcpMBm75fG2gCaGRA6yJdG7/FLU3vhEMArWE4RMzVgN2EY2imgTAAA3T4IBBwAGEBzNSsASlMuIIwSBhRS1w34lEUjMjCmrzch42vb473ymmTBkjbCBOsRbEvxr4qXm8cWneH/XobhCgwDqo9xx9hDsKMbVGiaDsoFp02UkQBJChqSChmJMsEv7wRPgB4SEe7ikPpONFYHM4T3EkQ9BuJFwwsgzWdDM9DeglCFWkATEMmBQVAUFEOmlBEOYWPz8dHcdSZZiF6vbhVxImJLIEOgjISjWrnRxIhtDqLvEo4K2w55RjaMkw7wNl2sych6aE7V3ORWQqIH56LT7YECQXM9mzvHWNn4KAeUCrd8hqTITjC6hyplAgCBoFFVxchhyTw9QmwBRliCGFOhqm0Ro7frjNxd4oU/f5Z+MqkssCQyRncFwikAso4QS/iclHrhcOjreBSylkrkxMGx55U8f51rH9UBGoiHUfiamZkzpZnbHhYY8d67bwacthpvHvHN5y9B11jhkbBA1aLNBA6xTDROIlzLQ8rRKdfYbsrpacQyxypELAPzTuWqQQcmq3WEkWgkg7VSrpYiAt5S3JXAuDfDd8xADcXECgaXri3cyR84epwem/NBJo01T8oAnHHVyQfB36uqjXAchHldR811H07KikxrWz9fh2xTt2vuY/B2lMQsznoW6fxY8Fmq233O2Wif6oSuYEHSuCYOLZpOwWYpCMe7j8//G19BMzv13u/DG5jBvJ1IOdiqhmmwgr21gKGgMvHvHxS14sL0xT1mo4SeH4Sv4IIWr1vzAogIZGIMh9c7W2wCBFYZzWYp8YD0+MuJsbmtXfw5QhVNSdGCFLAbnSHWWyfzXW64LgAgakp2utGsznyg1PYBC/qvuAwRCfIamZOMzUxJuksarWK/Y6A0E464OQJ026jXEBFCszqahgiy6NAhxggukn1GpitXUPhNqpHrUcIAsJsFJxGtJEAjkorup2FovtE9HISAhDbrwANJUy8aWoceSjAA4MKRQtjL87TZN1HZrFzNOK4HF31SODI+lThnFTLpu6MGBA4h4pxE369Y0zcYDqKPww9B/1nED0D507nATeQfSpkN4dvJQM9mYflrzP5VubzIB7G2HjUphTCg70Q1k8D2ICRu8UbNm4WMffolBtXbOKiCWHvYUgMgcXQeMBpyItgiUm89URgQmNgsq6MHyzRMj/+SjHmlxCLS5knAx8Wcu6qaSSE39KESQfQ0K9xLNuvEAFIuz7XwuAJZtk7LcJp2dl1Mm+gm2b7PYlutVIQCiO1HDVDCsG75k5+UJSaECJt+PyDFg8w/zPy0iIRwp5U9Uwcpg/7Iaxp2y/UefyD7rjRHdTM5TH5VVC178YMRLsEF+fUb5ZHldHhvDmsePpzH3lM7mDM98PBAA2BO40/O28d7uKUUUQLVWYR8sOfw0Uil079bBbjGlSLsNyyWCNFzIliP+rHnA0wQ8berKj0E2BmOjQjn4lIjtvfXaa7b7OJaZaIZsOASpi5jjSVmzMaT9Nvd8H5b31gzLuZE90+V/qTxOsPiPaP4oKrjvNRr9CYHAe2QKIil82U6yew9HPgQFnT5qL5vDUxs9AoGvNhkqWTEYfhaqjZo6ryjUiHj5fTWq8xTqNRgHG7K4vRFdHc2qBkjG2eWPMVdjluxq9ybwqS+fnWFDX6D8FClWzGy6uFw/h/brLYwx0vTiHfss6cYDFtNprA6tkM7y2aK+Klwyk3jKSapaG5yqSlf4fzJij3RHkybwt5RzuWLr2YN7t8Uum7dmf8PA6HWaew6DbUtEbHp8EbrMtKc9nRmP4uNWzMKgk12sWN47dW5jqX9MxW0cu/qhHocc1avnNOKbNc9oxylNJ9phwBZv5Bkk+JWBQUEBuymUkJzr19rTlI/ITQbaeR6ZmsECRRmmUzsu4ffEot1PgbIzXCmJ5pUWdde4ZUQvqA/+WrlrbjtZfq1pP1PmJKOH0He4PAeaS6xePGLglnTIXd9T4w8maJYRNqor3G/2t2KT9zX0twljiFNHl5jnD44pFFtxKySCBz7N6Zm1OVsqj523NNg/081TP5E4U1iMBuRY+1WWhcgHn3yOTOdsMUbLdOUZyT69kcZJGd4YJzZpbetGgrIiZdps2M4TN6Yvf/kpUg9KQJDh7lRXzmYsv0N5XPxebrpPVEWhOO/Tm/iktXYZFReNfsZd7oMkh7WqxbumpAoY/ZvYJnEa4uZjo64spgS/M9dkm2VSIMjQ9LBE0yP++x6F4eWc0rrz5n4KJD5mWazfspd7ZLz44a4JiVGxuI/u72XsatA8SjHrdojcBYF2dhVWaq0Gmbmrp9j3Ga00xFPZeLc7U5Yn4aTtSi5mxn4l1HhyPNs2KKZpR0VyCirIh5AyrUBcfWMrk2xOSJ237nz36Cy6ox0MIEv5o9ONbVS7SYR94OQKNX5oh5L5nUbZ7+5/j0ZpyKwy76PA47vgq4h5uX/rGQrxdWRsNi8bMK/I/aaJCoGDsgq/473zfaOG6yqsSlHDZgCaXKzi60xbdpyxRR89H7dp7PNwnUSHPzovjQP5QVDdnpMZrAvCrkTH1JXWwihj0UquuH04it+K8Av9PAfEkM8LCkt/cbrjxuHl2DikgutdRaSn8qDRdL65H96COKbKYhEv8jICEsvaEyC7/mpzKkDVXdzN9/18F67vt1u+Qfskc+WGz+9HjAYitynvqH8ElWUDgg+hgAAHBhAJ0BKqAAoAA+eTKURySioiEsdc2AkA8JYgC0bhfYfpf++84bkXvB63cnPlel3b5+a3zYvN335DeksVj9Af4Dzl+JP5fwx/H/on9N/cv3U/u/uAZc+yrUv+W/h/+L/ifSnwb+SOoX+Xf0v/aeiv9b3gO5/7b0F/dr8B4AGr74P9gT+bf2f/s8jXQI/T/qt/5n/z83/6H/sv2p+A/+d/3XdgG9T9lwCz86+ywitHCr0GfBprz0ilwzhcSVmeoDT9yJOH107Lszxz1TcOV4CYew4Qh5qzE7BuLX59hLPPSGZb2WXI3vgXD/JMiA4BkgeokNbkGlrIZO07p4nM94ZiJn6z02fgz/VEXsTrUdSaaG1w45mzugSdRNHr/e73+UA46sVBdiwhd7biQBNtsXhFsMTNn/sHh7liXb1cmSaoINhYKueqC4T7WJSOaKQ6oKTOetv7HZl7V3HFixiJpaNJT1fRXh3b/wKSaySsy8vjcPzisV1WQXPfGy/0GMwU6R2uX8bnxRFUKjgy8IMUr7ezlKBWbP4OgaN5c5hdADHq07lHciVCfid+8wfcmC4ASH0vIw7HWu+weOyJA+4zWj/oqcL8Mx42haWpJaAy7wYEjyhcspvwlZ8pqtwO/UhffKV379VANZe6+edo3n20Uriou6AM3ju49KQ9OXhYQSRoCvGq/MXv7+ZZcN1l2CGvmWImSsWb8nhviOjNJvFCnSzkzlevAvW0Jv5dxuOWZWsHGZVjjgHg4ZhvuvQatuEVCTFgeiKdWqQOkebPlQveeUS4+h+tLuamMgipNfXRcw9ahMBbbcBitQtwAF3cazkw63ZSCoNkv8zl/DKrl2MCnX5Jt8ZjjaYwHoik8X/vtvce+PPvjv05kJmQMNQruz/llN/qkCqWDcpfRbddQfBoMhuaX9QGMkileLCTYCX35U8dTX60kaQj75BjLirIY7wvLLlbSpV7xc9jcjmuToE0IuKbmOT2sOuY02GcaTogq/OjeygOonCWeoxsLaAO6EEU780lB3CB8NZq32EXFvIORse6cM8BfoAP7dnTRO7ReQwQGbUIheLcSQV6RKLaQLqEr4+1nYt00O3URAbwQWVVakqGSDPlQBHBQRDLtYb5AABz+NNMXAQ0tENV9My5f4gGAFs/msN9FrfHd5cfhl44P2ev5GzsMv0woeIadJ8lUXt3fvLRwYjLDQFXNZgujG+wv0emRDMklHUNkCLftOtHj/Hg2uexN7VkFDGYzNVQAKvIdofpnWHcYVJqPIku11NKsh8ioBtUPmYrY+Mh56MdJK+K7NueTOLFjfNvRRdBq7TXrGIRRuF6eTlIaduzbfTm4EQTsyR+SFWojFW50PhNV/IvlGo6NlESlLhvicSqJEBtq7A1vKBEj1GF9bnm2HPgHNELCdDYDIQwmk4s1kcuEhAbwA/cKHTdcOFKRje1NfhQkceBX3PtQ48yvlq6sFaD+X7TZ0U2GwQ77SOG3Dz3INDpo54s9SPRpHecWSLIVZu2BclFbeG9rQCMHCjEs+Fn0V43YPQgMKwKyeiJFD5JTcPDGp5f2vqW4NLPhw2ua09c85GQn8xaYmx5Glec1a6UMKlCnFi70IleD7qOTybkNEhnYcgqwcmBrRwufzpjEP3EcDr6359RRin3XHCWCxkAZt1AJjHn+wK2EAh8TQIrClYq0y/PZSTrmluRSn3nQM7+QUAnD71P9eC6cikhzLHdeAyYDI/24YWAP5Nq/fjTKORLDns5ZauFg2RE/hfywPoQi/AStTuqCz+7BAWWhW6CAbbmB6tD0U3Ec+Rw9e3wpQbBPUf3l/lXqcoX7b1ELQ6E5gH+XeMJBK9FFaKnnuiSH+oHIxbeaMQvrO8TyYJ60a4XOvLEtIAdJuJZ/CwEOYI1+ZHmWrHjbfOP0isvOe4l1+3JXK1UJd8uvW6GGSEJBdpycej0pZvi79GBfn3AANf7bfLkUffhAHo6QdFbEW+HHG3uOCP5Ubq86LVfk4uBEMyR6o91Oa0YY5pDweRBcNhSpB9ErbveEiRWbadUVIXJ144pzQboUQoCmdaeTTyisS/tlb+Aod9rpMCA5+E+Mx93XbCkCWypddSFQguMoWZ5XtIO+3ScltIrfufTTahEp/irU3ZjsLg8LJwZtL22TuVk+AEAyHFOYgRtTPYMGMzef8MI8sD5xULZ2DGKmHKnTy735wWoikAgp0vOXcP1u2gZvcrTKi976xTGXg2knFbB9ppEyhp00/If1QZj/Y2qMMBOBvAztnZDF2wLjmjMPWSX9p3tx+yzz7aWQwNwitLO71aqv+se40L3kQmQDljcIZa/NHeXceYbMwI0GP+0J5Alq7OAEHF6AozMkGnTiFOFoj8iszIloWk0fScYyXF4M5sJdOUNJcwd06MjTFDK+II+adjBNuMmzEQBcJnedCg07s1VPQFlLCoSQgeXjpQ07xpy/qVgwgjwzE8RoWqFtaW47kDnhob+m/jeQM1e7ajz+F0ON61yYPCOMzIZP2wvZXLaAZndw5ok7UlIsX9lxjbvGv1jjGihMdPFKVqCi0+EB3jsj2VxUnEIH67wjlAvPonli3j7pRybHk8B59nanzmAxOVbQ6Kon1a/EVWj+nENV5+b2dMaiCd4ktfdReqOA1dFyMJxiLgq40T/WFDG3ckGP30zQySWtQsGXxQbNDEQiwXel7CS8JM59YwKXJBZbLPxSpLukk+tUggAgqGbMd6lYCi0iQxWhvdIPdhVUoPSZGLWMvcRBPogSHJjRCH7lxGqrn+kEUiAyIZZ5Yr9yHNv0ffANIjG7wwl9keesznS9xjJd8W8uCZAf//zMYzKUjV7e+bax7Lp2Mxfwpf++khNObgeUiJ1mm4nAl2rs4v8WBbnobCkDNA+/Ty/PSPSdKkNoG/SH+Hd7o0lTa5JvRhvgbt8C9GEYME0++bvxDeRu+XIn9u3fwAd4EgudpYBTu6QJ57An8mssv2OSbBPdPoZ4v4lnNP7CIYsf4YBMbeGvB1SbMP90/v0xJ+AnInLY8DdGq6/wuDW7eRFSSNf7hUHBMGkVO9FilgAUdz9DAzjJTlSgplSakCgxtDOfuSTvIk7/oo20+mCRXIAEPPkom5n+Mqa7NYnW4Dju4Wgas68WIxIttUMgOgtujnUK+v3U9wpoiOK4JWIc6UuFhEffKRLBbyae3MBaPVTL+XptNHL3JcSMwOtmavmQXGJBwLICewrPExkmHszA1Xkud/aGw7Uo5TQA4N0z+up0Dpi2RDvcbXqrN48loEL88qUV1QSWz10/QFMyO7HlHL/zsdb7o2DQshgUJWrvQtXNag9rccrqXJMOUBARemI72zcCNlYJHRJ2B0Q59ag50tnhrfzg9b/8xXG7n3E1EbUVMs8KnlblUUbq06cs8x0xpeIWjG/b0bbLo2oJhvbBL5o4VlPBjXWVDgCrsfaPdttDQtxn6al5UM78xfCgadHPCflOUeTKy/iyWZ5HyXs2G5OOQf+Im2CZPzfIye7WaBU0HQf3owLFVl4Aamc26RvFe+/ovqP/RdMon5JpMF/XCHxMOVZH6Nzb0Z36R+cDcvpiEBpPvrpi9naXWXq9UtoDuyyiTC9McbIgNt83nnfFD06MYtrCpAnyZkIetdF/5nDVkCIVP6vyNdPq7bglVb6eCgotAaEexrLK7UBP56CFwDG6BuHGfTKTxUFdtY2cz99gOATIP30vB8iAgL4Zhd+x00L8VI83YfW8XUiguuB5Nhg9CZl73O0BHLq5thdzSaRatnw8D2dMU1knbd9GehAvAZFAe53YGQcHtAqPtTjRe3uwQX26rd/KT95+g2T1uWtuneVWbv40xgajb5YvNdnMJxzcBO8V6PEw6zgay/0PkKcGTT4qyZCeSACYEChuQciv4yho+CVBuhWLQTx623js77dZdq1N9jAzw+jK1DdpWvC2ODFR2Bj/lOVlX3fx65SqUYuvIeHeF0vjx4Y6o0fcBvDUQ4eUzhIWQEp1iKtmaaLVALviz6eAnFcnsw8Xp55zq73zwat3vkMJBRjlm2rOqZy6gOWNgb+UMCCv1qE2drnLAV/DpuMBuV3gcUg4Gqf/Ge28bmVtfF7sJicMh0pdkK/+G7X98JFay2p9KMMNSwb2Q366NAbXMRndDMwq0rl3J0hcexOJYwEED/ALHg8p3NUBhr8/2rSY8wn1O5WL7mzUqPHV7k6b6JQIMjhdyLy0zhoKHRzUhWbz//Lb85//AfO5rMge8TfBYnie/5eOw1PZVqf6HQAkTJNU+iPa4DeCoXzyPjXPLvrcUBo0jxo2Ot4NaBTqG5/pkRJfWmSAgeIGfe5zJFHT07bMlrsk0yXjtZZPWcabUWbpJTFfCPEzQIj8dWsfEe2VKsHRhOX9KUUEFRuF7rKdXoxxi6V9/yrYPXLqflL7ms4PXH98u6brm8UBmsQv7OKbDw80PXLHlFECBxQQ8RlSi4Cj4xanQTgBRZbhFL1XhRkvwdz9FnEhd4NPihejAgMDIViLhNTZxvPAZf6vzPjxWuUkM/tIXdHN8jAazvqIdEVgjmf4C99cQFGTx4h5WN953FlDNitQcjep4h/PAmpNEUy0a/Jn7mzsrXMUw5ls7WwZ4Yp5P7/NXtyDCiF+YdUKWEmppVl5SJ64/e3vKetPstulq693KRkWDaYWDz+Vt6bb7KHJ+0FRbx6c18M0uEOh8iXQZqpyzBOsI9QAu032vwX+EK/EsiGljxbu/T3/rm69mMLUsk0xHybUMaCnA3O4yDU5M1FOND2M1tZlWkSJRyP4Q95/rJ5rCx4x0XTPLfp/DtPZ0x40v75qLCYxtCij2Gz/Rykw5wrYlkFD7IM7J57zArW/Gn+nm7MU53bwlRh1ObO3GgDO6ZLIw83Rof7l958ClUGodnSV52WDRWYjHGL8OirLBgzcKfFvPbaUo1v5w1OJcFa7XR3F/3n7aFQNQ/QXn6TrlzKJSWsqs+BU/6vjywsI6fHDxSWMZvnHxB+U2lZktGD8UUb9oZW4FMxCb43vxOJjU/V421Bg/b6h1Sgj1vZ/lFKgkD0mwkz+bxbJghHUKFcI1m6+anYoRlKqhUSLC6HOcDNtnd1B2Bd9+5xnjf5VtRtwV7pIO5Xz5Q7WoQUcyqQlhAJoM2WIjYn+qU31MHg6dJDgC1nZkp4UKVpXmU9usIkiIaLZIb/ZZUM+0pJyPh5AdsJauhI5eKNCnV+Tq0cXsYp81nuDE79j5W+BnJiDPXVmG43kxbC2kHWOcdZS8COUp1VtconV0ucK0jYAOWyNReE7nn1GEUdOkfay4p63gzHa5k4lTYivEg6O9q4g8UmO0T9um9NVXriE+OjmGX97OpIbNmcvgMAppAoFuajlFVhRhzARseA/PddKRIuRm+Ehh9GZHvWSHH6kbhU7AdA0qHW2GfdSoVr5QZE2kigZbCWO5W+/gTWuJQmNi7wwvJ3VYszIZ18X83oD4gjNZQVUrXmYM/Uz+DLCcSX3UD6VbgEObBb7egZ6TU5Nfgez2ORxm9KTc12mSoz0/E5bRLU18CpsMNtNjQo/7hqQLImDtErb5V9ydmydgcmYiKr+TxNLNrkG1Wq0euiqSd/653Ko98J+Ynm5dr9MiiIbFZH4alOxWG/mHIik1Z1bcwxtKY0CcnZk6VHzVzmy8E9nULMilmxXI3Tb0Qwh0lE1nenfB7ftO1/iayS96MK4MEOoPk5a2nYR4x+BYbUgJJtrwmwK0COihcLzETUlO/LUMe92dJZHPwNKTgi1wKcFlv5d0/g0xFvC+BifXPnNtRMhE35NWb/fxOlA4YZTBe6qwKPT8Sp84hgoUJ/tmfZdfu013HEn0p31EJyhpk40E2DC0AWi9ElgkKJ90EMMwQn7X65vuim+XBaSADgdMS25U+R0Zw22TFx4tUj2uUTnIpL9sTVV52GAXVfuFokAij//XtxD81gW1MtE1lcOOh+U3SH+vqt0xmMI79IWPSxCj6AGA73pgPPo4uRG7gRQjD/hI3IYBwtPyj3QZYGr7DLGMuSets041ejUSg+y1vtwVeoUnYGUnoTOIXbnJtVz/WV6cq0nxNQTyM39wDH7lqiNV0LZdFbP5YeQcM8uCQNI+xCXPT3iZVQ7j2PpF2lmhF8PKFjOvXbXLmOmQwbAg6GSxEOM4TLxShhgCW5zFU2xJJcHNird2ad0rO7iS6JWAYdfLUQt4tlEogk4V7IdXjvLB/mcGzVYjx/PGctkMW0cFWj3GE7KY29f7t+42jlLzTa+auQo2LHrEpMErOFsFFlXvfL46GAQHJhjj5VrXXe+tf0umsW5teT/w7ZEWn0lFI99AaZqg3ei2OaovsOImttF94syi82vZUgqLfLMsgJ4Di6TyQn9TudosxBz7pN/WYavuy+CSYBpzL8fzFHVTLS/n/jzjX+GoId7m80OwcX27A8hulypsxIugNEAFftKwVehHOWb/qzSGT9bFa6AXynBf5iVGsgdZcTHtNNjDeRMzUa8OKA4Pi9rRdIBgrCmaJ6vRFhrNXSSx2W+8M3VSqXCL/sooD1f9LbVD03xjDXLkmABypK1V111Xqey/5Z/unSDk11oYMUIkXAshbNfRlTMHdL2bSge2mPGD+6jJOLYYYKe/bYw6JqzAwn5mSYx5g5G91T/JvCL/svKbDBs4SUkQfyj+VTi25Co8JGYnQas7/MpWykIpwm5gDL9tqHTJWvTPJ6QiZqIVqY4BnIER+rkcaybqTyyDZRbaf8REKsFObKf4oszBY2vM6TTrq5sYu3pijdXdtV25grzKSF7il41g33l6hqbvhZ1yaQBIlolUATKiGJ/hlI4ejra1gHBYz9JoJ4/hqnbrVLnMmFSLXfFt7b9aSFCRNZUh8G5mI5Tp2Y+lDmfAR2P/I5SLe/3WFIEPxZ0mNAraWoJFkqXldOvIvaZAFbN4RfLPys6MJamcHGOZp6ykUWhCJVIs58mE2We4HnrbLeKQuiGkHiYndTS1ETiqQ2yj6bGTnL+PdfqCBYJvzPT1C+51zwCh4yIYtKHhr0bKHh7aaZj0ZjrsI5ExpDk1T4vzEy1Qb5omjEqFyohhWGvxK4CLcP8V7ak2QZqBW59EQX6ZoJCtgi8FdTa5R6/n/gg4UveLFBEfjY3tjwjT+e6Ipnc6uXWZMMYzPLVicFT9MKsvCEXr1vdLK5Tkbc8wWCUAFNZdoZ0/+C+j1RYwjkoT7X4HVW97NxgA3AESK9gRAy8WcQlz/yyPE23h9hDoBmY45xoP3nJcNzdfO8n/ef7l8fwWROyZj+d8pDGE3OSEG93j2u90t//Il4ao7MNs0DT9KtWZoD4yUSy+ntmJlWVoqUwA4xRAcYFaQLOIdk22KA+NZKayJ00IcDD1gTK9NtZkz9TKFvyD5ei+4qbQ3zWMRKOEsRXmB2KCpg5aKpzdfOD1okQY/PCj4kO4JJVij53HXLwul8O5HBusb7TxczK1ROq3dVpWuNqjb6f2ZKQWcDc9zdqQ7IRB3xAy+XhdlwGjwRLKOwb+uyAmbVgabMUGXFx+ln+HyyAb6OcrVmniMAc+/+XGXCjWKSrrR0VdpboTc+PbUoo4KC7CvYxP70TrSHbDNMwleNPhzAJJRP5vGzieEasBLyLGvPl4KZgDUr1dgHG+U48IxdtgujhFRVAp++sUkMiLwvggu9P0lt3zbrLhLYH/+vCZDwdlQ3edBeQOB8yWauMHe7MjGD6xziovGSYdyYWRpXxFcG6AG3he2g/U5l2DaN2SINcDUsXhav/pdjY3s48+BCOQbcOaXGTHDz20mw+sNDTZ8u75UngUJswStRZW8LJK1sd36KG+SzHcPwtIjRV2S1fH2tkjevt3reew+5xul7T27S8isoqM2JD0r2AFMFGyjHEHAeTI4mi1U6tNWWeuv8ATE9eZ08auASVMUHU4RZtUJSX6ZbP98wcY9GgkQHTGXPsKMjBj12rkwhCstZADkzWvC+KhMaCpFpQ3xrWcXLGE1qeEJpS80eBrHT886yAI1Bop1+QNlVDaeYconBYb79hqjRfA6wkrxJB3vS3ARUbTBuJ56tWaMY4U1aa5pf5Fyi16HhCVZIHUWr/RncE2WZQyD/P3b4eMkS8QOXvCFjelT8Fg4AfzgtAiNZEOeDlp+bSw6P5dEk7acewb0OOROCX2C50LWl4yOx5pvtpVFg2XFliRyTZ/SLajOZH2uL//vmzuaD4Za/bVqSrdZAfKF7k0ymA7RSC6Vyra/T66bcjMIjEudZ69ZfRkAvcQq2AWybGpHwpoiNMPBNcFxh6HD05iCy7z4eESdqhcEp9v+apB2SioIHW/+hPtKT3ve3Rwj0xrErwX3OylzcmjzvPo0AX7grqspzxUFcxgnGaNGTz0fWhqDPQ+HRDpM0EGYxkzOUYY1MABBF/ks1p+dQxwcMFgJ//LhVP1MNsx2VTdEVtypz9rI4uiXHFDSp5mOzN2+iCa+uA7/KG26z6YJ54KG/4s1iHYHqFnDJd0t+D3eGMIbtl967jrQRLJbXI7djVKR1FKwF9e01aAAAA=",
        "gift_106" to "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",
        "golden_mandala_goddess_entry" to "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"
    )
    private val memory = android.util.LruCache<String, Bitmap>(32)

    fun bitmapFor(giftId: String): Bitmap? {
        memory.get(giftId)?.let { return it }
        val b64 = embedded[giftId] ?: return null
        val bytes = android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        memory.put(giftId, bmp)
        return bmp
    }

    /** Shows the artwork in [view]; calls [fallback] right away when nothing is available yet. */
    fun bind(view: ImageView, gift: Gift, scope: CoroutineScope, cacheDir: File, fallback: () -> Unit) {
        view.tag = gift.id
        val local = bitmapFor(gift.id)
        if (local != null) {
            view.setImageBitmap(local)
            return
        }
        val url = gift.imageUrl.trim()
        if (!GiftPolicy.isTrustedImageUrl(url)) {
            fallback()
            return
        }
        val cached = memory.get(url)
        if (cached != null) {
            view.setImageBitmap(cached)
            return
        }
        fallback()
        scope.launch(Dispatchers.IO) {
            val bmp = try {
                fetch(url, File(cacheDir, "gift_thumbs").apply { mkdirs() })
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
            if (bmp != null) {
                memory.put(url, bmp)
                withContext(Dispatchers.Main) { if (view.tag == gift.id) view.setImageBitmap(bmp) }
            }
        }
    }

    private fun fetch(url: String, dir: File): Bitmap? {
        val file = File(dir, GiftPolicy.cacheKey("thumb", url) + ".img")
        if (!file.isFile || file.length() == 0L) {
            val tmp = File(dir, file.name + ".tmp")
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8_000
                    readTimeout = 8_000
                }
                if (conn.responseCode !in 200..299) return null
                if (conn.url.protocol != "https" || !GiftPolicy.isTrustedHost(conn.url.host)) return null
                if (conn.contentLengthLong > 1024 * 1024) return null
                conn.inputStream.use { input ->
                    tmp.outputStream().use { out ->
                        val buf = ByteArray(8 * 1024)
                        var total = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            total += n
                            if (total > 1024 * 1024) return null
                            out.write(buf, 0, n)
                        }
                    }
                }
                if (!tmp.renameTo(file)) return null
            } finally {
                conn?.disconnect()
                if (tmp.exists()) tmp.delete()
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 256 && bounds.outHeight / (sample * 2) >= 256) sample *= 2
        return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
    }
}

/** Gray line icons for the composer toolbar: image, envelope, text-effects "T", heart. */
private class ComposerIconView(context:android.content.Context,private val kind:String):View(context){
 private val gray=Color.rgb(188,191,196)
 private val fill=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=gray;style=Paint.Style.FILL}
 private val line=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=gray;style=Paint.Style.STROKE;strokeCap=Paint.Cap.ROUND}
 private val knock=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=Color.WHITE;style=Paint.Style.FILL}
 override fun onDraw(c:Canvas){
  super.onDraw(c)
  val d=resources.displayMetrics.density
  c.save();c.translate(width/2f,height/2f);c.scale(d*0.72f,d*0.72f)
  line.strokeWidth=2.2f
  when(kind){
   "image"->{ // rounded photo with a sun and hills
    c.drawRoundRect(RectF(-14f,-10f,14f,10f),4f,4f,fill)
    c.drawCircle(-6f,-3f,2.6f,knock)
    val hill=Path().apply{moveTo(-14f,10f);lineTo(-4f,0f);lineTo(2f,6f);lineTo(7f,2f);lineTo(14f,9f);lineTo(14f,10f);close()}
    c.drawPath(hill,knock)
   }
   "mail"->{ // envelope
    c.drawRoundRect(RectF(-14f,-9f,14f,9f),3.5f,3.5f,fill)
    val flap=Path().apply{moveTo(-12f,-7f);lineTo(0f,2.5f);lineTo(12f,-7f)}
    line.color=Color.WHITE;line.strokeWidth=2f;c.drawPath(flap,line);line.color=gray
   }
   "textfx"->{ // speed lines + rounded "T" tag
    c.drawRoundRect(RectF(-4f,-9f,15f,9f),7f,7f,fill)
    val tp=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=Color.WHITE;textSize=15f;typeface=Typeface.DEFAULT_BOLD;textAlign=Paint.Align.CENTER}
    c.drawText("T",5.5f,5.2f,tp)
    c.drawLine(-14f,-6f,-8f,-6f,line);c.drawLine(-12f,0f,-8f,0f,line);c.drawLine(-14f,6f,-8f,6f,line)
   }
   "heart"->{
    val h=Path().apply{
     moveTo(0f,11f)
     cubicTo(-18f,-1f,-12f,-14f,-5f,-11f)
     cubicTo(-2f,-10f,0f,-7f,0f,-6f)
     cubicTo(0f,-7f,2f,-10f,5f,-11f)
     cubicTo(12f,-14f,18f,-1f,0f,11f);close()
    }
    c.drawPath(h,fill)
   }
  }
  c.restore()
 }
}

/** Grey smiley shown at the left edge of the input pill. */
private class ComposerSmileyDrawable(private val size:Int):Drawable(){
 private val p=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=Color.rgb(176,178,186);style=Paint.Style.FILL}
 private val k=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=Color.rgb(242,243,247);style=Paint.Style.STROKE;strokeCap=Paint.Cap.ROUND}
 override fun draw(c:Canvas){
  val s=size/32f
  c.save();c.scale(s,s)
  c.drawCircle(16f,16f,14f,p)
  val f=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=Color.rgb(242,243,247)}
  c.drawCircle(11f,13f,2.2f,f);c.drawCircle(21f,13f,2.2f,f)
  k.strokeWidth=2.4f
  c.drawArc(RectF(9f,10f,23f,24f),25f,130f,false,k)
  c.restore()
 }
 override fun getIntrinsicWidth()=size
 override fun getIntrinsicHeight()=size
 override fun setAlpha(a:Int){}
 override fun setColorFilter(cf:ColorFilter?){}
 @Suppress("OVERRIDE_DEPRECATION") override fun getOpacity()=PixelFormat.TRANSLUCENT
}

/** Paper-plane "send" arrow pointing left (RTL). Grey when empty, green when there is text. */
private class ComposerPlaneDrawable:Drawable(){
 private val p=Paint(Paint.ANTI_ALIAS_FLAG).apply{style=Paint.Style.FILL;strokeJoin=Paint.Join.ROUND;pathEffect=CornerPathEffect(3f)}
 var active=false
  set(v){field=v;invalidateSelf()}
 override fun draw(c:Canvas){
  val b=bounds;val s=minOf(b.width(),b.height())/40f
  p.color=if(active)Color.rgb(83,126,94) else Color.rgb(188,191,196)
  c.save();c.translate(b.exactCenterX(),b.exactCenterY());c.scale(s,s)
  val path=Path().apply{
   moveTo(-16f,0f);lineTo(14f,-12f);lineTo(8f,0f);lineTo(14f,12f);close()
  }
  c.drawPath(path,p)
  c.restore()
 }
 override fun setAlpha(a:Int){}
 override fun setColorFilter(cf:ColorFilter?){}
 @Suppress("OVERRIDE_DEPRECATION") override fun getOpacity()=PixelFormat.TRANSLUCENT
}

/** مقعد على شكل أريكة (أو قفل) مرسوم بدون صور. */
private class RoomSofaView(context:android.content.Context,private val locked:Boolean):android.view.View(context){
 private val p=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
 override fun onDraw(c:android.graphics.Canvas){
  val side=minOf(width,height)*0.62f
  c.save()
  c.translate((width-side)/2f,(height-side)/2f)
  c.scale(side/24f,side/24f)
  fun box(l:Float,t:Float,r:Float,b:Float,round:Float,color:Int){
   p.style=android.graphics.Paint.Style.FILL;p.color=color
   c.drawRoundRect(android.graphics.RectF(l,t,r,b),round,round,p)
  }
  if(locked){
   val gold=android.graphics.Color.rgb(255,205,105)
   p.style=android.graphics.Paint.Style.STROKE;p.strokeWidth=2.2f;p.color=gold
   c.drawArc(android.graphics.RectF(7.5f,3f,16.5f,15f),180f,180f,false,p)
   box(5f,10f,19f,21f,3f,gold)
   box(11f,13.5f,13f,17.5f,1f,android.graphics.Color.rgb(70,45,20))
  }else{
   c.scale(1.6f,1.6f,12f,12f)
   val soft=android.graphics.Color.argb(55,255,255,255)
   box(4.5f,2f,19.5f,17f,7f,soft)
   box(1f,10f,6f,19f,2.5f,soft)
   box(18f,10f,23f,19f,2.5f,soft)
   box(3f,14f,21f,20f,2f,soft)
   box(4f,19f,6.5f,22f,.8f,soft)
   box(17.5f,19f,20f,22f,.8f,soft)
   val plus=android.graphics.Color.argb(200,255,255,255)
   box(8f,11.5f,16f,12.5f,.5f,plus)
   box(11.5f,8f,12.5f,16f,.5f,plus)
  }
  c.restore()
 }
}

/** خلفية غروب مع ظل قباب ومآذن، مرسومة بالكود. */
private class DuskBackdrop:Drawable(){
 private val p=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
 override fun draw(c:android.graphics.Canvas){
  val w=bounds.width().toFloat()
  val h=bounds.height().toFloat()
  p.shader=android.graphics.LinearGradient(0f,0f,0f,h,
   intArrayOf(Color.rgb(138,121,128),Color.rgb(154,126,130),Color.rgb(176,134,128),Color.rgb(92,76,92)),
   floatArrayOf(0f,0.4f,0.72f,1f),android.graphics.Shader.TileMode.CLAMP)
  c.drawRect(0f,0f,w,h,p)
  p.shader=null
  // كل القياسات من عرض الشاشة حتى لا يتمدد الشكل
  val u=w/100f
  fun rect(l:Float,t:Float,r:Float,color:Int){p.color=color;c.drawRect(l*u,h-t*u,r*u,h,p)}
  fun dome(x:Float,base:Float,r:Float,color:Int){
   val y=h-base*u
   val path=android.graphics.Path().apply{
    moveTo((x-r*0.8f)*u,y)
    cubicTo((x-r*1.35f)*u,y-r*0.9f*u,(x-r*0.25f)*u,y-r*1.35f*u,x*u,y-r*1.9f*u)
    cubicTo((x+r*0.25f)*u,y-r*1.35f*u,(x+r*1.35f)*u,y-r*0.9f*u,(x+r*0.8f)*u,y)
    close()
   }
   p.color=color;c.drawPath(path,p)
   c.drawRect((x-0.25f)*u,y-(r*1.9f+4f)*u,(x+0.25f)*u,y-r*1.7f*u,p)
  }
  val far=Color.rgb(112,92,108)
  val near=Color.rgb(88,74,92)
  // المآذن
  for(x in floatArrayOf(6f,17f,47f,86f)){
   val top=if(x==6f||x==86f)62f else 48f
   rect(x-1.3f,top,x+1.3f,far)
   rect(x-2.2f,top*0.66f,x+2.2f,far)
   dome(x,top,2.4f,far)
  }
  // القبة الرئيسية وجوانبها
  rect(17f,30f,47f,near)
  rect(24f,39f,40f,near)
  dome(32f,39f,12f,near)
  dome(21f,30f,4.5f,near)
  dome(43f,30f,4.5f,near)
  rect(0f,13f,100f,near)
  // الأقواس
  p.color=far
  for(x in floatArrayOf(22f,32f,42f)){
   val half=if(x==32f)4.5f else 2.8f
   val tall=if(x==32f)20f else 13f
   c.drawRoundRect((x-half)*u,h-(13f+tall)*u,(x+half)*u,h-13f*u,half*u,half*u,p)
  }
 }
 override fun setAlpha(alpha:Int){p.alpha=alpha}
 override fun setColorFilter(filter:android.graphics.ColorFilter?){p.colorFilter=filter}
 @Deprecated("Deprecated in Java")
 override fun getOpacity():Int=android.graphics.PixelFormat.OPAQUE
}
