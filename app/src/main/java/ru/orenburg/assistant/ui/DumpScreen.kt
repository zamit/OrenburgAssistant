package ru.orenburg.assistant.ui

import android.Manifest
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import ru.orenburg.assistant.data.Appeal
import ru.orenburg.assistant.domain.Geo
import java.util.Locale

private val PROBLEM_TYPES = listOf(
    "Свалка / мусор",
    "Неубранный двор",
    "Протечка кровли",
    "Не работает отопление",
    "Нет горячей воды",
    "Аварийный дом",
    "Подтопление",
    "Другое"
)

private data class Recipient(val label: String, val full: String)

private val RECIPIENTS = listOf(
    Recipient("Управляющая компания", "УК «Комфорт-Сервис»"),
    Recipient("ГЖИ Оренбургской области", "Государственная жилищная инспекция Оренбургской области"),
    Recipient("Администрация города", "Управление благоустройства администрации г. Оренбурга"),
    Recipient("Региональный оператор ТКО", "Региональный оператор ТКО Оренбургской области")
)

/** Кому направить по умолчанию для выбранного типа проблемы. */
private fun defaultRecipient(problem: String): Int = when (problem) {
    "Свалка / мусор", "Подтопление" -> 2
    "Аварийный дом" -> 1
    else -> 0
}

