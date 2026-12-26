package ru.orenburg.assistant.data

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import ru.orenburg.assistant.domain.Assistant
import java.util.Locale

/* ---------- модели ---------- */

data class User(
    var name: String,
    var phone: String,
    var verified: Boolean,
    var push: Boolean
)

data class Account(val id: String, val address: String)

data class Reading(
    val acc: String,
    val type: String,
    val value: Double,
    val decimals: Int,
    val unit: String,
    val at: Long,
    val ok: Boolean = true,
    val note: String = ""
) {
    fun display(): String = String.format(Locale.US, "%.${decimals}f", value)
}

data class Step(val s: String, val at: Long)

data class Appeal(
    val id: String,
    val type: String,
    val title: String,
    val address: String,
    val text: String,
    val authority: String,
    val status: String,
    val at: Long,
    val photo: String? = null,
    val history: List<Step> = emptyList()
)

data class Feedback(
    val id: String,
    val name: String,
    val contact: String,
    val message: String,
    val at: Long
)

sealed interface ChatAct {
    data class Topic(val v: String) : ChatAct
    data class AppealAct(val title: String, val authority: String, val text: String) : ChatAct
    data class Open(val id: String) : ChatAct
}

data class Chip(val text: String, val icon: String? = null, val act: ChatAct? = null)

data class ChatMessage(
    val id: Long,
    val fromUser: Boolean,
    val text: String,
    val chips: List<Chip> = emptyList(),
    val typing: Boolean = false
)

/* ---------- состояние приложения ---------- */

class AppState(app: Application) : AndroidViewModel(app) {

    private val prefs = app.getSharedPreferences("orenburg", Context.MODE_PRIVATE)

    var user by mutableStateOf(User("Иван Петров", "+7 922 000-45-67", verified = true, push = true))
        private set
    val accounts = mutableStateListOf<Account>()
    val readings = mutableStateListOf<Reading>()
    val appeals = mutableStateListOf<Appeal>()
    val feedbacks = mutableStateListOf<Feedback>()
    val chat = mutableStateListOf<ChatMessage>()

    /** Результат последней проверки квитанции («Квитанция под контролем»). */
    var receipt by mutableStateOf<Receipt?>(null)

    /** Запрос на открытие карточки обращения из чата — обрабатывается в AppRoot. */
    var pendingOpenAppeal by mutableStateOf<String?>(null)
        private set

    private var chatInit = false
    private var nextMsgId = 1L

    init {
        if (!load()) seed()
    }

    /* ---------- показания ---------- */

    fun addReading(
        acc: String,
        type: String,
        value: Double,
        decimals: Int,
        unit: String,
        ok: Boolean = true,
        note: String = ""
    ) {
        readings.add(Reading(acc, type, value, decimals, unit, System.currentTimeMillis(), ok, note))
        save()
    }

    fun lastReading(acc: String, type: String): Reading? =
        readings.lastOrNull { it.acc == acc && it.type == type }

    /* ---------- лицевые счета и телефон ---------- */

    fun addAccount(id: String, address: String): Boolean {
        if (accounts.any { it.id == id }) return false
        accounts.add(Account(id, address))
        save()
        return true
    }

    fun updatePhone(phone: String) {
        user = user.copy(phone = phone, verified = true)
        save()
    }

    /** Сохранить имя и телефон пользователя (профиль). */
    fun updateUser(name: String, phone: String) {
        user = user.copy(name = name, phone = phone, verified = true)
        save()
    }

    /**
     * Изменить лицевой счёт: номер и адрес. Если номер сменился — ссылки
     * на старый номер в показаниях также обновляются.
     */
    fun updateAccount(oldId: String, newId: String, address: String): Boolean {
        val i = accounts.indexOfFirst { it.id == oldId }
        if (i < 0) return false
        if (newId != oldId && accounts.any { it.id == newId }) return false
        accounts[i] = Account(newId, address)
        if (newId != oldId) {
            for (k in readings.indices) {
                if (readings[k].acc == oldId) readings[k] = readings[k].copy(acc = newId)
            }
        }
        save()
        return true
    }

    /** Удалить лицевой счёт. Последний счёт удалить нельзя. */
    fun removeAccount(id: String): Boolean {
        if (accounts.size <= 1) return false
        val i = accounts.indexOfFirst { it.id == id }
        if (i < 0) return false
        accounts.removeAt(i)
        save()
        return true
    }

    fun setPush(on: Boolean) {
        user.push = on
        save()
    }

    /* ---------- обращения ---------- */

    private fun newAppealId(): String = "№ОБ-2026-" + (4800 + (0..199).random())

