# FunEco

Для сборки нужны Maven, JDK 25 и собранная соседняя FunLibrary в `../FunLibrary/target/FunLibrary-1.0-SNAPSHOT.jar`. Выполните `mvn clean package`. На сервер Paper 26.3 установите оба плагина. Kotlin 2.5.0 и драйверы предоставляет FunLibrary. PlaceholderAPI и расширение Formatter необязательны.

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

В FunLibrary используйте `<funeco_balance_charge>` с контекстом игрока, в PlaceholderAPI — `%funeco_balance_charge%`. Вместо charge можно подставить ID любой валюты. Оба возвращают целое число без оформления. Пока снимок загружается, значение отсутствует. Кеш живёт до 15 секунд и сбрасывается при локальном изменении или истечении срока. Для денежных решений используйте API.

## API

Добавьте зависимость от FunEco. После асинхронного запуска получите `su.funtime.eco.api.FunEcoAPI` через Bukkit ServicesManager. Если сервис ещё не зарегистрирован, дождитесь ServiceRegisterEvent. Методы возвращают CompletableFuture с EconomyResult.Success или EconomyResult.Failure. Доступны balance, balances, has, deposit, withdraw, set, transfer, history, entries и execute. Для внешних записей указывайте уникальный key и повторяйте тот же запрос с тем же ключом при неопределённом результате. Инициатора передавайте через EconomyOperation.initiator.

После commit перевод публикует только EconomyTransferEvent, set публикует EconomyDepositEvent или EconomyWithdrawEvent по знаку разницы. Сгорание публикует EconomyExpireEvent. История сохраняется в БД. При аварийном завершении доставка события не гарантируется.