@Composable
fun DumpScreen(onBack: () -> Unit, onGo: (String) -> Unit) {
    val state = LocalApp.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var photo by remember { mutableStateOf<Uri?>(null) }
    var problem by remember { mutableStateOf(PROBLEM_TYPES.first()) }
    var recipientIdx by remember { mutableStateOf(defaultRecipient(PROBLEM_TYPES.first())) }
    var address by remember { mutableStateOf("г. Оренбург, ул. Промысловая, 12") }
    var note by remember { mutableStateOf("") }
    var geoNote by remember { mutableStateOf("") }
    var locating by remember { mutableStateOf(false) }
    var sent by remember { mutableStateOf<Appeal?>(null) }

    // GPS → координаты → обратное геокодирование → строка «Местоположение»
    fun fillAddressByGps() {
        if (locating) return
        locating = true
        geoNote = "Определяем местоположение…"
        scope.launch {
            try {
                val loc = Geo.current(ctx)
                if (loc == null) {
                    geoNote = "Не удалось определить координаты — включите геолокацию или впишите адрес вручную"
                } else {
                    val a = Geo.address(ctx, loc.latitude, loc.longitude)
                    if (!a.isNullOrBlank()) {
                        address = a
                        geoNote = String.format(Locale.US, "Определено по GPS: %.5f, %.5f", loc.latitude, loc.longitude)
                    } else {
                        geoNote = String.format(
                            Locale.US, "Координаты: %.5f, %.5f — адрес не распознан, уточните вручную",
                            loc.latitude, loc.longitude
                        )
                    }
                }
            } catch (e: Exception) {
                geoNote = "Не удалось определить местоположение — впишите адрес вручную"
            }
            locating = false
        }
    }

    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) photo = uri
    }
    val askGeo = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (res.values.any { it }) fillAddressByGps()
        else geoNote = "Доступ к геолокации закрыт — укажите адрес вручную"
    }

    Column(Modifier.fillMaxSize()) {
        SubHeader("Сообщить о проблеме ЖКХ", onBack = onBack)

        val done = sent
        if (done == null) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Фото
                Box(
                    Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(22.dp))
                        .background(Color(0xFFDFE8F7)).border(1.dp, Color(0xFFD7E3F6), RoundedCornerShape(22.dp))
                        .clickable { pickPhoto.launch("image/*") }
                ) {
                    if (photo != null) {
                        AsyncImage(model = photo, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        Box(
                            Modifier.align(Alignment.BottomEnd).padding(12.dp)
                                .clip(RoundedCornerShape(999.dp)).background(Color(0xB30F1B2E)).padding(horizontal = 13.dp, vertical = 7.dp)
                        ) { Text("Изменить", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold) }
                    } else {
                        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Rounded.AddAPhoto, null, tint = Color(0xFF8FA6C6), modifier = Modifier.size(38.dp))
                            Text("Добавить фото", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color(0xFF3C506B), modifier = Modifier.padding(top = 8.dp))
                            Text("Свалка, двор, подъезд, крыша, труба", fontSize = 12.sp, color = C.Muted)
                        }
                    }
                }

                // Тип проблемы
                Text("Тип проблемы", fontSize = 12.5.sp, color = C.Muted, fontWeight = FontWeight.SemiBold)
                PROBLEM_TYPES.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { p ->
                            val on = p == problem
                            Box(
                                Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                                    .background(if (on) C.Blue else Color.White)
                                    .border(1.dp, if (on) C.Blue else C.Line, RoundedCornerShape(14.dp))
                                    .clickable { problem = p; recipientIdx = defaultRecipient(p) }
                                    .padding(horizontal = 10.dp, vertical = 11.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Text(
                                    p, fontSize = 12.5.sp,
                                    fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold,
                                    color = if (on) Color.White else C.Ink, maxLines = 2, lineHeight = 15.sp
                                )
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }

                // Местоположение
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White).padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Rounded.LocationOn, null, tint = C.Blue, modifier = Modifier.size(15.dp))
                            Text("Местоположение", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = C.Muted)
                        }
                        OutlinedTextField(
                            value = address, onValueChange = { address = it },
                            singleLine = true, modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Color(0xFFB9D0FB), unfocusedBorderColor = C.Line
                            )
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.clickable(enabled = !locating) {
                                askGeo.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                    )
                                )
                            }.padding(vertical = 2.dp)
                        ) {
                            if (locating) {
                                CircularProgressIndicator(color = C.Blue, strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
                            } else {
                                Icon(Icons.Rounded.MyLocation, null, tint = C.Blue, modifier = Modifier.size(15.dp))
                            }
                            Text(
                                if (locating) "Определяем адрес…" else "Определить по GPS",
                                fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = C.Blue
                            )
                        }
                        if (geoNote.isNotBlank()) Text(geoNote, fontSize = 11.5.sp, color = C.Muted, lineHeight = 15.sp)
                    }
                    Box(
                        Modifier.size(76.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFFDFEAFB)),
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Rounded.LocationOn, null, tint = C.Blue, modifier = Modifier.size(34.dp)) }
                }

                // Комментарий
                Text("Комментарий (необязательно)", fontSize = 12.5.sp, color = C.Muted, fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    value = note, onValueChange = { note = it },
                    modifier = Modifier.fillMaxWidth().height(110.dp),
                    shape = RoundedCornerShape(14.dp),
                    placeholder = {
                        Text(
                            "Например: несанкционированная свалка строительного мусора у дома № 12",
                            fontSize = 14.sp, color = Color(0xFF9AA8BB)
                        )
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color(0xFFB9D0FB), unfocusedBorderColor = C.Line
                    )
                )

                // Кому направить
                Text("Кому направить обращение", fontSize = 12.5.sp, color = C.Muted, fontWeight = FontWeight.SemiBold)
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White).padding(4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    RECIPIENTS.forEachIndexed { i, r ->
                        val on = i == recipientIdx
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                                .background(if (on) C.BlueL else Color.Transparent)
                                .clickable { recipientIdx = i }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                if (on) Icons.Rounded.RadioButtonChecked else Icons.Rounded.RadioButtonUnchecked,
                                null, tint = if (on) C.Blue else Color(0xFFB3C0D0), modifier = Modifier.size(20.dp)
                            )
                            Column(Modifier.weight(1f)) {
                                Text(r.label, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = if (on) C.Blue else C.Ink)
                                Text(r.full, fontSize = 11.5.sp, color = C.Muted)
                            }
                        }
                    }
                }
                Text(
                    "Получатель подставляется по типу проблемы — его можно изменить.",
                    fontSize = 11.5.sp, color = C.Muted
                )

                Button(
                    onClick = {
                        sent = state.addDumpAppeal(
                            address = address.trim().ifBlank { "г. Оренбург" },
                            note = note.trim(),
                            photoPath = photo?.toString(),
                            problem = problem,
                            authority = RECIPIENTS[recipientIdx].full
                        )
                    },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = C.Blue)
                ) {
                    Icon(Icons.Rounded.Send, null, modifier = Modifier.size(18.dp))
                    Text("  Отправить обращение", fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                }

                CenterText(
                    "Обращение будет направлено выбранному адресату. Статус — в разделе «Мои обращения».",
                    Modifier.fillMaxWidth()
                )
            }
        } else {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(Modifier.size(64.dp).clip(CircleShape).background(C.GreenL), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.CheckCircle, null, tint = Color(0xFF16A34A), modifier = Modifier.size(34.dp))
                }
                Text("Обращение отправлено", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = C.Ink)
                Text("Номер: ${done.id}", fontSize = 12.5.sp, color = C.Muted)
                Text(
                    "Тип: ${done.title}\nАдрес: ${done.address}\nПолучатель: ${done.authority}\nСрок рассмотрения — 10 дней",
                    fontSize = 12.5.sp, color = C.Muted, textAlign = TextAlign.Center, lineHeight = 18.sp
                )
                Button(
                    onClick = { onGo(R_APPEALS) }, modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(16.dp), colors = ButtonDefaults.buttonColors(containerColor = C.Blue)
                ) { Text("Мои обращения", fontWeight = FontWeight.Bold) }
                OutlinedButton(onClick = { onGo(R_HOME) }, modifier = Modifier.fillMaxWidth().height(46.dp), shape = RoundedCornerShape(16.dp)) {
                    Text("На главную", color = C.Blue, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
