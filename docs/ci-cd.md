# CI/CD MyHealthApp

Основной репозиторий: `https://forgejo.hellsingoff.org/Leilynne/MyHealthApp`.
GitHub-зеркало: `https://github.com/Leilynne/MyHealthApp`. Основная ветка: `master`.
Сервер CI: `ssh serv`. Для обновления JDK, AGP или SDK действия на сервере не нужны.

## Forgejo pipeline и нейминг

`.forgejo/workflows/android.yml` запускается для PR в `master` и push после мержа.
Имена ресурсов относятся к этому проекту:

| Ресурс                             | Имя                                                  |
| ---------------------------------- | ---------------------------------------------------- |
| Workflow                           | `MyHealthApp CI`                                     |
| Job проверки                       | `android-quality`: `Android · Lint, tests & APKs`    |
| Обязательная итоговая job          | `ci-required`: `CI · Required checks`                |
| Repo-scoped runner                 | `serv-myhealthapp-ci`                                |
| Метки runner                       | `myhealthapp-ci`, `myhealthapp-gate`                 |
| Compose service / контейнер runner | `myhealthapp-ci` / `forgejo-runner-myhealthapp`      |
| Bootstrap image                    | `myhealthapp-ci-job:local`                           |
| Контейнер сборки                   | `myhealthapp-ci-build-<run>-<job>-attempt-<attempt>` |
| Gradle и JDK cache volume          | `myhealthapp-gradle-cache`                           |
| Android SDK cache volume           | `myhealthapp-android-sdk-cache`                      |
| Forgejo Generic Package            | `myhealthapp-android`                                |

`android-quality` выполняет Android Lint, JVM unit-тесты, сборку debug и release APK.
Ошибки останавливают job; предупреждения Lint не блокируют её. Инструментальные
тесты на устройстве не запускаются. Итоговая лёгкая job работает с `if: always()`
и завершается успешно только при успехе всей Android job.

При успешном push в `master` публикуются уже проверенные APK без повторной сборки:

- `myhealthapp-debug.apk` — APK для установки, со стандартной debug-подписью;
- `myhealthapp-release.apk` — установочный release APK с постоянной подписью;
- `SHA256SUMS` — контрольные суммы;
- `release-verification.json` — SHA-256 проверенного release APK и сертификата.

Версия пакета: `master-<полный SHA>-<run_number>-<run_attempt>`. Повторный запуск
создаёт новую версию, так как Generic Packages не разрешает перезапись файла.
Частичный сбой может оставить неполную версию; следующий запуск создаст отдельную.
Debug-ключ на чистом Gradle workspace может отличаться. Для постоянных обновлений
используйте подписанный release APK.

## Постоянная подпись release

