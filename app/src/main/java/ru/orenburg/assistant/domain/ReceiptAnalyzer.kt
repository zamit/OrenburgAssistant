package ru.orenburg.assistant.domain

import ru.orenburg.assistant.data.LineStatus
import ru.orenburg.assistant.data.Receipt
import ru.orenburg.assistant.data.ReceiptLine
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs

/**
 * «Квитанция под контролем»: разбор квитанции, сверка начислений с тарифами
 * и нормативами, подсветка спорных строк и подготовка претензии в УК.
 *
 * Пайплайн: OCR (ML Kit) → разбор строк → сверка → спорные строки → претензия.
 *
 * [API] Разбор строк сейчас эвристический (регулярные выражения по колонкам
 * «услуга / объём / тариф / начислено»). В продакшене замените parseLines()
 * на LLM-разбор (function-calling → JSON-строки квитанции), а TARIFFS —
 * на загрузку из открытой базы тарифов региона (ФАС / ГИС ЖКХ).
 */
object ReceiptAnalyzer {

    data class Tariff(
        val service: String,
        val keywords: List<String>,
        val tariff: Double,              // ₽ за единицу
        val unit: String,
        val basis: String,               // основание установления тарифа
        val norm: Double? = null,        // норматив потребления
        val normPerSqm: Boolean = false, // true — норматив на м², false — на человека
        val perArea: Boolean = false     // true — плата за м² (содержание, капремонт, ТКО)
    )

    /** Демо-выгрузка открытой базы тарифов Оренбургской области (значения условные). */
    val TARIFFS = listOf(
        Tariff("Холодная вода", listOf("хвс", "холодн", "хол. вода", "хол.вода"), 33.87, "м³",
            "тариф Департамента по ценам и тарифам Оренбургской области", norm = 5.87),
        Tariff("Горячая вода", listOf("гвс", "горяч", "гор. вода", "гор.вода"), 109.48, "м³",
            "тариф Департамента по ценам и тарифам Оренбургской области", norm = 3.53),
        Tariff("Водоотведение", listOf("водоотвед", "водоотв", "канализ"), 29.63, "м³",
            "тариф Департамента по ценам и тарифам Оренбургской области"),
        Tariff("Отопление", listOf("отоплен", "отопл", "теплоснаб", "теплоэнерг"), 2154.31, "Гкал",
            "тариф Департамента по ценам и тарифам Оренбургской области", norm = 0.0167, normPerSqm = true),
        Tariff("Электроэнергия", listOf("электр", "электроснаб", "электроэнерг"), 4.05, "кВт·ч",
            "тариф региональной службы по тарифам", norm = 100.0),
        Tariff("Содержание жилья", listOf("содержан", "сод. жил", "сод.жил"), 18.50, "м²",
            "размер платы, утверждённый общим собранием собственников", perArea = true),
        Tariff("Капитальный ремонт", listOf("капитальн", "капремонт", "кап. ремонт", "кап.ремонт"), 12.00, "м²",
            "минимальный размер взноса Оренбургской области", perArea = true),
        Tariff("Вывоз ТКО", listOf("тко", "твёрд", "тверд", "мусор", "обращение с отход"), 6.50, "м²",
            "тариф регионального оператора", perArea = true),
        Tariff("Газ", listOf("газ", "газоснаб"), 7.50, "м³",
            "тариф Департамента по ценам и тарифам Оренбургской области", norm = 10.0)
    )

    /** Демо-текст в том виде, как его отдаёт OCR: строки квитанции с 2 нарушениями тарифа и 2 — норматива. */
    const val DEMO_TEXT = """ООО «УК Комфорт-Сервис»
ЕПД за декабрь 2026
г. Оренбург, ул. Промысловая, 12, кв. 45
Площадь 54,0 кв.м · проживает 3 чел.

ХВС 20,000 33,87 677,40
ГВС 7,500 119,48 896,10
Водоотведение 27,500 29,63 814,83
Отопление 1,203 2154,31 2591,63
Электроэнергия 150 4,05 607,50
Содержание жилья 54,0 22,50 1215,00
Капитальный ремонт 54,0 12,00 648,00
Вывоз ТКО 54,0 6,50 351,00
ИТОГО 7801,46"""

    private val numRe = Regex("\\d+(?:[.,]\\d+)?")
    private val intTokenRe = Regex("\\d{1,3}")
    private val thousandTailRe = Regex("\\d{3}[.,]\\d{2}")

