package ru.orenburg.assistant.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.orenburg.assistant.R
import ru.orenburg.assistant.data.AppState
import java.util.Calendar

@Composable
fun HomeScreen(onGo: (String) -> Unit) {
    val state = LocalApp.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
        HeaderWithCrest("Оренбургская область")

        GreetingCard()

        StatsCard(state)

        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
            ActionCard(
                icon = Icons.Rounded.ReceiptLong, tint = C.Amber, tintBg = C.AmberL,
                title = "Квитанция под контролем",
                subtitle = "Сверка начислений, спорные строки, претензия",
                onClick = { onGo(R_RECEIPT) }
            )
            ActionCard(
                icon = Icons.Rounded.Speed, tint = C.Blue, tintBg = C.BlueL,
                title = "Передать показания счётчиков",
                subtitle = "Фото или ручной ввод",
                onClick = { onGo(metersRoute("ХВС")) }
            )
            ActionCard(
                icon = Icons.Rounded.DeleteOutline, tint = C.Green, tintBg = C.GreenL,
                title = "Сообщить о проблеме ЖКХ",
                subtitle = "Свалка, двор, крыша, отопление — обращение в УК или администрацию",
                onClick = { onGo(R_DUMP) }
            )
            ActionCard(
                icon = Icons.Rounded.Home, tint = C.Violet, tintBg = C.VioletL,
                title = "Решить проблему ЖКХ с помощью ИИ",
                subtitle = "Написать обращение или задать вопрос",
                onClick = { onGo(R_CHAT) }
            )
        }

        Spacer(Modifier.height(14.dp))
        CenterText(
            "Показания принимаются с 15 по 25 число каждого месяца.\nОренбуржье — территория возможностей",
            Modifier.fillMaxWidth().padding(horizontal = 16.dp)
        )
    }
}

@Composable
private fun GreetingCard() {
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    val hello = when (hour) {
        in 5..11 -> "Доброе утро!"
        in 12..17 -> "Добрый день!"
        else -> "Добрый вечер!"
    }
    Box(
        Modifier.padding(horizontal = 16.dp).fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF2B6FF0), Color(0xFF1B56D6), Color(0xFF1545B0))))
            .padding(horizontal = 20.dp, vertical = 20.dp)
    ) {
        Column {
            Text(hello, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
            Spacer(Modifier.height(6.dp))
            Text("Ваш комфорт —\nв наших руках", fontSize = 13.5.sp, color = Color.White.copy(alpha = 0.92f), lineHeight = 18.sp)
        }
        Image(
            painter = painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = null,
            modifier = Modifier.size(120.dp).align(Alignment.BottomEnd).padding(end = 4.dp).alpha(0.20f)
        )
    }
}

@Composable
private fun StatsCard(state: AppState) {
    val cal = Calendar.getInstance()
    val month = cal.get(Calendar.MONTH)
    val year = cal.get(Calendar.YEAR)
    val cnt = state.readings.count {
        val c = Calendar.getInstance().apply { timeInMillis = it.at }
        c.get(Calendar.MONTH) == month && c.get(Calendar.YEAR) == year
    }
    val open = state.appeals.count { it.status != "Ответ дан" }

    Column(
        Modifier.padding(horizontal = 16.dp, vertical = 14.dp).fillMaxWidth()
            .clip(RoundedCornerShape(20.dp)).background(Color.White)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(if (cnt > 0) Color(0xFF22B25B) else Color(0xFFCBD5E6)))
            Text(
                "Показания за ${monthName(month)} — ${if (cnt > 0) "передано $cnt" else "ещё не переданы"}",
                fontSize = 13.sp, color = Color(0xFF33465E)
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(if (open > 0) Color(0xFFF0A020) else Color(0xFFCBD5E6)))
            Text(
                "Обращения — ${if (open > 0) "$open в работе" else "нет активных"}",
                fontSize = 13.sp, color = Color(0xFF33465E)
            )
        }
    }
}

@Composable
fun ActionCard(
    icon: ImageVector, tint: Color, tintBg: Color,
    title: String, subtitle: String, onClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Color.White)
            .clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(13.dp)
    ) {
        Box(Modifier.size(46.dp).clip(RoundedCornerShape(15.dp)).background(tintBg), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(24.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = C.Ink, lineHeight = 18.sp)
            Text(subtitle, fontSize = 12.sp, color = C.Muted, modifier = Modifier.padding(top = 3.dp))
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Color(0xFFA8B6C9))
    }
}
