# CI/CD MyHealthApp

Основной репозиторий: `https://forgejo.hellsingoff.org/Leilynne/MyHealthApp`.
GitHub-зеркало: `https://github.com/Leilynne/MyHealthApp`. Основная ветка: `master`.
Сервер CI: `ssh serv`. Настройки серверов не применены автоматически.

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
| Android toolchain image            | `myhealthapp-android-ci:local`                       |
| Контейнер сборки                   | `myhealthapp-ci-build-<run>-<job>-attempt-<attempt>` |
| Gradle cache volume                | `myhealthapp-gradle-cache`                           |
| Forgejo Generic Package            | `myhealthapp-android`                                |

`android-quality` выполняет Android Lint, JVM unit-тесты, сборку debug и release APK.
Ошибки останавливают job; предупреждения Lint не блокируют её. Инструментальные
тесты на устройстве не запускаются. Итоговая лёгкая job работает с `if: always()`
и завершается успешно только при успехе всей Android job.

При успешном push в `master` публикуются уже проверенные APK без повторной сборки:

- `myhealthapp-debug.apk` — APK для установки, со стандартной debug-подписью;
- `myhealthapp-release-unsigned.apk` — release APK без подписи;
- `SHA256SUMS` — контрольные суммы.

Версия пакета: `master-<полный SHA>-<run_number>-<run_attempt>`. Повторный запуск
создаёт новую версию, так как Generic Packages не разрешает перезапись файла.
Частичный сбой может оставить неполную версию; следующий запуск создаст отдельную.
Debug-ключ на чистом Gradle workspace может отличаться; для постоянных обновлений
приложения и production нужна отдельно настроенная стабильная release-подпись.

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
После допуска копируются исходники и запускается Gradle. Сам контейнер сборки
является владельцем блокировки: при потере runner другие проекты продолжают
видеть живого владельца до окончания тяжёлой операции. Ожидание ограничено 40
минутами, Gradle — 60 минутами, job — 150 минутами с запасом на очередь и I/O.
Cleanup сначала останавливает worker, затем снимает только принадлежащую ему
блокировку. Чужие stale locks не удаляются этим проектом: их обслуживает общий
reaper сервера. Итоговая gate job и HTTP-публикация APK не занимают тяжёлый слот.

Worker ограничен 2304 MiB / 2 CPU; Gradle использует максимум два worker и heap
1536 MiB. Кеш не очищается. Production Docker socket не монтируется.
Отчёты Lint и unit-тестов копируются в `dist/` workspace job.
Добавьте `myhealthapp-ci-build-*` в существующий idle-only cleanup на `serv`:
удалять только остановленные контейнеры старше принятого общего срока 24h.
Их можно выбирать также по `label=myhealthapp.ci.worker=true`. Живые worker
не трогайте; Gradle cache volume сохраняйте.

## Подготовка общей инфраструктуры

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

Первоначальная сборка образов тоже должна занять общий слот. Передайте только
настройки и файлы CI на сервер и выполните подготовленный helper:

```bash
tar -cf - infra/ci scripts/ci | ssh serv \
  'mkdir -p ~/myhealthapp-ci-setup && tar -xf - -C ~/myhealthapp-ci-setup'
scp /tmp/myhealthapp-shared-queue.json serv:myhealthapp-ci-setup/shared-queue.json
ssh serv 'cd ~/myhealthapp-ci-setup && bash scripts/ci/build-serv-images.sh shared-queue.json'
```

Helper обращается к socket изолированного daemon через его контейнер, а не к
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
не захватывает общую блокировку. JDK 17 / Android SDK 35 / Build Tools 34.0.0
находятся в отдельном Android image; Gradle 8.9 запускается через Wrapper с SHA-256.
SDK image принимает Android SDK licenses при сборке.

## Dependabot в GitHub-зеркале

`.github/dependabot.yml` проверяет Gradle/version catalog и GitHub Actions по
понедельникам в 09:00 Asia/Yekaterinburg. Minor/patch AndroidX объединены;
major-обновления остаются отдельными PR. GitHub Actions ecosystem обслуживает
`.github/workflows`; закреплённый checkout SHA в `.forgejo/workflows` нужно
синхронизировать вручную.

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

4. Разрешите GitHub Actions и запись dependency graph для workflow
   `.github/workflows/dependency-submission.yml`. Он отправляет разрешённые
   Gradle-зависимости после push в `master` или ручного запуска. Для Gradle security
   alerts нужна успешная отправка графа, одного Dependabot YAML недостаточно.
   Workflow работает на GitHub-hosted runner и не нагружает `serv`.
5. Проверьте **Actions → MyHealthApp Dependency Graph** и **Insights → Dependency graph → Dependabot**.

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

Справка: [Forgejo Actions](https://forgejo.org/docs/latest/user/actions/reference/),
[Generic Packages](https://forgejo.org/docs/latest/user/packages/generic/),
[Dependabot ecosystems](https://docs.github.com/en/code-security/reference/supply-chain-security/supported-ecosystems-and-repositories).
