package com.armsx3.cabinet

import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.armsx2.i18n.str
import com.armsx2.navigation.UiNavigator
import com.armsx2.ui.common.ArmsBackdrop
import com.armsx2.ui.common.PadInput
import com.armsx2.ui.settings.swipeBetweenTabs
import com.armsx2.ui.settings.LocalNavLayer
import com.armsx2.ui.settings.LocalSettingsScrollState
import com.armsx2.ui.settings.SettingsControllerNav
import com.armsx2.ui.settings.controllerFocusable
import com.armsx2.ui.settingshub.SettingsCategoryNav

/** The rack's nav layer. A layer of its own because the page's rows sit beside its words, and a walk
 *  by height would step from one into the other. */
internal const val RACK_LAYER = "settings.rack"

/** A page in a rack: its nav id and its name. */
internal class RackItem(val id: String, val label: String)

/** One of the marquee's buttons. */
internal class StripButton(val glyph: String, val label: String, val id: String, val onClick: () -> Unit)

/**
 * The rack of pages, on the menu's own slanted panel: big leaning words, the current one sprung out on
 * red. It keeps the current word in the middle, so a run through the pages rolls the rack the way the
 * blades roll on the home screen.
 */
@Composable
internal fun Rack(
    title: String,
    items: List<RackItem>,
    selected: Int,
    hasPad: Boolean,
    onSelect: (Int) -> Unit,
    onEnter: () -> Unit,
    onBack: () -> Unit,
    fontSize: TextUnit,
    modifier: Modifier,
    onSecondary: (() -> Unit)? = null,
) {
    val scroll = rememberScrollState()
    val rowPx = with(LocalDensity.current) { RackWordHeight.toPx() }
    LaunchedEffect(selected, scroll.viewportSize) {
        val target = (rowPx * (selected + 0.5f) - scroll.viewportSize / 2f).toInt()
        scroll.animateScrollTo(target.coerceAtLeast(0), spring(dampingRatio = 0.86f, stiffness = 380f))
    }
    Column(
        modifier
            // The lean runs over the page, so taps there still belong to the panel.
            .pointerInput(Unit) { detectTapGestures { } }
            .drawBehind {
                val lean = size.height * LEAN
                val edge = Path().apply {
                    moveTo(0f, 0f); lineTo(size.width, 0f); lineTo(size.width - lean, size.height); lineTo(0f, size.height); close()
                }
                drawPath(edge, PanelInk)
                drawLine(CamRed, Offset(size.width, 0f), Offset(size.width - lean, size.height), strokeWidth = 3.dp.toPx())
            },
    ) {
        val back = str("action.back")
        Row(
            Modifier
                .fillMaxWidth()
                .height(MarqueeHeight)
                .clickable(interactionSource = null, indication = null, onClick = onBack)
                .semantics { contentDescription = back }
                .padding(start = 18.dp, end = 34.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("\u2039", color = CamRed, fontSize = 34.sp, lineHeight = 34.sp, style = Leaning, modifier = Modifier.offset(y = (-2).dp))
            Spacer(Modifier.width(10.dp))
            Text(
                title,
                color = Color.White,
                fontSize = if (title.length > 16) 14.sp else 20.sp,
                lineHeight = if (title.length > 16) 17.sp else 24.sp,
                fontFamily = CamDisplay,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        CompositionLocalProvider(LocalNavLayer provides RACK_LAYER) {
            Column(Modifier.weight(1f).verticalScroll(scroll).padding(bottom = 10.dp)) {
                items.forEachIndexed { i, item ->
                    val select = { onSelect(i) }
                    RackWord(
                        text = item.label,
                        current = i == selected,
                        slab = hasPad,
                        onTap = select,
                        fontSize = fontSize,
                        modifier = Modifier
                            .fillMaxWidth(0.86f)
                            .controllerFocusable(
                                item.id,
                                onConfirm = { select(); onEnter() },
                                onRight = { select(); onEnter() },
                                onSecondary = onSecondary,
                                ring = false,
                                scrollIntoView = false,
                            ),
                    )
                }
            }
        }
    }
}

/** The same rack lying down, for a screen too narrow to stand it beside the page. */
@Composable
internal fun RackStrip(items: List<RackItem>, selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp)) {
        items.forEachIndexed { i, item ->
            val bringIntoView = remember { BringIntoViewRequester() }
            val active = i == selected
            LaunchedEffect(active) { if (active) runCatching { bringIntoView.bringIntoView() } }
            CompositionLocalProvider(LocalNavLayer provides RACK_LAYER) {
                CabChoice(
                    item.label, active, { onSelect(i) },
                    Modifier.bringIntoViewRequester(bringIntoView).controllerFocusable(item.id, onConfirm = { onSelect(i) }, ring = false),
                )
            }
        }
    }
}

/** A blade cut out of the lamps. */
@Composable
internal fun StripAction(button: StripButton) {
    val lit = isLit(button.id)
    Box(
        Modifier
            .controllerFocusable(button.id, onConfirm = button.onClick, ring = false)
            .size(46.dp, 36.dp)
            .drawBehind { drawPath(slab(0f, 0f, size.width, size.height, size.height * LEAN), if (lit) CamRed else Color(0xFF1D1D21)) }
            .clickable(interactionSource = null, indication = null, onClick = button.onClick)
            .semantics { contentDescription = button.label },
        contentAlignment = Alignment.Center,
    ) {
        Text(button.glyph, color = Color.White, fontSize = 20.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold)
    }
}

/** Ids of the marquee's buttons: never what a page opens on. */
internal fun isStripAction(id: String) = id.startsWith("settings.action.")

/**
 * A whole screen of pages: rack, marquee, and the page wiped in. The pad works as in Settings: up and
 * down on the rack change the page as you go, Right or A steps into it, Left or B comes back, the
 * shoulders turn pages from either.
 */
@Composable
internal fun RackScreen(
    title: String,
    items: List<RackItem>,
    selected: Int,
    onSelect: (Int) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    actions: List<StripButton> = emptyList(),
    content: @Composable ColumnScope.() -> Unit,
) {
    val nav = SettingsControllerNav
    val dir = rememberPageDir(selected, items.size)
    val current by rememberUpdatedState(selected)
    val select by rememberUpdatedState(onSelect)
    val onRack = nav.activeLayer.value == RACK_LAYER
    val toRack = {
        nav.activeLayer.value = RACK_LAYER
        nav.selectById(items[current].id)
        Unit
    }
    val latestToRack by rememberUpdatedState(toRack)
    val enter = {
        nav.activeLayer.value = null
        if (!nav.selectFirst { !isStripAction(it) }) nav.clearSelection()
    }
    DisposableEffect(Unit) {
        nav.activeLayer.value = RACK_LAYER
        nav.edgeLeft = { latestToRack() }
        SettingsCategoryNav.back = {
            if (nav.activeLayer.value == null && PadInput.active.value) { latestToRack(); true } else false
        }
        SettingsCategoryNav.cycle = { d -> select((current + d + items.size) % items.size) }
        onDispose {
            nav.edgeLeft = null
            SettingsCategoryNav.back = null
            SettingsCategoryNav.cycle = null
            if (nav.activeLayer.value == RACK_LAYER) nav.activeLayer.value = null
        }
    }
    val drawer = UiNavigator.drawerOpen.value
    LaunchedEffect(drawer) {
        if (drawer && nav.activeLayer.value == RACK_LAYER) nav.activeLayer.value = null
        else if (!drawer && nav.activeLayer.value == null) latestToRack()
    }
    LaunchedEffect(selected) {
        if (nav.activeLayer.value == RACK_LAYER) {
            repeat(10) {
                if (nav.selectById(items[selected].id)) return@LaunchedEffect
                withFrameNanos {}
            }
        } else if (nav.activeLayer.value == null && PadInput.active.value) {
            repeat(2) { withFrameNanos {} }
            nav.selectFirst { !isStripAction(it) }
        }
    }
    val selectedId = nav.currentSelectedId()
    LaunchedEffect(selectedId) {
        val target = items.indexOfFirst { it.id == selectedId }
        if (!onRack || target < 0 || target == current) return@LaunchedEffect
        kotlinx.coroutines.delay(70)
        select(target)
    }

    ArmsBackdrop {
        BoxWithConstraints(modifier.fillMaxSize()) {
            val stacked = maxWidth < 560.dp
            val rackWidth = if (maxWidth < 720.dp) 206.dp else 256.dp
            LedMarquee(
                text = items[selected].label,
                dir = dir,
                start = if (stacked) 16.dp else rackWidth + 16.dp,
                end = 20.dp + 50.dp * actions.size,
                modifier = Modifier.fillMaxWidth().height(MarqueeHeight),
            )
            Row(
                Modifier.align(Alignment.TopEnd).height(MarqueeHeight).padding(end = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) { actions.forEach { StripAction(it) } }
            Column(Modifier.fillMaxSize().padding(start = if (stacked) 0.dp else rackWidth - MarqueeHeight * LEAN, top = MarqueeHeight)) {
                if (stacked) {
                    Spacer(Modifier.height(8.dp))
                    RackStrip(items, selected, onSelect)
                }
                PageWipe(selected, dir, Modifier.fillMaxSize().clipToBounds()) {
                    val scroll = remember(selected) { androidx.compose.foundation.ScrollState(0) }
                    CompositionLocalProvider(LocalSettingsScrollState provides scroll) {
                        Column(
                            Modifier
                                .fillMaxSize()
                                .swipeBetweenTabs { SettingsCategoryNav.cycle?.invoke(it) }
                                .verticalScroll(scroll)
                                .padding(start = 10.dp, end = 14.dp, top = 12.dp, bottom = 24.dp),
                            content = content,
                        )
                    }
                }
            }
            if (!stacked) {
                Rack(
                    title, items, selected,
                    hasPad = onRack || !PadInput.active.value,
                    onSelect = onSelect,
                    onEnter = enter,
                    onBack = onBack,
                    fontSize = if (rackWidth < 220.dp) 15.sp else 18.sp,
                    modifier = Modifier.width(rackWidth).fillMaxHeight(),
                )
            }
        }
    }
}
