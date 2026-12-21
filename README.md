# MyHealthApp

Android-приложение для дневника здоровья: питание и калории, вес,
пульс и давление, физическая активность, профиль и напоминания о лекарствах.
Есть графики, экспорт дневников в PDF и интеграция с Health Connect.
Бэкенд Symfony/API Platform находится в отдельном репозитории `MyHealth`.

Стек: Kotlin/Java, Jetpack Compose и Material 3, Retrofit, Health Connect, WorkManager.
Основные экраны и оболочка используют Compose. Навигация сохраняет NavController,
Fragment-стеки и граф `mobile_navigation.xml` через совместимый NavHost; графики
и системные диалоги используют существующие Android-компоненты.
Минимальная версия Android — 8.0 (API 26); compile SDK — 37.2, target SDK — 37.

## Сборка

Нужны JDK 17 и Android SDK. Откройте проект в Android Studio или используйте
Gradle Wrapper из корня репозитория:

```sh
JAVA_HOME=/path/to/jdk-17 ANDROID_HOME=/path/to/android-sdk \
  ./gradlew :app:assembleDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`.
Адрес API задаётся полем `API_BASE_URL` в `app/build.gradle`;
по умолчанию используется `https://myhealth.hellsingoff.org/`.
Для локального сервера укажите адрес, доступный с устройства/эмулятора;
`localhost` на устройстве относится к самому устройству.

## Проверки

```sh
JAVA_HOME=/path/to/jdk-17 ANDROID_HOME=/path/to/android-sdk \
  ./gradlew :app:lintDebug :app:testDebugUnitTest
```

При подключённом устройстве или запущенном эмуляторе:

```sh
./gradlew :app:connectedDebugAndroidTest
```

Debug APK подходит для локальной установки. Подпись и публикация release
настроены в CI; подробности — в [инструкции CI/CD](docs/ci-cd.md).

## Структура и документация

- `app/src/main/java/com/example/myhealth/ui/` — экраны, графики и дневники.
- `network/` и `time/` в том же пакете — API, сессии и разбор времени.
- `health/` — Health Connect и синхронизация данных устройства.
- `app/src/test/`, `app/src/androidTest/` — JVM- и инструментальные тесты.
- `app/src/debug/` — тестовые хосты, прежние XML-эталоны и их View-адаптеры;
  в release они не входят. ViewBinding отключён.
- [План и результаты миграции клиента](CLIENT_MIGRATION_PLAN.md).
- [Аудит Compose, Kotlin и подтверждений форм](docs/client-migration-audit.md).
- [Health Connect](docs/health-connect.md), [обновление клиента](docs/client-upgrade.md).
- [Календарные дни и часовые пояса](docs/calendar-days.md).

API-время измерений преобразуется в часовой пояс устройства через `ApiDateTime`.
Даты питания и рождения остаются календарными датами без перевода часового пояса.
