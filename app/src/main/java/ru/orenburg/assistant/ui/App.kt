package ru.orenburg.assistant.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.orenburg.assistant.R
import ru.orenburg.assistant.data.AppState

/* ---------- палитра ---------- */
object C {
    val Blue = Color(0xFF1D5FE0)
    val BlueD = Color(0xFF1447B3)
    val BlueL = Color(0xFFE9F1FE)
    val Green = Color(0xFF1E9E4A)
    val GreenL = Color(0xFFE8F6ED)
    val Violet = Color(0xFF6A5AE0)
    val VioletL = Color(0xFFEEECFD)
    val Amber = Color(0xFFB36B00)
    val AmberL = Color(0xFFFFF4E0)
    val Ink = Color(0xFF0E1B2E)
    val Muted = Color(0xFF6D7D93)
    val Line = Color(0xFFE6EDF8)
    val Bg = Color(0xFFF1F5FC)
}

/* ---------- контекст приложения ---------- */
val LocalApp = staticCompositionLocalOf<AppState> { error("AppState не предоставлен") }

/* ---------- маршруты (строковые ключи) ---------- */
const val R_HOME = "home"
const val R_DUMP = "dump"
const val R_CHAT = "chat"
const val R_APPEALS = "appeals"
const val R_PROFILE = "profile"
const val R_MORE = "more"
const val R_RECEIPT = "receipt"
const val R_ACCOUNTS = "accounts"

fun metersRoute(type: String = "ХВС") = "meters:$type"
fun appealRoute(id: String) = "appeal:$id"
fun accountRoute(id: String) = "account:$id"

private val TAB_ROUTES = setOf(R_HOME, R_APPEALS, R_ACCOUNTS, R_PROFILE, R_MORE)
// Нижняя панель с переходами показывается и на вложенных экранах «Проблема ЖКХ» и «Квитанция под контролем»
private val BAR_ROUTES = TAB_ROUTES + setOf(R_DUMP, R_RECEIPT)

@Composable
fun AppRoot(state: AppState) {
    var route by rememberSaveable { mutableStateOf(R_HOME) }
    var stack by remember { mutableStateOf(listOf<String>()) }

    fun go(next: String) {
        if (next == route) return
        stack = if (next in TAB_ROUTES) emptyList() else stack + route
        route = next
    }

    fun back() {
        route = stack.lastOrNull() ?: R_HOME
        stack = stack.dropLast(1)
    }

    // «Открыть обращение» из чата
    val pending = state.pendingOpenAppeal
    LaunchedEffect(pending) {
        if (pending != null) {
            go(appealRoute(pending))
            state.consumePendingOpen()
        }
    }

    CompositionLocalProvider(LocalApp provides state) {
        Scaffold(
            containerColor = C.Bg,
            bottomBar = {
                // панель есть и на вложенных экранах: проблема ЖКХ, квитанция, показания счётчиков, лицевой счёт
                if (route in BAR_ROUTES || route.startsWith("meters:") || route.startsWith("account:")) {
                    val current = when {
                        route.startsWith("meters:") || route.startsWith("account:") -> R_ACCOUNTS
                        else -> route
                    }
                    BottomBar(current = current, onSelect = { go(it) })
                }
            }
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                when {
                    route == R_HOME -> HomeScreen(onGo = ::go)
                    route.startsWith("meters:") -> MetersScreen(
                        initialType = route.removePrefix("meters:"), onBack = ::back
                    )
                    route == R_RECEIPT -> ReceiptScreen(onBack = ::back, onOpenAppeal = { go(appealRoute(it)) })
                    route == R_DUMP -> DumpScreen(onBack = ::back, onGo = ::go)
                    route == R_CHAT -> ChatScreen(onBack = ::back)
                    route == R_ACCOUNTS -> AccountsScreen(onOpen = { go(accountRoute(it)) })
                    route.startsWith("account:") -> AccountDetailScreen(
                        id = route.removePrefix("account:"), onBack = ::back, onGo = ::go
                    )
                    route == R_APPEALS -> AppealsScreen(onOpen = { go(appealRoute(it)) })
                    route.startsWith("appeal:") -> AppealDetailScreen(
                        id = route.removePrefix("appeal:"), onBack = ::back
                    )
                    route == R_PROFILE -> ProfileScreen()
                    route == R_MORE -> MoreScreen()
                }
            }
        }
    }
}

