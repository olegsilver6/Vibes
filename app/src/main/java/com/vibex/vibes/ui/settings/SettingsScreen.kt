package com.vibex.vibes.ui.settings

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
import com.vibex.vibes.ui.components.FrostedGlassBlurRadius
import com.vibex.vibes.ui.components.FrostedGlassCardTint
import com.vibex.vibes.ui.components.FrostedModalOverlay
import com.vibex.vibes.ui.components.GlassActionButton
import com.vibex.vibes.ui.components.GlassSurfaceTint
import com.vibex.vibes.ui.components.MarkdownBlocksView
import com.vibex.vibes.ui.components.MarkdownParser
import com.vibex.vibes.ui.components.PillShape
import com.vibex.vibes.ui.components.VerticalScrollIndicator
import com.vibex.vibes.ui.components.flatBlurGlass
import com.vibex.vibes.ui.components.frostedModalSurface
import com.vibex.vibes.ui.components.isScrollableNow
import com.vibex.vibes.ui.theme.VibesColors
import com.vibex.vibes.ui.theme.VibesFontFamily
import com.vibex.vibes.ui.theme.opticalButtonText
import java.util.Locale

@Composable
fun SettingsScreen(
    navFocusRequester: FocusRequester,
    contentFocusRequester: FocusRequester,
    initialSection: Int = 0,
    onConsumeInitialSection: () -> Unit = {},
    vm: SettingsViewModel = viewModel()
) {
    val settings by vm.settings.collectAsState()
    val tsState by vm.torrServerState.collectAsState()
    val updateState by vm.updateState.collectAsState()
    var section by remember { mutableIntStateOf(initialSection) }

    LaunchedEffect(initialSection) {
        if (initialSection != 0) {
            section = initialSection
            onConsumeInitialSection()
        }
    }

    LaunchedEffect(Unit) {
        runCatching { contentFocusRequester.requestFocus() }
    }

    // Open, airy two-column layout on obsidian canvas — NO outer boxed card!
    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(VibesColors.Obsidian)
            .padding(start = 52.dp, end = 52.dp),
        horizontalArrangement = Arrangement.spacedBy(36.dp)
    ) {
        // Left borderless sidebar
        Column(
            modifier = Modifier
                .width(210.dp)
                .fillMaxHeight()
                .padding(top = 96.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "Настройки",
                color = VibesColors.TextPrimary,
                fontSize = 19.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(bottom = 14.dp, start = 14.dp)
            )
            CategoryItem(
                label = "Воспроизведение",
                selected = section == 0,
                onClick = { section = 0 },
                modifier = Modifier
                    .focusRequester(contentFocusRequester)
                    .focusProperties { up = navFocusRequester }
            )
            CategoryItem(
                label = "TorrServer",
                selected = section == 1,
                onClick = { section = 1 }
            )
            CategoryItem(
                label = "Каталог и сеть",
                selected = section == 2,
                onClick = { section = 2 }
            )
            CategoryItem(
                label = "О программе",
                selected = section == 3,
                onClick = { section = 3 }
            )
        }

        // Single razor-thin vertical hairline divider
        Box(
            modifier = Modifier
                .width(0.5.dp)
                .fillMaxHeight()
                .padding(top = 96.dp, bottom = 36.dp)
                .background(VibesColors.GlassBorder)
        )

        // Open airy right pane — per-tab ScrollState & top padding inside scroll so content fades under TopNavBar gradient
        key(section) {
            val sectionScrollState = rememberScrollState()
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .verticalScroll(sectionScrollState)
                    .padding(top = 96.dp, end = 12.dp, bottom = 44.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                when (section) {
                    0 -> PlaybackSection(settings, vm)
                    1 -> TorrServerSection(settings, tsState, vm)
                    2 -> NetworkSection(settings, vm)
                    3 -> AboutSection(updateState, vm, sectionScrollState)
                }
            }
        }
    }
}

