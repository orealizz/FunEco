# Использование FunEco

Валюты, лимиты и подключение к базе задаются в config.yml, сообщения — в messages.yml.

| Команда | Действие |
|---|---|
| /eco add Alex charge 100 7d cashback | Начислить 100 чарджей на семь дней |
| /balance Alex charge | Посмотреть баланс |
| /eco history Alex charge | Открыть историю |

Права администратора — funeco.admin. При списании первыми расходуются средства с ближайшим сроком сгорания.

API FunEcoAPI зарегистрирован в Bukkit ServicesManager. Операции возвращают CompletableFuture. Обрабатывайте результат асинхронно и переносите обращения к Bukkit в основной поток.

Для сборки нужны JDK 25, Maven и FunLibrary в локальном Maven-репозитории. Выполните `mvn clean verify`, JAR появится в target. Авторелиз запускается при push в main, версия читается из pom.xml.

[Подробный справочник](reference.md)
