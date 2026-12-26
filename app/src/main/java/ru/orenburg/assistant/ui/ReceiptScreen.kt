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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.WarningAmber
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.orenburg.assistant.data.LineStatus
import ru.orenburg.assistant.data.Receipt
import ru.orenburg.assistant.data.ReceiptLine
import ru.orenburg.assistant.domain.MeterOcr
import ru.orenburg.assistant.domain.ReceiptAnalyzer
import java.io.File

private sealed interface RStage {
    data object Idle : RStage
    data object Scanning : RStage
    data object Result : RStage
}

@Composable
fun ReceiptScreen(onBack: () -> Unit, onOpenAppeal: (String) -> Unit) {
    val state = LocalApp.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var stage by remember { mutableStateOf<RStage>(if (state.receipt != null) RStage.Result else RStage.Idle) }
    var photo by remember { mutableStateOf<Uri?>(null) }
    var areaText by remember { mutableStateOf("54,0") }
    var resText by remember { mutableStateOf("3") }
    var err by remember { mutableStateOf("") }

    fun finish(r: Receipt) {
        if (r.lines.isEmpty()) {
            err = "Не удалось разобрать строки квитанции. Сфотографируйте документ ровнее или попробуйте демо-квитанцию."
            stage = RStage.Idle
        } else {
            state.receipt = r
            err = ""
            stage = RStage.Result
        }
    }

    fun runDemo() {
        err = ""
        stage = RStage.Scanning
        scope.launch {
            delay(1100)
            finish(ReceiptAnalyzer.demo(state.accounts.firstOrNull()?.address ?: "г. Оренбург"))
        }
    }

    fun scan(uri: Uri) {
        err = ""
        stage = RStage.Scanning
        scope.launch {
            val text = withContext(Dispatchers.IO) {
                // Квитанция — по-русски: Tesseract (rus), ML Kit (латиница) — только как запасной вариант
                val ru = try {
                    MeterOcr.recognizeRu(ctx, uri)
                } catch (e: Exception) {
                    ""
                }
                if (ru.count { it.isLetter() } >= 20) ru else MeterOcr.recognizeText(ctx, uri)
            }
            delay(400)
            val area = areaText.replace(',', '.').toDoubleOrNull() ?: 54.0
            val res = resText.trim().toIntOrNull() ?: 3
            finish(
                ReceiptAnalyzer.analyze(
                    text, area, res,
                    address = state.accounts.firstOrNull()?.address ?: "г. Оренбург",
                    photo = uri.toString()
                )
            )
        }
    }

    fun newShotUri(): Uri {
        val dir = File(ctx.cacheDir, "captures").apply { mkdirs() }
        val f = File(dir, "receipt_${System.currentTimeMillis()}.jpg")
        return FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", f)
    }

    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) { photo = uri; scan(uri) }
    }
    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val p = photo
        if (ok && p != null) scan(p)
    }
    val askCamera = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) { val u = newShotUri(); photo = u; takePicture.launch(u) }
    }

    fun startCamera() {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            val u = newShotUri(); photo = u; takePicture.launch(u)
        } else askCamera.launch(Manifest.permission.CAMERA)
    }

    Column(Modifier.fillMaxSize()) {
        SubHeader("Квитанция под контролем", onBack = onBack)

        when (stage) {
            RStage.Idle -> IdleStage(
                error = err,
                areaText = areaText, onArea = { areaText = it },
                resText = resText, onRes = { resText = it },
                onCamera = { startCamera() },
                onGallery = { pickPhoto.launch("image/*") },
                onDemo = { runDemo() }
            )

            RStage.Scanning -> ScanningStage()

            RStage.Result -> {
                val r = state.receipt
                if (r != null) ResultStage(
                    r = r,
                    onClaim = {
                        val txt = ReceiptAnalyzer.buildClaim(r, r.address.ifBlank { "г. Оренбург" })
                        val ap = state.addClaimAppeal(ReceiptAnalyzer.claimTitle(r), txt)
                        onOpenAppeal(ap.id)
                    },
                    onAgain = { state.receipt = null; photo = null; err = ""; stage = RStage.Idle }
                )
            }
        }
    }
}

/* ---------- шаг 1: фото ---------- */

