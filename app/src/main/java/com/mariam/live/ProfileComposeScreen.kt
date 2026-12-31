package com.mariam.live

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import coil.compose.AsyncImage
import org.json.JSONObject
import java.text.NumberFormat
import java.util.Locale

private val ProfileInk = Color(0xFF141822)
private val ProfileMuted = Color(0xFF8F97A4)
private val ProfileLine = Color(0xFFEEF0F4)
private val ProfileGreen = Color(0xFF199B70)

@Composable
fun ProfileComposeScreen(
    data: JSONObject,
    isAdmin: Boolean,
    onAction: (String) -> Unit,
    onCopyId: () -> Unit,
    onEditProfile: () -> Unit
) {
    val name = data.optString("name").ifBlank { "جارٍ تحميل الملف الشخصي..." }
    val id = data.optString("id").takeUnless { it == "null" }.orEmpty()
    val level = data.optInt("level", 1).coerceAtLeast(1)
    val avatar = data.optString("avatarUrl").takeUnless { it == "null" }.orEmpty()
    val friends = data.optLong("friends", 0)
    val following = data.optLong("followers", 0)
    val fans = data.optLong("fans", 0)
    val visitors = data.optLong("visitors", -1)
    val coins = data.optLong("coins", 0)
    val diamonds = data.optLong("diamonds", 0)
    val svip = data.optInt("svipLevel", 0).coerceIn(0, 7)
    val number = NumberFormat.getInstance(Locale.US)

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme {
            Surface(color = Color.White, modifier = Modifier.fillMaxSize()) {
                Column {
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 22.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            Card(
                                shape = RoundedCornerShape(26.dp),
                                colors = CardDefaults.cardColors(containerColor = Color(0xFFD7FAF2)),
                                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 20.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Box(contentAlignment = Alignment.BottomEnd) {
                                        AsyncImage(
                                            model = avatar.ifBlank { null },
                                            contentDescription = "الصورة الشخصية",
                                            modifier = Modifier.size(104.dp).clip(CircleShape)
                                                .background(Color(0xFFE8F0EF))
                                        )
                                        Surface(
                                            color = ProfileGreen,
                                            shape = CircleShape,
                                            modifier = Modifier.size(34.dp).clickable { onEditProfile() }
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                AsyncImage(model = "file:///android_asset/profile-icons/edit.svg", contentDescription = "تعديل الملف الشخصي", modifier = Modifier.size(19.dp))
                                            }
                                        }
                                    }
                                    Spacer(Modifier.height(12.dp))
                                    Text(name, color = ProfileInk, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                                    Spacer(Modifier.height(5.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text("ID: $id", color = ProfileMuted, fontSize = 13.sp)
                                        Spacer(Modifier.width(7.dp))
                                        Text("نسخ", color = ProfileGreen, fontSize = 12.sp,
                                            modifier = Modifier.clickable { onCopyId() })
                                    }
                                    Spacer(Modifier.height(10.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        ProfilePill("LV $level", Color(0xFF253044))
                                        if (svip > 0) ProfilePill("SVIP $svip", Color(0xFF9A6420))
                                    }
                                    Spacer(Modifier.height(16.dp))
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                                        ProfileStat("الزوار", if (visitors < 0) "—" else number.format(visitors), null)
                                        ProfileStat("الأصدقاء", number.format(friends), "friends", onAction)
                                        ProfileStat("المتابَعون", number.format(following), "followers", onAction)
                                        ProfileStat("المعجبون", number.format(fans), "fans", onAction)
                                    }
                                }
                            }
                        }
                        item {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                WalletTile(
                                    modifier = Modifier.weight(1f),
                                    title = "عملات الشحن",
                                    amount = number.format(coins),
                                    icon = "coin",
                                    onClick = { onAction("coins") }
                                )
                                WalletTile(
                                    modifier = Modifier.weight(1f),
                                    title = "الألماس المكتسب",
                                    amount = number.format(diamonds),
                                    icon = "diamond",
                                    onClick = { onAction("diamonds") }
                                )
                            }
                        }
                        item {
                            SectionTitle("العضويات والخدمات")
                            ProfileResourceActionCard(
                                title = "عضوية SVIP",
                                subtitle = "المزايا والإطارات والتأثيرات",
                                iconRes = R.drawable.ic_profile_svip_gold,
                                onClick = { onAction("svip") },
                                premium = true
                            )
                            ProfileActionCard("العائلة", "إدارة العائلة والأعضاء", "family", { onAction("family") })
                            ProfileActionCard("المتجر", "الهدايا والمقتنيات", "store", { onAction("store") })
                            ProfileActionCard("مظهري", "إطارات وزخارف الملف الشخصي", "look", { onAction("look") })
                            ProfileActionCard("مركز الوكالة", "إدارة الوكالة والأرباح", "agency", { onAction("agency") })
                            ProfileActionCard("مركز المضيف", "إدارة نشاط البث", "host", { onAction("host") })
                            if (isAdmin) ProfileActionCard("لوحة الإدارة", "إدارة التطبيق", "admin", { onAction("admin") })
                        }
                        item {
                            SectionTitle("الألعاب")
                            Card(
                                modifier = Modifier.fillMaxWidth().clickable { onAction("games") },
                                shape = RoundedCornerShape(20.dp),
                                colors = CardDefaults.cardColors(containerColor = Color.White),
                                elevation = CardDefaults.cardElevation(1.dp)
                            ) {
                                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Image(
                                        painter = painterResource(R.drawable.ic_profile_gamepad_color),
                                        contentDescription = "الألعاب",
                                        modifier = Modifier.size(48.dp)
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text("الألعاب", color = ProfileInk, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                        Text("لودو • دومينو • عجلة الحظ • والمزيد", color = ProfileMuted, fontSize = 12.sp)
                                    }
                                    Text("‹", color = ProfileMuted, fontSize = 25.sp)
                                }
                            }
                        }
                        item {
                            SectionTitle("إعدادات وخدمات الحساب")
                            ProfileActionCard("الإعدادات", "إعدادات وأمان الحساب", "settings", { onAction("settings") })
                            ProfileResourceActionCard(
                                title = "سياسة الخصوصية",
                                subtitle = "طريقة حماية بياناتك واستخدامها",
                                iconRes = R.drawable.ic_profile_privacy_lock_color,
                                onClick = { onAction("privacy") }
                            )
                            ProfileActionCard("المساعدة والدعم", "تواصل مع الدعم", "help", { onAction("help") })
                            ProfileActionCard("أنشر", "مشاركة التطبيق", "share", { onAction("post") })
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ProfileCompactActionCard(
                                    modifier = Modifier.weight(1f),
                                    title = "سياسة الأطفال",
                                    iconRes = R.drawable.ic_profile_child_safety_color,
                                    onClick = { onAction("child_safety") }
                                )
                                ProfileCompactActionCard(
                                    modifier = Modifier.weight(1f),
                                    title = "تسجيل الخروج",
                                    iconRes = R.drawable.ic_profile_logout_color,
                                    onClick = { onAction("logout") }
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().background(Color.White).padding(horizontal = 8.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceAround,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BottomItem("الغرف", "nav_rooms", "rooms", onAction)
                        BottomItem("استكشاف", "nav_discover", "discover", onAction)
                        BottomItem("بث مباشر", "nav_live", "live", onAction)
                        BottomItem("دردشة", "nav_chat", "chat", onAction)
                        BottomItem("أنا", "nav_profile", "profile", onAction, selected = true)
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfilePill(label: String, color: Color) {
    Surface(color = color, shape = RoundedCornerShape(30.dp)) {
        Text(label, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
    }
}

@Composable
private fun ProfileStat(label: String, value: String, action: String?, onAction: (String) -> Unit = {}) {
    Column(
        modifier = Modifier.then(if (action != null) Modifier.clickable { onAction(action) } else Modifier),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(value, color = ProfileInk, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Spacer(Modifier.height(3.dp))
        Text(label, color = ProfileMuted, fontSize = 10.sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun WalletTile(modifier: Modifier, title: String, amount: String, icon: String, onClick: () -> Unit) {
    Card(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(2.dp)
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            AsyncImage(model = "file:///android_asset/profile-icons/$icon.svg", contentDescription = title, modifier = Modifier.size(42.dp))
            Spacer(Modifier.height(8.dp))
            Text(title, color = ProfileMuted, fontSize = 12.sp)
            Text(amount, color = ProfileInk, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        }
    }
}

@Composable
private fun SectionTitle(value: String) {
    Text(value, color = ProfileInk, fontSize = 17.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.fillMaxWidth().padding(top = 5.dp, bottom = 3.dp), textAlign = TextAlign.Start)
}

@Composable
private fun ProfileResourceActionCard(
    title: String,
    subtitle: String,
    iconRes: Int,
    onClick: () -> Unit,
    premium: Boolean = false
) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = if (premium) Color(0xFF20232D) else Color.White),
        elevation = CardDefaults.cardElevation(2.dp)
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(painter = painterResource(iconRes), contentDescription = title, modifier = Modifier.size(42.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = if (premium) Color(0xFFFFD778) else ProfileInk, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text(subtitle, color = if (premium) Color(0xFFD4D5DA) else ProfileMuted, fontSize = 11.sp)
            }
            Text("‹", color = if (premium) Color.White else ProfileMuted, fontSize = 24.sp)
        }
    }
}

@Composable
private fun ProfileCompactActionCard(
    modifier: Modifier,
    title: String,
    iconRes: Int,
    onClick: () -> Unit
) {
    Card(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(2.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 13.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Image(painter = painterResource(iconRes), contentDescription = title, modifier = Modifier.size(38.dp))
            Text(
                title,
                color = if (title == "تسجيل الخروج") Color(0xFFD83B45) else ProfileInk,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun ProfileActionCard(title: String, subtitle: String, icon: String, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(1.dp)
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(icon, fontSize = 23.sp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = ProfileInk, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(subtitle, color = ProfileMuted, fontSize = 11.sp)
            }
            Text("‹", color = ProfileMuted, fontSize = 24.sp)
        }
    }
}

@Composable
private fun BottomItem(label: String, action: String, icon: String, onAction: (String) -> Unit, selected: Boolean = false) {
    Column(
        modifier = Modifier.clickable { onAction(action) }.padding(horizontal = 5.dp, vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AsyncImage(model = "file:///android_asset/profile-icons/$icon.svg", contentDescription = label, modifier = Modifier.size(25.dp))
        Text(label, color = if (selected) ProfileInk else ProfileMuted, fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
    }
}