    fun addDumpAppeal(
        address: String,
        note: String,
        photoPath: String?,
        problem: String = "Несанкционированная свалка",
        authority: String = "Управление благоустройства администрации г. Оренбурга"
    ): Appeal {
        val id = newAppealId()
        val at = System.currentTimeMillis()
        val type = if (problem.contains("свалк", true) || problem.contains("мусор", true)) "Свалка" else "ЖКХ"
        val appeal = Appeal(
            id = id,
            type = type,
            title = problem,
            address = address,
            text = note.ifBlank { "Зафиксирована проблема: $problem. Фото приложено." },
            authority = authority,
            status = "Направлено",
            at = at,
            photo = photoPath,
            history = listOf(
                Step("Обращение создано", at),
                Step("Направлено: $authority", at + 1000)
            )
        )
        appeals.add(0, appeal)
        save()
        return appeal
    }

    private fun createAppeal(title: String, authority: String, text: String, type: String = "ЖКХ"): Appeal {
        val id = newAppealId()
        val at = System.currentTimeMillis()
        val addr = accounts.getOrNull(0)?.address ?: "г. Оренбург"
        val appeal = Appeal(
            id = id,
            type = type,
            title = title,
            address = addr,
            text = text.ifBlank { "Проблема описана в обращении." },
            authority = authority,
            status = "Направлено",
            at = at,
            history = listOf(
                Step("Обращение создано", at),
                Step("Направлено: $authority", at + 1000)
            )
        )
        appeals.add(0, appeal)
        save()
        return appeal
    }

    /** Претензия в УК по итогам проверки квитанции. */
    fun addClaimAppeal(title: String, text: String): Appeal =
        createAppeal(title, "УК «Комфорт-Сервис»", text, "Претензия")

    /** Обращение к разработчикам из раздела «Ещё». */
    fun addFeedback(name: String, contact: String, message: String): Feedback {
        val fb = Feedback(
            id = "DEV-" + (1000..9999).random(),
            name = name, contact = contact, message = message,
            at = System.currentTimeMillis()
        )
        feedbacks.add(0, fb)
        save()
        return fb
    }

    /* ---------- чат с ИИ ---------- */

    fun ensureChat() {
        if (chatInit) return
        chatInit = true
        chat.add(Assistant.greeting(nextMsgId++))
    }

    fun sendUserText(text: String) = handle(text, null)

    fun onChip(chip: Chip) = handle(chip.text, chip.act)

    private fun handle(text: String, act: ChatAct?) {
        when (act) {
            is ChatAct.Open -> {
                pendingOpenAppeal = act.id
                return
            }
            is ChatAct.AppealAct -> {
                chat.add(ChatMessage(nextMsgId++, fromUser = true, text = "Сформировать обращение"))
                val appeal = createAppeal(act.title, act.authority, act.text)
                chat.add(
                    ChatMessage(
                        nextMsgId++, fromUser = false,
                        text = "Принято. Ваше обращение передано в ${act.authority}.\nНомер обращения: ${appeal.id}",
                        chips = listOf(Chip("Открыть обращение", "doc", ChatAct.Open(appeal.id)))
                    )
                )
                return
            }
            else -> {
                chat.add(ChatMessage(nextMsgId++, fromUser = true, text = text))
                val typingId = nextMsgId++
                chat.add(ChatMessage(typingId, fromUser = false, text = "", typing = true))
                viewModelScope.launch {
                    delay(700)
                    val idx = chat.indexOfFirst { it.id == typingId }
                    if (idx >= 0) chat.removeAt(idx)
                    chat.add(Assistant.reply(nextMsgId++, text, act))
                }
            }
        }
    }

    fun consumePendingOpen() {
        pendingOpenAppeal = null
    }

    /* ---------- сброс ---------- */

    fun reset() {
        prefs.edit().clear().apply()
        seed()
        chat.clear()
        chatInit = false
        nextMsgId = 1L
    }

    /* ---------- хранение ---------- */

