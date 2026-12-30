package com.vibex.vibes.ui.settings

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibex.vibes.BuildConfig
import com.vibex.vibes.data.settings.AppSettings
import com.vibex.vibes.data.settings.AudioPreference
import com.vibex.vibes.data.settings.CatalogFilterMode
import com.vibex.vibes.data.settings.SubtitleColor
import com.vibex.vibes.data.settings.SubtitleSize
import com.vibex.vibes.data.settings.TorrServerMode
import com.vibex.vibes.data.settings.TorrentSizePreset
import com.vibex.vibes.data.update.AppUpdateManager
import com.vibex.vibes.data.update.UpdateState
import com.vibex.vibes.torrserver.TorrServerClient
import com.vibex.vibes.torrserver.TorrServerState
import com.vibex.vibes.ui.components.GlassActionButton
import com.vibex.vibes.ui.components.PillShape
import com.vibex.vibes.ui.theme.VibesColors
import com.vibex.vibes.ui.util.FormatUtils
import kotlinx.coroutines.launch

@Composable
internal fun PlaybackSection(settings: AppSettings, vm: SettingsViewModel) {
    SettingBlock("Максимальное качество") {
        SegmentedControlRow(
            options = listOf(2160 to "4K UHD", 1080 to "1080p", 720 to "720p"),
            selectedValue = settings.maxQuality,
            onSelect = { vm.setMaxQuality(it) }
        )
    }

    SectionDivider()

    SettingBlock("HDR / Dolby Vision") {
        SegmentedControlRow(
            options = listOf(true to "Включено", false to "Выключено"),
            selectedValue = settings.hdrEnabled,
            onSelect = { vm.setHdrEnabled(it) }
        )
    }

    SectionDivider()

    SettingBlock(
        title = "Размер файла (автовыбор)",
        subtitle = "Ограничивает объём файла при автозапуске для медленного интернета"
    ) {
        SegmentedControlRow(
            options = TorrentSizePreset.entries.map { it to it.label },
            selectedValue = settings.torrentSizePreset,
            onSelect = { vm.setTorrentSizePreset(it) }
        )
    }

    SectionDivider()

    SettingBlock(
        title = "Предпочитаемая озвучка",
        subtitle = "Приоритет при автовыборе источника и аудиодорожки"
    ) {
        SegmentedControlRow(
            options = AudioPreference.entries.map { it to it.label },
            selectedValue = settings.audioPreference,
            onSelect = { vm.setAudioPreference(it) }
        )
    }

    SectionDivider()

    SettingBlock("Размер субтитров") {
        SegmentedControlRow(
            options = SubtitleSize.entries.map { it to it.label },
            selectedValue = settings.subtitleSize,
            onSelect = { vm.setSubtitleSize(it) }
        )
    }

    SectionDivider()

    SettingBlock("Цвет субтитров") {
        SegmentedControlRow(
            options = SubtitleColor.entries.map { it to it.label },
            selectedValue = settings.subtitleColor,
            onSelect = { vm.setSubtitleColor(it) }
        )
    }

    // Minimal airy preview surface
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(72.dp)
            .background(VibesColors.CardSubtle, RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center
    ) {
        val previewSp = when (settings.subtitleSize) {
            SubtitleSize.SMALL -> 14.sp
            SubtitleSize.NORMAL -> 17.sp
            SubtitleSize.LARGE -> 20.sp
            SubtitleSize.XLARGE -> 24.sp
        }
        Text(
            text = "Пример субтитров",
            color = Color(settings.subtitleColor.argb),
            fontSize = previewSp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
internal fun TorrServerSection(
    settings: AppSettings,
    state: TorrServerState,
    vm: SettingsViewModel
) {
    val isExternal = settings.torrServerMode == TorrServerMode.EXTERNAL
    var urlInput by remember { mutableStateOf(settings.torrServerExternalUrl) }
    var userInput by remember { mutableStateOf(settings.torrServerExternalUser) }
    var passInput by remember { mutableStateOf(settings.torrServerExternalPass) }

    LaunchedEffect(settings.torrServerExternalUrl) { urlInput = settings.torrServerExternalUrl }
    LaunchedEffect(settings.torrServerExternalUser) { userInput = settings.torrServerExternalUser }
    LaunchedEffect(settings.torrServerExternalPass) { passInput = settings.torrServerExternalPass }

    SettingBlock(
        title = "Режим работы",
        subtitle = "Встроенный работает на ТВ, внешний — на NAS, ПК или роутере"
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            SegmentedControlRow(
                options = TorrServerMode.entries.map { it to it.label },
                selectedValue = settings.torrServerMode,
                onSelect = { vm.setTorrServerMode(it) }
            )
            TorrServerStatusInline(
                state = state,
                isExternal = isExternal,
                externalUrl = settings.torrServerExternalUrl,
                modifier = Modifier.weight(1f)
            )
        }
    }

    SectionDivider()

    if (isExternal) {
        SettingBlock(
            title = "Адрес внешнего TorrServer",
            subtitle = "Например: http://192.168.0.10:8090"
        ) {
            SettingsTextField(
                value = urlInput,
                onValueChange = { urlInput = it },
                placeholder = "http://192.168.0.10:8090"
            )
        }

        SectionDivider()

        SettingBlock("Авторизация (Basic Auth)", "Оставьте пустым, если логин и пароль не требуются") {
            SettingsTextField(
                value = userInput,
                onValueChange = { userInput = it },
                placeholder = "Логин (необязательно)"
            )
            Spacer(modifier = Modifier.height(6.dp))
            SettingsTextField(
                value = passInput,
                onValueChange = { passInput = it },
                placeholder = "Пароль (необязательно)",
                isPassword = true
            )
        }

        SectionDivider()

        val isChecking = state is TorrServerState.Starting
        val hasExternalChanges =
            TorrServerClient.normalizeBaseUrl(urlInput) != settings.torrServerExternalUrl ||
                userInput.trim() != settings.torrServerExternalUser ||
                passInput != settings.torrServerExternalPass
        GlassActionButton(
            text = if (isChecking) "Проверка подключения…" else "Сохранить и проверить",
            primary = hasExternalChanges,
            onClick = {
                if (!isChecking) {
                    vm.saveAndTestExternalTorrServer(urlInput, userInput, passInput)
                }
            },
            leadingContent = if (isChecking) {
                { tint ->
                    CircularProgressIndicator(
                        color = tint,
                        strokeWidth = 1.75.dp,
                        modifier = Modifier.size(14.dp)
                    )
                }
            } else null
        )
    } else {
        SettingBlock("Кэш в ОЗУ", "Для ТВ с 2–3 ГБ ОЗУ оптимально 96–128 МБ") {
            SegmentedControlRow(
                options = listOf(64, 96, 128, 192).map { it to "$it МБ" },
                selectedValue = settings.torrServerCacheMb,
                onSelect = { vm.setCacheMb(it) }
            )
        }

        SectionDivider()

        SettingBlock("Лимит подключений к пирам") {
            SegmentedControlRow(
                options = listOf(25, 40, 60).map { it to "$it" },
                selectedValue = settings.torrServerConnectionsLimit,
                onSelect = { vm.setConnectionsLimit(it) }
            )
        }

        SectionDivider()

        GlassActionButton(
            text = "Перезапустить TorrServer",
            onClick = { vm.restartTorrServer() }
        )
    }
}

@Composable
internal fun TorrServerStatusInline(
    state: TorrServerState,
    isExternal: Boolean,
    externalUrl: String,
    modifier: Modifier = Modifier
) {
    val endpointDisplay = if (isExternal) {
        externalUrl.removePrefix("https://").removePrefix("http://").trimEnd('/')
    } else {
        "127.0.0.1:${AppSettings.TORRSERVER_PORT}"
    }

    val dotColor: Color
    val title: String
    val titleColor: Color
    val detail: String?
    val detailMaxLines: Int
    val showSpinner: Boolean

    when (state) {
        is TorrServerState.Running -> {
            dotColor = VibesColors.Emerald
            title = if (isExternal) "Подключено" else "Работает"
            titleColor = VibesColors.TextPrimary
            detail = listOf(state.version, endpointDisplay)
                .filter { it.isNotBlank() }
                .joinToString("  ·  ")
                .ifBlank { null }
            detailMaxLines = 1
            showSpinner = false
        }
        is TorrServerState.Starting -> {
            dotColor = VibesColors.TextSecondary
            title = if (isExternal) "Проверка подключения…" else "Запускается…"
            titleColor = VibesColors.TextSecondary
            detail = null
            detailMaxLines = 1
            showSpinner = true
        }
        is TorrServerState.Stopped -> {
            dotColor = VibesColors.QuoteBar
            title = if (isExternal) {
                if (externalUrl.isBlank()) "Адрес не указан" else "Не подключён"
            } else {
                "Остановлен"
            }
            titleColor = VibesColors.TextSecondary
            detail = null
            detailMaxLines = 1
            showSpinner = false
        }
        is TorrServerState.Error -> {
            dotColor = VibesColors.Danger
            title = if (isExternal) "Нет подключения" else "Ошибка запуска"
            titleColor = VibesColors.Danger
            detail = state.message.takeIf { it.isNotBlank() }
            detailMaxLines = 2
            showSpinner = false
        }
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (showSpinner) {
                CircularProgressIndicator(
                    color = dotColor,
                    strokeWidth = 1.5.dp,
                    modifier = Modifier.size(11.dp)
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
            }
            Text(
                text = title,
                color = titleColor,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (detail != null) {
            Text(
                text = detail,
                color = VibesColors.TextSubtle,
                fontSize = 11.sp,
                lineHeight = 14.sp,
                maxLines = detailMaxLines,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 14.dp)
            )
        }
    }
}

@Composable
internal fun NetworkSection(settings: AppSettings, vm: SettingsViewModel) {
    var jacRedInput by remember { mutableStateOf(settings.jacRedUrl) }
    var proxyInput by remember { mutableStateOf(settings.tmdbProxyUrl) }

    LaunchedEffect(settings.jacRedUrl) { jacRedInput = settings.jacRedUrl }
    LaunchedEffect(settings.tmdbProxyUrl) { proxyInput = settings.tmdbProxyUrl }

    SettingBlock(
        title = "Фильтр каталога",
        subtitle = "Скрывает невышедшие релизы, ток-шоу и малоизвестное; азиатские — только громкие хиты"
    ) {
        SegmentedControlRow(
            options = CatalogFilterMode.entries.map { it to it.label },
            selectedValue = settings.catalogFilterMode,
            onSelect = { vm.setCatalogFilterMode(it) }
        )
    }

    SectionDivider()

    SettingBlock(
        title = "Отображение рейтингов",
        subtitle = "Показывать или скрывать рейтинг IMDb на карточках, сериях и в описании"
    ) {
        SegmentedControlRow(
            options = listOf(true to "Показывать", false to "Скрыть"),
            selectedValue = settings.showRatings,
            onSelect = { vm.setShowRatings(it) }
        )
    }

    SectionDivider()

    SettingBlock(
        title = "Вкладка «Документальное»",
        subtitle = "Показывать отдельный раздел документальных фильмов и сериалов в верхнем меню"
    ) {
        SegmentedControlRow(
            options = listOf(true to "Показывать", false to "Скрыть"),
            selectedValue = settings.showDocumentaryTab,
            onSelect = { vm.setShowDocumentaryTab(it) }
        )
    }

    SectionDivider()

    SettingBlock(
        title = "Вкладка «Анимация»",
        subtitle = "Показывать отдельный раздел мультфильмов, мультсериалов и аниме в верхнем меню"
    ) {
        SegmentedControlRow(
            options = listOf(true to "Показывать", false to "Скрыть"),
            selectedValue = settings.showAnimationTab,
            onSelect = { vm.setShowAnimationTab(it) }
        )
    }

    SectionDivider()

    SettingBlock("Адрес JacRed API", "По умолчанию: ${AppSettings.DEFAULT_JACRED_URL}") {
        SettingsTextField(
            value = jacRedInput,
            onValueChange = { jacRedInput = it },
            placeholder = AppSettings.DEFAULT_JACRED_URL
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val hasJacRedChanges = jacRedInput.trim().trimEnd('/').ifEmpty { AppSettings.DEFAULT_JACRED_URL } != settings.jacRedUrl
            GlassActionButton(text = "Сохранить", primary = hasJacRedChanges, onClick = { vm.setJacRedUrl(jacRedInput) })
            GlassActionButton(text = "Сбросить", onClick = { vm.setJacRedUrl(AppSettings.DEFAULT_JACRED_URL) })
        }
    }

    SectionDivider()

    SettingBlock("TMDB прокси", "Встроенный DoH используется автоматически при сбоях системного DNS. Обычно можно оставить пустым.") {
        SettingsTextField(
            value = proxyInput,
            onValueChange = { proxyInput = it },
            placeholder = "Пусто = напрямую (через DoH)"
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val hasProxyChanges = proxyInput.trim().trimEnd('/') != settings.tmdbProxyUrl
            GlassActionButton(text = "Сохранить", primary = hasProxyChanges, onClick = { vm.setTmdbProxyUrl(proxyInput) })
            GlassActionButton(text = "Очистить", onClick = { vm.setTmdbProxyUrl("") })
        }
    }
}

private data class ReleaseNotesContext(
    val version: String,
    val title: String,
    val subtitle: String,
    val notes: String
)

@Composable
internal fun AboutSection(
    updateState: UpdateState,
    vm: SettingsViewModel,
    scrollState: ScrollState
) {
    var showReleaseNotesDialog by remember { mutableStateOf(false) }
    val releaseNotesFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()

    val notesContext = remember(updateState) {
        val release = when (updateState) {
            is UpdateState.Available -> updateState.release
            is UpdateState.Downloading -> updateState.release
            is UpdateState.ReadyToInstall -> updateState.release
            is UpdateState.Installing -> updateState.release
            is UpdateState.UpToDate,
            is UpdateState.Idle,
            is UpdateState.Checking,
            is UpdateState.Error -> null
        }
        when {
            release != null -> ReleaseNotesContext(
                version = release.version,
                title = "Что нового в v${release.version}",
                subtitle = release.title,
                notes = release.notes
            )
            updateState is UpdateState.UpToDate -> ReleaseNotesContext(
                version = updateState.currentVersion,
                title = "Что нового в v${updateState.currentVersion}",
                subtitle = updateState.releaseTitle,
                notes = updateState.notes
            )
            else -> null
        }?.takeIf { it.notes.isNotBlank() }
    }

    val pinToTop: () -> Unit = {
        if (scrollState.value > 0) {
            scope.launch { scrollState.animateScrollTo(0) }
        }
    }

    SettingBlock(
        title = "Vibes",
        subtitle = "Нативный медиаплеер и каталог для Android TV / Google TV"
    ) {
        Text(
            text = "Потоковое воспроизведение видео на телевизоре с каталогом метаданных и поддержкой 4K HDR / Dolby Vision, встроенного или внешнего TorrServer, рейтингов IMDb, пропуска заставок и автоперехода серий.",
            color = VibesColors.TextBodySoft,
            fontSize = 12.5.sp,
            lineHeight = 19.sp
        )
    }

    SectionDivider()

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(28.dp),
        verticalAlignment = Alignment.Top
    ) {
        SettingBlock(
            title = "Версия и обновления",
            subtitle = "Текущая версия: ${BuildConfig.VERSION_NAME} (сборка ${BuildConfig.VERSION_CODE})",
            modifier = if (notesContext != null) Modifier.weight(0.45f) else Modifier.fillMaxWidth()
        ) {
            val btnText = when (updateState) {
                is UpdateState.Checking -> "Проверка обновлений…"
                is UpdateState.Available -> "Обновить приложение (v${updateState.release.version})"
                is UpdateState.Downloading -> "Скачивание v${updateState.release.version}… ${updateState.progressPercent}%"
                is UpdateState.ReadyToInstall -> "Установить обновление (v${updateState.release.version})"
                is UpdateState.Installing -> "Подготовка установки…"
                is UpdateState.Idle, is UpdateState.UpToDate, is UpdateState.Error -> "Проверить обновления"
            }
            val showSpinner = updateState is UpdateState.Checking ||
                updateState is UpdateState.Downloading ||
                updateState is UpdateState.Installing

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                GlassActionButton(
                    text = btnText,
                    primary = true,
                    modifier = Modifier.onFocusChanged {
                        if (it.isFocused) pinToTop()
                    },
                    onClick = {
                        when (updateState) {
                            is UpdateState.Available -> vm.downloadAndInstallUpdate(updateState.release)
                            is UpdateState.ReadyToInstall -> vm.installReadyUpdate(updateState.apkFile)
                            is UpdateState.Idle, is UpdateState.UpToDate, is UpdateState.Error -> vm.checkForUpdates()
                            is UpdateState.Checking, is UpdateState.Downloading, is UpdateState.Installing -> Unit
                        }
                    },
                    leadingContent = if (showSpinner) {
                        { tint ->
                            CircularProgressIndicator(
                                color = tint,
                                strokeWidth = 1.75.dp,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    } else null
                )

                when (updateState) {
                    is UpdateState.Available -> {
                        val release = updateState.release
                        val sizeLabel = FormatUtils.formatMb(release.apkSizeBytes)
                        Text(
                            text = buildString {
                                append("Доступна новая версия v${release.version}")
                                if (sizeLabel.isNotEmpty()) append("  ·  $sizeLabel")
                            },
                            color = VibesColors.Emerald.copy(alpha = 0.9f),
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        )
                    }
                    is UpdateState.Downloading -> {
                        val progressFraction = (updateState.progressPercent / 100f).coerceIn(0.02f, 1f)
                        Spacer(modifier = Modifier.height(2.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .background(VibesColors.TrackBackground, PillShape)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(progressFraction)
                                    .height(4.dp)
                                    .background(VibesColors.TextPrimary, PillShape)
                            )
                        }
                        val dlMb = FormatUtils.formatMb(updateState.downloadedBytes)
                        val totalMb = FormatUtils.formatMb(updateState.totalBytes)
                        if (totalMb.isNotEmpty()) {
                            Text(
                                text = "$dlMb / $totalMb",
                                color = VibesColors.TextSecondary,
                                fontSize = 11.5.sp,
                                lineHeight = 14.sp
                            )
                        }
                    }
                    is UpdateState.ReadyToInstall -> {
                        Text(
                            text = "Файл загружен. Если установка не открылась, разрешите установку из неизвестных источников и нажмите кнопку выше.",
                            color = VibesColors.TextSecondary,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp
                        )
                    }
                    is UpdateState.Installing -> {
                        Text(
                            text = "Подготовка установки. Подтвердите обновление в системном окне.",
                            color = VibesColors.TextSecondary,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp
                        )
                    }
                    is UpdateState.UpToDate -> {
                        Text(
                            text = "У вас установлена последняя версия",
                            color = VibesColors.Emerald.copy(alpha = 0.85f),
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        )
                    }
                    is UpdateState.Error -> {
                        Text(
                            text = "Ошибка обновления: ${updateState.message}",
                            color = VibesColors.Danger,
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        )
                    }
                    is UpdateState.Idle, is UpdateState.Checking -> Unit
                }
            }
        }

        if (notesContext != null) {
            SettingBlock(
                title = "Что нового",
                subtitle = notesContext.subtitle.ifBlank { "Релиз v${notesContext.version}" },
                modifier = Modifier
                    .weight(0.55f)
                    .padding(end = 12.dp)
            ) {
                ReleaseNotesPreviewBlock(
                    rawMarkdown = notesContext.notes,
                    focusRequester = releaseNotesFocus,
                    onFocused = pinToTop,
                    onClick = { showReleaseNotesDialog = true }
                )
            }
        }
    }

    SectionDivider()

    SettingBlock("Информация") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            InfoRow("Разработчик", AppUpdateManager.REPO_OWNER)
            InfoRow("Репозиторий", "github.com/${AppUpdateManager.REPO_OWNER}/${AppUpdateManager.REPO_NAME}")
            InfoRow("Лицензия", "GNU GPL v3.0")
            InfoRow("Данные и движок", "TMDB  ·  IMDb  ·  JacRed  ·  TorrServer  ·  Media3")
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "This product uses the TMDB API but is not endorsed or certified by TMDB.\nInformation courtesy of IMDb (imdb.com). Used for personal and non-commercial purposes only.",
                color = VibesColors.TextSubtle,
                fontSize = 11.sp,
                lineHeight = 16.sp
            )
        }
    }

    if (showReleaseNotesDialog && notesContext != null) {
        ReleaseNotesDialog(
            title = notesContext.title,
            subtitle = notesContext.subtitle,
            rawMarkdown = notesContext.notes,
            onDismiss = {
                showReleaseNotesDialog = false
                scope.launch {
                    withFrameNanos { }
                    runCatching { releaseNotesFocus.requestFocus() }
                }
            }
        )
    }
}
