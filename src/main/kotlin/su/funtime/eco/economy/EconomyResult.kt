package su.funtime.eco.economy

import java.util.UUID

sealed interface EconomyResult<out T> {
    data class Success<T>(val value: T) : EconomyResult<T>
    data class Failure(val reason: Reason) : EconomyResult<Nothing>
}

enum class Reason(val message: String) {
    CURRENCY("Неизвестная валюта."),
    AMOUNT("Некорректная сумма."),
    FUNDS("Недостаточно средств."),
    LIMIT("Превышен максимальный баланс."),
    EXPIRATION("Некорректный срок."),
    SOURCE("Неизвестный источник."),
    STORAGE("Не удалось подтвердить операцию. Проверьте историю."),
    STOPPED("Сервис экономики остановлен."),
    CONFLICT("Этот ключ уже использован для другой операции."),
    TARGET("Недопустимый получатель."),
    ARGUMENT("Некорректные параметры операции.")
}

data class Receipt(val id: UUID?, val balance: Long, val delta: Long, val recipientBalance: Long?, val replay: Boolean = false)

internal class Refusal(val reason: Reason) : RuntimeException(reason.message)
