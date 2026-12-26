package ru.orenburg.assistant.data

enum class LineStatus { OK, DISPUTE }

/** Одна строка квитанции: услуга, объём, тариф, начислено — и вердикт сверки. */
data class ReceiptLine(
    val service: String,
    val volume: Double?,
    val unit: String,
    val billTariff: Double?,
    val baseTariff: Double,
    val amount: Double,
    val expected: Double,
    val overpay: Double,
    val status: LineStatus,
    val comment: String
)

data class Receipt(
    val month: String,
    val address: String,
    val area: Double,
    val residents: Int,
    val lines: List<ReceiptLine>,
    val photo: String? = null,
    val demo: Boolean = false
) {
    val total: Double get() = lines.sumOf { it.amount }
    val expectedTotal: Double get() = lines.sumOf { it.expected }
    val overpay: Double get() = lines.sumOf { it.overpay }
    val overpayYear: Double get() = overpay * 12
    val disputed: List<ReceiptLine> get() = lines.filter { it.status == LineStatus.DISPUTE }
}
