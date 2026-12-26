package ru.orenburg.assistant.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MailOutline
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/* ---------- Профиль ---------- */

@Composable
fun ProfileScreen() {
    val state = LocalApp.current

    // личные данные
    var nameText by remember(state.user.name) { mutableStateOf(state.user.name) }
    var phoneText by remember(state.user.phone) { mutableStateOf(state.user.phone) }
    var userErr by remember { mutableStateOf("") }
    var userMsg by remember { mutableStateOf("") }

    // лицевые счета
    var showAdd by remember { mutableStateOf(false) }
    var newId by remember { mutableStateOf("") }
    var newAddr by remember { mutableStateOf("") }
    var editOldId by remember { mutableStateOf<String?>(null) }
    var editIdText by remember { mutableStateOf("") }
    var editAddrText by remember { mutableStateOf("") }
    var accErr by remember { mutableStateOf("") }
    var accMsg by remember { mutableStateOf("") }

    Column(Modifier.fillMaxSize()) {
        SubHeader("Профиль")
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    Modifier.size(48.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Color(0xFF4B8BFF), Color(0xFF1D5FE0)))),
                    contentAlignment = Alignment.Center
                ) { Text(initials(state.user.name), color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp) }
                Column(Modifier.weight(1f)) {
                    Text(state.user.name, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = C.Ink)
                    Text(state.user.phone, fontSize = 12.5.sp, color = C.Muted)
                }
                if (state.user.verified) Pill("Подтверждён", C.GreenL, Color(0xFF137A3A))
            }

            SectionTitle("Личные данные")
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Field("Имя", nameText, { nameText = it; userErr = ""; userMsg = "" }, KeyboardType.Text)
                Field("Телефон", phoneText, { phoneText = it; userErr = ""; userMsg = "" }, KeyboardType.Phone)
                Button(
                    onClick = {
                        val n = nameText.trim()
                        val p = normalizePhone(phoneText)
                        when {
                            n.length < 2 -> { userErr = "Введите имя"; userMsg = "" }
                            p == null -> {
                                userErr = "Введите номер в формате +7 900 000-00-00"; userMsg = ""
                            }
                            else -> {
                                state.updateUser(n, p)
                                nameText = n; phoneText = p
                                userErr = ""; userMsg = "Данные сохранены"
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = C.Blue)
                ) { Text("Сохранить данные", fontWeight = FontWeight.Bold) }
                Text(
                    "На телефон приходят напоминания о сроке передачи показаний (до 25 числа) и статусы обращений.",
                    fontSize = 12.sp, color = C.Muted, lineHeight = 16.sp
                )
                if (userErr.isNotBlank()) Text(userErr, color = Color(0xFFC0392B), fontSize = 12.5.sp)
                if (userMsg.isNotBlank()) Text(userMsg, color = Color(0xFF137A3A), fontSize = 12.5.sp)
            }

            SectionTitle("Лицевые счета")
            state.accounts.forEach { a ->
                if (editOldId == a.id) {
                    // форма редактирования счёта
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White)
                            .border(1.dp, Color(0xFFB9D0FB), RoundedCornerShape(20.dp)).padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Изменить лицевой счёт", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = C.Ink)
                        Field("Номер лицевого счёта", editIdText, { editIdText = it.filter { c -> c.isDigit() } }, KeyboardType.Number)
                        Field("Адрес", editAddrText, { editAddrText = it }, KeyboardType.Text)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    val nid = editIdText.trim()
                                    val addr = editAddrText.trim()
                                    when {
                                        nid.length < 6 || addr.isBlank() -> {
                                            accErr = "Проверьте номер и адрес"; accMsg = ""
                                        }
                                        state.updateAccount(a.id, nid, addr) -> {
                                            editOldId = null; accErr = ""; accMsg = "Лицевой счёт сохранён"
                                        }
                                        else -> {
                                            accErr = "Такой лицевой счёт уже есть"; accMsg = ""
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = C.Blue)
                            ) { Text("Сохранить", fontWeight = FontWeight.Bold, fontSize = 14.sp) }
                            OutlinedButton(
                                onClick = { editOldId = null; accErr = "" },
                                modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp)
                            ) { Text("Отмена", color = C.Blue, fontWeight = FontWeight.SemiBold, fontSize = 14.sp) }
                        }
                    }
                } else {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White)
                            .border(1.dp, C.Line, RoundedCornerShape(18.dp))
                            .padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(Modifier.size(46.dp).clip(RoundedCornerShape(15.dp)).background(C.BlueL), contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Description, null, tint = C.Blue, modifier = Modifier.size(24.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            Text("Л/с ${a.id}", fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = C.Ink)
                            Text(a.address, fontSize = 12.sp, color = C.Muted)
                        }
                        IconButton(
                            onClick = {
                                editOldId = a.id; editIdText = a.id; editAddrText = a.address
                                accErr = ""; accMsg = ""
                            },
                            modifier = Modifier.size(38.dp)
                        ) { Icon(Icons.Rounded.Edit, "Изменить счёт", tint = C.Blue, modifier = Modifier.size(20.dp)) }
                        IconButton(
                            onClick = {
                                when {
                                    state.accounts.size <= 1 -> {
                                        accErr = "Нельзя удалить единственный лицевой счёт"; accMsg = ""
                                    }
                                    state.removeAccount(a.id) -> {
                                        accErr = ""; accMsg = "Лицевой счёт удалён"
                                    }
                                    else -> {
                                        accErr = "Не удалось удалить счёт"; accMsg = ""
                                    }
                                }
                            },
                            modifier = Modifier.size(38.dp)
                        ) { Icon(Icons.Rounded.DeleteOutline, "Удалить счёт", tint = Color(0xFFC0392B), modifier = Modifier.size(20.dp)) }
                    }
                }
            }

            OutlinedButton(
                onClick = { showAdd = !showAdd }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)
            ) { Text("+ Добавить лицевой счёт", color = C.Blue, fontWeight = FontWeight.Bold) }

            if (showAdd) {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Field("Номер лицевого счёта", newId, { newId = it.filter { c -> c.isDigit() } }, KeyboardType.Number)
                    Field("Адрес", newAddr, { newAddr = it }, KeyboardType.Text)
                    Button(
                        onClick = {
                            val ok = newId.length >= 6 && newAddr.isNotBlank() && state.addAccount(newId, newAddr.trim())
                            if (ok) { newId = ""; newAddr = ""; showAdd = false; accErr = ""; accMsg = "Лицевой счёт добавлен" }
                            else { accErr = "Проверьте номер и адрес (или счёт уже добавлен)"; accMsg = "" }
                        },
                        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = C.Blue)
                    ) { Text("Сохранить счёт", fontWeight = FontWeight.Bold) }
                }
            }

            if (accErr.isNotBlank()) Text(accErr, color = Color(0xFFC0392B), fontSize = 12.5.sp)
            if (accMsg.isNotBlank()) Text(accMsg, color = Color(0xFF137A3A), fontSize = 12.5.sp)

            SectionTitle("Последние показания")
            val last = state.readings.takeLast(4).reversed()
            if (last.isEmpty()) {
                Text("Пока нет показаний — передайте через фото счётчика", fontSize = 12.5.sp, color = C.Muted)
            } else {
                last.forEach { r ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White).padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(Modifier.size(46.dp).clip(RoundedCornerShape(15.dp)).background(C.GreenL), contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Speed, null, tint = C.Green, modifier = Modifier.size(24.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            Text("${r.type} — ${r.display()} ${r.unit}", fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = C.Ink)
                            Text("л/с ${r.acc} · ${fmtDate(r.at)}", fontSize = 12.sp, color = C.Muted)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Field(label: String, value: String, onChange: (String) -> Unit, kb: KeyboardType) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(label, fontSize = 12.5.sp, color = C.Muted, fontWeight = FontWeight.SemiBold)
        OutlinedTextField(
            value = value, onValueChange = onChange, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = kb),
            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Color(0xFFB9D0FB), unfocusedBorderColor = C.Line)
        )
    }
}

