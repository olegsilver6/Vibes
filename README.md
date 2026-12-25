<div align="center">

<img src="app/src/main/res/drawable-nodpi/brand_logo.png" alt="Vibes" width="220" />

### Нативный онлайн торрент-кинотеатр для Android TV и Google TV

4K HDR / Dolby Vision, современный интерфейс и встроенный TorrServer прямо на телевизоре — без ПК, Media Station X и лишних серверов.

<p>
  <a href="https://github.com/olegsilver6/Vibes/releases/latest">
    <img src="https://img.shields.io/github/v/release/olegsilver6/Vibes?style=flat-square&color=f5b841&label=Release" alt="Latest Release" />
  </a>
  <a href="https://github.com/olegsilver6/Vibes/releases">
    <img src="https://img.shields.io/github/downloads/olegsilver6/Vibes/total?style=flat-square&color=3b82f6&label=Downloads" alt="Total Downloads" />
  </a>
  <img src="https://img.shields.io/badge/Android%20TV-8.0%2B-3ddc84?style=flat-square&logo=android&logoColor=white" alt="Android TV 8.0+" />
  <img src="https://img.shields.io/badge/Kotlin-Compose%20TV-7f52ff?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin Compose TV" />
  <a href="LICENSE">
    <img src="https://img.shields.io/badge/License-GPL--3.0-blue?style=flat-square" alt="License GPL-3.0" />
  </a>
</p>

<p>
  <a href="#скриншоты">Скриншоты</a> •
  <a href="#ключевые-возможности">Возможности</a> •
  <a href="#установка-на-телевизор">Установка</a> •
  <a href="#управление-с-пульта">Управление</a> •
  <a href="#настройки">Настройки</a> •
  <a href="#для-разработчиков">Для разработчиков</a>
</p>

<p>
  <a href="https://github.com/olegsilver6/Vibes/releases/latest">
    <img src="https://img.shields.io/badge/Скачать_APK_v1.4.0-GitHub_Releases-f5b841?style=for-the-badge&logo=github&logoColor=black" alt="Скачать Vibes APK" />
  </a>
</p>

<br />

<img src="docs/screenshots/home.jpg" alt="Главный экран Vibes на Android TV" width="100%" />

</div>

---

## Скриншоты

<table>
  <tr>
    <td width="50%" align="center">
      <img src="docs/screenshots/details.jpg" alt="Страница фильма с актёрами" />
      <br />
      <sub><b>Карточка фильма</b> — бесшовный фон, IMDb-рейтинг и актёры с центрированием лиц</sub>
    </td>
    <td width="50%" align="center">
      <img src="docs/screenshots/series.jpg" alt="Страница сериала и фокус на описании" />
      <br />
      <sub><b>Страница сериала</b> — сезоны, рейтинги серий и фокус frosted glass на описании</sub>
    </td>
  </tr>
  <tr>
    <td width="50%" align="center">
      <img src="docs/screenshots/blur_scroll.jpg" alt="Эффект матового стекла в верхнем меню при скролле" />
      <br />
      <sub><b>Матовое стекло (Frosted Glass)</b> — реальное размытие контента под верхним меню при скролле</sub>
    </td>
    <td width="50%" align="center">
      <img src="docs/screenshots/overview_dialog.jpg" alt="Окно полного описания с размытым фоном" />
      <br />
      <sub><b>Полное описание</b> — полупрозрачное модальное окно с размытием заднего плана</sub>
    </td>
  </tr>
</table>

---

## Ключевые возможности

- **Современный интерфейс и плоское стекло (Frosted Glass)**
  - Интерфейс создан с нуля под пульт Android TV / Google TV на чистом `#000000` фоне и оптимизирован под телевизоры с **2–3 ГБ ОЗУ**.
  - Реальное `RenderEffect`-размытие под модальными окнами и плоский эффект матового стекла в верхнем меню и на сфокусированном описании фильма.
  - Бесшовный переход фона с «Главной» на страницу тайтла, плавное затемнение фона при прокрутке и автоматическое центрирование лиц актёров через встроенный `android.media.FaceDetector`.
  - Прогрессивная загрузка каталога с живым статусом прогресса — первые подборки появляются сразу, без дискового кэша каталога.
- **Встроенный или внешний TorrServer**
  - **Встроенный режим**: нативный `libtorrserver.so` запускается внутри foreground-сервиса прямо на телевизоре (`:9085`) с автоочисткой старых торрентов, настройкой кэша и лимита соединений.
  - **Внешний режим**: подключение к вашему TorrServer на NAS, ПК или роутере с опциональной **Basic Auth** (логин/пароль) и встроенной проверкой соединения.