@Composable
private fun IdleStage(
    error: String,
    areaText: String, onArea: (String) -> Unit,
    resText: String, onRes: (String) -> Unit,
    onCamera: () -> Unit, onGallery: () -> Unit, onDemo: () -> Unit
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            Modifier.fillMaxWidth().height(186.dp).clip(RoundedCornerShape(22.dp))
                .background(Color(0xFFE3EBFA)).border(1.dp, Color(0xFFD7E3F6), RoundedCornerShape(22.dp))
        ) {
            Column(
                Modifier.fillMaxSize().padding(bottom = 52.dp),
                verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(Icons.Rounded.ReceiptLong, null, tint = Color(0xFF8FA6C6), modifier = Modifier.size(40.dp))
                Text("Сфотографируйте квитанцию", fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = Color(0xFF3C506B), modifier = Modifier.padding(top = 8.dp))
                Text("ЕПД, платёжка УК или ТСЖ", fontSize = 12.5.sp, color = C.Muted)
            }
            Row(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RcPill("Снять", Icons.Rounded.AddAPhoto, onCamera)
                RcPill("Галерея", Icons.Rounded.PhotoLibrary, onGallery)
                RcPill("Демо-квитанция", Icons.Rounded.ReceiptLong, onDemo)
            }
        }

        if (error.isNotBlank()) {
            Text(error, fontSize = 12.5.sp, color = Color(0xFFC0392B), lineHeight = 17.sp)
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("Площадь, м²", fontSize = 12.sp, color = C.Muted, fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    value = areaText, onValueChange = onArea, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Color(0xFFB9D0FB), unfocusedBorderColor = C.Line)
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("Проживает, чел.", fontSize = 12.sp, color = C.Muted, fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    value = resText, onValueChange = onRes, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Color(0xFFB9D0FB), unfocusedBorderColor = C.Line)
                )
            }
        }
        CenterText("Площадь и число жильцов нужны для проверки нормативов. Если они есть в квитанции — распознаем автоматически.")

        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Text("Как это работает", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = C.Ink)
            HowRow("1", "OCR читает строки квитанции: услуга, объём, тариф, начислено")
            HowRow("2", "Сверяем каждую строку с открытой базой тарифов и нормативов")
            HowRow("3", "Подсвечиваем спорные строки и считаем переплату в рублях")
            HowRow("4", "Готовим претензию в УК одним нажатием")
        }
    }
}

@Composable
private fun HowRow(n: String, text: String) {
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Box(Modifier.size(20.dp).clip(RoundedCornerShape(7.dp)).background(C.BlueL), contentAlignment = Alignment.Center) {
            Text(n, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold, color = C.Blue)
        }
        Text(text, fontSize = 12.5.sp, color = Color(0xFF33465E), lineHeight = 17.sp)
    }
}

@Composable
private fun RcPill(text: String, icon: ImageVector, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(999.dp)).background(Color(0xB30F1B2E))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(15.dp))
        Text(text, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

/* ---------- шаг 2: распознавание ---------- */

@Composable
private fun ScanningStage() {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CircularProgressIndicator(color = C.Blue, strokeWidth = 3.dp)
        Text("Разбираем квитанцию…", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = C.Ink, modifier = Modifier.padding(top = 18.dp))
        Text(
            "Распознаём строки · сверяем с тарифами\nсчитаем переплату",
            fontSize = 12.5.sp, color = C.Muted, textAlign = TextAlign.Center, lineHeight = 18.sp,
            modifier = Modifier.padding(top = 6.dp)
        )
    }
}

/* ---------- шаг 3: результат ---------- */

@Composable
private fun ResultStage(r: Receipt, onClaim: () -> Unit, onAgain: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SummaryCard(r)

        if (r.disputed.isNotEmpty()) {
            Button(
                onClick = onClaim, modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = C.Blue)
            ) { Text("Сформировать претензию в УК", fontSize = 15.5.sp, fontWeight = FontWeight.Bold) }
        }

        SectionTitle("Строки квитанции")
        r.lines.forEach { ReceiptLineCard(it) }

        SectionTitle("База тарифов и нормативов")
        TariffsCard()

        OutlinedButton(
            onClick = onAgain, modifier = Modifier.fillMaxWidth().height(46.dp), shape = RoundedCornerShape(16.dp)
        ) { Text("Сканировать другую квитанцию", color = C.Blue, fontWeight = FontWeight.SemiBold) }

        CenterText("Расчёт справочный: тарифы и нормативы — демо-выгрузка открытой базы Оренбургской области. В продакшене база обновляется из ГИС ЖКХ и ФАС.")
    }
}

