# UnboundWatch

[English](README.md) · **Українська** · [Español](README.es.md) · [Deutsch](README.de.md) · [Français](README.fr.md) · [Polski](README.pl.md)

Незалежний Android-застосунок для **Blackview X20**. Підключайте годинник через Bluetooth, перевіряйте заряд і кроки, переглядайте сон і встановлюйте циферблати. Для синхронізації та локальної історії обліковий запис не потрібен.

[**Завантажити APK**](https://github.com/Trotsvitalya/UnboundWatch/releases/download/v0.3.17-dev/UnboundWatch-0.3.17-dev.apk) · [Реліз 0.3.17](https://github.com/Trotsvitalya/UnboundWatch/releases/tag/v0.3.17-dev) · [Макети екранів](docs/screenshots/README.md) · [Зміни версій](CHANGELOG.md)

## Можливості

- Заряд, кроки, остання синхронізація, автоматичне перепідключення, фоновий режим і віджет Android.
- Графіки за день, тиждень, місяць і рік зі шкалою, максимумом і середнім. Межі для кроків і калорій задаються в **Ще → Денна ціль**.
- Окремий екран сну з фазами й попередніми ночами. На графіку можна побачити час і тривалість фази.
- Каталог MoYoung, локальні BIN-файли та конструктор фотоциферблатів. Для фону можна вибрати кадр із GIF.
- Вибіркові сповіщення, погода, керування музикою, камера, налаштування дзвінків через Android і GPS-прогулянки з експортом GPX.

## Встановлення

1. Завантажте APK у розділі **Assets**. Потрібен Android 8 або новіший і підтримка Bluetooth Low Energy.
2. Збережіть поточну прив’язку, закрийте інший застосунок-компаньйон і відкрийте **Головна → Знайти годинник**. На Android 8–11 увімкніть геолокацію для пошуку.
3. Виберіть X20 і перевірте заряд та кроки. Для команд і встановлення циферблата використовуйте відповідні перемикачі й підказки у вкладці **Годинник**.

На одному X20 із прошивкою `MOY-J602-2.0.0` перевірено читання заряду й кроків, встановлення циферблата з каталогу та власного фотоциферблата. Сумісність інших ревізій і перше підключення потребують додаткової перевірки.

## Збірка й тести

Потрібні JDK 17, Android SDK Platform 34 і Build Tools 34.0.0. Укажіть `ANDROID_HOME` або `sdk.dir` у `local.properties`. APK буде у `app/build/outputs/apk/debug/app-debug.apk`.

```powershell
.\gradlew.bat assembleDebug testDebugUnitTest lintDebug
```

```sh
./gradlew assembleDebug testDebugUnitTest lintDebug
```

[Інструкція з встановлення](docs/installation.md) · [Дані та дозволи](docs/privacy.md) · [Дорожня карта](ROADMAP.md) · [Перевірка на годиннику](docs/device-tests.md) · [Участь у проєкті](CONTRIBUTING.md) · [Звіти про проблеми](https://github.com/Trotsvitalya/UnboundWatch/issues/new/choose)
