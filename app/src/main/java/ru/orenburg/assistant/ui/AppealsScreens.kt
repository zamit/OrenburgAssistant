package ru.orenburg.assistant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import ru.orenburg.assistant.data.Appeal

private fun typeStyle(type: String): Pair<Color, Color> = when (type) {
    "Свалка" -> C.Green to C.GreenL
    "Претензия" -> C.Amber to C.AmberL
    "ЖКХ" -> C.Violet to C.VioletL
    else -> C.Blue to C.BlueL
}

private fun typeIcon(type: String): ImageVector = when (type) {
    "Свалка" -> Icons.Rounded.DeleteOutline
    "Претензия" -> Icons.Rounded.WarningAmber
    "ЖКХ" -> Icons.Rounded.Home
    else -> Icons.Rounded.Speed
}

private fun statusColors(status: String): Pair<Color, Color> = when (status) {
    "Ответ дан" -> Color(0xFF137A3A) to C.GreenL
    "В работе" -> C.Amber to C.AmberL
    else -> C.Blue to C.BlueL
}

@Composable
fun AppealsScreen(onOpen: (String) -> Unit) {
    val state = LocalApp.current
    Column(Modifier.fillMaxSize()) {
        SubHeader("Мои обращения")
        if (state.appeals.isEmpty()) {
            Column(
                Modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)
            ) {
                Text("Обращений пока нет", fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = C.Ink)
                CenterText("Сообщите о свалке или решите вопрос ЖКХ с помощью ИИ — обращения появятся здесь.")
            }
        } else {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp).padding(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                state.appeals.forEach { a -> AppealRow(a) { onOpen(a.id) } }
            }
        }
    }
}

@Composable
private fun AppealRow(a: Appeal, onClick: () -> Unit) {
    val (fg, bg) = typeStyle(a.type)
    val (sfg, sbg) = statusColors(a.status)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White)
            .border(1.dp, C.Line, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(Modifier.size(46.dp).clip(RoundedCornerShape(15.dp)).background(bg), contentAlignment = Alignment.Center) {
            Icon(typeIcon(a.type), null, tint = fg, modifier = Modifier.size(24.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(a.title, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = C.Ink, lineHeight = 18.sp, maxLines = 2)
            Text("${a.id} · ${fmtDate(a.at)} · ${a.address}", fontSize = 12.sp, color = C.Muted, maxLines = 2)
        }
        Pill(a.status, sbg, sfg)
    }
}

@Composable
fun AppealDetailScreen(id: String, onBack: () -> Unit) {
    val state = LocalApp.current
    val a = state.appeals.firstOrNull { it.id == id }
    Column(Modifier.fillMaxSize()) {
        SubHeader("Обращение", onBack = onBack)
        if (a == null) {
            CenterText("Обращение не найдено", Modifier.padding(24.dp))
            return@Column
        }
        val (fg, bg) = typeStyle(a.type)
        val (sfg, sbg) = statusColors(a.status)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(40.dp).clip(RoundedCornerShape(13.dp)).background(bg), contentAlignment = Alignment.Center) {
                        Icon(typeIcon(a.type), null, tint = fg, modifier = Modifier.size(22.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(a.title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = C.Ink, lineHeight = 19.sp)
                        Text("${a.id} · ${fmtDate(a.at)}", fontSize = 12.5.sp, color = C.Muted)
                    }
                    Pill(a.status, sbg, sfg)
                }
                LabeledText("Адрес:", a.address)
                LabeledText("Исполнитель:", a.authority)
                LabeledText("Текст:", a.text)
                a.photo?.let { p ->
                    AsyncImage(model = p, contentDescription = null, contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().height(200.dp).clip(RoundedCornerShape(14.dp)))
                }
            }

            SectionTitle("Ход рассмотрения")
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                a.history.forEachIndexed { i, s ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(10.dp).clip(RoundedCornerShape(5.dp)).background(C.Blue))
                            if (i < a.history.lastIndex) {
                                Box(Modifier.size(width = 2.dp, height = 34.dp).background(C.Line))
                            }
                        }
                        Column {
                            Text(s.s, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = C.Ink)
                            Text(fmtDate(s.at), fontSize = 11.5.sp, color = C.Muted)
                        }
                    }
                }
            }
            CenterText("Если ответа нет дольше 30 дней — сообщите в чат, сформируем обращение в ГЖИ.", Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun LabeledText(label: String, value: String) {
    Column {
        Text(label, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = C.Muted)
        Text(value, fontSize = 13.5.sp, color = C.Ink, lineHeight = 19.sp)
    }
}