@Composable
private fun SummaryCard(r: Receipt) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF2B6FF0), Color(0xFF1B56D6), Color(0xFF1545B0))))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text("Квитанция за ${r.month}", fontSize = 12.5.sp, color = Color.White.copy(alpha = 0.85f))
        Text("Начислено ${ReceiptAnalyzer.money(r.total)} ₽", fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
        Text("По тарифам и нормативам: ${ReceiptAnalyzer.money(r.expectedTotal)} ₽", fontSize = 13.sp, color = Color.White.copy(alpha = 0.9f))

        if (r.overpay > 0.01) {
            Column(
                Modifier.padding(top = 6.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.16f)).padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Text(
                    "Переплата ${ReceiptAnalyzer.money(r.overpay)} ₽ в месяц",
                    fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFFFFE08A)
                )
                Text(
                    "≈ ${ReceiptAnalyzer.money(r.overpayYear)} ₽ в год · спорных строк: ${r.disputed.size} из ${r.lines.size}",
                    fontSize = 12.sp, color = Color.White.copy(alpha = 0.88f)
                )
            }
        } else {
            Text("Спорных строк нет — начисления соответствуют тарифам и нормативам", fontSize = 12.5.sp, color = Color(0xFFB9F6CA))
        }
    }
}

@Composable
private fun ReceiptLineCard(l: ReceiptLine) {
    val dispute = l.status == LineStatus.DISPUTE
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .background(if (dispute) Color(0xFFFFF7E8) else Color.White)
            .border(1.dp, if (dispute) Color(0xFFF0C36B) else C.Line, RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            Box(
                Modifier.size(32.dp).clip(RoundedCornerShape(11.dp))
                    .background(if (dispute) Color(0xFFFFE7BC) else C.GreenL),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (dispute) Icons.Rounded.WarningAmber else Icons.Rounded.CheckCircle, null,
                    tint = if (dispute) C.Amber else Color(0xFF16A34A), modifier = Modifier.size(18.dp)
                )
            }
            Column(Modifier.weight(1f)) {
                Text(l.service, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = C.Ink)
                Text(lineFacts(l), fontSize = 11.5.sp, color = C.Muted)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("${ReceiptAnalyzer.money(l.amount)} ₽", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = C.Ink)
                if (dispute) {
                    Text("−${ReceiptAnalyzer.money(l.overpay)} ₽", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFFC0392B))
                }
            }
        }
        if (dispute) {
            Text(l.comment, fontSize = 12.5.sp, color = Color(0xFF6B4A00), lineHeight = 17.sp)
            Text(
                "Должно быть: ${ReceiptAnalyzer.money(l.expected)} ₽ · тариф базы: ${ReceiptAnalyzer.money(l.baseTariff)} ₽/${l.unit}",
                fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF8A5A00)
            )
        }
    }
}

private fun lineFacts(l: ReceiptLine): String {
    val vol = l.volume?.let { "Объём ${ReceiptAnalyzer.num(it)} ${l.unit}" }
    val tar = l.billTariff?.let { "Тариф в квитанции ${ReceiptAnalyzer.money(it)} ₽/${l.unit}" }
    return listOfNotNull(vol, tar).joinToString(" · ")
}

@Composable
private fun TariffsCard() {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White)
            .border(1.dp, C.Line, RoundedCornerShape(20.dp)).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        ReceiptAnalyzer.TARIFFS.forEach { t ->
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(t.service, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = C.Ink, modifier = Modifier.weight(1f))
                    Text("${ReceiptAnalyzer.money(t.tariff)} ₽/${t.unit}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = C.Blue)
                }
                val norm = t.norm?.let {
                    if (t.normPerSqm) "норматив ${ReceiptAnalyzer.num(it)} ${t.unit}/м²"
                    else "норматив ${ReceiptAnalyzer.num(it)} ${t.unit}/чел."
                }
                Text(
                    listOfNotNull(norm, t.basis).joinToString(" · "),
                    fontSize = 11.sp, color = C.Muted, lineHeight = 15.sp
                )
            }
        }
    }
}
