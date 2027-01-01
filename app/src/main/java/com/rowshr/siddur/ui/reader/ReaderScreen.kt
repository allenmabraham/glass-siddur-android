package com.rowshr.siddur.ui.reader

import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.rowshr.siddur.fold.FoldAwareBox
import com.rowshr.siddur.fold.LocalFoldInfo
import com.rowshr.siddur.fold.Pane
import com.rowshr.siddur.fold.PaneViewport
import com.rowshr.siddur.fold.ReadingArrangement
import com.rowshr.siddur.fold.SpreadPages
import com.rowshr.siddur.model.Nusach
import com.rowshr.siddur.model.PrayerBlock
import com.rowshr.siddur.model.PrayerParagraph
import com.rowshr.siddur.model.SiddurNode
import com.rowshr.siddur.settings.BilingualLayout
import com.rowshr.siddur.settings.LanguageMode
import com.rowshr.siddur.settings.ReadingSettings
import com.rowshr.siddur.ui.LocalAppContainer
import com.rowshr.siddur.ui.browse.InlineTopBar
import com.rowshr.siddur.ui.components.Backdrop
import com.rowshr.siddur.ui.components.BackdropStyle
import com.rowshr.siddur.ui.components.GlassChip
import com.rowshr.siddur.ui.components.LanguageModePicker
import com.rowshr.siddur.ui.components.SectionHeading
import com.rowshr.siddur.ui.components.SurfaceCard
import com.rowshr.siddur.ui.components.glassBorder
import com.rowshr.siddur.ui.components.glassColor
import com.rowshr.siddur.ui.components.pinchToZoom
import com.rowshr.siddur.ui.theme.Brand
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The page. Loads every prayer under `node`, renders them as one continuous
 * scroll, and floats the reading controls in a glass bar at the bottom.
 *
 * On an open foldable the reader becomes a book: bilingual text runs English on the
 * left page and Hebrew on the right with the crease as the gutter; a single
 * language keeps its page and the facing page carries the contents. Half open
 * on a table, the text sits on the upright half and the contents on the flat one.
 */
