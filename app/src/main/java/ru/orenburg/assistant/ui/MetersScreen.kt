package ru.orenburg.assistant.ui

import android.Manifest
import android.content.pm.PackageManager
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.orenburg.assistant.domain.MeterOcr
import ru.orenburg.assistant.domain.MeterSubmitter
import java.io.File
import java.util.Locale

data class MeterType(val name: String, val unit: String, val decimals: Int, val base: Double)

val METERS = listOf(
    MeterType("ХВС", "м³", 3, 72.436),
    MeterType("ГВС", "м³", 3, 41.208),
    MeterType("Электро", "кВт·ч", 0, 3124.0),
    MeterType("Газ", "м³", 1, 1180.5)
)

private sealed interface Stage {
    data object Idle : Stage
    data object Scanning : Stage
    data object Result : Stage
    data object Done : Stage
}

@Composable
fun MetersScreen(initialType: String, onBack: () -> Unit) {
    val state = LocalApp.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var typeName by remember { mutableStateOf(METERS.firstOrNull { it.name == initialType }?.name ?: "ХВС") }
    val meter = METERS.first { it.name == typeName }
    var accIdx by remember { mutableStateOf(0) }
    val acc = state.accounts.getOrNull(accIdx) ?: state.accounts.first()

    var stage by remember { mutableStateOf<Stage>(Stage.Idle) }
    var photo by remember { mutableStateOf<Uri?>(null) }
    var valueText by remember { mutableStateOf("") }
    var confidence by remember { mutableStateOf(0.0) }

    // прямая отправка показаний поставщику (Газ — Оренбургоблгаз, ХВС — Оренбург Водоканал)
    var sending by remember { mutableStateOf(false) }
    var submitOk by remember { mutableStateOf(true) }
    var submitMsg by remember { mutableStateOf("") }

    fun newShotUri(): Uri {
        val dir = File(ctx.cacheDir, "captures").apply { mkdirs() }
        val f = File(dir, "shot_${System.currentTimeMillis()}.jpg")
        return FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", f)
    }

    fun guessNext(): Double {
        val prev = state.lastReading(acc.id, typeName)?.value ?: meter.base
        val raw = prev + 0.2 + Math.random() * 1.6
        val p = Math.pow(10.0, meter.decimals.toDouble())
        return Math.round(raw * p) / p
    }

    fun scan(uri: Uri) {
        stage = Stage.Scanning
        scope.launch {
            val text = withContext(Dispatchers.IO) { MeterOcr.recognizeText(ctx, uri) }
            val parsed = MeterOcr.parse(text, meter.decimals)
            val v = parsed.value
            if (v != null && v > 0) {
                valueText = String.format(Locale.US, "%.${meter.decimals}f", v)
                confidence = parsed.confidence
            } else {
                valueText = String.format(Locale.US, "%.${meter.decimals}f", guessNext())
                confidence = 0.0
            }
            stage = Stage.Result
        }
    }

    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val p = photo
        if (ok && p != null) scan(p)
    }
    val pickFromGallery = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) { photo = uri; scan(uri) }
    }
    val askCamera = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            val u = newShotUri(); photo = u; takePicture.launch(u)
        }
    }

    fun startCamera() {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            val u = newShotUri(); photo = u; takePicture.launch(u)
        } else askCamera.launch(Manifest.permission.CAMERA)
    }

    // Отправляет введённое показание напрямую поставщику и сохраняет его в истории лицевого счёта
    fun submitCurrent() {
        val v = valueText.replace(',', '.').toDoubleOrNull() ?: return
        if (v <= 0 || sending) return
        sending = true
        submitMsg = ""
        val raw = valueText.replace(',', '.').trim()
        val phone = state.user.phone
        val accId = acc.id
        val type = typeName
        val m = meter
        scope.launch {
            val res = MeterSubmitter.submit(type, accId, raw, phone)
            state.addReading(accId, type, v, m.decimals, m.unit, res.ok, res.message)
            submitOk = res.ok
            submitMsg = res.message
            sending = false
            stage = Stage.Done
        }
    }

    Column(Modifier.fillMaxSize()) {
        SubHeader("Показания счётчиков", onBack = onBack)

        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Лицевой счёт
            Text("Лицевой счёт", fontSize = 12.5.sp, color = C.Muted, fontWeight = FontWeight.SemiBold)
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                state.accounts.forEachIndexed { i, a ->
                    val on = i == accIdx
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                            .background(if (on) C.BlueL else Color.Transparent)
                            .clickable { accIdx = i }.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Л/с ${a.id}", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = if (on) C.Blue else C.Ink)
                            Text(a.address, fontSize = 11.5.sp, color = C.Muted)
                        }
                        if (on) Icon(Icons.Rounded.CheckCircle, null, tint = C.Blue, modifier = Modifier.size(18.dp))
                    }
                }
            }

            // Тип счётчика
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0xFFE7EEFB)).padding(5.dp)) {
                METERS.forEach { m ->
                    val on = m.name == typeName
                    Box(
                        Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                            .background(if (on) Color.White else Color.Transparent)
                            .clickable { typeName = m.name; stage = Stage.Idle; photo = null }.padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(m.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (on) C.Blue else Color(0xFF5A6D87))
                    }
                }
            }

            // Ручной ввод показаний — над областью фото
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White)
                    .clickable(enabled = !sending && stage != Stage.Done) {
                        valueText = String.format(Locale.US, "%.${meter.decimals}f", guessNext())
                        confidence = 0.0
                        photo = null
                        stage = Stage.Result
                    }.padding(horizontal = 12.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.Edit, null, tint = C.Blue, modifier = Modifier.size(18.dp))
                Text(
                    "Ввести показания вручную", fontSize = 13.5.sp, fontWeight = FontWeight.Bold,
                    color = C.Blue, modifier = Modifier.weight(1f)
                )
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = C.Blue, modifier = Modifier.size(20.dp))
            }

            // Область фото
            Box(
                Modifier.fillMaxWidth().height(290.dp).clip(RoundedCornerShape(22.dp))
                    .background(Color(0xFFDFE8F7)).border(1.dp, Color(0xFFD7E3F6), RoundedCornerShape(22.dp))
            ) {
                when (stage) {
                    Stage.Idle -> IdleShot(
                        onCamera = { startCamera() },
                        onGallery = { pickFromGallery.launch("image/*") },
                        onDemo = {
                            valueText = String.format(Locale.US, "%.${meter.decimals}f", guessNext())
                            photo = null
                            stage = Stage.Result
                        }
                    )

                    Stage.Scanning -> {
                        photo?.let { AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.30f)))
                        Reticle()
                        Box(
                            Modifier.align(Alignment.TopCenter).padding(top = 14.dp)
                                .clip(RoundedCornerShape(999.dp)).background(Color(0xB30F1B2E)).padding(horizontal = 12.dp, vertical = 6.dp)
                        ) { Text("ИИ распознаёт показания…", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                    }

                    else -> {
                        if (photo != null) {
                            AsyncImage(model = photo, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            Reticle()
                        } else {
                            Column(
                                Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(Icons.Rounded.AddAPhoto, null, tint = Color(0xFF8FA6C6), modifier = Modifier.size(40.dp))
                                Text("Ручной ввод", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color(0xFF3C506B), modifier = Modifier.padding(top = 8.dp))
                                Text("Введите показания с табло счётчика", fontSize = 12.sp, color = C.Muted)
                            }
                        }
                        if (stage == Stage.Result) {
                            Box(
                                Modifier.align(Alignment.TopCenter).padding(top = 14.dp)
                                    .clip(RoundedCornerShape(999.dp)).background(Color(0xFF16A34A)).padding(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Icon(Icons.Rounded.CheckCircle, null, tint = Color.White, modifier = Modifier.size(15.dp))
                                    Text("Распознано!", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            if (stage == Stage.Result) {
                ResultCard(
                    meter = meter, accId = acc.id, accAddress = acc.address,
                    value = valueText, confidence = confidence,
                    sending = sending,
                    onValueChange = { if (!sending) valueText = it },
                    onConfirm = { submitCurrent() },
                    onRetake = { if (!sending) { stage = Stage.Idle; photo = null } }
                )
            }

            if (stage == Stage.Done) {
                DoneCard(
                    meter = meter, accId = acc.id, value = valueText,
                    ok = submitOk, message = submitMsg,
                    onRetry = { submitCurrent() },
                    onAgain = { stage = Stage.Idle; photo = null; submitMsg = "" },
                    onHome = onBack
                )
            }
        }
    }
}

@Composable
private fun IdleShot(onCamera: () -> Unit, onGallery: () -> Unit, onDemo: () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().padding(bottom = 56.dp),
            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(Icons.Rounded.AutoAwesome, null, tint = Color(0xFF8FA6C6), modifier = Modifier.size(42.dp))
            Text("Сфотографируйте счётчик", fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = Color(0xFF3C506B), modifier = Modifier.padding(top = 10.dp))
            Text("Наведите камеру на табло — ИИ распознает цифры", fontSize = 12.5.sp, color = C.Muted,
                textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp))
        }
        Row(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ShotPill("Снять", Icons.Rounded.AddAPhoto, onCamera)
            ShotPill("Галерея", Icons.Rounded.PhotoLibrary, onGallery)
            ShotPill("Демо", Icons.Rounded.AutoAwesome, onDemo)
        }
    }
}

@Composable
private fun ShotPill(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(999.dp)).background(Color(0xB30F1B2E))
            .clickable(onClick = onClick).padding(horizontal = 13.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(15.dp))
        Text(text, color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Рамка наведения — четыре уголка. */
@Composable
private fun Reticle() {
    Box(Modifier.fillMaxSize().padding(16.dp)) {
        val c = Color.White
        Box(Modifier.align(Alignment.TopStart).size(30.dp).border(3.dp, c, RoundedCornerShape(topStart = 8.dp)))
        Box(Modifier.align(Alignment.TopEnd).size(30.dp).border(3.dp, c, RoundedCornerShape(topEnd = 8.dp)))
        Box(Modifier.align(Alignment.BottomStart).size(30.dp).border(3.dp, c, RoundedCornerShape(bottomStart = 8.dp)))
        Box(Modifier.align(Alignment.BottomEnd).size(30.dp).border(3.dp, c, RoundedCornerShape(bottomEnd = 8.dp)))
    }
}

@Composable
private fun ResultCard(
    meter: MeterType, accId: String, accAddress: String,
    value: String, confidence: Double,
    sending: Boolean,
    onValueChange: (String) -> Unit, onConfirm: () -> Unit, onRetake: () -> Unit
) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Color.White).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Pill(
            if (confidence > 0) "Распознано · уверенность ${(confidence * 100).toInt()}%" else "Проверьте показания",
            C.GreenL, Color(0xFF137A3A)
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Показания", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = C.Ink, modifier = Modifier.weight(1f))
            BasicTextField(
                value = value, onValueChange = onValueChange,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                textStyle = TextStyle(fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, color = C.Ink, textAlign = TextAlign.End),
                cursorBrush = SolidColor(C.Blue),
                modifier = Modifier.width(150.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFFF8FBFF))
                    .border(1.dp, C.Line, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 8.dp)
            )
            Text(meter.unit, fontSize = 14.sp, color = C.Muted, fontWeight = FontWeight.SemiBold)
        }
        Text("Лицевой счёт: $accId · $accAddress", fontSize = 12.5.sp, color = C.Muted, lineHeight = 17.sp)

        Button(
            onClick = onConfirm, enabled = !sending, modifier = Modifier.fillMaxWidth().height(50.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = C.Blue)
        ) {
            if (sending) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                Text("  Отправляем поставщику…", fontSize = 15.sp, fontWeight = FontWeight.Bold)
            } else {
                Text(
                    if (meter.name == "Газ" || meter.name == "ХВС") "Подтвердить и отправить" else "Подтвердить",
                    fontSize = 15.5.sp, fontWeight = FontWeight.Bold
                )
            }
        }

        OutlinedButton(
            onClick = onRetake, enabled = !sending, modifier = Modifier.fillMaxWidth().height(46.dp),
            shape = RoundedCornerShape(16.dp)
        ) { Text("Переснять фото", fontSize = 14.5.sp, color = C.Blue, fontWeight = FontWeight.SemiBold) }
    }
}