@Composable
private fun PlaybackSection(settings: AppSettings, vm: SettingsViewModel) {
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
        title = "Размер раздачи (автовыбор)",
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
        subtitle = "Приоритет при автовыборе раздачи и аудиодорожки"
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
private fun TorrServerSection(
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
private fun TorrServerStatusInline(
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
private fun NetworkSection(settings: AppSettings, vm: SettingsViewModel) {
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

    SettingBlock("TMDB прокси", "Встроенный DoH обходит DNS-блокировки автоматически. Оставьте пустым.") {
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
private fun AboutSection(
    updateState: UpdateState,
    vm: SettingsViewModel,
    scrollState: ScrollState
) {
    var showReleaseNotesDialog by remember { mutableStateOf(false) }
    val releaseNotesFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()

    val notesContext = remember(updateState) {
        when (updateState) {
            is UpdateState.Available -> ReleaseNotesContext(
                version = updateState.release.version,
                title = "Что нового в v${updateState.release.version}",
                subtitle = updateState.release.title,
                notes = updateState.release.notes
            )
            is UpdateState.Downloading -> ReleaseNotesContext(
                version = updateState.release.version,
                title = "Что нового в v${updateState.release.version}",
                subtitle = updateState.release.title,
                notes = updateState.release.notes
            )
            is UpdateState.ReadyToInstall -> ReleaseNotesContext(
                version = updateState.release.version,
                title = "Что нового в v${updateState.release.version}",
                subtitle = updateState.release.title,
                notes = updateState.release.notes
            )
            is UpdateState.UpToDate -> if (updateState.notes.isNotBlank()) {
                ReleaseNotesContext(
                    version = updateState.currentVersion,
                    title = "Что нового в v${updateState.currentVersion}",
                    subtitle = updateState.releaseTitle,
                    notes = updateState.notes
                )
            } else null
            is UpdateState.Idle, is UpdateState.Checking, is UpdateState.Error -> null
        }?.takeIf { it.notes.isNotBlank() }
    }

    val pinToTop: () -> Unit = {
        if (scrollState.value > 0) {
            scope.launch { scrollState.animateScrollTo(0) }
        }
    }

    SettingBlock(
        title = "Vibes",
        subtitle = "Онлайн торрент-кинотеатр для Android TV / Google TV"
    ) {
        Text(
            text = "Потоковый просмотр фильмов и сериалов с торрентов на телевизоре без внешних серверов. Поддерживает 4K HDR / Dolby Vision, встроенный TorrServer, рейтинги IMDb, пропуск заставок и автовоспроизведение серий.",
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
                is UpdateState.Idle, is UpdateState.UpToDate, is UpdateState.Error -> "Проверить обновления"
            }
            val showSpinner = updateState is UpdateState.Checking || updateState is UpdateState.Downloading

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
                            is UpdateState.Checking, is UpdateState.Downloading -> Unit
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
                        val sizeLabel = formatApkSizeMb(release.apkSizeBytes)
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
                        val dlMb = formatApkSizeMb(updateState.downloadedBytes)
                        val totalMb = formatApkSizeMb(updateState.totalBytes)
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
                            text = "Не удалось проверить обновления: ${updateState.message}",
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

@Composable
private fun ReleaseNotesPreviewBlock(
    rawMarkdown: String,
    focusRequester: FocusRequester,
    onFocused: () -> Unit = {},
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    var centerDownReceived by remember { mutableStateOf(false) }
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val previewStyle = TextStyle(
        fontFamily = VibesFontFamily,
        fontSize = 12.5.sp,
        lineHeight = 20.sp
    )
    val previewAnnotated = remember(rawMarkdown) {
        MarkdownParser.toPreviewAnnotatedString(
            raw = rawMarkdown,
            primaryColor = VibesColors.TextPrimary,
            bodyColor = VibesColors.TextBodySoft
        )
    }

    BoxWithConstraints(
        modifier = Modifier.fillMaxWidth()
    ) {
        val maxWidthPx = with(density) { maxWidth.toPx().toInt().coerceAtLeast(1) }
        val pillPx = with(density) { 42.sp.toPx() }
        val annotatedWithPill = remember(previewAnnotated, maxWidthPx, pillPx) {
            val fullMeasure = textMeasurer.measure(
                text = previewAnnotated,
                style = previewStyle,
                maxLines = 3,
                constraints = Constraints(maxWidth = maxWidthPx)
            )
            val fitsCompletely = !fullMeasure.hasVisualOverflow &&
                fullMeasure.lineCount <= 3 &&
                (fullMeasure.lineCount < 3 ||
                    fullMeasure.getLineRight((fullMeasure.lineCount - 1).coerceAtLeast(0)) <= maxWidthPx - pillPx - 4f)
            if (fitsCompletely) {
                buildAnnotatedString {
                    append(previewAnnotated)
                    append("  ")
                    appendInlineContent("more_pill", "[Ещё]")
                }
            } else {
                val lastIdx = (fullMeasure.lineCount - 1).coerceAtLeast(0)
                val lineEnd = fullMeasure.getLineEnd(lastIdx, visibleEnd = true)
                    .coerceIn(0, previewAnnotated.length)
                var cut = lineEnd
                while (cut > 1 && previewAnnotated.text[cut - 1].isWhitespace()) cut--
                var trimmedLen = cut
                var attempts = 0
                while (attempts < 40 && trimmedLen > 1) {
                    val candidate = buildAnnotatedString {
                        append(previewAnnotated.subSequence(0, trimmedLen))
                        append("…  ")
                    }
                    val check = textMeasurer.measure(
                        text = candidate,
                        style = previewStyle,
                        maxLines = 3,
                        constraints = Constraints(maxWidth = maxWidthPx)
                    )
                    val fits = check.lineCount <= 3 &&
                        !check.hasVisualOverflow &&
                        (check.lineCount < 3 || check.getLineRight(2) <= maxWidthPx - pillPx - 4f)
                    if (fits) break
                    val textSlice = previewAnnotated.text.substring(0, trimmedLen)
                    val nextBreak = textSlice.lastIndexOfAny(charArrayOf(' ', '\n', '\t'))
                    trimmedLen = if (nextBreak > 0 && trimmedLen - nextBreak <= 18) {
                        nextBreak
                    } else {
                        trimmedLen - 1
                    }
                    while (trimmedLen > 1 && previewAnnotated.text[trimmedLen - 1] in charArrayOf(' ', '\n', '\t', ',', '.', ';', ':', '—', '–', '-')) {
                        trimmedLen--
                    }
                    attempts++
                }
                buildAnnotatedString {
                    append(previewAnnotated.subSequence(0, trimmedLen.coerceAtLeast(0)))
                    append("…  ")
                    appendInlineContent("more_pill", "[Ещё]")
                }
            }
        }

        val inlineContent = remember(focused) {
            mapOf(
                "more_pill" to InlineTextContent(
                    placeholder = Placeholder(
                        width = 36.sp,
                        height = 16.sp,
                        placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter
                    )
                ) {
                    val pillSurface = if (focused) {
                        Modifier.background(VibesColors.FocusBorder, PillShape)
                    } else {
                        Modifier.flatBlurGlass(
                            shape = PillShape,
                            tint = GlassSurfaceTint,
                            fallbackTint = VibesColors.ControlHighlight,
                            blurRadius = 14.dp
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(pillSurface),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Ещё",
                            color = if (focused) VibesColors.Obsidian else VibesColors.TextEmphasis,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium,
                            softWrap = false,
                            maxLines = 1,
                            modifier = Modifier.opticalButtonText()
                        )
                    }
                }
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (focused) {
                        Modifier.flatBlurGlass(
                            shape = RoundedCornerShape(14.dp),
                            tint = FrostedGlassCardTint,
                            fallbackTint = FrostedGlassCardTint,
                            blurRadius = FrostedGlassBlurRadius,
                            outsetX = 12.dp,
                            outsetY = 8.dp
                        )
                    } else {
                        Modifier
                    }
                )
                .focusRequester(focusRequester)
                .onFocusChanged {
                    focused = it.isFocused
                    if (it.isFocused) onFocused() else centerDownReceived = false
                }
                .onKeyEvent { e ->
                    val isCenter = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                    if (!isCenter) return@onKeyEvent false
                    when (e.type) {
                        KeyEventType.KeyDown -> {
                            if (e.nativeKeyEvent.repeatCount == 0) centerDownReceived = true
                            true
                        }
                        KeyEventType.KeyUp -> {
                            val fire = centerDownReceived
                            centerDownReceived = false
                            if (fire) onClick()
                            true
                        }
                        else -> false
                    }
                }
                .focusable()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClick
                )
        ) {
            Text(
                text = annotatedWithPill,
                inlineContent = inlineContent,
                color = if (focused) VibesColors.TextPrimary else VibesColors.TextBodySoft,
                style = previewStyle,
                maxLines = 3
            )
        }
    }
}

@Composable
private fun ReleaseNotesDialog(
    title: String,
    subtitle: String,
    rawMarkdown: String,
    onDismiss: () -> Unit
) {
    val closeFocus = remember { FocusRequester() }
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    val scrollStepPx = with(LocalDensity.current) { 96.dp.toPx() }
    val blocks = remember(rawMarkdown) { MarkdownParser.parseBlocks(rawMarkdown) }

    FrostedModalOverlay(
        onDismiss = onDismiss,
        initialFocusRequester = closeFocus
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .heightIn(max = 540.dp)
                .padding(horizontal = 32.dp)
                .frostedModalSurface(RoundedCornerShape(20.dp))
                .onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    val isRepeat = e.nativeKeyEvent.repeatCount > 0
                    val pageStepPx = (scrollState.viewportSize * 0.8f).coerceAtLeast(scrollStepPx)
                    when (e.key) {
                        Key.DirectionDown -> {
                            if (scrollState.canScrollForward) {
                                scope.launch {
                                    if (isRepeat) scrollState.scrollBy(scrollStepPx)
                                    else scrollState.animateScrollBy(scrollStepPx)
                                }
                                true
                            } else false
                        }
                        Key.DirectionUp -> {
                            if (scrollState.canScrollBackward) {
                                scope.launch {
                                    if (isRepeat) scrollState.scrollBy(-scrollStepPx)
                                    else scrollState.animateScrollBy(-scrollStepPx)
                                }
                                true
                            } else false
                        }
                        Key.PageDown, Key.ChannelDown -> {
                            if (scrollState.canScrollForward) {
                                scope.launch { scrollState.animateScrollBy(pageStepPx) }
                                true
                            } else false
                        }
                        Key.PageUp, Key.ChannelUp -> {
                            if (scrollState.canScrollBackward) {
                                scope.launch { scrollState.animateScrollBy(-pageStepPx) }
                                true
                            } else false
                        }
                        else -> false
                    }
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    color = VibesColors.TextPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle.isNotBlank() && !title.contains(subtitle, ignoreCase = true)) {
                    Text(
                        text = subtitle,
                        color = VibesColors.TextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = VibesColors.GlassBorder)
            Box(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(scrollState)
                        .padding(end = if (scrollState.isScrollableNow) 14.dp else 0.dp)
                ) {
                    MarkdownBlocksView(blocks = blocks)
                }
                VerticalScrollIndicator(scrollState = scrollState)
            }
            Spacer(modifier = Modifier.height(2.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (scrollState.isScrollableNow) "▲▼ Прокрутка" else "",
                    color = VibesColors.TextMuted,
                    fontSize = 11.5.sp
                )
                GlassActionButton(
                    text = "Закрыть",
                    primary = true,
                    onClick = onDismiss,
                    modifier = Modifier.focusRequester(closeFocus)
                )
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = VibesColors.TextMuted,
            fontSize = 12.sp,
            modifier = Modifier.width(140.dp)
        )
        Text(
            text = value,
            color = VibesColors.TextBody,
            fontSize = 12.5.sp
        )
    }
}

private fun formatApkSizeMb(bytes: Long): String {
    if (bytes <= 0L) return ""
    val mb = bytes / (1024.0 * 1024.0)
    return String.format(Locale.US, "%.1f МБ", mb)
}

@Composable
private fun SectionDivider() {
    HorizontalDivider(
        thickness = 0.5.dp,
        color = VibesColors.DividerSubtle
    )
}

@Composable
private fun SettingBlock(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(text = title, color = VibesColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        if (!subtitle.isNullOrBlank()) {
            Text(text = subtitle, color = VibesColors.TextSubtle, fontSize = 11.sp)
        }
        Spacer(modifier = Modifier.height(2.dp))
        content()
    }
}

@Composable
private fun <T> SegmentedControlRow(
    options: List<Pair<T, String>>,
    selectedValue: T,
    onSelect: (T) -> Unit
) {
    Row(
        modifier = Modifier
            .background(VibesColors.SegmentedTrack, RoundedCornerShape(10.dp))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        options.forEach { (value, label) ->
            SegmentedOptionItem(
                label = label,
                selected = value == selectedValue,
                onClick = { onSelect(value) }
            )
        }
    }
}

@Composable
private fun SegmentedOptionItem(label: String, selected: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val scaleState = animateFloatAsState(
        targetValue = if (focused) 1.025f else 1f,
        animationSpec = tween(durationMillis = 90, easing = FastOutSlowInEasing),
        label = "segOptScale"
    )
    val fg = when {
        focused -> VibesColors.Obsidian
        selected -> VibesColors.TextPrimary
        else -> VibesColors.TextTertiary
    }
    val optShape = RoundedCornerShape(8.dp)
    val bg = when {
        focused -> VibesColors.FocusBorder
        selected -> VibesColors.ControlSelected
        else -> Color.Transparent
    }

    Box(
        modifier = Modifier
            .graphicsLayer {
                scaleX = scaleState.value
                scaleY = scaleState.value
            }
            .background(bg, optShape)
            .onFocusChanged { focused = it.isFocused }
            .onKeyEvent { e ->
                if (e.type == KeyEventType.KeyUp && (e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter)) {
                    onClick()
                    true
                } else false
            }
            .focusable()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 15.dp, vertical = 7.dp)
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            softWrap = false,
            maxLines = 1,
            modifier = Modifier.opticalButtonText()
        )
    }
}

@Composable
private fun SettingsTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    isPassword: Boolean = false
) {
    var boxFocused by remember { mutableStateOf(false) }
    var isEditing by remember { mutableStateOf(false) }
    var editingDismissed by remember { mutableStateOf(false) }
    val boxFocus = remember { FocusRequester() }
    val inputFocus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    val exitEditing: (Boolean) -> Unit = { dismissedByUser ->
        keyboardController?.hide()
        editingDismissed = dismissedByUser
        isEditing = false
    }

    LaunchedEffect(boxFocused, isEditing, editingDismissed) {
        if (boxFocused && !isEditing && !editingDismissed) {
            delay(850)
            isEditing = true
        }
    }

    LaunchedEffect(isEditing) {
        if (isEditing) {
            runCatching { inputFocus.requestFocus() }
            keyboardController?.show()
        } else if (editingDismissed) {
            runCatching { boxFocus.requestFocus() }
        }
    }

    val highlighted = boxFocused || isEditing
    val fieldShape = RoundedCornerShape(10.dp)
    val baseModifier = Modifier
        .fillMaxWidth()
        .background(VibesColors.InputSurface, fieldShape)
        .then(
            if (highlighted) Modifier.border(1.dp, VibesColors.InputFocusBorder, fieldShape)
            else Modifier
        )
        .padding(horizontal = 14.dp, vertical = 11.dp)

    if (!isEditing) {
        val displayText = when {
            value.isEmpty() -> placeholder
            isPassword -> "•".repeat(value.length.coerceAtMost(16))
            else -> value
        }
        Box(
            modifier = baseModifier
                .focusRequester(boxFocus)
                .onFocusChanged {
                    boxFocused = it.isFocused
                    if (!it.isFocused && !isEditing) {
                        editingDismissed = false
                    }
                }
                .onKeyEvent { e ->
                    if (e.type == KeyEventType.KeyUp && (e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter)) {
                        editingDismissed = false
                        isEditing = true
                        true
                    } else false
                }
                .focusable()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    editingDismissed = false
                    isEditing = true
                }
        ) {
            Text(
                text = displayText,
                color = if (value.isEmpty()) VibesColors.TextMuted else VibesColors.TextPrimary,
                fontSize = 12.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    } else {
        Box(modifier = baseModifier) {
            if (value.isEmpty()) {
                Text(text = placeholder, color = VibesColors.TextMuted, fontSize = 12.5.sp)
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
                textStyle = TextStyle(
                    fontFamily = VibesFontFamily,
                    color = VibesColors.TextPrimary,
                    fontSize = 12.5.sp
                ),
                cursorBrush = SolidColor(VibesColors.TextPrimary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { exitEditing(true) }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(inputFocus)
                    .onPreviewKeyEvent { e ->
                        if (e.type == KeyEventType.KeyDown) {
                            when (e.key) {
                                Key.Back, Key.Escape -> {
                                    exitEditing(true)
                                    true
                                }
                                Key.DirectionUp -> {
                                    exitEditing(false)
                                    focusManager.moveFocus(FocusDirection.Up)
                                    true
                                }
                                Key.DirectionDown -> {
                                    exitEditing(false)
                                    focusManager.moveFocus(FocusDirection.Down)
                                    true
                                }
                                else -> false
                            }
                        } else false
                    }
            )
        }
    }
}

@Composable
private fun CategoryItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val bg = when {
        focused -> VibesColors.FocusBorder
        selected -> VibesColors.ControlSelected
        else -> Color.Transparent
    }
    val fg = when {
        focused -> VibesColors.Obsidian
        selected -> VibesColors.TextPrimary
        else -> VibesColors.TextTertiary
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .onFocusChanged { focused = it.isFocused }
            .onKeyEvent { e ->
                if (e.type == KeyEventType.KeyUp && (e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter)) {
                    onClick()
                    true
                } else false
            }
            .focusable()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            softWrap = false,
            maxLines = 1
        )
    }
}
