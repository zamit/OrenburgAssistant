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
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.orenburg.assistant.data.Reading
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun readingDate(at: Long): String =
    SimpleDateFormat("dd.MM.yyyy, HH:mm", Locale("ru")).format(Date(at))

/* ---------- список лицевых счетов ---------- */

@Composable
fun AccountsScreen(onOpen: (String) -> Unit) {
    val state = LocalApp.current

    Column(Modifier.fillMaxSize()) {
        SubHeader("Лицевые счета")
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CenterText(
                "Выберите лицевой счёт, чтобы увидеть все поданные показания по типам счётчиков.",
                Modifier.fillMaxWidth()
            )

            if (state.accounts.isEmpty()) {
                CenterText("Лицевые счета не добавлены. Добавьте их в разделе «Профиль».")
            }

            state.accounts.forEach { a ->
                val list = state.readings.filter { it.acc == a.id }
                val last = list.maxByOrNull { it.at }
                val okCount = list.count { it.ok }
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White)
                        .clickable { onOpen(a.id) }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(C.BlueL),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Home, null, tint = C.Blue, modifier = Modifier.size(22.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text("Л/с ${a.id}", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = C.Ink)
                        Text(a.address, fontSize = 12.sp, color = C.Muted, lineHeight = 16.sp)
                        Text(
                            if (list.isEmpty()) "Показаний пока нет"
                            else "Показаний: ${list.size} · принято: $okCount · последнее ${last?.let { readingDate(it.at) } ?: "—"}",
                            fontSize = 11.5.sp, color = C.Muted, modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Color(0xFFB3C0D0), modifier = Modifier.size(22.dp))
                }
            }
        }
    }
}

/* ---------- лицевой счёт: все показания с группировкой по типам ---------- */

@Composable
fun AccountDetailScreen(id: String, onBack: () -> Unit, onGo: (String) -> Unit) {
    val state = LocalApp.current
    val account = state.accounts.firstOrNull { it.id == id }

    // порядок типов: как в METERS, затем любые нестандартные типы
    val mine = state.readings.filter { it.acc == id }
    val order = METERS.map { it.name } + mine.map { it.type }.distinct().filter { t -> METERS.none { it.name == t } }
    val grouped: List<Pair<String, List<Reading>>> =
        order.map { t -> t to mine.filter { it.type == t }.sortedByDescending { it.at } }

    Column(Modifier.fillMaxSize()) {
        SubHeader("Л/с $id", onBack = onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                account?.address ?: "Адрес не указан",
                fontSize = 13.sp, color = C.Muted, lineHeight = 18.sp
            )

            val total = state.readings.count { it.acc == id }
            if (total == 0) {
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White).padding(18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "По этому лицевому счёту показания ещё не подавались",
                        fontSize = 13.sp, color = C.Muted, textAlign = TextAlign.Center
                    )
                }
            }

            grouped.forEach { (type, list) ->
                val meter = METERS.firstOrNull { it.name == type }
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(type, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = C.Ink, modifier = Modifier.weight(1f))
                        Text("${list.size} показ.", fontSize = 11.5.sp, color = C.Muted)
                    }

                    if (list.isEmpty()) {
                        Text("Показания не подавались", fontSize = 12.5.sp, color = C.Muted)
                    } else {
                        list.forEachIndexed { i, r ->
                            if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(C.Line))
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    if (r.ok) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                                    null,
                                    tint = if (r.ok) Color(0xFF16A34A) else Color(0xFFD64532),
                                    modifier = Modifier.size(18.dp)
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(readingDate(r.at), fontSize = 12.sp, color = C.Muted)
                                    if (r.note.isNotBlank()) {
                                        Text(r.note, fontSize = 11.5.sp, color = C.Muted, lineHeight = 15.sp)
                                    }
                                }
                                Text(
                                    "${r.display()} ${r.unit}",
                                    fontSize = 15.sp, fontWeight = FontWeight.ExtraBold,
                                    color = if (r.ok) C.Ink else Color(0xFFD64532)
                                )
                            }
                        }
                    }

                    if (meter != null) {
                        Button(
                            onClick = { onGo(metersRoute(type)) },
                            modifier = Modifier.fillMaxWidth().height(44.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = C.BlueL)
                        ) {
                            Text("Подать показания «$type»", color = C.Blue, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