    private fun seed() {
        accounts.clear()
        accounts.add(Account("12345678", "г. Оренбург, ул. Промысловая, 12, кв. 45"))
        accounts.add(Account("87654321", "г. Орск, просп. Ленина, 7, кв. 12"))
        readings.clear()
        appeals.clear()
        feedbacks.clear()
        val t = System.currentTimeMillis()
        val d = 86_400_000L
        appeals.add(
            Appeal(
                id = "№ОБ-2026-4791", type = "ЖКХ", title = "Протечка кровли в подъезде",
                address = "г. Оренбург, ул. Промысловая, 12",
                text = "На лестничной клетке между 4 и 5 этажом течёт кровля, вода попадает на проводку.",
                authority = "УК «Комфорт-Сервис»", status = "В работе", at = t - 3 * d,
                history = listOf(
                    Step("Обращение создано", t - 3 * d),
                    Step("Направлено в УК «Комфорт-Сервис»", t - 3 * d + 3_600_000),
                    Step("Зарегистрировано, срок ответа — 30 дней", t - 2 * d)
                )
            )
        )
        appeals.add(
            Appeal(
                id = "№ОБ-2026-4802", type = "Свалка",
                title = "Несанкционированная свалка строительного мусора",
                address = "г. Оренбург, ул. Промышленная, 12",
                text = "Стихийная свалка у гаражей, примерно 3×4 метра, въезд со стороны дороги.",
                authority = "Управление благоустройства администрации г. Оренбурга",
                status = "Направлено", at = t - 5 * 3_600_000L,
                history = listOf(
                    Step("Обращение создано", t - 5 * 3_600_000L),
                    Step("Направлено в администрацию города", t - 4 * 3_600_000L)
                )
            )
        )
        save()
    }

    private fun save() {
        val root = JSONObject()
        root.put(
            "user",
            JSONObject().put("name", user.name).put("phone", user.phone)
                .put("verified", user.verified).put("push", user.push)
        )
        root.put("accounts", JSONArray().also { arr ->
            accounts.forEach { arr.put(JSONObject().put("id", it.id).put("address", it.address)) }
        })
        root.put("readings", JSONArray().also { arr ->
            readings.forEach {
                arr.put(
                    JSONObject().put("acc", it.acc).put("type", it.type).put("value", it.value)
                        .put("decimals", it.decimals).put("unit", it.unit).put("at", it.at)
                        .put("ok", it.ok).put("note", it.note)
                )
            }
        })
        root.put("appeals", JSONArray().also { arr ->
            appeals.forEach { ap ->
                val o = JSONObject()
                    .put("id", ap.id).put("type", ap.type).put("title", ap.title)
                    .put("address", ap.address).put("text", ap.text)
                    .put("authority", ap.authority).put("status", ap.status).put("at", ap.at)
                ap.photo?.let { o.put("photo", it) }
                o.put("history", JSONArray().also { h ->
                    ap.history.forEach { h.put(JSONObject().put("s", it.s).put("at", it.at)) }
                })
                arr.put(o)
            }
        })
        root.put("feedbacks", JSONArray().also { arr ->
            feedbacks.forEach {
                arr.put(
                    JSONObject().put("id", it.id).put("name", it.name).put("contact", it.contact)
                        .put("message", it.message).put("at", it.at)
                )
            }
        })
        prefs.edit().putString(KEY, root.toString()).apply()
    }

    private fun load(): Boolean {
        val raw = prefs.getString(KEY, null) ?: return false
        return try {
            val root = JSONObject(raw)
            val u = root.optJSONObject("user")
            if (u != null) {
                user = User(
                    u.optString("name", "Пользователь"),
                    u.optString("phone", ""),
                    u.optBoolean("verified", false),
                    u.optBoolean("push", true)
                )
            }
            accounts.clear()
            root.optJSONArray("accounts")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    accounts.add(Account(o.getString("id"), o.getString("address")))
                }
            }
            readings.clear()
            root.optJSONArray("readings")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    readings.add(
                        Reading(
                            o.getString("acc"), o.getString("type"), o.getDouble("value"),
                            o.optInt("decimals", 3), o.getString("unit"), o.getLong("at"),
                            o.optBoolean("ok", true), o.optString("note", "")
                        )
                    )
                }
            }
            appeals.clear()
            root.optJSONArray("appeals")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val hist = mutableListOf<Step>()
                    o.optJSONArray("history")?.let { h ->
                        for (j in 0 until h.length()) {
                            val s = h.getJSONObject(j)
                            hist.add(Step(s.getString("s"), s.getLong("at")))
                        }
                    }
                    appeals.add(
                        Appeal(
                            o.getString("id"), o.getString("type"), o.getString("title"),
                            o.getString("address"), o.getString("text"), o.getString("authority"),
                            o.getString("status"), o.getLong("at"),
                            if (o.has("photo")) o.getString("photo") else null,
                            hist
                        )
                    )
                }
            }
            feedbacks.clear()
            root.optJSONArray("feedbacks")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    feedbacks.add(
                        Feedback(
                            o.getString("id"), o.optString("name"), o.optString("contact"),
                            o.getString("message"), o.getLong("at")
                        )
                    )
                }
            }
            accounts.isNotEmpty()
        } catch (e: Exception) {
            false
        }
    }

    companion object {
        private const val KEY = "state_v1"
    }
}
