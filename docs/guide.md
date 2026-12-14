# FunEco

## Установка

Для Paper 26.3 нужны Java 25, FunLibrary и FunEco. PlaceholderAPI и расширение Formatter устанавливаются по желанию. В config.yml выберите sqlite или mysql. Для MySQL укажите адрес host в формате host:port, имя существующей базы, пользователя и пароль. Не публикуйте рабочий конфиг.

## Команды

- `/balance [игрок] [валюта]` показывает балансы. Для просмотра чужих счетов нужно `funeco.balance.others`.
- `/charges [страница]` показывает игроку его баланс и историю чарджей.
- `/eco add <игрок> <валюта> <сумма> [срок] [источник]`
- `/eco set <игрок> <валюта> <сумма> [срок] [источник]`
- `/eco take <игрок> <валюта> <сумма>`
- `/eco history <игрок> <валюта> [страница]`
- `/eco reload` перечитывает оба YAML. Для изменения подключения к БД перезапустите сервер.

Алиасы `/eeco`, `/economy`, `/eeconomy`. Права `funeco.admin.add`, `funeco.admin.set`, `funeco.admin.take`, `funeco.admin.history`, `funeco.admin.reload` входят в `funeco.admin`. Консоль может указать UUID или известный серверу ник. При отсутствии ника в кеше используйте UUID.

Источники `admin` (по умолчанию), `donate`, `cashback`. У всех действует срок валюты. Для чарджей по умолчанию 90 дней с каждого начисления. Можно указать только источник, срок в секундах, минутах, часах или днях, либо `never` для бессрочного начисления.

```text
/eco add Alex charge 50 donate
/eco add Alex charge 25 7d cashback
/eco set Alex charge 100 never admin
```

При уменьшении баланса сначала расходуются ближайшие к сгоранию поступления. Перевод сохраняет источник и срок каждой части. Даты в истории выводятся по Москве. В поле name первая форма используется для баланса, вторая для истории.

## Плейсхолдеры

В FunLibrary используйте `<funeco_balance_charge>` с контекстом игрока, в PlaceholderAPI используйте `%funeco_balance_charge%`. Вместо charge можно подставить ID любой валюты. Оба возвращают целое число без оформления. Загрузка начинается до входа игрока. После подтверждения операции обновляется изменённая валюта у каждого участника. Через 15 секунд следующий запрос запускает фоновое чтение. Во время чтения доступно последнее известное значение до 60 секунд с загрузки, но не дольше ближайшего сгорания этой валюты. Пока достоверной суммы нет, выводится пустая строка. Для денежных решений используйте API.

## API

Добавьте зависимость от FunEco. После асинхронного запуска получите `su.funtime.eco.api.FunEcoAPI` через Bukkit ServicesManager. Если сервис ещё не зарегистрирован, дождитесь ServiceRegisterEvent. Методы возвращают CompletableFuture с EconomyResult.Success или EconomyResult.Failure. Доступны balance, balances, has, deposit, withdraw, set, transfer, history, entries и execute. Для внешних записей указывайте уникальный key и повторяйте тот же запрос с тем же ключом при неопределённом результате. Инициатора передавайте через EconomyOperation.initiator.

После commit перевод публикует только EconomyTransferEvent, set публикует EconomyDepositEvent или EconomyWithdrawEvent по знаку разницы. Сгорание публикует EconomyExpireEvent. История сохраняется в БД. При аварийном завершении доставка события не гарантируется.


Пример начисления из Kotlin после регистрации сервиса. Передайте UUID игрока и уникальный ID заказа. Обработайте результат асинхронно, а для вызовов Bukkit вернитесь в основной поток.

```kotlin
import org.bukkit.Bukkit
import su.funtime.eco.api.FunEcoAPI
import su.funtime.eco.economy.EconomySource
import java.util.UUID

fun reward(playerId: UUID, orderId: String) =
    checkNotNull(Bukkit.getServicesManager().load(FunEcoAPI::class.java)) {
        "FunEco ещё не запущен"
    }.deposit(playerId, "charge", 100L, EconomySource.CASHBACK, key = "shop:$orderId")
```

## Сборка и релизы

Из корня FunEco с JDK 25 и Maven выполните

```bash
git clone https://github.com/orealizz/FunLibrary.git .build/FunLibrary
git -C .build/FunLibrary checkout 89763d18b53714dc60e16ad6986d70434500541c
mvn -B -f .build/FunLibrary/pom.xml -DskipTests install
mvn -B clean verify
```

Готовый JAR появится в `target/`. GitHub Actions проверяет пул-реквесты и ветку main. Для публикации измените версию проекта в pom.xml, зафиксируйте изменения и отправьте совпадающий тег вида `v1.0.1`. После успешных тестов в GitHub Releases появятся JAR и контрольная сумма SHA-256.