    /** Площадь и число проживающих из текста квитанции (если они там есть). */
    fun parseParams(text: String): Pair<Double?, Int?> {
        val area = Regex("площадь[^\\d]{0,12}(\\d+(?:[.,]\\d+)?)", RegexOption.IGNORE_CASE)
            .find(text)?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull()
        val res = Regex("проживает[^\\d]{0,12}(\\d+)", RegexOption.IGNORE_CASE)
            .find(text)?.groupValues?.get(1)?.toIntOrNull()
        return area to res
    }

    /** Разбирает текст OCR, сверяет строки и возвращает готовую квитанцию. */
    fun analyze(
        text: String, area: Double, residents: Int,
        address: String = "", photo: String? = null, demo: Boolean = false
    ): Receipt {
        val (pArea, pRes) = parseParams(text)
        val a = pArea ?: area
        val r = pRes ?: residents
        return Receipt(
            month = currentMonth(),
            address = address,
            area = a,
            residents = r,
            lines = parseLines(text, a, r),
            photo = photo,
            demo = demo
        )
    }

    fun demo(address: String): Receipt =
        analyze(DEMO_TEXT, 54.0, 3, address = address, photo = null, demo = true)

    fun claimTitle(r: Receipt): String = "Претензия на перерасчёт по квитанции за ${r.month}"

    /* ---------- разбор строк ---------- */