@Composable
fun ReaderScreen(nav: NavHostController, nusach: Nusach, id: String) {
    val container = LocalAppContainer.current
    val settings by container.settings.state.collectAsStateWithLifecycle()
    val library by container.library.state.collectAsStateWithLifecycle()
    val fold = LocalFoldInfo.current
    val node = remember(nusach, id) { container.siddur.root(nusach).node(id) }
    if (node == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("This prayer is no longer in the table of contents.") }
        return
    }

    val blocks = remember(node) {
        mutableStateListOf<PrayerBlock>().apply { addAll(node.leaves.map { PrayerBlock(it, PrayerBlock.State.Loading) }) }
    }
    val scope = rememberCoroutineScope()
    val position = rememberReaderPosition()
    var selection by rememberSaveable { mutableStateOf<String?>(null) }
    var panel by rememberSaveable { mutableStateOf<ReaderPanel?>(null) }
    val pageInset = 20.dp
    val mode = if (nusach.hasEnglish) settings.languageMode(fold.isOpen) else LanguageMode.HEBREW
    val isBookmarked = library.bookmarks.any { it.nusach == nusach && it.nodeId == node.id }
    val snapshot = blocks.toList()
    val showNotice = !nusach.hasEnglish && settings.languageMode(fold.isOpen) != LanguageMode.HEBREW
    val rows = remember(snapshot, showNotice) { prayerRows(snapshot, showNotice) }
    val rowKeys = remember(rows) { rows.map { it.key } }

    suspend fun load(index: Int, leaf: SiddurNode) {
        val state = try {
            PrayerBlock.State.Loaded(withContext(Dispatchers.IO) { container.texts.text(leaf.ref) })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PrayerBlock.State.Failed(e.message ?: "Could not load this prayer.")
        }
        blocks[index] = blocks[index].copy(state = state)
    }

    LaunchedEffect(node) {
        container.library.markRead(node, nusach)
        coroutineScope { node.leaves.mapIndexed { i, leaf -> async { load(i, leaf) } }.awaitAll() }
    }

    KeepScreenAwake(settings.keepScreenAwake)

    // Pinch anywhere on the page to resize the type; one finger still scrolls.
    var pinchBase by remember { mutableStateOf(1.0) }
    val pinch = Modifier.pinchToZoom(
        onZoomStart = { pinchBase = container.settings.state.value.fontScale },
        onZoom = { zoom -> container.settings.setFontScale(pinchBase * zoom) },
    )

    Box(Modifier.fillMaxSize()) {
        Backdrop(BackdropStyle.READER)
        FoldAwareBox(pageInset) { arrangement ->
            val panes = readerPanes(arrangement, maxWidth.value, maxHeight.value, pageInset, mode)
            val safe = WindowInsets.safeDrawing.asPaddingValues()
            val top = safe.calculateTopPadding()
            val bottom = safe.calculateBottomPadding()
            val headerInset = if (panes.title.top == 0f) top else 0.dp
            val toolbarInset = if (panes.toolbar.top + panes.toolbar.height >= maxHeight.value) bottom else 0.dp
            val titleHeight = minOf(panes.text.height.dp, headerInset + 64.dp)
            val content = panes.text.copy(top = panes.text.top + titleHeight.value, height = panes.text.height - titleHeight.value)
            val width = (minOf(content.width.dp, if (panes.spread == null) 760.dp else maxWidth) - pageInset * 2).coerceAtLeast(0.dp)
            val density = LocalDensity.current
            position.Track(rowKeys, ReaderTypesetting(content.width, panes.spread, mode, settings, density.density, density.fontScale))

            PaneViewport(content) {
                val sidePadding = if (panes.spread == null) {
                    pageInset + (content.width.dp - 760.dp).coerceAtLeast(0.dp) / 2
                } else pageInset
                PrayerList(
                    Modifier.fillMaxSize().then(pinch), rows, snapshot, nusach, settings, mode, width, panes.spread,
                    position.list, sidePadding,
                    if (panes.toolbar == panes.facing) 16.dp else toolbarInset + 118.dp,
                    selection, onSelect = { selection = if (selection == it) null else it },
                    onRetry = { i, leaf -> scope.launch { load(i, leaf) } },
                )
            }
            panes.facing?.let { facing ->
                PaneViewport(facing) {
                    FacingPage(Modifier.fillMaxSize(), node, nusach, snapshot, settings, mode, pageInset,
                        top = if (facing.top == 0f) top else 0.dp,
                        bottom = if (facing == panes.toolbar) toolbarInset + 118.dp else 0.dp,
                        onJump = position::jump)
                }
            }
            PaneViewport(panes.title) {
                Column(Modifier.padding(top = headerInset)) {
                    InlineTopBar(node.title, node.heTitle, onBack = { nav.popBackStack() }, windowInsets = WindowInsets(0, 0, 0, 0))
                    LoadingPill(snapshot, Modifier.align(Alignment.CenterHorizontally))
                }
            }
            PaneViewport(panes.toolbar) {
                Box(Modifier.fillMaxSize().padding(top = if (panes.toolbar.top == 0f) top else 0.dp, bottom = toolbarInset)) {
                    ReaderToolbar(
                        modifier = Modifier.align(Alignment.BottomCenter),
                        nusach = nusach, mode = mode, hasContents = snapshot.size > 1, isBookmarked = isBookmarked,
                        onOpen = { panel = it }, onBookmark = { container.library.toggleBookmark(node, nusach) },
                    )
                    panel?.let { active ->
                        BackHandler { panel = null }
                        ReaderOverlay(active, onClose = { panel = null }) {
                            when (active) {
                                ReaderPanel.TYPOGRAPHY -> TypographyContent({ panel = null }, width, panes.spread != null, nusach)
                                ReaderPanel.LANGUAGE -> LanguageOptions(nusach, settings, mode, panes.spread != null, onSelect = {
                                    container.settings.setLanguageMode(it, fold.isOpen); panel = null
                                }, onLayout = { layout ->
                                    container.settings.update { it.copy(bilingualLayout = layout) }; panel = null
                                })
                                ReaderPanel.CONTENTS -> snapshot.forEach { block ->
                                    DropdownMenuItem(text = { Text(block.node.title) }, onClick = {
                                        position.jump(block.id); panel = null
                                    })
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class ReaderTypesetting(
    val width: Float,
    val spread: SpreadPages?,
    val mode: LanguageMode,
    val settings: ReadingSettings,
    val density: Float,
    val systemFontScale: Float,
)

internal data class ReaderPanes(
    val text: Pane,
    val title: Pane,
    val toolbar: Pane,
    val facing: Pane? = null,
    val spread: SpreadPages? = null,
)

internal fun readerPanes(arrangement: ReadingArrangement, width: Float, height: Float, inset: Dp, mode: LanguageMode): ReaderPanes {
    val full = Pane(0f, 0f, width, height)
    return when (arrangement) {
        ReadingArrangement.Page -> ReaderPanes(full, full, full)
        is ReadingArrangement.Single -> ReaderPanes(arrangement.pane, arrangement.pane, arrangement.pane)
        is ReadingArrangement.Spread -> {
            val left = Pane(0f, 0f, (arrangement.pages.left + inset * 2).value, height)
            val rightWidth = (arrangement.pages.right + inset * 2).value
            val right = Pane(width - rightWidth, 0f, rightWidth, height)
            when (mode) {
                LanguageMode.BILINGUAL -> ReaderPanes(full, right, right, spread = arrangement.pages)
                LanguageMode.HEBREW -> ReaderPanes(right, right, right, facing = left)
                LanguageMode.ENGLISH -> ReaderPanes(left, left, left, facing = right)
            }
        }
        is ReadingArrangement.Tabletop -> {
            val top = full.copy(height = arrangement.top.value)
            val lower = (arrangement.top + arrangement.gap).value
            val bottom = full.copy(top = lower, height = height - lower)
            ReaderPanes(top, top, bottom, facing = bottom)
        }
    }
}

private enum class ReaderPanel { LANGUAGE, CONTENTS, TYPOGRAPHY }

private sealed interface PrayerRow {
    val key: String
    data object Notice : PrayerRow { override val key = "notice" }
    data object Sources : PrayerRow { override val key = "sources" }
    data class Heading(val node: SiddurNode, val first: Boolean) : PrayerRow { override val key = headingKey(node.id) }
    data class Loading(val id: String) : PrayerRow { override val key = loadingKey(id) }
    data class Failed(val node: SiddurNode, val index: Int, val message: String) : PrayerRow { override val key = "f:${node.id}" }
    data class Empty(val id: String) : PrayerRow { override val key = "e:$id" }
    data class Paragraph(val id: String, val value: PrayerParagraph) : PrayerRow { override val key = paragraphKey(id, value.index) }
}

private fun prayerRows(blocks: List<PrayerBlock>, showNotice: Boolean): List<PrayerRow> = buildList {
    if (showNotice) add(PrayerRow.Notice)
    blocks.forEachIndexed { index, block ->
        add(PrayerRow.Heading(block.node, first = index == 0))
        when (val state = block.state) {
            PrayerBlock.State.Loading -> add(PrayerRow.Loading(block.id))
            is PrayerBlock.State.Failed -> add(PrayerRow.Failed(block.node, index, state.message))
            is PrayerBlock.State.Loaded -> if (state.text.paragraphs.isEmpty()) {
                add(PrayerRow.Empty(block.id))
            } else {
                state.text.paragraphs.forEach { add(PrayerRow.Paragraph(block.id, it)) }
            }
        }
    }
    add(PrayerRow.Sources)
}

@Composable
private fun PrayerList(
    modifier: Modifier,
    rows: List<PrayerRow>,
    blocks: List<PrayerBlock>,
    nusach: Nusach,
    settings: ReadingSettings,
    mode: LanguageMode,
    width: Dp,
    spread: SpreadPages?,
    listState: LazyListState,
    inset: Dp,
    bottom: Dp,
    selection: String?,
    onSelect: (String) -> Unit,
    onRetry: (Int, SiddurNode) -> Unit,
) {
    Box(modifier, contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = inset, end = inset, top = 8.dp, bottom = bottom),
        ) {
            items(rows, key = { it.key }) { row ->
                when (row) {
                    is PrayerRow.Heading -> PrayerHeading(row.node, settings, spread,
                        bilingual = mode == LanguageMode.BILINGUAL && nusach.hasEnglish,
                        modifier = Modifier.padding(top = if (row.first) 12.dp else 40.dp, bottom = 10.dp))
                    is PrayerRow.Paragraph -> Box(Modifier.padding(bottom = (settings.hebrewPointSize * 0.9f).dp)) {
                        ParagraphRow(row.value, nusach, settings, mode, width, spread,
                            selected = selection == row.key, onTap = { onSelect(row.key) })
                    }
                    else -> OnePageRow(spread) {
                        when (row) {
                            PrayerRow.Notice -> NoEnglishNotice()
                            PrayerRow.Sources -> Attribution(blocks, nusach)
                            is PrayerRow.Loading -> Placeholder(settings)
                            is PrayerRow.Failed -> Failure(row.message) { onRetry(row.index, row.node) }
                            is PrayerRow.Empty -> Text("No text available for this prayer.", style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OnePageRow(spread: SpreadPages?, content: @Composable () -> Unit) {
    val direction = LocalLayoutDirection.current
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            Box(if (spread == null) Modifier.fillMaxWidth() else Modifier.width(spread.right)) {
                CompositionLocalProvider(LocalLayoutDirection provides direction) { content() }
            }
        }
    }
}

/** A prayer heading in the style of a printed siddur: the Hebrew title centred between hairlines with the English title in spaced small capitals beneath. */
@Composable
private fun PrayerHeading(node: SiddurNode, settings: ReadingSettings, spread: SpreadPages?, bilingual: Boolean, modifier: Modifier = Modifier) {
    if (spread != null && bilingual) {
        // On an open foldable the title sits on each page rather than across the crease.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(modifier, horizontalArrangement = Arrangement.spacedBy(spread.gutter), verticalAlignment = Alignment.Top) {
                Box(Modifier.width(spread.left).padding(top = 10.dp)) { EnglishHeading(node, settings) }
                Box(Modifier.width(spread.right)) { HebrewHeading(node, settings) }
            }
        }
    } else {
        Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            HebrewHeading(node, settings)
            EnglishHeading(node, settings)
        }
    }
}

@Composable
private fun HebrewHeading(node: SiddurNode, settings: ReadingSettings) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Rule(Modifier.weight(1f))
        Text(node.heTitle, fontFamily = settings.hebrewFont.family, fontWeight = FontWeight.Bold, fontSize = (settings.hebrewPointSize * 1.15f).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Rule(Modifier.weight(1f))
    }
}

@Composable
private fun EnglishHeading(node: SiddurNode, settings: ReadingSettings) {
    if (node.title.isEmpty()) return
    Text(
        node.title.uppercase(), fontFamily = settings.englishFont.family, fontSize = maxOf(11f, settings.englishPointSize * 0.68f).sp, letterSpacing = 2.2.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun Rule(modifier: Modifier) {
    Box(modifier.height(1.dp).background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)))
}

@Composable
private fun Placeholder(settings: ReadingSettings) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        repeat(3) { i ->
            Box(Modifier.padding(start = (i * 24).dp).fillMaxWidth().height((settings.hebrewPointSize * 1.1f).dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.12f)))
        }
    }
}

@Composable
private fun Failure(message: String, onRetry: () -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        GlassChip(selected = false, onClick = onRetry) {
            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Try again")
        }
    }
}

@Composable
private fun NoEnglishNotice() {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(glassColor()).padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(Icons.Outlined.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("Sefaria has no English translation for Nusach Ari, so this siddur is shown in Hebrew.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Attribution(blocks: List<PrayerBlock>, nusach: Nusach) {
    val first = blocks.firstNotNullOfOrNull { (it.state as? PrayerBlock.State.Loaded)?.text }
    Column(Modifier.fillMaxWidth().padding(top = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
        Text("Text courtesy of Sefaria", style = MaterialTheme.typography.labelSmall, color = color)
        first?.englishVersionTitle?.takeIf { nusach.hasEnglish }?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = color, textAlign = TextAlign.Center) }
        first?.hebrewVersionTitle?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = color, textAlign = TextAlign.Center) }
    }
}

@Composable
private fun LoadingPill(blocks: List<PrayerBlock>, modifier: Modifier) {
    val loaded = blocks.count { it.state is PrayerBlock.State.Loaded }
    val loading = blocks.any { it.state is PrayerBlock.State.Loading }
    if (blocks.isNotEmpty() && loaded < blocks.size && loading) {
        Row(modifier.shadow(6.dp, CircleShape).clip(CircleShape).background(glassColor(1.6f)).border(glassBorder(), CircleShape).padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = Brand)
            Text("Loading ${loaded + 1} of ${blocks.size}", style = MaterialTheme.typography.labelMedium)
        }
    }
}

/** The page opposite the text on an open foldable, or the flat half on a table: the contents of this section, and the reading controls within thumb's reach. */
@Composable
private fun FacingPage(
    modifier: Modifier, node: SiddurNode, nusach: Nusach, blocks: List<PrayerBlock>,
    settings: ReadingSettings, mode: LanguageMode, inset: Dp, top: Dp, bottom: Dp, onJump: (String) -> Unit,
) {
    val container = LocalAppContainer.current
    val fold = LocalFoldInfo.current
    Column(
        modifier.verticalScroll(rememberScrollState()).padding(horizontal = inset)
            .padding(top = top + 12.dp, bottom = bottom + 12.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(node.title, style = MaterialTheme.typography.titleLarge)
            Text(node.heTitle, fontFamily = settings.hebrewFont.family, fontSize = 20.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (nusach.hasEnglish) LanguageModePicker(mode = mode, onSelect = { container.settings.setLanguageMode(it, fold.isOpen) })
        SurfaceCard(Modifier.fillMaxWidth(), padding = 14.dp, cornerRadius = 20.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassChip(selected = false, onClick = { container.settings.decreaseFont() }) { Text("A", fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
                Slider(value = settings.fontScale.toFloat(), onValueChange = { container.settings.setFontScale(it.toDouble()) }, valueRange = ReadingSettings.fontScaleRange.start.toFloat()..ReadingSettings.fontScaleRange.endInclusive.toFloat(), modifier = Modifier.weight(1f))
                GlassChip(selected = false, onClick = { container.settings.increaseFont() }) { Text("A", fontSize = 24.sp, fontWeight = FontWeight.SemiBold) }
            }
        }
        if (blocks.size > 1) {
            SectionHeading("Contents", hebrew = "תוכן")
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                blocks.forEach { block ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(glassColor()).border(glassBorder(), RoundedCornerShape(14.dp)).clickable { onJump(block.id) }.padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(block.node.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                        Text(block.node.heTitle, fontFamily = settings.hebrewFont.family, fontSize = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** Floating glass bar: language, jump to, bookmark, text size. */
@Composable
private fun ReaderToolbar(
    modifier: Modifier, nusach: Nusach, mode: LanguageMode, hasContents: Boolean, isBookmarked: Boolean,
    onOpen: (ReaderPanel) -> Unit, onBookmark: () -> Unit,
) {
    BoxWithConstraints(modifier.padding(bottom = 16.dp, start = 6.dp, end = 6.dp)) {
        val compact = maxWidth < 250.dp
        val shape = if (compact) RoundedCornerShape(24.dp) else CircleShape
        FlowRow(
            Modifier.shadow(14.dp, shape, spotColor = Color.Black.copy(alpha = 0.18f)).clip(shape)
                .background(glassColor(1.7f)).border(glassBorder(), shape).padding(horizontal = 2.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.Center,
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            if (compact) {
                IconButton(enabled = nusach.hasEnglish, onClick = { onOpen(ReaderPanel.LANGUAGE) }) {
                    Icon(Icons.Filled.Language, contentDescription = "Language", tint = Brand)
                }
            } else {
                Row(
                    Modifier.clip(CircleShape).clickable(enabled = nusach.hasEnglish) { onOpen(ReaderPanel.LANGUAGE) }
                        .padding(horizontal = 10.dp, vertical = 12.dp).alpha(if (nusach.hasEnglish) 1f else 0.5f),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.Filled.Language, contentDescription = "Language", tint = Brand)
                    Text(mode.label, style = MaterialTheme.typography.labelLarge)
                }
            }
            if (hasContents) ToolbarIcon(Icons.AutoMirrored.Outlined.FormatListBulleted, "Jump to") { onOpen(ReaderPanel.CONTENTS) }
            ToolbarIcon(if (isBookmarked) Icons.Filled.Bookmark else Icons.Outlined.Bookmark, "Bookmark", onBookmark)
            ToolbarIcon(Icons.Filled.FormatSize, "Text size and fonts") { onOpen(ReaderPanel.TYPOGRAPHY) }
        }
    }
}

@Composable
private fun ReaderOverlay(panel: ReaderPanel, onClose: () -> Unit, content: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Surface(Modifier.fillMaxWidth().heightIn(max = maxHeight), shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
            color = MaterialTheme.colorScheme.surface, shadowElevation = 12.dp) {
            if (panel == ReaderPanel.TYPOGRAPHY) {
                content()
            } else {
                Column {
                    TextButton(onClick = onClose, modifier = Modifier.align(Alignment.End)) { Text("Done") }
                    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) { content() }
                }
            }
        }
    }
}

@Composable
private fun LanguageOptions(
    nusach: Nusach, settings: ReadingSettings, mode: LanguageMode, spread: Boolean,
    onSelect: (LanguageMode) -> Unit, onLayout: (BilingualLayout) -> Unit,
) {
    if (!nusach.hasEnglish) return
    LanguageMode.entries.forEach { candidate ->
        DropdownMenuItem(text = { Text(candidate.accessibilityLabel) }, onClick = { onSelect(candidate) },
            trailingIcon = { if (candidate == mode) Icon(Icons.Filled.Check, contentDescription = null) })
    }
    if (mode == LanguageMode.BILINGUAL && !spread) {
        HorizontalDivider()
        BilingualLayout.entries.forEach { candidate ->
            DropdownMenuItem(text = { Text(candidate.label) }, onClick = { onLayout(candidate) },
                trailingIcon = { if (settings.bilingualLayout == candidate) Icon(Icons.Filled.Check, contentDescription = null) })
        }
    }
}

@Composable
private fun ToolbarIcon(icon: ImageVector, description: String, onClick: () -> Unit) {
    IconButton(onClick = onClick) { Icon(icon, contentDescription = description, tint = Brand) }
}

/** Keeps the screen on while a prayer is open. */
@Composable
private fun KeepScreenAwake(enabled: Boolean) {
    val context = LocalContext.current
    DisposableEffect(enabled) {
        val window = (context as? ComponentActivity)?.window
        if (enabled) window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
}