Сборка создаёт unsigned APK как промежуточный файл. Только push в `master`
запускает `scripts/ci/sign-release.sh` с repo secrets `RELEASE_KEYSTORE_BASE64`
(PKCS#12, Base64) и `RELEASE_STORE_PASSWORD`. Пароль ключа в PKCS#12 совпадает
с паролем хранилища. PR получает проверки сборки, но не получает ключ подписи.

Постоянный ключ и пароль сохранены на `serv` в закрытом каталоге
`~/myhealthapp-release-signing/` (каталог 0700, файлы 0600). Сохраните защищённую
резервную копию этого каталога: потеря ключа прервёт возможность обновления
установленных release-сборок. Повторная настройка CI должна использовать этот
ключ, а не генерировать новый. В Git находится только публичный отпечаток и alias:
`infra/ci/release-signing.json`.

Подпись выполняется в отдельном контейнере без сети и без исходников приложения.
Он использует JDK/SDK из read-only кешей; пути инструментов передаёт завершившаяся
сборка. Ключ и пароль поступают через stdin в tmpfs с правами 0600, а не в Docker
arguments, environment, кеши или артефакты. Контейнер удаляется при успехе и ошибке;
при потере runner он автоматически удаляется через десять минут.

`release_apk.py` выравнивает APK, подписывает его и запускает `apksigner verify`.
Проверяется точное совпадение сертификата с закреплённым отпечатком. Ошибка,
отсутствующий ключ или другая подпись останавливают публикацию. Непосредственно
перед первым upload проверяются отпечаток в отчёте и SHA-256 файла: APK нельзя
подменить между проверкой и публикацией. Unsigned APK не публикуется.

При переходе с debug на release сертификаты отличаются. Android не разрешит
обновить debug-приложение release-сборкой поверх него; для первого перехода
потребуется удалить debug-приложение (с потерей его локальных данных) или
использовать отдельный applicationId. Последующие release обновляются тем же
постоянным ключом.

## Общая очередь тяжёлых операций на serv

Один rootless Docker daemon обслуживает CI разных проектов на `serv`.
Workflow concurrency ограничивает только этот workflow, поэтому дополнительно
используется существующий межпроектный FIFO-протокол изолированного daemon.

`scripts/ci/shared-queue.sh` использует три инфраструктурные переменные:
`CI_SHARED_LOCK_NAME`, `CI_SHARED_LABEL_PREFIX`, `CI_SHARED_TICKET_PREFIX`.
Канонические значения: `forgejo-ci-lock`, `forgejo.ci`, `forgejo-ci-ticket`.
Они должны точно совпадать с действующим протоколом сервера. Новую отдельную
блокировку для MyHealthApp создавать нельзя: она не сериализует разные проекты.
Общие имена не содержат названия приложения. На время перехода helper также
занимает старый совместимый lock и ставит старые метки на ticket: старые коммиты
и новые проекты продолжают использовать один FIFO, без параллельной сборки.
Legacy-настройки нормализуются в нейтральные; произвольная отдельная очередь отклоняется.

До получения слота работает только лёгкий shell в контейнере ожидания.
После допуска копируются исходники, автоматически готовится окружение и запускается
Gradle. Сам контейнер сборки является владельцем блокировки: при потере runner другие проекты продолжают
видеть живого владельца до окончания тяжёлой операции. Ожидание ограничено 40
минутами, подготовка окружения и Gradle — 90 минутами суммарно, job — 150 минутами
с запасом на очередь и I/O.
Cleanup сначала останавливает worker, затем снимает только принадлежащую ему
блокировку. Чужие stale locks не удаляются этим проектом: их обслуживает общий
reaper сервера. Итоговая gate job и HTTP-публикация APK не занимают тяжёлый слот.

Worker ограничен 2304 MiB / 2 CPU; Gradle использует один worker и heap
1280 MiB. Кеши Gradle/JDK и Android SDK не очищаются. Production Docker socket не монтируется.
Отчёты Lint и unit-тестов копируются в `dist/` workspace job.
Добавьте `myhealthapp-ci-build-*` в существующий idle-only cleanup на `serv`:
удалять только остановленные контейнеры старше принятого общего срока 24h.
Их можно выбирать также по `label=myhealthapp.ci.worker=true`. Живые worker
не трогайте; оба cache volume сохраняйте.

## Однократная подготовка runner

Этот раздел относится только к установке нового runner. Действующий runner на
`serv` уже предоставляет универсальный образ с Python, tar и CA certificates.
Смена Java, Gradle, AGP, SDK и Build Tools не требует пересборки образа или SSH.

Снимок действующей схемы проверен через `ssh serv`: общий стек находится в
`~/forgejo-runner/compose.yaml`, сеть — `forgejo-runner-ci`, Docker daemon —
`forgejo-runner-docker`, SSD/systemd guard — `forgejo-runner.service`.
Не поднимайте отдельный daemon или независимый runner stack.

Сначала получите текущие параметры очереди из существующего серверного helper.
Это конфигурация инфраструктуры, её не нужно коммитить:

```bash
ssh serv 'cat ~/forgejo-runner/shared-queue.sh' \
  | python3 scripts/ci/read-serv-queue.py > /tmp/myhealthapp-shared-queue.json
```

Первоначальная сборка универсального runner-образа тоже занимает общий слот. Передайте только
настройки и файлы CI на сервер и выполните подготовленный helper:

```bash
tar -cf - infra/ci scripts/ci | ssh serv \
  'mkdir -p ~/myhealthapp-ci-setup && tar -xf - -C ~/myhealthapp-ci-setup'
scp /tmp/myhealthapp-shared-queue.json serv:myhealthapp-ci-setup/shared-queue.json
ssh serv 'cd ~/myhealthapp-ci-setup && bash scripts/ci/build-serv-images.sh shared-queue.json'
```

Helper собирает только `infra/ci/bootstrap.Dockerfile`, без JDK и Android SDK.
Он обращается к socket изолированного daemon через его контейнер, а не к
production daemon. При прерывании подготовки он сохраняет reservation, чтобы
не освободить слот при ещё работающем builder. Перед ручным снятием reservation
убедитесь, что сборка действительно остановилась. Имя владельца выводится в ошибке.

Затем на `serv`:

1. Добавьте service из `infra/ci/runners.compose.yaml` в существующий
   `~/forgejo-runner/compose.yaml`, сохранив его общие services и network `ci`.
   Фрагмент предназначен для объединения, а не для отдельного запуска.
2. Создайте `~/forgejo-runner/myhealthapp-ci` с владельцем `1000:1000` и правами
   `0700`. Скопируйте туда `infra/ci/runner-config.yaml` как `config.yaml`.
3. В **Leilynne/MyHealthApp → Settings → Actions → Runners** получите registration
   token именно этого репозитория. Зарегистрируйте runner с именем
   `serv-myhealthapp-ci`, метками `myhealthapp-ci:docker://myhealthapp-ci-job:local`
   и `myhealthapp-gate:docker://myhealthapp-ci-job:local`, private state в `/data`.
   Используйте `forgejo-runner register --no-interactive --instance
https://forgejo.hellsingoff.org --name serv-myhealthapp-ci --labels
myhealthapp-ci:docker://myhealthapp-ci-job:local,myhealthapp-gate:docker://myhealthapp-ci-job:local
--token <registration-token> --config /data/config.yaml` внутри runner image
   с bind mount `~/forgejo-runner/myhealthapp-ci:/data`. Токен и `.runner` не коммитьте.
4. Проверьте `docker compose config --quiet` в общем стеке. Примените его через
   существующий SSD-guarded lifecycle: `sudo systemctl reload-or-restart forgejo-runner.service`
   в подходящее окно для runner stack. Убедитесь, что runner online и scope —
   `Leilynne/MyHealthApp`. Production сервисы менять не нужно.

Один процесс с capacity=1 обслуживает обе метки данного репозитория; gate
не захватывает общую блокировку. Worker использует тот же универсальный образ
`myhealthapp-ci-job:local`, который уже запускает Forgejo job. Отдельный образ
Android не требуется.

## Автоматическая подготовка окружения

После получения общего слота worker запускает `scripts/ci/android_environment.py`:

1. Читает версию и vendor JVM из штатного файла Gradle
   `gradle/gradle-daemon-jvm.properties`. Поддерживается Eclipse Adoptium.
   Это JVM сборки, независимо от Java source/targetCompatibility в приложении.
2. При отсутствии кеша скачивает Temurin для архитектуры worker, проверяет SHA-256
   из Adoptium API и атомарно устанавливает JDK в `myhealthapp-gradle-cache`.
   Изменение JVM criteria выбирает отдельную установку; готовые JDK используются повторно.
3. Устанавливает Android command-line tools по URL и SHA-256 из
   `infra/ci/android-commandline-tools.json` в `myhealthapp-android-sdk-cache`.
   Изменение контрольной суммы выбирает отдельную версию инструментов.
   Закреплена Java-реализация sdkmanager 20, которая создаёт файлы принятых
   licenses для Gradle; версия SDK при этом определяется AGP, а не sdkmanager.
4. Принимает актуальные SDK licenses и запускает `./gradlew` текущего коммита.
   Wrapper определяет Gradle, version catalog — AGP и библиотеки. Сам AGP определяет
   платформу SDK, Build Tools и другие SDK-пакеты из вычисленной модели Gradle и
   автоматически устанавливает недостающие пакеты в SDK cache. Версии SDK не
   дублируются в shell, Dockerfile или workflow; Groovy/Kotlin DSL не парсится регулярками.

Неполные загрузки и установки не считаются готовым кешем. Ошибка загрузки,
контрольной суммы, принятия licenses или сборки завершает job с ошибкой.
Подготовка выполняется в самом worker, владеющем общей блокировкой: потеря runner
не освобождает слот, пока worker ещё работает. До допуска нет скачивания JDK/SDK
или запуска Gradle. Изменять протокол общей очереди или обходить его не нужно.

Первый запуск с пустыми кешами скачивает окружение автоматически. Последующие
запуски сохраняют JDK, SDK-пакеты, Gradle distributions и кеш зависимостей.
SDK cache общий для версий клиента, доступ сериализован общей очередью.
Автозагрузку SDK не следует отключать через `android.builder.sdkDownload=false`.

Справка: [автозагрузка SDK через Gradle](https://developer.android.com/studio/intro/update#download-with-gradle),
[JVM criteria Gradle](https://docs.gradle.org/current/userguide/gradle_daemon.html#sec:daemon_jvm_criteria).

## Dependabot в GitHub-зеркале

`.github/dependabot.yml` проверяет Gradle/version catalog по понедельникам
в 09:00 Asia/Yekaterinburg. Minor/patch AndroidX объединены;
major-обновления остаются отдельными PR. GitHub Actions не используются:
все проверки и сборка выполняются в Forgejo. Закреплённый checkout SHA в
`.forgejo/workflows` обновляется вручную.

1. Доставьте изменения в `master` GitHub-зеркала существующим зеркалированием.
   При ручной синхронизации после мержа: `git push github master`.
2. Авторизуйте `gh` аккаунтом с admin для `Leilynne/MyHealthApp`.
3. В **GitHub Settings → Advanced Security / Code security** включите Dependency graph,
   Dependabot alerts и security updates. Последние два пункта также доступны через API:

   ```bash
   gh api --method PUT repos/Leilynne/MyHealthApp/vulnerability-alerts
   gh api --method PUT repos/Leilynne/MyHealthApp/automated-security-fixes
   gh api repos/Leilynne/MyHealthApp/vulnerability-alerts --include
   gh api repos/Leilynne/MyHealthApp/automated-security-fixes
   ```

Без отправки разрешённого Gradle dependency graph покрытие security alerts для
транзитивных зависимостей может быть неполным. Version updates Dependabot
работают отдельно и не требуют GitHub Actions.

Version updates включаются наличием конфигурации в основной ветке. Рекомендации
и PR появятся в GitHub; автоматически переносить их в Forgejo этот pipeline не будет.
Переносите выбранные коммиты в Forgejo-ветку (`git fetch github`,
`git cherry-pick <commit>`), проходите CI и мержите в Forgejo. Мерж только в GitHub
`master` может привести к расхождению зеркала или потере изменений при синхронизации.

## Локальная проверка

```bash
JAVA_HOME=/path/to/jdk-17 ANDROID_HOME=/path/to/android-sdk \
  ./gradlew --no-daemon :app:lintDebug :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease
bash -n scripts/ci/*.sh
```

При запущенном эмуляторе или подключённом устройстве дополнительно:

```bash
JAVA_HOME=/path/to/jdk-17 ANDROID_HOME=/path/to/android-sdk \
  ./gradlew --no-daemon :app:connectedDebugAndroidTest
```

Инструментальные smoke-тесты проверяют запуск входа, регистрации и основной
навигации без сохранённых учётных данных. Они не создают пользователей и не
записывают данные на сервер.

Справка: [Forgejo Actions](https://forgejo.org/docs/latest/user/actions/reference/),
[Generic Packages](https://forgejo.org/docs/latest/user/packages/generic/),
[Dependabot ecosystems](https://docs.github.com/en/code-security/reference/supply-chain-security/supported-ecosystems-and-repositories).

## Android SDK и адрес API

Текущие версии языка и SDK находятся в `app/build.gradle`, JVM сборки —
в `gradle/gradle-daemon-jvm.properties`, AGP — в `gradle/libs.versions.toml`,
Gradle — в `gradle/wrapper/gradle-wrapper.properties`. Изменения этих файлов
подхватываются следующим запуском Forgejo без подготовки образов на сервере.

Единственный адрес API задаётся в `app/build.gradle` через `BuildConfig.API_BASE_URL`:
`https://myhealth.hellsingoff.org/`. Все Retrofit-клиенты используют общий ApiClient;
прямые OkHttp-запросы также используют этот адрес. Старый домен возвращает 301,
поэтому обращаться к нему из приложения нельзя: редирект на другой хост удаляет
Authorization и может изменить метод POST.

## Kotlin

AGP 9 компилирует Java и Kotlin совместно; отдельный Kotlin Android plugin не нужен.
`kotlin.compiler.execution.strategy=in-process` сохраняет компиляцию в ограниченной
Gradle JVM worker. Kotlin JVM-тесты входят в существующий `testDebugUnitTest`.
Контракты API и порядок выпуска связанных изменений: [обновление клиента](client-upgrade.md).
