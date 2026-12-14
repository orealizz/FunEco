# 💰 FunEco

Мультивалютная экономика для Paper 26.3. Каждое начисление хранит источник и срок действия. При списании первыми расходуются средства, которые сгорят раньше.

- 🪙 Валюты и лимиты задаются в YAML.
- 📜 История начислений, переводов, списаний и сгораний хранится в SQLite или MySQL.
- 🔌 Асинхронный API, события Bukkit и плейсхолдеры для FunLibrary и PlaceholderAPI.

## 🚀 Быстрый старт

Скачайте [FunEco](https://github.com/orealizz/FunEco/releases/latest) и установите вместе с [FunLibrary](https://github.com/orealizz/FunLibrary) в папку `plugins`. Запустите сервер на Java 25. По умолчанию используется SQLite.

```text
/eco add Alex charge 100 7d cashback
/balance Alex charge
/eco history Alex charge
```

[📖 Команды, настройка и API](docs/guide.md) · [🛠 Сборка и релизы](docs/guide.md#сборка-и-релизы)