    private fun parseLines(text: String, area: Double, residents: Int): List<ReceiptLine> {
        val lines = text.lines().map { it.replace('\u00A0', ' ').trim() }.filter { it.isNotEmpty() }
        val out = mutableListOf<ReceiptLine>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val t = TARIFFS.firstOrNull { tf -> tf.keywords.any { line.lowercase().contains(it) } }
            if (t == null) {
                i++
                continue
            }

            var nums = numbers(line)
            var used = i

            if (!numbersOk(nums, t, area)) {
                // Tesseract часто выносит числа из таблицы в соседние строки — добираем из них,
                // пока расчёт не сойдётся (не дальше 4 строк и не заходя в следующую услугу)
                var j = i + 1
                while (j < lines.size && j <= i + 4) {
                    if (TARIFFS.any { tf -> tf.keywords.any { lines[j].lowercase().contains(it) } }) break
                    val n = numbers(lines[j])
                    if (n.isNotEmpty()) {
                        nums = nums + n
                        used = j
                        if (numbersOk(nums, t, area)) break
                    }
                    j++
                }
            }

            if (numbersOk(nums, t, area)) {
                val amount = nums[nums.size - 1]
                val billTariff = nums[nums.size - 2]
                val volume = when {
                    nums.size >= 3 -> nums[nums.size - 3]
                    t.perArea -> area
                    else -> null
                }
                if (volume != null) out.add(checkLine(t, volume, billTariff, amount, area, residents))
            }
            i = used + 1
        }
        return out
    }

    /** Строка похожа на начисление: объём × тариф ≈ начислено (для «за м²» хватит тарифа и суммы). */
    private fun numbersOk(nums: List<Double>, t: Tariff, area: Double): Boolean = when {
        nums.size >= 3 -> plausible(nums[nums.size - 3], nums[nums.size - 2], nums[nums.size - 1])
        nums.size == 2 && t.perArea -> plausible(area, nums[0], nums[1])
        else -> false
    }

    /** Начисление ≈ объём × тариф (допуск на округление и ошибки OCR). */
    private fun plausible(volume: Double, tariff: Double, amount: Double): Boolean =
        amount > 0 && abs(volume * tariff - amount) <= maxOf(1.0, amount * 0.03)

    /**
     * Числа строки. Если OCR разорвал тысячи пробелом («1 215,00») — склеиваем
     * только соседние токены «1» + «215,00», чтобы не склеить колонки «33,87 677,40».
     */
    private fun numbers(line: String): List<Double> {
        val tokens = line.split(' ', '\t').filter { it.isNotEmpty() }
        val res = mutableListOf<Double>()
        var i = 0
        while (i < tokens.size) {
            val t = tokens[i]
            if (t.matches(intTokenRe) && i + 1 < tokens.size && tokens[i + 1].matches(thousandTailRe)) {
                res.add((t + tokens[i + 1]).replace(',', '.').toDouble())
                i += 2
                continue
            }
            numRe.findAll(t).forEach { res.add(it.value.replace(',', '.').toDouble()) }
            i++
        }
        return res
    }

    /* ---------- сверка ---------- */

    private fun checkLine(
        t: Tariff, volume: Double?, billTariff: Double, amount: Double,
        area: Double, residents: Int
    ): ReceiptLine {
        val issues = mutableListOf<String>()
        var expected = amount
        var overpay = 0.0
        var applied = false

        val byTariff: Double? = when {
            t.perArea -> area * t.tariff
            volume != null -> volume * t.tariff
            else -> null
        }

        if (abs(billTariff - t.tariff) > 0.005) {
            issues.add("В квитанции тариф ${money(billTariff)} ₽/${t.unit} вместо ${money(t.tariff)} ₽/${t.unit} (${t.basis}).")
            if (byTariff != null) {
                overpay = amount - byTariff
                expected = byTariff
                applied = true
            }
        } else if (byTariff != null && abs(amount - byTariff) > 0.5) {
            issues.add("Начислено ${money(amount)} ₽, а по тарифу ${money(t.tariff)} ₽/${t.unit} должно быть ${money(byTariff)} ₽.")
            overpay = amount - byTariff
            expected = byTariff
            applied = true
        }

        val norm = t.norm
        val normVolume: Double? = when {
            norm == null -> null
            t.normPerSqm -> norm * area
            residents > 0 -> norm * residents
            else -> null
        }
        if (norm != null && normVolume != null && volume != null && volume > normVolume * 1.05) {
            val normAmount = normVolume * t.tariff
            val who = if (t.normPerSqm) "${num(area)} м²" else "$residents чел."
            issues.add(
                "Объём ${num(volume)} ${t.unit} выше норматива ${num(norm)} × $who = ${num(normVolume)} ${t.unit} — " +
                    "если счётчик не установлен, начисление не может быть больше норматива."
            )
            if (!applied && normAmount < amount) {
                overpay = amount - normAmount
                expected = normAmount
                applied = true
            }
        }

        if (overpay < 0.01) overpay = 0.0

        return ReceiptLine(
            service = t.service,
            volume = volume,
            unit = t.unit,
            billTariff = billTariff,
            baseTariff = t.tariff,
            amount = round2(amount),
            expected = round2(expected),
            overpay = round2(overpay),
            status = if (issues.isNotEmpty()) LineStatus.DISPUTE else LineStatus.OK,
            comment = issues.joinToString(" ")
        )
    }

    /* ---------- претензия ---------- */

    fun buildClaim(r: Receipt, address: String): String {
        val sb = StringBuilder()
        sb.append("ПРЕТЕНЗИЯ\nна перерасчёт платы за жилищно-коммунальные услуги\n\n")
        sb.append("Кому: УК «Комфорт-Сервис»\n")
        sb.append("Адрес: $address\n\n")
        sb.append("По результатам проверки квитанции за ${r.month} выявлены расхождения между начисленной платой и расчётом по тарифам и нормативам на сумму ${money(r.overpay)} ₽:\n\n")
        r.disputed.forEachIndexed { i, l ->
            sb.append("${i + 1}. ${l.service}: ${l.comment} Переплата — ${money(l.overpay)} ₽.\n")
        }
        sb.append("\nНа основании статей 156, 157 ЖК РФ и Правил предоставления коммунальных услуг (постановление Правительства РФ № 354) прошу:\n")
        sb.append("1. Провести перерасчёт платы за ЖКУ на сумму ${money(r.overpay)} ₽.\n")
        sb.append("2. Направить письменный ответ с детализацией начислений в течение 30 дней.\n\n")
        sb.append("Приложение: фото квитанции за ${r.month}.\n\n")
        sb.append("Дата: ${today()}\t\tПодпись: ______________")
        return sb.toString()
    }

    /* ---------- форматирование ---------- */

    fun money(v: Double): String {
        val s = String.format(Locale.US, "%.2f", v)
        val parts = s.split(".")
        val intPart = parts[0].reversed().chunked(3).joinToString("\u00A0").reversed()
        return "$intPart,${parts[1]}"
    }

    fun num(v: Double): String =
        String.format(Locale.US, "%.3f", v).trimEnd('0').trimEnd('.').replace('.', ',')

    private fun round2(v: Double): Double = Math.round(v * 100.0) / 100.0

    fun currentMonth(): String {
        val months = listOf("январь", "февраль", "март", "апрель", "май", "июнь",
            "июль", "август", "сентябрь", "октябрь", "ноябрь", "декабрь")
        val c = Calendar.getInstance()
        return months[c.get(Calendar.MONTH)] + " " + c.get(Calendar.YEAR)
    }

    private fun today(): String {
        val c = Calendar.getInstance()
        return String.format(
            Locale.US, "%02d.%02d.%d",
            c.get(Calendar.DAY_OF_MONTH), c.get(Calendar.MONTH) + 1, c.get(Calendar.YEAR)
        )
    }
}
