package ru.orenburg.assistant.domain

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.CookieHandler
import java.net.CookieManager
import java.net.CookiePolicy
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Результат прямой подачи показаний поставщику. */
data class SubmitResult(val ok: Boolean, val message: String)

/**
 * Прямая подача показаний в системы поставщиков без браузера:
 *  • Газ — web-форма «Передать показания счётчика» на orenburgregiongaz.ru (Drupal Webform #4765);
 *  • ХВС — сервис «Показания ИПУ» АО «Система «Город»» на orenpay.ru (AJAX-приём показаний).
 *
 * Отправка идёт по HTTPS на официальные сайты поставщиков с данными лицевого счёта пользователя.
 * Если сайт изменит форму/endpoint, вернётся ok = false с текстом ошибки — показание при этом
 * всё равно сохраняется локально в AppState.
 */
object MeterSubmitter {

    private const val GAS_FORM_URL =
        "https://orenburgregiongaz.ru/fizicheskim-licam/zayavki/peredat-pokazaniya-schetchika"
    private const val GAS_FORM_ANCHOR = "id=\"webform-client-form-4765\""
    private const val HVS_PAGE_URL = "https://orenpay.ru/?content_part=ipu_data"
    private const val HVS_LOAD_URL =
        "https://orenpay.ru/for_abonent/online_services/ipu/load_ipu_ajax.php"
    private const val HVS_SEND_URL =
        "https://orenpay.ru/for_abonent/online_services/ipu/pokazaniya_ipu_accpu.php"

    private const val UA =
        "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"

    private val HIDDEN_FIELDS = listOf(
        "form_id", "form_build_id", "details[sid]", "details[page_num]", "details[page_count]",
        "details[finished]", "honeypot_time", "webform_ajax_wrapper_id", "captcha_sid", "captcha_token"
    )

    init {
        // Куки сайтов поставщиков (сессия формы/капчи) держим в памяти процесса
        CookieHandler.setDefault(CookieManager(null, CookiePolicy.ACCEPT_ALL))
    }

    /**
     * Подать показание напрямую поставщику.
     * @param type «Газ» / «ХВС» / «ГВС» / «Электро»
     * @param account номер лицевого счёта
     * @param value показание строкой («1234,5» или «1234.5»)
     * @param phone контактный телефон (для SMS-подтверждения и формы газа)
     */
    suspend fun submit(type: String, account: String, value: String, phone: String): SubmitResult =
        withContext(Dispatchers.IO) {
            try {
                when (type) {
                    "Газ" -> submitGas(account, value, phone)
                    "ХВС" -> submitHvs(account, value, phone)
                    else -> SubmitResult(
                        false,
                        "Прямая подача для «$type» пока не подключена — показание сохранено в приложении"
                    )
                }
            } catch (e: Exception) {
                SubmitResult(false, "Не удалось связаться с сайтом поставщика: ${e.message ?: "ошибка сети"}")
            }
        }

    /* ---------- Газ: Оренбургоблгаз ---------- */

    private fun submitGas(account: String, value: String, phone: String): SubmitResult {
        val page = http("GET", GAS_FORM_URL, null, GAS_FORM_URL, false)
            ?: return SubmitResult(false, "Сайт orenburgregiongaz.ru недоступен")
        val start = page.indexOf(GAS_FORM_ANCHOR)
        if (start < 0) return SubmitResult(false, "Форма передачи показаний на сайте поставщика изменилась")
        val end = page.indexOf("</form>", start).let { if (it < 0) page.length else it }
        val form = page.substring(start, end)

        val fields = LinkedHashMap<String, String>()
        Regex("<input[^>]*name=\"([^\"]+)\"[^>]*value=\"([^\"]*)\"").findAll(form).forEach { m ->
            fields[m.groupValues[1]] = m.groupValues[2]
        }

        val body = StringBuilder()
        fun add(k: String, v: String) {
            if (body.isNotEmpty()) body.append('&')
            body.append(enc(k)).append('=').append(enc(v))
        }
        HIDDEN_FIELDS.forEach { k -> fields[k]?.let { add(k, it) } }
        add("submitted[nom_ls]", account)
        add("submitted[pokaz]", value.replace(',', '.'))
        add("submitted[no_telef]", phone)
        add("submitted[soglasie][1]", "1")
        add("op", "Отправить показания")
        add("mrg_special_id", "") // honeypot-поле должно остаться пустым

        val resp = http("POST", GAS_FORM_URL, body.toString(), GAS_FORM_URL, false)
            ?: return SubmitResult(false, "Сайт orenburgregiongaz.ru не ответил")
        val msg = drupalMessage(resp)
        return when {
            msg.first == "error" -> SubmitResult(false, "Оренбургоблгаз не принял показания: ${msg.second}")
            msg.first == "ok" -> SubmitResult(true, "Показания приняты Оренбургоблгазом: ${msg.second}")
            resp.contains("Спасибо", true) || resp.contains("Показания приняты", true) ||
                resp.contains("сообщение отправлено", true) ->
                SubmitResult(true, "Показания приняты Оренбургоблгазом")
            else -> SubmitResult(true, "Запрос отправлен в Оренбургоблгаз")
        }
    }