/* ---------- нижняя навигация ---------- */
@Composable
private fun BottomBar(current: String, onSelect: (String) -> Unit) {
    data class Item(val route: String, val label: String, val icon: ImageVector)
    val items = listOf(
        Item(R_HOME, "Главная", Icons.Rounded.Home),
        Item(R_APPEALS, "Обращения", Icons.Rounded.ReceiptLong),
        Item(R_ACCOUNTS, "Л/счета", Icons.Rounded.AccountBalanceWallet),
        Item(R_PROFILE, "Профиль", Icons.Rounded.PersonOutline),
        Item(R_MORE, "Ещё", Icons.Rounded.MoreHoriz)
    )
    NavigationBar(containerColor = Color.White, tonalElevation = 0.dp) {
        items.forEach { it ->
            NavigationBarItem(
                selected = current == it.route,
                onClick = { onSelect(it.route) },
                icon = { Icon(it.icon, null) },
                label = { Text(it.label, fontSize = 11.sp) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = C.Blue,
                    selectedTextColor = C.Blue,
                    indicatorColor = C.BlueL,
                    unselectedIconColor = Color(0xFF93A1B5),
                    unselectedTextColor = Color(0xFF93A1B5)
                )
            )
        }
    }
}

/* ---------- общие элементы ---------- */

/** Шапка подэкрана: стрелка назад + заголовок + правый слот. */
@Composable
fun SubHeader(title: String, onBack: (() -> Unit)? = null, right: (@Composable () -> Unit)? = null) {
    Row(
        Modifier.background(C.Bg).fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (onBack != null) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.size(38.dp).clip(CircleShape).background(Color.White).border(1.dp, C.Line, CircleShape)
            ) {
                Text("←", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color(0xFF33465E))
            }
        }
        Text(title, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = C.Ink,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (right != null) right()
    }
}

@Composable
fun HeaderWithCrest(title: String) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Image(
            painter = painterResource(R.drawable.ic_crest),
            contentDescription = null,
            modifier = Modifier.size(width = 32.dp, height = 36.dp)
        )
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.5.sp, fontWeight = FontWeight.ExtraBold, color = C.Ink, maxLines = 1)
            Text("Цифровой помощник", fontSize = 11.5.sp, color = C.Muted)
        }
    }
}

@Composable
fun Pill(text: String, bg: Color, fg: Color) {
    Text(
        text, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = fg,
        modifier = Modifier.clip(RoundedCornerShape(999.dp)).background(bg).padding(horizontal = 9.dp, vertical = 5.dp)
    )
}

@Composable
fun SectionTitle(text: String) {
    Text(text.uppercase(), fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF8A99AD),
        letterSpacing = 0.4.sp, modifier = Modifier.padding(top = 2.dp, start = 4.dp))
}

@Composable
fun CenterText(text: String, modifier: Modifier = Modifier) {
    Text(text, fontSize = 12.5.sp, color = C.Muted, lineHeight = 18.sp, textAlign = TextAlign.Center, modifier = modifier)
}

/** Форматирование даты «17 декабря». */
fun fmtDate(ts: Long): String {
    val months = listOf("января", "февраля", "марта", "апреля", "мая", "июня", "июля",
        "августа", "сентября", "октября", "ноября", "декабря")
    val cal = java.util.Calendar.getInstance().apply { timeInMillis = ts }
    return "${cal.get(java.util.Calendar.DAY_OF_MONTH)} ${months[cal.get(java.util.Calendar.MONTH)]}"
}

fun monthName(month: Int): String = listOf("январь", "февраль", "март", "апрель", "май", "июнь",
    "июль", "август", "сентябрь", "октябрь", "ноябрь", "декабрь")[month]
