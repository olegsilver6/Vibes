package com.vibex.vibes.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vibex.vibes.ui.theme.VibesColors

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