    /** Текст блока сообщений Drupal: («error»|«ok»|«», текст). */
    private fun drupalMessage(html: String): Pair<String, String> {
        val m = Regex("<div[^>]*class=\"[^\"]*messages[^\"]*\"[^>]*>(.*?)</div>", RegexOption.DOT_MATCHES_ALL)
            .find(html) ?: return "" to ""
        val cls = Regex("class=\"([^\"]*)\"").find(m.value)?.groupValues?.get(1) ?: ""
        val text = m.groupValues[1]
            .replace(Regex("<[^>]+>"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        return (if (cls.contains("error")) "error" else "ok") to text
    }

    /* ---------- ХВС: Оренбург Водоканал / АО «Система «Город»» ---------- */

    private fun submitHvs(account: String, value: String, phone: String): SubmitResult {
        val load = http(
            "POST", HVS_LOAD_URL,
            "invoice=" + enc(account) + "&type=gorod",
            HVS_PAGE_URL, true
        ) ?: return SubmitResult(false, "Сайт orenpay.ru недоступен")

        val trimmed = load.trim()
        if (!trimmed.startsWith("[")) {
            val err = try {
                JSONObject(trimmed).optJSONObject("errors")?.optString("text").orEmpty()
            } catch (e: Exception) {
                ""
            }
            return SubmitResult(false, err.ifBlank { "Лицевой счёт не найден в системе «Система «Город»" })
        }
        val arr = try {
            JSONArray(trimmed)
        } catch (e: Exception) {
            return SubmitResult(false, "Неожиданный ответ orenpay.ru")
        }
        if (arr.length() == 0) return SubmitResult(false, "По лицевому счёту нет приборов учёта")
        val dev = arr.getJSONObject(0)
        val accPu = dev.optString("acc_pu")
        val znum = dev.optString("number")
        val name = dev.optString("name").ifBlank { "ИПУ" }
        val idNum = dev.optString("ID_NUM").ifBlank { dev.optString("id_num") }

        val body = "acc_pu=" + enc(accPu) +
            "&znum=" + enc(znum) +
            "&data=" + enc(value.replace(',', '.')) +
            "&num=" + enc(idNum) +
            "&phone=" + enc(phone) +
            "&be_sms="

        val resp = http("POST", HVS_SEND_URL, body, HVS_PAGE_URL, true)
            ?: return SubmitResult(false, "Сайт orenpay.ru не ответил")
        val j = try {
            JSONObject(resp.trim())
        } catch (e: Exception) {
            return SubmitResult(false, "Неожиданный ответ orenpay.ru")
        }
        val status = j.optString("status")
        val message = j.optString("message")
        return if (status == "success") {
            SubmitResult(true, "$name ($znum): ${message.ifBlank { "показания приняты" }}")
        } else {
            SubmitResult(false, message.ifBlank { "Поставщик не принял показания" })
        }
    }

    /* ---------- HTTP ---------- */

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    private fun http(
        method: String,
        url: String,
        body: String?,
        referer: String,
        ajax: Boolean
    ): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 15_000
                readTimeout = 20_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", UA)
                setRequestProperty("Accept", "text/html,application/json,*/*")
                setRequestProperty("Accept-Language", "ru-RU,ru;q=0.9")
                setRequestProperty("Referer", referer)
                if (ajax) setRequestProperty("X-Requested-With", "XMLHttpRequest")
                if (body != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                    outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                }
            }
            val code = conn.responseCode
            val stream = if (code in 200..399) conn.inputStream else conn.errorStream
            stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
        } catch (e: Exception) {
            null
        } finally {
            try {
                conn?.disconnect()
            } catch (_: Exception) {
            }
        }
    }
}