- **Умный автоподбор раздач и ручной выбор**
  - Поиск через **JacRed** по **15 проверенным трекерам** (`rutracker`, `rutor`, `kinozal`, `nnmclub`, `megapeer`, `bitru`, `toloka`, `lostfilm`, `baibako`, `torrentby`, `hdrezka`, `selezen`, `animelayer`, `anilibria`, `anifilm`).
  - Ранжировщик **`AutoplayRanker`** жёстко отсекает экранки (`CAM`, `TS`, `TC`, `HDTS`, `HDTC`, `TeleSync`, `Telecine`), соблюдает лимиты разрешения и HDR/DV, учитывает пресеты размера, предпочитаемую озвучку, битрейт, сиды и покрытие серий.
  - **Ручной выбор раздачи и файла** открывается **долгим нажатием `OK`** — с сортировкой и быстрыми фильтрами (`4K`, `1080p`, `720p`, `HDR/DV`, озвучка, сиды, размер).
- **Мощный плеер (Media3 ExoPlayer 1.5.1 + FFmpeg Audio)**
  - Декодирование аудиодорожек (AC3, EAC3, DTS, AAC и др.) в PCM через **Jellyfin Media3 FFmpeg Decoder** для стабильного звука на любом ТВ.
  - Память дорожек и субтитров отдельно для каждого тайтла (с различением `Full`, `Forced` и `SDH`), подхват внешних субтитров, настройка размера и цвета.
  - Адаптивный лимит буфера памяти (`32 МБ` / `16 МБ`) защищает от вылетов на тяжёлых `4K BDRemux`.
  - **Пропуск заставок и следующая серия**: онлайн-базы [IntroDB](https://api.introdb.app), [SkipDB](https://api.skipdb.tv), [TheIntroDB v2](https://api.theintrodb.org) и [IntroHater](https://introhater.com), гибридное ручное запоминание заставки для сериалов без онлайн-таймкодов и автопереход / фоновая предзагрузка следующей серии.
- **Настоящие рейтинги IMDb и сетевая устойчивость**
  - Официальный датасет IMDb (`title.ratings.tsv.gz`) синхронизируется раз в **72 часа** и хранится в компактном бинарном индексе `imdb_ratings.bin` (**8 байт/запись**) — бинарный поиск без нагрузки на ОЗУ.
  - **`SmartDoHDns`** автоматически переключается на DNS-over-HTTPS (Cloudflare / Google) при сбоях или подмене системного DNS.
  - **`TmdbImageFallbackInterceptor`** переключает обложки на резервные зеркала (`imagetmdb.com`, `nl.imagetmdb.com`), плюс поддержка пользовательского **TMDB-прокси** и адреса **JacRed**.
- **Автообновления прямо из приложения**
  - Фоновая проверка новых релизов на GitHub **раз в сутки** с аккуратным всплывающим уведомлением в правом верхнем углу.
  - Ручная проверка, версия приложения и установка обновления доступны в разделе **Настройки → О программе**.

---

## Установка на телевизор

### Шаг 1. Скачайте APK
Загрузите последний релиз (`Vibes_1.4.0.apk`) со страницы [**GitHub Releases**](https://github.com/olegsilver6/Vibes/releases/latest).

### Шаг 2. Установите на Android TV / Google TV
- **Через флешку или Send Files to TV**: скопируйте APK на телевизор, разрешите установку из неизвестных источников для файлового менеджера и установите файл.
- **Через ADB по Wi-Fi**:
  ```bash
  adb connect <TV_IP>:5555
  adb install -r Vibes_1.4.0.apk
  adb shell am start -n com.vibex.vibes/.MainActivity
  ```
> [!TIP]
> При обновлении всегда ставьте APK поверх старой версии (`adb install -r` без удаления), чтобы сохранить историю просмотров, избранное и настройки.

### Шаг 3. Обновляйтесь прямо с пульта
После установки дальнейшие версии можно скачивать и устанавливать внутри приложения через **Настройки → О программе**.

---

## Управление с пульта

### Каталог и страница тайтла
| Кнопка | Действие |
|---|---|
| `Стрелки` | Навигация по каруселям, сеткам, вкладкам и верхнему меню |
| `OK` | Открыть тайтл / продолжить просмотр / выбрать элемент |
| **Долгий `OK`** | Открыть **ручной выбор раздачи и файла** (на кнопке «Смотреть» / «Продолжить» или карточке «Продолжить просмотр») |
| `Назад` | Вернуться назад / с вторичных вкладок вернуться на «Главную» |

### Видеоплеер
| Состояние | Кнопка | Действие |
|---|---|---|
| OSD скрыт | `↑` / `↓` | Показать панель управления (OSD) |
| OSD скрыт | `←` / `→` | Перемотка на `−10 с` / `+10 с` |
| OSD скрыт | `OK` | Нажать активную плашку (`Пропустить заставку`, `Запомнить заставку?`, `Следующая серия`), иначе — пауза / воспроизведение |
| OSD скрыт | `Назад` | Скрыть активную угловую плашку или выйти из плеера |
| OSD открыт | `←` / `→` на таймлайне | Перемотка с ускорением (`10 с → 30 с → 60 с`) |
| OSD открыт | `↓` с таймлайна | Кнопки `Пауза`, `Аудио`, `Субтитры`, `Пропустить +MM:SS`, `⏮`, `Серии`, `⏭` |
| OSD открыт | **Долгий `OK`** на `Пропустить +MM:SS` | Сбросить сохранённую вручную заставку сериала |
| Боковое меню | `←` или `Назад` | Вернуться в OSD к активной кнопке |

---

## Настройки

| Параметр | По умолчанию | Описание |
|---|---|---|
| Максимальное качество | `2160p (4K)` | `2160p`, `1080p` или `720p` — жёстко отсекает раздачи выше выбранного предела |
| HDR / Dolby Vision | Вкл. | При выключении полностью исключает раздачи с HDR и Dolby Vision |
| Пресет размера раздачи | `Максимум` | `Максимум`, `Оптимальный (до 25 ГБ)` или `Компактный (до 10 ГБ)` |
| Предпочитаемая озвучка | `Русская / Дубляж` | `Русская / Дубляж` или `Оригинал` при автоподборе торрента |
| Фильтр каталога | `Строгий` | `Строгий` (цифровые релизы без «мусора») или `Все релизы` |
| Показывать рейтинги | Вкл. | Отображение бейджей IMDb на постерах, сериях и карточках |
| Размер субтитров | `Обычные` | `Маленькие`, `Обычные`, `Большие`, `Огромные` |
| Цвет субтитров | `Белый` | `Белый`, `Жёлтый`, `Светло-серый` |
| Режим TorrServer | `Встроенный` | `Встроенный` (локально на ТВ) или `Внешний` (NAS / ПК / роутер) |
| Внешний TorrServer | — | URL сервера, опциональные логин и пароль (Basic Auth) и проверка связи |
| Кэш TorrServer | `96 МБ` | Размер кольцевого буфера встроенного TorrServer |
| Лимит соединений | `25` | Максимальное количество одновременных пиров на торрент |
| URL JacRed | Встроенный | Адрес API-индексатора торрент-раздач |
| TMDB-прокси | Пусто | Опциональный прокси-префикс для API и изображений TMDB |
| О программе | `v1.4.0` | Информация о приложении, версия, проверка и установка обновлений |

---

## Для разработчиков

<details>
<summary><b>Стек технологий и архитектура</b></summary>

<br />

- **UI и платформа**: Kotlin `2.0.21`, Jetpack Compose (BOM `2024.12.01`), `androidx.tv:tv-material:1.0.0`, Material 3, Navigation Compose `2.8.5`, `minSdk = 26`, `targetSdk = 35` (`arm64-v8a`, `armeabi-v7a`, `x86_64`)
- **Медиа**: Media3 ExoPlayer `1.5.1`, `media3-datasource-okhttp`, `org.jellyfin.media3:media3-ffmpeg-decoder:1.5.0+1`
- **Сеть и изображения**: OkHttp `4.12.0`, `kotlinx-serialization-json:1.7.3`, Coroutines `1.9.0`, Coil `2.7.0` (`RGB_565`, `MemoryCache = 10%`, `DiskCache = 64 МБ`)
- **Хранилище**: Room `2.6.1` (`vibes.db`, схема v4 с неразрушающими миграциями), DataStore Preferences `1.1.1`
- **Торренты**: встроенный нативный `libtorrserver.so` (`TorrServerService`, `:9085`) либо внешний TorrServer с Basic Auth

```mermaid
flowchart LR
    UI["Compose TV UI\n(Home / Details / Search / Library / Settings)"] --> TMDB["TmdbClient\n(SmartDoHDns + Image Mirrors)"]
    UI --> IMDB["ImdbRatingRepository\n(imdb_ratings.bin)"]
    UI --> UPD["AppUpdateManager\n(GitHub Releases)"]
    UI --> AUTO["AutoplayOrchestrator\n+ AutoplayRanker"]
    AUTO --> JAC["JacRedClient\n(15 trackers)"]
    AUTO --> TS["TorrServerClient\n(Embedded :9085 / External + Auth)"]
    AUTO --> DB["Room v4\n(vibes.db)"]
    UI --> PLAYER["PlayerScreen\n(ExoPlayer + FFmpeg PCM)"]
    TS --> PLAYER
    SKIP["SkipIntroClient\n(IntroDB / SkipDB / TheIntroDB / IntroHater)"] --> PLAYER
    MANUAL["ManualIntroTracker\n(TV shows without online intro)"] --> PLAYER
    PLAYER --> DB
```

**Структура проекта:**

```text
app/src/main/java/com/vibex/vibes/
├── MainActivity.kt                  # Точка входа, fullscreen/immersive режим, старт TorrServer
├── VibesApp.kt                      # DI-контейнер, OkHttp/Coil/Room/IMDb/TorrServer
├── data/
│   ├── db/                          # Room Entities, DAO, VibesDatabase (v4)
│   ├── imdb/                        # ImdbRatingRepository (бинарный индекс title.ratings)
│   ├── jacred/                      # JacRedClient (15 трекеров)
│   ├── net/                         # SmartDoHDns, TmdbImageFallbackInterceptor
│   ├── settings/                    # SettingsRepository (DataStore + hot cache)
│   ├── skip/                        # SkipIntroClient (4 онлайн-базы заставок)
│   ├── tmdb/                        # TmdbClient, TmdbModels, TmdbCatalogFilter
│   └── update/                      # Проверка и загрузка обновлений с GitHub Releases
├── domain/autoplay/                 # AutoplayOrchestrator, AutoplayRanker, TrackSelector, ManualIntroTracker и др.
├── torrserver/                      # TorrServerClient (Basic Auth), TorrServerManager, TorrServerService
└── ui/                              # home, details, player, search, library, settings, components, theme
```

</details>

<details>
<summary><b>Сборка из исходников и тесты</b></summary>

<br />

Требуются JDK 17+ (или JBR из Android Studio) и Android SDK 35.

```bash
# 1. Скачать нативные бинарники TorrServer (не хранятся в git)
./scripts/download_torrserver.sh

# 2. Запустить все 17 наборов юнит-тестов
./gradlew testDebugUnitTest

# 3. Собрать release APK (R8 + shrinkResources)
./gradlew assembleRelease
```

Готовый файл появится в `app/build/outputs/apk/release/Vibes_1.4.0.apk`.

**Юнит-тесты (`app/src/test/`)**:
- `AutoplayRankerTest`, `EpisodeFileMatcherTest`, `ManualIntroTrackerTest`, `PlaybackCompletionTest`, `PreloadDecisionTest`, `TrackSelectorTest`
- `TorrServerClientTest`, `TorrentPickerFilterTest`, `AppUpdateVersionTest`
- `ImdbRatingRepositoryTest`, `JacRedClientTest`, `SkipIntroClientTest`, `TmdbCatalogFilterTest`
- `SmartDoHDnsTest`, `TmdbImageFallbackInterceptorTest`, `BringIntoViewMathTest`, `FaceCenterCropTest`

</details>

<details>
<summary><b>Хранение данных и приватность</b></summary>

<br />

- Вся история просмотров, избранное, сохранённые раздачи, выбор дорожек/субтитров, вручную записанные заставки и настройки хранятся **только локально** на устройстве (`vibes.db`, `vibes_settings`, `imdb_ratings.bin`, `files/torrserver/`).
- Релизный APK не содержит никаких личных данных, учётных записей или предзаполненной истории — им можно безопасно делиться.
- При подключении внешнего TorrServer логин и пароль используются только при запросах к точно совпадающему `scheme + host + port` сервера.

</details>

---

## Лицензия и отказ от ответственности

Проект распространяется под лицензией **GNU General Public License v3.0 (GPL-3.0)** — см. файл [LICENSE](LICENSE).

> Vibes не хранит и не размещает медиаконтент. Приложение является клиентом для просмотра метаданных (TMDB, IMDb) и воспроизведения пользовательских потоков из открытых источников. Ответственность за соблюдение законодательства своей страны при использовании приложения несёт пользователь.