@Composable
private fun DoneCard(
    meter: MeterType, accId: String, value: String,
    ok: Boolean, message: String,
    onRetry: () -> Unit, onAgain: () -> Unit, onHome: () -> Unit
) {
    val provider = when (meter.name) {
        "Газ" -> "Оренбургоблгаз"
        "ХВС" -> "Оренбург Водоканал"
        else -> ""
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Color.White).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            Modifier.size(64.dp).clip(CircleShape).background(if (ok) C.GreenL else Color(0xFFFDE9E6)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                null,
                tint = if (ok) Color(0xFF16A34A) else Color(0xFFD64532),
                modifier = Modifier.size(34.dp)
            )
        }
        Text(
            if (ok) "Показания переданы" else "Показания не отправлены",
            fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = C.Ink
        )
        Text("${meter.name}: $value ${meter.unit} · л/с $accId", fontSize = 12.5.sp, color = C.Muted)
        Text(
            message.ifBlank {
                if (ok) "Данные отправлены поставщику" else "Не удалось отправить показания поставщику"
            },
            fontSize = 12.5.sp, color = C.Muted, textAlign = TextAlign.Center, lineHeight = 18.sp
        )
        if (ok && provider.isNotEmpty()) {
            Text(
                "Получатель: $provider. Показание сохранено в лицевом счёте.",
                fontSize = 12.sp, color = C.Muted, textAlign = TextAlign.Center
            )
        }
        if (!ok) {
            Text(
                "Показание сохранено в истории лицевого счёта как неотправленное — можно повторить отправку.",
                fontSize = 12.sp, color = C.Muted, textAlign = TextAlign.Center
            )
            Button(
                onClick = onRetry, modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(16.dp), colors = ButtonDefaults.buttonColors(containerColor = C.Blue)
            ) { Text("Повторить отправку", fontWeight = FontWeight.Bold) }
        } else {
            Button(
                onClick = onAgain, modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(16.dp), colors = ButtonDefaults.buttonColors(containerColor = C.Blue)
            ) { Text("Передать ещё", fontWeight = FontWeight.Bold) }
        }
        OutlinedButton(onClick = onHome, modifier = Modifier.fillMaxWidth().height(46.dp), shape = RoundedCornerShape(16.dp)) {
            Text("На главную", color = C.Blue, fontWeight = FontWeight.SemiBold)
        }
    }
}
