package com.vibex.vibes.ui.settings

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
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
import com.vibex.vibes.torrserver.TorrServerState
import com.vibex.vibes.ui.components.GlassActionButton
import com.vibex.vibes.ui.components.PillShape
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
            .padding(top = 96.dp, start = 52.dp, end = 52.dp, bottom = 36.dp),
        horizontalArrangement = Arrangement.spacedBy(36.dp)
    ) {
        // Left borderless sidebar
        Column(
            modifier = Modifier
                .width(210.dp)
                .fillMaxHeight(),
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
                .background(VibesColors.GlassBorder)
        )

        // Open airy right pane — NO enclosing box or border
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(end = 12.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            when (section) {
                0 -> PlaybackSection(settings, vm)
                1 -> TorrServerSection(settings, tsState, vm)
                2 -> NetworkSection(settings, vm)
                3 -> AboutSection(updateState, vm)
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
            .background(Color(0x0CFFFFFF), RoundedCornerShape(12.dp)),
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

    val endpointLabel = if (isExternal) {
        settings.torrServerExternalUrl.ifBlank { "Адрес не указан" }
    } else {
        "127.0.0.1:${AppSettings.TORRSERVER_PORT}"
    }
    val (dotColor, statusLabel) = when (state) {
        is TorrServerState.Running -> VibesColors.Emerald to (
            if (isExternal) "Подключено (${state.version})  ·  $endpointLabel"
            else "Работает (${state.version})  ·  $endpointLabel"
            )
        is TorrServerState.Starting -> Color(0x99FFFFFF) to (
            if (isExternal) "Проверка подключения…" else "Запускается…"
            )
        is TorrServerState.Error -> VibesColors.Danger to "Ошибка: ${state.message}"
        is TorrServerState.Stopped -> Color(0x4DFFFFFF) to (
            if (isExternal) "Не подключён" else "Остановлен"
            )
    }

    SettingBlock(
        title = "Режим работы",
        subtitle = "Встроенный работает на ТВ, внешний — на NAS, ПК или роутере"
    ) {
        SegmentedControlRow(
            options = TorrServerMode.entries.map { it to it.label },
            selectedValue = settings.torrServerMode,
            onSelect = { vm.setTorrServerMode(it) }
        )
    }

    SectionDivider()

    SettingBlock(
        if (isExternal) "Статус внешнего TorrServer" else "Статус встроенного TorrServer"
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Text(text = statusLabel, color = Color(0xD9FFFFFF), fontSize = 13.sp, fontWeight = FontWeight.Normal)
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
        GlassActionButton(
            text = if (isChecking) "Проверка подключения…" else "Сохранить и проверить",
            primary = true,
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
        SettingBlock("Кэш в ОЗУ", "Для TCL 65RM7L (3 ГБ ОЗУ) оптимально 96–128 МБ") {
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
            GlassActionButton(text = "Сохранить", primary = true, onClick = { vm.setJacRedUrl(jacRedInput) })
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
            GlassActionButton(text = "Сохранить", onClick = { vm.setTmdbProxyUrl(proxyInput) })
            GlassActionButton(text = "Очистить", onClick = { vm.setTmdbProxyUrl("") })
        }
    }
}

@Composable
private fun AboutSection(updateState: UpdateState, vm: SettingsViewModel) {
    SettingBlock(
        title = "Vibes",
        subtitle = "Онлайн торрент-кинотеатр для Android TV / Google TV"
    ) {
        Text(
            text = "Потоковый просмотр фильмов и сериалов с торрентов на телевизоре без внешних серверов. Поддерживает 4K HDR / Dolby Vision, встроенный TorrServer, рейтинги IMDb, пропуск заставок и автовоспроизведение серий.",
            color = Color(0xCCFFFFFF),
            fontSize = 12.5.sp,
            lineHeight = 19.sp
        )
    }

    SectionDivider()

    SettingBlock(
        title = "Версия и обновления",
        subtitle = "Текущая версия: ${BuildConfig.VERSION_NAME} (сборка ${BuildConfig.VERSION_CODE})"
    ) {
        val btnText = when (updateState) {
            is UpdateState.Checking -> "Проверка обновлений…"
            is UpdateState.Available -> "Обновить приложение (v${updateState.release.version})"
            is UpdateState.Downloading -> "Скачивание v${updateState.release.version}… ${updateState.progressPercent}%"
            is UpdateState.ReadyToInstall -> "Установить обновление (v${updateState.release.version})"
            is UpdateState.Idle, is UpdateState.UpToDate, is UpdateState.Error -> "Проверить обновления"
        }
        val showSpinner = updateState is UpdateState.Checking || updateState is UpdateState.Downloading

        GlassActionButton(
            text = btnText,
            primary = true,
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
                Spacer(modifier = Modifier.height(6.dp))
                val sizeLabel = formatApkSizeMb(release.apkSizeBytes)
                Text(
                    text = buildString {
                        append("Доступна новая версия v${release.version}")
                        if (sizeLabel.isNotEmpty()) append("  ·  $sizeLabel")
                    },
                    color = VibesColors.Emerald.copy(alpha = 0.9f),
                    fontSize = 12.sp
                )
                if (release.notes.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = release.notes,
                        color = Color(0xA6FFFFFF),
                        fontSize = 11.5.sp,
                        lineHeight = 17.sp,
                        maxLines = 6,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            is UpdateState.Downloading -> {
                val progressFraction = (updateState.progressPercent / 100f).coerceIn(0.02f, 1f)
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.75f)
                        .height(4.dp)
                        .background(Color(0x26FFFFFF), PillShape)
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
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "$dlMb / $totalMb",
                        color = VibesColors.TextSecondary,
                        fontSize = 11.5.sp
                    )
                }
            }
            is UpdateState.ReadyToInstall -> {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Файл загружен. Если установка не открылась, разрешите установку из неизвестных источников и нажмите кнопку выше.",
                    color = VibesColors.TextSecondary,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp
                )
            }
            is UpdateState.UpToDate -> {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "У вас установлена последняя версия",
                    color = VibesColors.Emerald.copy(alpha = 0.85f),
                    fontSize = 12.sp
                )
            }
            is UpdateState.Error -> {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Не удалось проверить обновления: ${updateState.message}",
                    color = VibesColors.Danger,
                    fontSize = 12.sp
                )
            }
            is UpdateState.Idle, is UpdateState.Checking -> Unit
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
            color = Color(0xD9FFFFFF),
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
        color = Color(0x12FFFFFF)
    )
}

@Composable
private fun SettingBlock(
    title: String,
    subtitle: String? = null,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(text = title, color = VibesColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        if (!subtitle.isNullOrBlank()) {
            Text(text = subtitle, color = Color(0x66FFFFFF), fontSize = 11.sp)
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
        else -> Color(0x8AFFFFFF)
    }
    val optShape = RoundedCornerShape(8.dp)
    val bg = when {
        focused -> VibesColors.FocusBorder
        selected -> Color(0x24FFFFFF)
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
        .background(Color(0x10FFFFFF), fieldShape)
        .then(
            if (highlighted) Modifier.border(1.dp, Color(0xCCFFFFFF), fieldShape)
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
        selected -> Color(0x1EFFFFFF)
        else -> Color.Transparent
    }
    val fg = when {
        focused -> VibesColors.Obsidian
        selected -> VibesColors.TextPrimary
        else -> Color(0x8CFFFFFF)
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