private fun initials(name: String): String =
    name.split(" ").mapNotNull { it.firstOrNull()?.uppercaseChar() }.joinToString("").take(2)

/** Приводит номер к виду +7 912 345-67-89; возвращает null, если цифр недостаточно. */
fun normalizePhone(raw: String): String? {
    var d = raw.filter { it.isDigit() }
    if (d.length == 11 && d[0] == '8') d = "7" + d.drop(1)
    if (d.length == 10) d = "7$d"
    if (d.length != 11) return null
    return "+${d[0]} ${d.substring(1, 4)} ${d.substring(4, 7)}-${d.substring(7, 9)}-${d.substring(9, 11)}"
}

/* ---------- Ещё ---------- */

@Composable
fun MoreScreen() {
    val state = LocalApp.current
    val ctx = LocalContext.current

    // форма обращения к разработчикам
    var formOpen by remember { mutableStateOf(false) }
    var fbName by remember(state.user.name) { mutableStateOf(state.user.name) }
    var fbContact by remember(state.user.phone) { mutableStateOf(state.user.phone) }
    var fbText by remember { mutableStateOf("") }
    var fbErr by remember { mutableStateOf("") }
    var fbSent by remember { mutableStateOf<String?>(null) }

    fun dial112() {
        try {
            ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:112")))
        } catch (e: Exception) {
            fbErr = "Не удалось открыть набор номера"
        }
    }

    Column(Modifier.fillMaxSize()) {
        SubHeader("Ещё")
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Уведомления", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = C.Ink, modifier = Modifier.weight(1f))
                Switch(
                    checked = state.user.push,
                    onCheckedChange = { state.setPush(it) },
                    colors = SwitchDefaults.colors(checkedTrackColor = C.Blue)
                )
            }

            // Экстренные службы: нажатие открывает набор номера 112
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White)
                    .clickable { dial112() }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    Modifier.size(40.dp).clip(RoundedCornerShape(13.dp)).background(Color(0xFFFFE7E0)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Phone, null, tint = Color(0xFFD64532), modifier = Modifier.size(21.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text("Экстренные службы — 112", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = C.Ink)
                    Text("Нажмите, чтобы позвонить", fontSize = 11.5.sp, color = C.Muted)
                }
                Pill("Позвонить", C.BlueL, C.Blue)
            }

            // Обращение к разработчикам
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    Box(
                        Modifier.size(40.dp).clip(RoundedCornerShape(13.dp)).background(C.BlueL),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.MailOutline, null, tint = C.Blue, modifier = Modifier.size(21.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text("Обращение разработчикам", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = C.Ink)
                        Text("Ошибка, идея или пожелание по приложению", fontSize = 11.5.sp, color = C.Muted)
                    }
                }

                if (fbSent != null) {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(C.GreenL).padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Icon(Icons.Rounded.CheckCircle, null, tint = Color(0xFF16A34A), modifier = Modifier.size(22.dp))
                        Column {
                            Text("Обращение ${fbSent} отправлено", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = C.Ink)
                            Text("Спасибо! Ответим на указанный контакт.", fontSize = 12.sp, color = C.Muted)
                        }
                    }
                    OutlinedButton(
                        onClick = { fbSent = null; formOpen = false; fbText = "" },
                        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)
                    ) { Text("Написать ещё", color = C.Blue, fontWeight = FontWeight.SemiBold) }
                } else if (!formOpen) {
                    Button(
                        onClick = { formOpen = true; fbErr = "" },
                        modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = C.Blue)
                    ) { Text("Написать разработчикам", fontWeight = FontWeight.Bold) }
                } else {
                    Field("Ваше имя", fbName, { fbName = it; fbErr = "" }, KeyboardType.Text)
                    Field("Телефон или e-mail для ответа", fbContact, { fbContact = it; fbErr = "" }, KeyboardType.Text)
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text("Сообщение", fontSize = 12.5.sp, color = C.Muted, fontWeight = FontWeight.SemiBold)
                        OutlinedTextField(
                            value = fbText, onValueChange = { fbText = it; fbErr = "" },
                            modifier = Modifier.fillMaxWidth().height(120.dp),
                            shape = RoundedCornerShape(14.dp),
                            placeholder = { Text("Опишите ошибку или идею…", fontSize = 14.sp, color = Color(0xFF9AA8BB)) },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Color(0xFFB9D0FB), unfocusedBorderColor = C.Line
                            )
                        )
                    }
                    if (fbErr.isNotBlank()) Text(fbErr, color = Color(0xFFC0392B), fontSize = 12.5.sp)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                when {
                                    fbName.isBlank() -> fbErr = "Укажите имя"
                                    fbContact.isBlank() -> fbErr = "Укажите телефон или e-mail"
                                    fbText.trim().length < 10 -> fbErr = "Опишите проблему подробнее (не менее 10 символов)"
                                    else -> {
                                        val fb = state.addFeedback(fbName.trim(), fbContact.trim(), fbText.trim())
                                        fbSent = fb.id
                                        fbText = ""
                                        fbErr = ""
                                        formOpen = false
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f).height(46.dp), shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = C.Blue)
                        ) { Text("Отправить", fontWeight = FontWeight.Bold) }
                        OutlinedButton(
                            onClick = { formOpen = false; fbErr = "" },
                            modifier = Modifier.weight(1f).height(46.dp), shape = RoundedCornerShape(14.dp)
                        ) { Text("Отмена", color = C.Blue, fontWeight = FontWeight.SemiBold) }
                    }
                }
            }

            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("О приложении", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = C.Ink)
                Text(
                    "«Оренбуржье — цифровой помощник», версия 1.0.\n" +
                        "Передача показаний, проверка квитанций, сообщения о свалках, обращения в УК/МУП и ГЖИ.\n" +
                        "Распознавание счётчиков — офлайн ML Kit. В продакшене: ЕСИА, ГИС ЖКХ, LLM-ассистент.",
                    fontSize = 12.5.sp, color = C.Muted, lineHeight = 18.sp
                )
            }
            CenterText("Оренбургская область — территория возможностей", Modifier.fillMaxWidth())
        }
    }
}
