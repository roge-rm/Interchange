package com.rm.interchange.ui

import androidx.compose.ui.draw.clipToBounds
import com.rm.interchange.sim.WorldView
import com.rm.interchange.sim.townActionCost
import com.rm.interchange.sim.townActionOpen
import com.rm.interchange.sim.salePrice
import com.rm.interchange.sim.forSale
import com.rm.interchange.sim.canTakeOver
import com.rm.interchange.sim.takeoverPrice
import com.rm.interchange.sim.companyNameFree
import com.rm.interchange.sim.Goal
import com.rm.interchange.sim.goalProgress
import com.rm.interchange.sim.human
import com.rm.interchange.sim.townNeeds
import com.rm.interchange.sim.townSupplied
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.text.TextStyle
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.unit.sp
import com.rm.interchange.map.NightMode
import com.rm.interchange.map.mapPicture
import com.rm.interchange.map.mapPictureFlat
import com.rm.interchange.platform.MapLimits
import com.rm.interchange.platform.deviceMemory
import com.rm.interchange.platform.Lifecycle
import androidx.compose.ui.input.pointer.pointerInput
import com.rm.interchange.res.*
import com.rm.interchange.sim.BadPack
import com.rm.interchange.sim.NewGame
import com.rm.interchange.sim.Pack
import com.rm.interchange.sim.Packs
import com.rm.interchange.sim.Region
import com.rm.interchange.sim.Roster
import com.rm.interchange.sim.StopKind
import com.rm.interchange.sim.mayRenameTown
import com.rm.interchange.sim.rankOf
import com.rm.interchange.sim.World
import com.rm.interchange.sim.price
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource
import kotlin.random.Random

/** A full screen page on the plain background, a map faint behind it, its content in a column that scrolls and keeps clear of the cutout. */
@Composable
private fun Page(backdrop: ImageBitmap? = null, content: @Composable () -> Unit) {
    val c = LocalColors.current
    Box(Modifier.fillMaxSize().background(c.page)) {
        if (backdrop != null) {
            // Soft, so the map's tiles don't show as steps once it's scaled up to fill the screen.
            Image(backdrop, null, Modifier.fillMaxSize().blur(6.dp), contentScale = ContentScale.Crop, filterQuality = FilterQuality.Low, alpha = 0.3f)
        }
        Column(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).verticalScroll(rememberScrollState()).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Column(Modifier.widthIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
        }
    }
}

/** A map made only to be looked at behind the title, the same every time. */
@Composable
private fun rememberBackdrop(): ImageBitmap? = produceState<ImageBitmap?>(null) {
    value = withContext(Dispatchers.Default) { mapPicture(World(NewGame(width = 256, height = 256, seed = 1867, hills = 2, trees = 3))) }
}.value

/** The first screen: carry on, start a new game, load one, play a scenario, join one on the network, add packs or change settings. */
@Composable
fun TitleScreen(continueLine: String?, onContinue: () -> Unit, onNew: () -> Unit, onLoad: () -> Unit, onScenarios: () -> Unit, onMultiplayer: () -> Unit, onPacks: () -> Unit, onSettings: () -> Unit, onQuit: (() -> Unit)?) {
    val c = LocalColors.current
    Page(rememberBackdrop()) {
        Row(Modifier.padding(bottom = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Image(painterResource(Res.drawable.app_icon), null, Modifier.size(64.dp).clip(RoundedCornerShape(14.dp)))
            // Shrinks to the width left, so a large system font doesn't break the name mid-word.
            BasicText(
                stringResource(Res.string.app_name), maxLines = 1, modifier = Modifier.weight(1f, fill = false),
                style = TextStyle(color = c.text, fontWeight = FontWeight.Bold),
                autoSize = TextAutoSize.StepBased(minFontSize = 16.sp, maxFontSize = 44.sp),
            )
        }
        if (continueLine != null) {
            BigButton(stringResource(Res.string.continue_game), primary = true, glyph = Glyph.Play, onClick = onContinue)
            Text(continueLine, color = c.textDim, style = KitType.ListLine, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
        }
        BigButton(stringResource(Res.string.new_game), primary = continueLine == null, glyph = Glyph.Plus, onClick = onNew)
        BigButton(stringResource(Res.string.load), glyph = Glyph.Folder, onClick = onLoad)
        BigButton(stringResource(Res.string.scenarios), glyph = Glyph.Flag, onClick = onScenarios)
        BigButton(stringResource(Res.string.multiplayer), glyph = Glyph.People, onClick = onMultiplayer)
        BigButton(stringResource(Res.string.packs), glyph = Glyph.Package, onClick = onPacks)
        BigButton(stringResource(Res.string.settings), glyph = Glyph.Gear, onClick = onSettings)
        onQuit?.let { BigButton(stringResource(Res.string.quit), glyph = Glyph.Exit, onClick = it) }
    }
}

/** What a saved game's line says: its money, size and region. */
@Composable
fun saveLine(s: SavedGames.Entry): String {
    val regions = stringArrayResource(Res.array.regions)
    return stringResource(Res.string.load_line, money(s.money), s.width, s.height, regions.getOrElse(s.region) { "" })
}

/** Start years to choose from: the first year there's anything, then each decade. */
private val YEARS = listOf(NewGame.FIRST_YEAR) + (1840..NewGame.LAST_YEAR step 10).toList()
private val SEAS = listOf(10, 20, 28, 40, 55)

/** The most tiles a preview is made for: past that, making it would take too long and too much memory. */
private const val PREVIEW_MOST = 2048 * 2048

/**
 * Choosing a new map: its region, size, start year, how much sea, hills and
 * trees, its seed, and which of [packs] are on, with a picture of it. For the
 * scenario [editor], the map to start editing.
 */
@Composable
fun NewGameScreen(packs: List<Pack>, onStart: (NewGame, List<Pack>) -> Unit, onBack: () -> Unit, editor: Boolean = false) {
    val c = LocalColors.current
    var width by remember { mutableIntStateOf(256) }
    var height by remember { mutableIntStateOf(256) }
    var region by remember { mutableStateOf(Region.MIXED) }
    var year by remember { mutableIntStateOf(1850) }
    var seed by remember { mutableLongStateOf(Random.nextLong(1, 1_000_000)) }
    var sea by remember { mutableIntStateOf(28) }
    var hills by remember { mutableIntStateOf(1) }
    var trees by remember { mutableIntStateOf(2) }
    var towns by remember { mutableIntStateOf(2) }
    var industries by remember { mutableIntStateOf(2) }
    var rules by remember { mutableStateOf(if (editor) EDITOR_RULES else Preset.STANDARD.rules) }
    var advanced by remember { mutableStateOf(false) }
    var off by remember { mutableStateOf(emptySet<String>()) }
    val settings = rules.on(NewGame(width, height, seed, year, region, sea, hills, trees, towns, industries))
    // The map's the same whatever the rules, so changing them doesn't make it again.
    val land = NewGame(width, height, seed, year, region, sea, hills, trees, towns, industries)
    val chosen = packs.filter { it.id !in off }
    val clash = remember(chosen) {
        try {
            Roster.build(listOf(Packs.BASE) + chosen)
            null
        } catch (e: BadPack) {
            e.problems.first()
        }
    }
    // Only the map sizes this device has the memory for.
    val memory = deviceMemory()
    var preview by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(land) {
        // A moment's wait, so sliding through sizes doesn't make a map for every stop.
        delay(150)
        preview = if (width.toLong() * height > PREVIEW_MOST) null else withContext(Dispatchers.Default) { mapPictureFlat(World(land)) }
    }
    val newSeed = stringResource(Res.string.new_seed)
    val title: @Composable () -> Unit = { Text(stringResource(if (editor) Res.string.new_scenario else Res.string.new_game), color = c.text, fontSize = 24.sp, fontWeight = FontWeight.SemiBold) }
    // The picture: a tap on it makes another map.
    val map: @Composable (Modifier) -> Unit = { modifier ->
        Box(
            modifier.clip(RoundedCornerShape(10.dp)).background(c.button)
                .clickable(onClickLabel = newSeed, role = Role.Button) { seed = Random.nextLong(1, 1_000_000) },
            contentAlignment = Alignment.Center,
        ) {
            val p = preview
            if (p != null) Image(p, null, Modifier.fillMaxSize().padding(6.dp), contentScale = ContentScale.Fit, filterQuality = FilterQuality.None)
            else if (width.toLong() * height > PREVIEW_MOST) Text(stringResource(Res.string.no_preview), color = c.textDim, style = KitType.ListLine)
        }
    }
    val identity: @Composable () -> Unit = {
        OutlinedTextField(
            seed.toString(), { v -> v.filter { it.isDigit() }.take(12).toLongOrNull()?.let { seed = it } },
            label = { Text(stringResource(Res.string.seed)) }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            trailingIcon = {
                GlyphIcon(
                    Glyph.Renew, c.text,
                    Modifier.size(44.dp).clip(RoundedCornerShape(8.dp))
                        .clickable(onClickLabel = newSeed, role = Role.Button) { seed = Random.nextLong(1, 1_000_000) }
                        .tooltip(newSeed).padding(11.dp).semantics { contentDescription = newSeed },
                )
            },
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = c.text, unfocusedTextColor = c.text, focusedBorderColor = c.lit, unfocusedBorderColor = c.chromeEdge,
                focusedLabelColor = c.text, unfocusedLabelColor = c.textDim, cursorColor = c.text,
            ),
            modifier = Modifier.fillMaxWidth().typing(),
        )
    }
    val regionNames = stringArrayResource(Res.array.regions)
    val hillNames = stringArrayResource(Res.array.hill_levels)
    val treeNames = stringArrayResource(Res.array.tree_levels)
    val townNames = stringArrayResource(Res.array.town_levels)
    val lang = languageCode()
    // The region, size and lie of the land, then the rest.
    val shape: @Composable (Boolean) -> Unit = { wide ->
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(Res.string.region), color = c.text, style = KitType.Label)
            FillChips(Region.entries, region, { r -> regionNames.getOrElse(r.ordinal) { r.name } }) { region = it }
        }
        SideBySide(wide, {
            StepSlider(stringResource(Res.string.width), MapLimits.sides(NewGame.SIZES.toList(), height, memory), width, { "$it" }) { width = it }
        }, {
            StepSlider(stringResource(Res.string.height), MapLimits.sides(NewGame.SIZES.toList(), width, memory), height, { "$it" }) { height = it }
        })
        SideBySide(wide, {
            StepSlider(stringResource(Res.string.hills), (0..3).toList(), hills, { hillNames.getOrElse(it) { "$it" } }) { hills = it }
        }, {
            StepSlider(stringResource(Res.string.trees), (0..3).toList(), trees, { treeNames.getOrElse(it) { "$it" } }) { trees = it }
        })
    }
    val play: @Composable (Boolean) -> Unit = { wide ->
        SideBySide(wide, {
            StepSlider(stringResource(Res.string.start_year), YEARS, year, { "$it" }) { year = it }
        }, {
            StepSlider(stringResource(Res.string.sea), SEAS, sea, { stringResource(Res.string.sea_percent, it) }) { sea = it }
        })
        SideBySide(wide, {
            StepSlider(stringResource(Res.string.towns), (0..3).toList(), towns, { townNames.getOrElse(it) { "$it" } }) { towns = it }
        }, {
            StepSlider(stringResource(Res.string.industries), (0..3).toList(), industries, { townNames.getOrElse(it) { "$it" } }) { industries = it }
        })
        val levels = stringArrayResource(Res.array.rival_levels)
        SideBySide(wide, {
            StepSlider(stringResource(Res.string.rivals), (0..NewGame.MOST_RIVALS).toList(), rules.rivals, { "$it" }) { rules = rules.copy(rivals = it) }
        }, {
            if (rules.rivals > 0) StepSlider(stringResource(Res.string.rival_level), (0..2).toList(), rules.rivalLevel, { levels.getOrElse(it) { "" } }) { rules = rules.copy(rivalLevel = it) }
        })
        val goalNames = stringArrayResource(Res.array.goal_sets)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(Res.string.goals), color = c.text, style = KitType.Label)
            FillChips(com.rm.interchange.sim.GoalSet.entries, rules.goals, { g -> goalNames.getOrElse(g.ordinal) { g.name } }) { rules = rules.copy(goals = it) }
        }
    }
    val presetNames = stringArrayResource(Res.array.presets)
    val presets: @Composable () -> Unit = {
        if (!editor) {
            // Custom is only there while it's what's chosen.
            val now = Preset.of(rules)
            FillChips(if (now == null) Preset.entries + null else Preset.entries, now, { p -> presetNames.getOrElse(p?.ordinal ?: Preset.entries.size) { "" } }) { if (it != null) rules = it.rules }
        }
    }
    val more: @Composable (Boolean, Boolean) -> Unit = { wide, panel ->
        FoldRow(stringResource(Res.string.advanced), advanced) { advanced = !advanced }
        if (advanced) {
            val growthNames = stringArrayResource(Res.array.town_growth_levels)
            val breakdownNames = stringArrayResource(Res.array.breakdown_levels)
            SideBySide(wide, {
                StepSlider(stringResource(Res.string.day_length), NewGame.DAY_LENGTHS.toList(), rules.dayLength, { stringResource(Res.string.day_length_value, it) }) { rules = rules.copy(dayLength = it) }
            }, {
                SideBySide(wide, {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(Res.string.town_growth), color = c.text, style = KitType.Label)
                        FillChips(com.rm.interchange.sim.TownGrowth.entries, rules.townGrowth, { g -> growthNames.getOrElse(g.ordinal) { g.name } }) { rules = rules.copy(townGrowth = it) }
                    }
                }, {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(Res.string.breakdowns_setting), color = c.text, style = KitType.Label)
                        FillChips((0..2).toList(), rules.breakdowns, { breakdownNames.getOrElse(it) { "$it" } }) { rules = rules.copy(breakdowns = it) }
                    }
                }, verticalAlignment = Alignment.Top)
            })
            val toggles = listOf<@Composable (Modifier) -> Unit>(
                { m -> TogglePill(stringResource(Res.string.rule_inflation), rules.inflation, m) { rules = rules.copy(inflation = it) } },
                { m -> TogglePill(stringResource(Res.string.rule_era_costs), rules.eraCosts, m) { rules = rules.copy(eraCosts = it) } },
                { m -> TogglePill(stringResource(Res.string.rule_weather), rules.weather, m) { rules = rules.copy(weather = it) } },
                { m -> TogglePill(stringResource(Res.string.rule_collisions), rules.collisions, m) { rules = rules.copy(collisions = it) } },
                { m -> TogglePill(stringResource(Res.string.rule_sharing), rules.sharing, m) { rules = rules.copy(sharing = it) } },
                { m -> TogglePill(stringResource(Res.string.rule_stockpiles), rules.stockpiles, m) { rules = rules.copy(stockpiles = it) } },
                // Contracts need stockpiles, so turning them on turns both on.
                { m -> TogglePill(stringResource(Res.string.rule_contracts), rules.contracts && rules.stockpiles, m) { rules = rules.copy(contracts = it, stockpiles = it || rules.stockpiles) } },
                { m -> TogglePill(stringResource(Res.string.rule_handling), rules.handling, m) { rules = rules.copy(handling = it) } },
                { m -> TogglePill(stringResource(Res.string.rule_energy), rules.energy, m) { rules = rules.copy(energy = it) } },
                { m -> TogglePill(stringResource(Res.string.rule_future), rules.future, m) { rules = rules.copy(future = it) } },
            )
            for (row in toggles.chunked(if (panel) 5 else 2)) {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (t in row) t(Modifier.weight(1f).fillMaxHeight())
                }
            }
        }
        if (packs.isNotEmpty()) {
            Text(stringResource(Res.string.packs), color = c.text, style = KitType.Label)
            for (row in packs.chunked(2)) {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (p in row) TogglePill(p.name(lang), p.id !in off, Modifier.weight(1f).fillMaxHeight()) { on -> off = if (on) off - p.id else off + p.id }
                    if (row.size == 1) Box(Modifier.weight(1f))
                }
            }
            if (clash != null) Text(stringResource(Res.string.packs_clash, clash), color = c.bad, style = KitType.ListLine)
        }
    }
    val footer: @Composable (Dp?) -> Unit = { previewWidth ->
        val gap = if (previewWidth == null) 8.dp else WIDE_PANEL_GAP
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
            Box(if (previewWidth == null) Modifier.weight(1f) else Modifier.width(previewWidth)) { BigButton(stringResource(Res.string.back), glyph = Glyph.Back, onClick = onBack) }
            Box(Modifier.weight(2f)) {
                BigButton(stringResource(if (editor) Res.string.start_editing else Res.string.start_game), primary = true, enabled = clash == null, glyph = Glyph.Play) { onStart(settings, chosen) }
            }
        }
    }
    NewGameLayout(map, title, identity, presets, shape, play, more, footer)
}

/** A heading that opens and folds away what's under it. */
@Composable
private fun FoldRow(title: String, open: Boolean, onClick: () -> Unit) {
    val c = LocalColors.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(c.button)
            .clickable(onClickLabel = stringResource(if (open) Res.string.fold else Res.string.unfold), role = Role.Button, onClick = onClick)
            .heightIn(min = tapHeight).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, color = c.text, style = KitType.Label, modifier = Modifier.weight(1f))
        GlyphIcon(if (open) Glyph.Up else Glyph.Down, c.text, Modifier.size(14.dp))
    }
}

/** How wide the choices have to be for two to a row, and the widest they get above the map. */
private val PAIRS_FROM = 440.dp
private val CHOICES_MOST = 560.dp

/** On a screen about square: the band across the top at least this tall, and the whole no wider than this. */
private val BAND_LEAST = 150.dp
private val BAND_MOST = 760.dp

/** The widest the map and the choices together get on a wide screen. */
private val SPREAD_MOST = 1400.dp
private val WIDE_PANEL_GAP = 24.dp

/** The least gap between rows of choices when they're spread over the height. */
private val SPREAD_GAP = 8.dp

/**
 * Rows spread evenly over the height, at least [gap] apart. Used in a scrolling column at least as tall as its
 * view, so they fill it when there's room and scroll at [gap] apart when there isn't.
 */
private class SpreadEvenly(private val gap: Dp) : Arrangement.Vertical {
    override val spacing = gap
    override fun Density.arrange(totalSize: Int, sizes: IntArray, outPositions: IntArray) {
        val least = gap.roundToPx()
        val spare = totalSize - sizes.sum()
        val between = if (sizes.size > 1) maxOf(least, spare / (sizes.size - 1)) else 0
        var y = 0
        for (i in sizes.indices) {
            outPositions[i] = y
            y += sizes[i] + between
        }
    }
}

/** About how tall the title and seed are with their gaps, so the picture beside the choices can be square. */
private val TITLE_AND_SEED = 132.dp

/**
 * The new game screen, laid out for its shape. Very wide screens put the preview beside a settings panel.
 * Wider than it's tall: the
 * title, a square picture and the seed on the left, and the choices beside
 * it, spread over the height. About square:
 * a band across the top with the picture and, beside it, the title and
 * seed, the rest the full width below. Taller than it's wide: the picture
 * above the choices. [presets] come first, [land] is what shapes the map, [play] what's
 * changed most and [more] the rest, folded away.
 * The choices scroll if they must, and [footer] stays in view below.
 */
@Composable
private fun NewGameLayout(
    map: @Composable (Modifier) -> Unit,
    title: @Composable () -> Unit,
    identity: @Composable () -> Unit,
    presets: @Composable () -> Unit,
    land: @Composable (Boolean) -> Unit,
    play: @Composable (Boolean) -> Unit,
    more: @Composable (Boolean, Boolean) -> Unit,
    footer: @Composable (Dp?) -> Unit,
) {
    val c = LocalColors.current
    @Composable
    fun ColumnScope.choices(withIdentity: Boolean, spread: Boolean = false) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val wide = maxWidth >= PAIRS_FROM
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = if (spread) maxHeight else 0.dp),
                verticalArrangement = if (spread) SpreadEvenly(SPREAD_GAP) else Arrangement.spacedBy(12.dp),
            ) {
                presets()
                if (withIdentity) identity()
                land(wide)
                play(wide)
                more(wide, false)
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(c.page).windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp)) {
        val w = maxWidth
        val h = maxHeight
        val ratio = w / h
        when {
            w >= 1160.dp && ratio > 1.2f -> Column(
                Modifier.widthIn(max = SPREAD_MOST).fillMaxWidth().align(Alignment.Center),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                val previewWidth = minOf(w, SPREAD_MOST) * 0.31f
                title()
                Row(
                    Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(WIDE_PANEL_GAP),
                ) {
                    Column(Modifier.width(previewWidth), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        map(Modifier.fillMaxWidth().aspectRatio(1f))
                        identity()
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        presets()
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) { land(true) }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) { play(true) }
                        }
                        more(true, true)
                    }
                }
                footer(previewWidth)
            }
            ratio > 1.2f -> Row(
                Modifier.fillMaxHeight().widthIn(max = SPREAD_MOST).fillMaxWidth().align(Alignment.Center),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                val across = minOf(w, SPREAD_MOST) - 16.dp
                // The picture's side is as wide as the picture is tall, so it's about square, leaving the
                // choices room for two to a row.
                val left = (h - TITLE_AND_SEED).coerceIn(160.dp, maxOf(160.dp, across - PAIRS_FROM))
                Column(Modifier.width(left).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    title()
                    map(Modifier.fillMaxWidth().weight(1f))
                    identity()
                }
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    choices(withIdentity = false, spread = true)
                    footer(null)
                }
            }
            ratio >= 0.85f -> Column(
                Modifier.fillMaxHeight().widthIn(max = BAND_MOST).fillMaxWidth().align(Alignment.TopCenter),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val band = (h * 0.32f).coerceIn(BAND_LEAST, maxOf(BAND_LEAST, w * 0.4f))
                Row(Modifier.fillMaxWidth().height(band), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    map(Modifier.fillMaxHeight().aspectRatio(1f))
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) {
                        title()
                        identity()
                    }
                }
                choices(withIdentity = false)
                footer(null)
            }
            else -> Column(
                Modifier.fillMaxHeight().widthIn(max = CHOICES_MOST).fillMaxWidth().align(Alignment.TopCenter),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                title()
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { map(Modifier.size(minOf(w, CHOICES_MOST, h * 0.32f))) }
                choices(withIdentity = true)
                footer(null)
            }
        }
    }
}

/** The saved games, newest first: tap one to load it. Deleting asks once more. */
@Composable
fun LoadWindow(saves: List<SavedGames.Entry>, error: String?, onLoad: (SavedGames.Entry) -> Unit, onDelete: (SavedGames.Entry) -> Unit, onRename: (SavedGames.Entry, String) -> Unit, onClose: () -> Unit) {
    val c = LocalColors.current
    var deleting by remember { mutableStateOf<String?>(null) }
    var renaming by remember { mutableStateOf<SavedGames.Entry?>(null) }
    Window(stringResource(Res.string.load), onClose, Glyph.Folder) {
        if (error != null) Text(error, color = c.bad, style = KitType.Body)
        if (saves.isEmpty()) Text(stringResource(Res.string.no_saves), color = c.textDim, style = KitType.Body)
        for (s in saves) {
            val day = date(s.day, s.startYear)
            val name = if (s.auto) stringResource(Res.string.autosave_of, day) else s.title ?: day
            // A save with a title of its own gives its date on the line under it.
            val line = listOfNotNull(day.takeIf { !s.auto && s.title != null }, s.company, saveLine(s)).joinToString(" · ")
            ListRow(if (s.auto) Glyph.Renew else Glyph.Save, name, line, { onLoad(s) }) {
                if (deleting == s.name) ActionButton(stringResource(Res.string.delete), strong = true) { deleting = null; onDelete(s) }
                else {
                    if (!s.auto) SquareButton(Glyph.Rename, stringResource(Res.string.rename), 34.dp) { renaming = s }
                    SquareButton(Glyph.Remove, stringResource(Res.string.delete), 34.dp) { deleting = s.name }
                }
            }
        }
    }
    renaming?.let { s ->
        NameWindow(
            stringResource(Res.string.rename), s.title ?: date(s.day, s.startYear), stringResource(Res.string.rename),
            warning = { if (SavedGames.titled(saves, it, except = s.name) != null) stringResource(Res.string.save_name_taken) else null },
            allowed = { SavedGames.titled(saves, it, except = s.name) == null },
            onDone = { onRename(s, it); renaming = null },
        ) { renaming = null }
    }
}

/**
 * Asks what to call the game being saved, starting from [suggested]. Over a save of the same title it asks once more,
 * and [onSave] then gets that save's name to write over.
 */
@Composable
fun SaveNameWindow(suggested: String, saves: List<SavedGames.Entry>, failed: Boolean, onSave: (String, String?) -> Unit, onClose: () -> Unit) {
    // The title already asked about.
    var asked by remember { mutableStateOf<String?>(null) }
    var sent by remember { mutableStateOf(false) }
    if (failed) sent = false
    NameWindow(
        stringResource(Res.string.save), suggested,
        stringResource(if (asked != null) Res.string.replace else Res.string.save),
        warning = { typed ->
            if (asked != null && asked != typed) asked = null
            if (failed) stringResource(Res.string.save_failed) else if (asked != null) stringResource(Res.string.save_name_taken) else null
        },
        allowed = { !sent },
        onDone = { typed ->
            val over = SavedGames.titled(saves, typed)
            if (over != null && asked != typed) asked = typed
            else { sent = true; onSave(typed, over?.name) }
        },
        onClose = onClose,
    )
}

/** A window with one name to type. [warning] is what's wrong with what's typed, if anything, and [allowed] whether it can be used. */
@Composable
private fun NameWindow(
    title: String, start: String, action: String, warning: @Composable (String) -> String?, allowed: (String) -> Boolean,
    onDone: (String) -> Unit, onClose: () -> Unit,
) {
    val c = LocalColors.current
    var typed by remember { mutableStateOf(start) }
    fun done() {
        val name = SavedGames.clean(typed)
        if (name.isNotEmpty() && allowed(name)) onDone(name)
    }
    val clean = SavedGames.clean(typed)
    Window(title, onClose, Glyph.Save) {
        Field(typed, stringResource(Res.string.save_name), { typed = it.take(SavedGames.TITLE_MOST) }, onDone = ::done)
        warning(clean)?.let { Text(it, color = c.bad, style = KitType.Body) }
        WindowActions {
            WindowAction(stringResource(Res.string.cancel), onClick = onClose)
            WindowAction(action, enabled = clean.isNotEmpty() && allowed(clean), strong = true, onClick = ::done)
        }
    }
}

/** The game couldn't be saved on the way out. */
@Composable
internal fun SaveFailedWindow(onStay: () -> Unit, onLeave: () -> Unit) {
    val c = LocalColors.current
    Window(stringResource(Res.string.save_failed), onStay, Glyph.Alert) {
        Text(stringResource(Res.string.save_failed_leaving), color = c.text, style = KitType.Body)
        WindowActions {
            WindowAction(stringResource(Res.string.leave_without_saving), onClick = onLeave)
            WindowAction(stringResource(Res.string.stay), strong = true, onClick = onStay)
        }
    }
}

/** Takes the taps while the game is saved on the way out, and says so if it's [slow]. */
@Composable
internal fun SavingCover(slow: Boolean) {
    Box(
        Modifier.fillMaxSize().pointerInput(Unit) {
            awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } }
        },
        contentAlignment = Alignment.Center,
    ) {
        if (slow) ChromeBox {
            Text(stringResource(Res.string.saving), color = LocalColors.current.text, style = KitType.Body, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
        }
    }
}

private enum class SettingsSection(val label: StringResource) {
    General(Res.string.settings_general),
    Map(Res.string.overview_map),
    Sound(Res.string.sound),
    Controls(Res.string.settings_controls),
}

@Composable
fun SettingsWindow(settings: Settings, onClose: () -> Unit) {
    var section by remember { mutableStateOf(SettingsSection.General) }
    Window(stringResource(Res.string.settings), onClose, Glyph.Gear, maxWidth = 820.dp, scrollable = false) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val height = Modifier.height(minOf(maxHeight, 400.dp))
            if (maxWidth >= 620.dp) {
                Row(height, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    WindowPane(Modifier.width(140.dp)) {
                        for (item in SettingsSection.entries) {
                            BigButton(stringResource(item.label), lit = section == item,
                                modifier = Modifier.semantics { selected = section == item },
                            ) { section = item }
                        }
                    }
                    key(section) {
                        WindowPane(Modifier.weight(1f)) { SettingsPage(section, settings) }
                    }
                }
            } else {
                Column(height, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    FillChips(SettingsSection.entries, section, { stringResource(it.label) }) { section = it }
                    key(section) {
                        WindowPane(Modifier.fillMaxWidth()) { SettingsPage(section, settings) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsPage(section: SettingsSection, settings: Settings) {
    when (section) {
        SettingsSection.General -> {
            Head(stringResource(Res.string.language))
            // Each language named in itself, so it can be found from any other.
            val languages = listOf("" to stringResource(Res.string.language_phone), "en" to "English", "fr" to "Français")
            FillChips(languages.map { it.first }, settings.language, { code -> languages.first { it.first == code }.second }) { settings.language = it; settings.save() }
            Head(stringResource(Res.string.colours))
            val sets = listOf(false, true)
            FillChips(sets, settings.safeColours, { stringResource(if (it) Res.string.colours_safe else Res.string.colours_standard) }) { settings.safeColours = it; settings.save() }
            if (desktopUi()) {
                // Only the sizes this window has room for.
                val window = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize
                val largest = with(LocalMapDensity.current ?: androidx.compose.ui.platform.LocalDensity.current) { largestInterface(window.width.toDp(), window.height.toDp()) }
                val sizes = INTERFACE_SIZES.filter { it <= largest }
                Head(stringResource(Res.string.interface_size))
                FillChips(sizes, sizes.lastOrNull { it <= settings.interfaceSize } ?: 100, { stringResource(Res.string.percent, it) }) { settings.interfaceSize = it; settings.save() }
            }
            Head(stringResource(Res.string.autosave_every))
            val levels = stringArrayResource(Res.array.autosave_levels)
            FillChips(Settings.AUTOSAVE_DAYS.indices.toList(), settings.autosave, { levels.getOrElse(it) { "$it" } }) { settings.autosave = it; settings.save() }
            if (desktopUi()) {
                Head(stringResource(Res.string.run_until_head))
                Grid(StopKind.entries, 3) { k ->
                    TogglePill(stopTitle(k), settings.stops and k.bit != 0, Modifier.fillMaxWidth().fillMaxHeight()) { settings.stops = settings.stops xor k.bit; settings.save() }
                }
            } else TogglePill(stringResource(Res.string.stop_decade), settings.stops and StopKind.Decade.bit != 0, Modifier.fillMaxWidth()) { settings.stops = settings.stops xor StopKind.Decade.bit; settings.save() }
            Lifecycle.window?.let { w ->
                TogglePill(stringResource(Res.string.full_screen), w.fullScreen, Modifier.fillMaxWidth()) { w.fullScreen = it }
            }
        }
        SettingsSection.Map -> {
            Head(stringResource(Res.string.overlays))
            OverlayToggles(settings)
            Head(stringResource(Res.string.night))
            FillChips(NightMode.entries, settings.night, {
                stringResource(when (it) {
                    NightMode.Off -> Res.string.night_off
                    NightMode.Cycle -> Res.string.night_cycle
                    NightMode.Always -> Res.string.night_always
                })
            }) { settings.pickNight(it) }
            TogglePill(stringResource(Res.string.first_route_setting), settings.checklist, Modifier.fillMaxWidth()) { settings.checklist = it; settings.save() }
        }
        SettingsSection.Sound -> {
            DesktopAudioSettings(settings)
            VolumeSlider(stringResource(Res.string.sound_everything), settings.sound, set = { settings.sound = it }, settled = { settings.save() })
            VolumeSlider(stringResource(Res.string.sound_world), settings.world, set = { settings.world = it }, settled = { settings.save() })
            VolumeSlider(stringResource(Res.string.sound_tools), settings.tools, set = { settings.tools = it }, settled = { settings.save() })
            VolumeSlider(stringResource(Res.string.sound_music), settings.music, set = { settings.music = it }, settled = { settings.save() })
        }
        SettingsSection.Controls -> {
            val desktop = desktopUi()
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                SideBySide(maxWidth >= 560.dp, verticalAlignment = Alignment.Top, first = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Head(stringResource(Res.string.keys))
                        if (desktop) {
                            TogglePill(stringResource(Res.string.edge_scroll), settings.edgeScroll, Modifier.fillMaxWidth()) { settings.edgeScroll = it; settings.save() }
                            KeyEditor { settings.save() }
                        } else KeyList()
                    }
                }, second = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Head(stringResource(Res.string.controller))
                        KeyList(pad = true)
                    }
                })
            }
        }
    }
}

/** The grid, heights, snow, track condition and reserved track overlays, on or off. */
@Composable
private fun OverlayToggles(settings: Settings) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TogglePill(stringResource(Res.string.grid), settings.grid, Modifier.weight(1f).fillMaxHeight()) { settings.grid = it; settings.save() }
        TogglePill(stringResource(Res.string.heights), settings.heights, Modifier.weight(1f).fillMaxHeight()) { settings.heights = it; settings.save() }
    }
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TogglePill(stringResource(Res.string.snow_depth), settings.snow, Modifier.weight(1f).fillMaxHeight()) { settings.snow = it; settings.save() }
        TogglePill(stringResource(Res.string.track_condition), settings.condition, Modifier.weight(1f).fillMaxHeight()) { settings.condition = it; settings.save() }
    }
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TogglePill(stringResource(Res.string.reserved_track), settings.reserved, Modifier.weight(1f).fillMaxHeight()) { settings.reserved = it; settings.save() }
        TogglePill(stringResource(Res.string.priority_overlay), settings.priority, Modifier.weight(1f).fillMaxHeight()) { settings.priority = it; settings.save() }
    }
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TogglePill(stringResource(Res.string.snow_risk), settings.risk, Modifier.weight(1f).fillMaxHeight()) { settings.risk = it; settings.save() }
        if (desktopUi()) {
            val width = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
            TogglePill(stringResource(Res.string.minimap), settings.showsMinimap(width), Modifier.weight(1f).fillMaxHeight()) { settings.minimap = it; settings.save() }
        } else Spacer(Modifier.weight(1f))
    }
}

/** What's drawn over the map, from the strip's button. */
@Composable
fun OverlaysWindow(settings: Settings, onClose: () -> Unit) {
    Window(stringResource(Res.string.overlays), onClose, Glyph.Layers) { OverlayToggles(settings) }
}

internal class MenuEntry(val text: String, val glyph: Glyph, val primary: Boolean = false, val onClick: () -> Unit)

/**
 * The in-game menu: save, load, start afresh, play with others, settings, or back to the title screen. A game joined
 * isn't saved here. A scenario tried from the editor has only the way back to it, and the title screen asks once more.
 */
@Composable
fun MenuWindow(saved: Boolean, canSave: Boolean, onEditor: (() -> Unit)?, onSave: () -> Unit, onLoad: () -> Unit, onNew: () -> Unit, onPlayers: (() -> Unit)?, onSettings: () -> Unit, onMap: () -> Unit, onFinances: () -> Unit, onVehicles: () -> Unit, attention: Int, onAttention: () -> Unit, onIndustries: () -> Unit, onCompanies: () -> Unit, onSubsidies: () -> Unit, onGoals: () -> Unit, onContracts: (() -> Unit)?, onChronicle: () -> Unit, onTitle: () -> Unit, onQuit: (() -> Unit)?, onClose: () -> Unit) {
    val trying = onEditor != null
    var leaving by remember { mutableStateOf(false) }
    val game = listOfNotNull(
        onEditor?.let { MenuEntry(stringResource(Res.string.back_to_editor), Glyph.Land, onClick = it) },
        if (canSave) MenuEntry(stringResource(if (saved) Res.string.saved else Res.string.save), Glyph.Save, !saved, onSave) else null,
        if (!trying) MenuEntry(stringResource(Res.string.load), Glyph.Folder, onClick = onLoad) else null,
        if (!trying) MenuEntry(stringResource(Res.string.new_game), Glyph.Plus, onClick = onNew) else null,
        if (!trying && onPlayers != null) MenuEntry(stringResource(Res.string.multiplayer), Glyph.People, onClick = onPlayers) else null,
        MenuEntry(stringResource(Res.string.settings), Glyph.Gear, onClick = onSettings),
        MenuEntry(stringResource(if (leaving) Res.string.leave_unsaved else Res.string.title_screen), Glyph.Exit, leaving) {
            if (!trying || leaving) onTitle() else leaving = true
        },
        onQuit?.let { MenuEntry(stringResource(Res.string.quit), Glyph.Exit, onClick = it) },
    )
    val world = listOfNotNull(
        MenuEntry(stringResource(Res.string.overview_map), Glyph.Map, onClick = onMap),
        MenuEntry(stringResource(Res.string.finances), Glyph.Graph, onClick = onFinances),
        MenuEntry(stringResource(Res.string.vehicles), Glyph.Train, onClick = onVehicles),
        MenuEntry(if (attention > 0) stringResource(Res.string.attention_n, attention) else stringResource(Res.string.attention), Glyph.Alert, onClick = onAttention),
        MenuEntry(stringResource(Res.string.industries), Glyph.Factory, onClick = onIndustries),
        MenuEntry(stringResource(Res.string.companies), Glyph.Briefcase, onClick = onCompanies),
        MenuEntry(stringResource(Res.string.subsidies), Glyph.Money, onClick = onSubsidies),
        MenuEntry(stringResource(Res.string.goals), Glyph.Flag, onClick = onGoals),
        onContracts?.let { MenuEntry(stringResource(Res.string.contracts), Glyph.Package, onClick = it) },
        MenuEntry(stringResource(Res.string.chronicle), Glyph.Newspaper, onClick = onChronicle),
    )
    Window(stringResource(Res.string.menu), onClose, Glyph.Menu) {
        Head(stringResource(Res.string.menu_head_game))
        Grid(game) { e -> BigButton(e.text, e.primary, glyph = e.glyph, modifier = Modifier.fillMaxHeight(), onClick = e.onClick) }
        Head(stringResource(Res.string.menu_head_world))
        Grid(world) { e -> BigButton(e.text, e.primary, glyph = e.glyph, modifier = Modifier.fillMaxHeight(), onClick = e.onClick) }
    }
}

/** A vehicle picked in the list, for the map to open. */
class ShowVehicle(val kind: Int, val id: Int, val x: Float, val y: Float) {
    companion object {
        const val ALL = -1
        const val TRAIN = 0
        const val ROAD = 1
        const val SHIP = 2
        const val AIRCRAFT = 3
    }
}

/** Every vehicle the company has, and what it's doing. The chips keep to one kind. A tap goes to it and opens it. */
@Composable
fun VehiclesWindow(runner: com.rm.interchange.server.GameThread, settings: Settings, onOpen: (ShowVehicle) -> Unit, onServices: () -> Unit, onUpgrades: () -> Unit, onClose: () -> Unit) {
    val me = LocalCompany.current
    val c = LocalColors.current
    val view by gameView(runner)
    val v = view ?: return
    var kind by remember { mutableIntStateOf(ShowVehicle.ALL) }
    var group by remember(kind) { mutableIntStateOf(-1) }
    val groupKind = when (kind) {
        ShowVehicle.TRAIN -> com.rm.interchange.sim.Command.CopyVehicle.TRAIN
        ShowVehicle.ROAD -> com.rm.interchange.sim.Command.CopyVehicle.ROAD
        ShowVehicle.SHIP -> com.rm.interchange.sim.Command.CopyVehicle.SHIP
        ShowVehicle.AIRCRAFT -> com.rm.interchange.sim.Command.CopyVehicle.AIRCRAFT
        else -> -1
    }
    val groups = v.groups.getOrNull(me)?.getOrNull(groupKind).orEmpty().sortedBy { it.id }
    val selected = group.takeIf { id -> groups.any { it.id == id } } ?: -1
    LaunchedEffect(groups, group) {
        if (group >= 0 && groups.none { it.id == group }) group = -1
    }
    val table = LocalFrame.current != null
    val list: @Composable () -> Unit = {
        val trains = if (kind == ShowVehicle.ALL || kind == ShowVehicle.TRAIN) v.trains.filter { it.owner == me && (selected == -1 || it.group == selected) }.byFleet({ it.number }, { it.id }) else emptyList()
        val roads = if (kind == ShowVehicle.ALL || kind == ShowVehicle.ROAD) v.roadVehicles.filter { it.owner == me && (selected == -1 || it.group == selected) }.byFleet({ it.number }, { it.id }) else emptyList()
        val ships = if (kind == ShowVehicle.ALL || kind == ShowVehicle.SHIP) v.ships.filter { it.owner == me && (selected == -1 || it.group == selected) }.byFleet({ it.number }, { it.id }) else emptyList()
        val aircraft = if (kind == ShowVehicle.ALL || kind == ShowVehicle.AIRCRAFT) v.aircraft.filter { it.owner == me && (selected == -1 || it.group == selected) }.byFleet({ it.number }, { it.id }) else emptyList()
        if (trains.isEmpty() && roads.isEmpty() && ships.isEmpty() && aircraft.isEmpty()) {
            Text(stringResource(Res.string.no_vehicles), color = c.textDim, style = KitType.Body)
        }
        vehicleKind(kind, ShowVehicle.TRAIN, stringResource(Res.string.group_rail), trains, Glyph.Train, { trainName(it) }, { trainStatus(v, it) }, { it.wrecked }, { trainWrong(it) }, { it.profitThisYear }, { it.id }, { it.x }, { it.y }, onOpen)
        vehicleKind(kind, ShowVehicle.ROAD, stringResource(Res.string.group_road), roads, Glyph.Bus, { roadVehicleName(it) }, { roadStatus(v, it) }, { it.wrecked }, { roadWrong(it) }, { it.profitThisYear }, { it.id }, { it.x }, { it.y }, onOpen)
        vehicleKind(kind, ShowVehicle.SHIP, stringResource(Res.string.group_water), ships, Glyph.Ship, { shipName(it) }, { shipStatus(v, it) }, { false }, { shipWrong(it) }, { it.profitThisYear }, { it.id }, { it.x }, { it.y }, onOpen)
        vehicleKind(kind, ShowVehicle.AIRCRAFT, stringResource(Res.string.group_air), aircraft, Glyph.Air, { aircraftName(it) }, { aircraftStatus(v, it) }, { it.wrecked }, { aircraftWrong(it) }, { it.profitThisYear }, { it.id }, { it.x }, { it.y }, onOpen)
    }
    Window(
        stringResource(Res.string.vehicles), onClose, Glyph.Train, maxWidth = if (table) 960.dp else 880.dp, share = TABLE_SHARE, scrollable = false, header = {
            val filters: @Composable () -> Unit = {
                FillChips(listOf(ShowVehicle.ALL, ShowVehicle.TRAIN, ShowVehicle.ROAD, ShowVehicle.SHIP, ShowVehicle.AIRCRAFT), kind, { k ->
                    stringResource(when (k) {
                        ShowVehicle.TRAIN -> Res.string.group_rail
                        ShowVehicle.ROAD -> Res.string.group_road
                        ShowVehicle.SHIP -> Res.string.group_water
                        ShowVehicle.AIRCRAFT -> Res.string.group_air
                        else -> Res.string.vehicles_all
                    })
                }) { kind = it }
            }
            val actions: @Composable () -> Unit = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionButton(stringResource(Res.string.services), onClick = onServices)
                    ActionButton(stringResource(Res.string.upgrades), onClick = onUpgrades)
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val wide = maxWidth >= WindowPaneWidth
                if (wide) {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { filters() }
                        actions()
                    }
                } else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    filters()
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) { actions() }
                }
            }
        },
    ) {
        if (table) Column(verticalArrangement = Arrangement.spacedBy(KitSpace.Gap)) {
            if (kind != ShowVehicle.ALL && groups.isNotEmpty()) {
                FillChips(listOf(-1) + groups.map { it.id }, selected, { id ->
                    if (id == -1) stringResource(Res.string.vehicles_all) else groups.first { it.id == id }.name
                }) { group = it }
                if (selected != -1) WindowPane(Modifier.fillMaxWidth().heightIn(max = 200.dp)) {
                    Head(stringResource(Res.string.upgrade_rules), Glyph.Replace)
                    UpgradeRules(runner, v, kind, selected)
                }
            }
            runner.game?.world?.let { FleetTable(runner, it.roster, kind, selected, settings, onOpen) }
        } else if (kind == ShowVehicle.ALL || groups.isEmpty()) {
            WindowPane(Modifier.fillMaxWidth(), content = list)
        } else {
            WindowPanes(first = {
                Head(stringResource(Res.string.vehicle_group))
                FillChips(listOf(-1) + groups.map { it.id }, selected, { id ->
                    if (id == -1) stringResource(Res.string.vehicles_all) else groups.first { it.id == id }.name
                }) { group = it }
                if (selected != -1) {
                    Head(stringResource(Res.string.upgrade_rules), Glyph.Replace)
                    UpgradeRules(runner, v, kind, selected)
                }
            }, second = list, firstShare = 0.38f)
        }
    }
}

/** One kind in the vehicle list: a head when every kind is shown, then a row for each. */
@Composable
private fun <T> vehicleKind(
    shown: Int, kind: Int, head: String, items: List<T>, glyph: Glyph,
    name: @Composable (T) -> String, line: @Composable (T) -> String,
    wrecked: (T) -> Boolean, wrong: (T) -> Boolean, profit: (T) -> Long, id: (T) -> Int, x: (T) -> Float, y: (T) -> Float,
    onOpen: (ShowVehicle) -> Unit,
) {
    if (items.isEmpty()) return
    val c = LocalColors.current
    if (shown == ShowVehicle.ALL) Head(head)
    for (item in items) {
        val bad = wrecked(item)
        val trouble = wrong(item)
        val made = profit(item)
        ListRow(glyph, name(item), line(item), { onOpen(ShowVehicle(kind, id(item), x(item), y(item))) }, lineColour = if (bad || trouble) statusColour(bad, trouble) else null) {
            Text(money(made), color = if (made < 0) c.bad else c.textDim, style = KitType.ListLine, maxLines = 1)
        }
    }
}

/** By fleet number, then by the slot. */
private fun <T> List<T>.byFleet(number: (T) -> Int, id: (T) -> Int) =
    sortedWith(compareBy({ val n = number(it); if (n > 0) n else id(it) + 1 }, id))

/** The company's money: its loan, borrowing and repaying, this year's and last year's books and a graph of the last two years. */
@Composable
fun FinanceWindow(runner: com.rm.interchange.server.GameThread, onClose: () -> Unit) {
    val me = LocalCompany.current
    val c = LocalColors.current
    // The game's latest figures, picked up each frame.
    val view = gameView(runner)
    val company by remember(view) { derivedStateOf { view.value?.company } }
    val prices by remember(view) { derivedStateOf { view.value?.prices } }
    val handling by remember(view) { derivedStateOf { view.value?.handling ?: true } }
    val co = company ?: return
    val balance: @Composable () -> Unit = {
        Column(
            Modifier.fillMaxWidth().background(c.button, RoundedCornerShape(10.dp)).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            InfoRow(stringResource(Res.string.stat_money), money(co.money), valueColour = if (co.money < 0) c.bad else null)
            InfoRow(stringResource(Res.string.start_loan), money(co.loan))
            InfoRow(stringResource(Res.string.loan_limit), money(co.maxLoan))
        }
    }
    val accounts: @Composable () -> Unit = {
        Head(stringResource(Res.string.the_books))
        val rows = listOf(
            Res.string.book_income to com.rm.interchange.sim.Books.INCOME,
            Res.string.book_construction to com.rm.interchange.sim.Books.CONSTRUCTION,
            Res.string.book_new_trains to com.rm.interchange.sim.Books.NEW_TRAINS,
            Res.string.book_running to com.rm.interchange.sim.Books.RUNNING,
            Res.string.book_interest to com.rm.interchange.sim.Books.INTEREST,
            Res.string.book_sold to com.rm.interchange.sim.Books.TRAINS_SOLD,
            Res.string.book_upkeep to com.rm.interchange.sim.Books.UPKEEP,
            Res.string.book_priority to com.rm.interchange.sim.Books.PRIORITY,
            Res.string.book_handling to com.rm.interchange.sim.Books.HANDLING,
            Res.string.book_handling_in to com.rm.interchange.sim.Books.HANDLING_IN,
        )
        @Composable
        fun line(label: String, a: String, b: String, strong: Boolean = false, colour: androidx.compose.ui.graphics.Color = c.text) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val style = KitType.ListLine.copy(fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Normal)
                WordFitText(label, style, c.text, Modifier.weight(1f))
                WordFitText(a, style, colour, Modifier.width(88.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End, maxLines = 1)
                WordFitText(b, style, c.textDim, Modifier.width(88.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End, maxLines = 1)
            }
        }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            line("", stringResource(Res.string.this_year), stringResource(Res.string.last_year), colour = c.textDim)
            FinanceRule()
            val handlingRows = setOf(com.rm.interchange.sim.Books.HANDLING, com.rm.interchange.sim.Books.HANDLING_IN)
            for ((label, k) in rows) {
                // With handling off its rows are left out, unless they hold money.
                if (!handling && k in handlingRows && co.thisYear[k] == 0L && co.lastYear[k] == 0L) continue
                line(stringResource(label), money(co.thisYear[k]), money(co.lastYear[k]))
            }
            FinanceRule()
            val total = co.thisYear.sum()
            line(stringResource(Res.string.book_total), money(total), money(co.lastYear.sum()), strong = true, colour = if (total < 0) c.bad else c.good)
        }
        Head(stringResource(Res.string.track_upkeep))
        val levels = stringArrayResource(Res.array.upkeep_levels)
        FillChips(listOf(0, 1, 2), co.upkeep, { levels.getOrElse(it) { "" } }) { runner.request(com.rm.interchange.sim.Command.SetUpkeep(me, it)) }
    }
    val chartsAndPrices: @Composable () -> Unit = {
        if (co.history.size >= 2) {
            Head(stringResource(Res.string.money_graph))
            MoneyGraph(co.history, Modifier.fillMaxWidth().height(120.dp))
        }
        prices?.let { PricesSection(it) }
    }
    Window(
        stringResource(Res.string.finances), onClose, Glyph.Graph, maxWidth = 880.dp, scrollable = false,
        footer = {
            WindowActions {
                ActionButton(stringResource(Res.string.borrow), enabled = co.loan < co.maxLoan) {
                    runner.request(com.rm.interchange.sim.Command.Loan(me, borrow = true))
                }
                ActionButton(stringResource(Res.string.repay), enabled = co.loan > 0 && co.money >= com.rm.interchange.sim.Prices.LOAN_STEP) {
                    runner.request(com.rm.interchange.sim.Command.Loan(me, borrow = false))
                }
            }
        },
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth >= WindowPaneWidth) {
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    WindowPane(Modifier.weight(0.56f), content = accounts)
                    WindowPane(Modifier.weight(0.44f)) {
                        balance()
                        chartsAndPrices()
                    }
                }
            } else {
                WindowPane(Modifier.fillMaxWidth()) {
                    balance()
                    accounts()
                    chartsAndPrices()
                }
            }
        }
    }
}

@Composable
private fun FinanceRule() {
    Spacer(Modifier.fillMaxWidth().height(1.dp).background(LocalColors.current.chromeEdge))
}

/** Each price as a percent of what it was in the first year, with a chart of them over the years so far. */
@Composable
private fun PricesSection(p: com.rm.interchange.sim.PricesView) {
    val c = LocalColors.current
    Head(stringResource(Res.string.prices))
    val names = listOf(
        Res.string.price_labour, Res.string.price_steel, Res.string.price_concrete, Res.string.price_land,
        Res.string.price_coal, Res.string.price_diesel, Res.string.price_electric, Res.string.price_aviation, Res.string.price_bunker,
    ) + if (p.hydrogenHistory != null) listOf(Res.string.price_hydrogen) else emptyList()
    // Percent of the first year for each of the nine, by year point.
    val lines = p.indexHistory.toList() + p.fuelHistory.toList() + listOfNotNull(p.hydrogenHistory)
    val now = p.indices.toList() + p.fuels.toList() + (if (p.hydrogenHistory != null) listOf(p.hydrogen) else emptyList())
    for ((k, name) in names.withIndex()) {
        val first = lines[k].firstOrNull()?.takeIf { it > 0 } ?: 1
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(10.dp).background(priceColours()[k]))
            Text(stringResource(name), color = c.text, style = KitType.ListLine, modifier = Modifier.weight(1f))
            Text("${now[k] * 100 / first}%", color = c.text, style = KitType.ListLine)
        }
    }
    if (p.years.size >= 2) PriceGraph(p.years, lines, Modifier.fillMaxWidth().height(100.dp))
}

/** Every price as a line of its percent of the first year, on one scale, each point placed by its year in [years]. */
@Composable
private fun PriceGraph(years: IntArray, lines: List<IntArray>, modifier: Modifier) {
    val c = LocalColors.current
    androidx.compose.foundation.Canvas(modifier) {
        val ratios = lines.map { l -> val first = l[0].coerceAtLeast(1); FloatArray(l.size) { l[it].toFloat() / first } }
        val most = ratios.maxOf { it.max() }.coerceAtLeast(1.1f)
        val least = ratios.minOf { it.min() }.coerceAtMost(0.9f)
        val n = lines[0].size
        val span = (years.last() - years.first()).coerceAtLeast(1)
        fun x(i: Int) = size.width * (years[i] - years.first()) / span
        fun y(v: Float) = size.height * (1f - (v - least) / (most - least))
        drawLine(c.chromeEdge, androidx.compose.ui.geometry.Offset(0f, y(1f)), androidx.compose.ui.geometry.Offset(size.width, y(1f)), 1.dp.toPx())
        for ((k, r) in ratios.withIndex()) {
            val path = androidx.compose.ui.graphics.Path()
            for (i in 0 until n) if (i == 0) path.moveTo(0f, y(r[0])) else path.lineTo(x(i), y(r[i]))
            // With the safe colours the second five are dashed, so lines of near colours still tell apart.
            val dash = if (Palette.safe && k >= 5) androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())) else null
            drawPath(path, priceColours()[k], style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx(), pathEffect = dash))
        }
    }
}

/** Money at the end of each month as a line, and each month's profit or loss as a bar under it. */
@Composable
private fun MoneyGraph(history: List<LongArray>, modifier: Modifier) {
    val c = LocalColors.current
    androidx.compose.foundation.Canvas(modifier.clipToBounds()) {
        val n = history.size
        val most = history.maxOf { it[0] }.coerceAtLeast(1)
        // A loss bar hangs below zero, so leave at least 30% of the height there when there is one.
        val loss = history.any { it[1] < it[2] }
        val least = minOf(0L, history.minOf { it[0] }, if (loss) -(most * 3 / 7) else 0L)
        val span = (most - least).toFloat()
        val step = size.width / (n - 1).coerceAtLeast(1)
        fun y(v: Long) = size.height * (1f - (v - least) / span)
        val zero = y(0)
        drawLine(c.chromeEdge, androidx.compose.ui.geometry.Offset(0f, zero), androidx.compose.ui.geometry.Offset(size.width, zero), 1.dp.toPx())
        val bars = history.maxOf { kotlin.math.abs(it[1] - it[2]) }.coerceAtLeast(1)
        for ((k, h) in history.withIndex()) {
            val p = h[1] - h[2]
            val bh = size.height * 0.3f * kotlin.math.abs(p) / bars
            val x = k * step
            drawRect(if (p >= 0) c.good.copy(alpha = 0.5f) else c.bad.copy(alpha = 0.5f), androidx.compose.ui.geometry.Offset(x - step * 0.3f, if (p >= 0) zero - bh else zero), androidx.compose.ui.geometry.Size(step * 0.6f, bh))
        }
        val path = androidx.compose.ui.graphics.Path()
        for ((k, h) in history.withIndex()) if (k == 0) path.moveTo(0f, y(h[0])) else path.lineTo(k * step, y(h[0]))
        drawPath(path, c.accent, style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
    }
}

/** A company in the list, as the game thread counted it. */
private class CompanyRow(
    val company: com.rm.interchange.sim.Company, val worth: Long, val vehicles: Int, val stations: Int, val home: com.rm.interchange.sim.Town?,
    val rank: Int, val years: List<com.rm.interchange.sim.YearRow>, val style: Int, val takeover: Boolean, val forSale: Boolean, val takeoverPrice: Long, val salePrice: Long,
    /** Its owner, and how they feel about the company played here and why, as in [com.rm.interchange.sim.FeelingView]. */
    val owner: String, val feeling: com.rm.interchange.sim.FeelingView?,
)

/** Best first, by what each is worth, those gone at the end. */
private fun companyRows(world: World, me: Int): List<CompanyRow> = world.companies.map { co ->
    val rival = world.rivals.firstOrNull { it.company == co.id }
    CompanyRow(
        co, world.worth[co.id],
        world.trains.count { it?.owner == co.id } + world.roadVehicles.count { it?.owner == co.id } +
            world.ships.count { it?.owner == co.id } + world.aircraft.count { it?.owner == co.id },
        world.stations.count { it != null && it.owner == co.id && !it.waypoint },
        rival?.let { world.towns.getOrNull(it.home) }, if (co.gone) 0 else world.rankOf(co.id), co.record.years.toList(), rival?.style ?: 0,
        world.canTakeOver(co), world.forSale(co), world.takeoverPrice(co), world.salePrice(co),
        if (co.gone) "" else co.owner, if (co.gone) null else rival?.feelings?.takeIf { me in it.feel.indices }?.let { com.rm.interchange.sim.FeelingView(me, it.feel[me], it.why[me], it.about[me]) },
    )
}.sortedWith(compareBy<CompanyRow> { it.company.gone }.thenByDescending { it.worth }.thenBy { it.company.id })

private fun companyLines(rows: List<CompanyRow>) = rows.filter { !it.company.gone }.map { CompanyLine(it.company.id, it.company.name, it.years) }

/** A copy of a list the game thread may add to, taken by index so that doesn't trip it. */
internal fun <T> List<T>.steady(): List<T> = ArrayList<T>(size).also { out -> for (i in 0 until size) out.add(getOrNull(i) ?: break) }

/**
 * Every company, the richest first, in its colour, with its value, money, vehicles and stations lined up; a tap goes
 * to a rival's home town. The player's own company can be renamed at the top.
 */
@Composable
fun CompaniesWindow(runner: com.rm.interchange.server.GameThread, world: World, settings: Settings, onGo: (Float, Float) -> Unit, send: (com.rm.interchange.sim.Command) -> Unit, onInsignia: () -> Unit, onMilestones: () -> Unit, onOwner: (Int) -> Unit, onClose: () -> Unit) {
    val me = LocalCompany.current
    val stays = LocalFrame.current != null
    val c = LocalColors.current
    // Counted on the game thread, as its lists change while the window's open.
    val rows by produceState(emptyList<CompanyRow>(), runner, world, me) {
        var seen: Any? = null
        while (true) {
            if (value.isEmpty() || runner.view !== seen) {
                seen = runner.view
                value = mapRead(runner) { companyRows(it, me) }
            }
            kotlinx.coroutines.delay(1_000)
        }
    }
    if (stays) return CompanyTable(world, rows, settings, onGo, send, onInsignia, onMilestones, onOwner, onClose)
    Window(stringResource(Res.string.companies), onClose, Glyph.Briefcase) {
        world.companies.getOrNull(me)?.takeIf { !it.gone }?.let { own -> RenameCompany(world, own, send) }
        val mine = world.companies.getOrNull(me)?.money ?: 0L
        val styles = stringArrayResource(Res.array.company_styles)
        CompanyGraphs(companyLines(rows))
        for (row in rows) key(row.company.id) {
            val co = row.company
            val home = row.home
            val takeover = co.id != me && row.takeover
            val forSale = row.forSale
            val price = if (takeover) row.takeoverPrice else row.salePrice
            val line = when {
                co.gone -> stringResource(Res.string.company_gone)
                forSale -> stringResource(Res.string.company_for_sale)
                co.id == me -> stringResource(Res.string.your_company)
                home != null -> stringResource(Res.string.company_based_style, home.name, styles.getOrElse(row.style) { "" })
                else -> null
            }
            val tint = if (co.gone) null else com.rm.interchange.map.companyColour(co.id)
            PictureRow(
                if (co.gone) co.name else "${row.rank}. ${co.name}",
                icon = { Badge(Glyph.Home, tint, co.insignia, 40.dp) },
                line = line,
                onClick = home?.let { t -> { onGo(t.x + 0.5f, t.y + 0.5f) } },
                below = if (co.gone) null else ({
                    StatGrid(
                        listOf(
                            stringResource(Res.string.stat_value) to money(row.worth),
                            stringResource(Res.string.stat_money) to money(co.money),
                            stringResource(Res.string.stat_vehicles) to Numbers.grouped(row.vehicles.toLong()),
                            stringResource(Res.string.stat_stations) to Numbers.grouped(row.stations.toLong()),
                        ),
                        valueColours = listOf(if (row.worth < 0) c.bad else null, if (co.money < 0) c.bad else null),
                        weights = listOf(3f, 3f, 2f, 2f),
                        // Room for money past ten million on one row, or two rows on a phone.
                        least = 100.dp,
                    )
                    val own = co.id == me
                    if (own || forSale || takeover || row.owner.isNotEmpty()) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(KitSpace.Gap, Alignment.End)) {
                        if (own) {
                            ActionButton(stringResource(Res.string.milestones), onClick = onMilestones)
                            ActionButton(stringResource(Res.string.insignia), onClick = onInsignia)
                        }
                        if (row.owner.isNotEmpty()) ActionButton(row.owner) { onOwner(co.id) }
                        if (forSale || takeover) {
                            var sure by remember(co.id) { mutableStateOf(false) }
                            // A takeover asks again before paying.
                            ActionButton(stringResource(if (sure) Res.string.buy_company_sure_for else Res.string.buy_for, money(price)), enabled = mine >= price, strong = true) {
                                if (takeover && !sure) sure = true
                                else {
                                    send(com.rm.interchange.sim.Command.BuyCompany(me, co.id))
                                    sure = false
                                    if (!stays) onClose()
                                }
                            }
                        }
                    }
                }),
            )
        }
    }
}

/** The companies as a table on desktop, with what can be bought at the end of its line. */
@Composable
private fun CompanyTable(world: World, rows: List<CompanyRow>, settings: Settings, onGo: (Float, Float) -> Unit, send: (com.rm.interchange.sim.Command) -> Unit, onInsignia: () -> Unit, onMilestones: () -> Unit, onOwner: (Int) -> Unit, onClose: () -> Unit) {
    val me = LocalCompany.current
    val c = LocalColors.current
    val mine = world.companies.getOrNull(me)?.money ?: 0L
    val styles = stringArrayResource(Res.array.company_styles)
    val yours = stringResource(Res.string.your_company)
    // The takeover asked for once, by company.
    var sure by remember { mutableIntStateOf(-1) }
    val columns = listOfNotNull<TableColumn<CompanyRow>>(
        TableColumn("rank", stringResource(Res.string.rank), 44.dp, end = true, value = { r -> r.rank.takeIf { !r.company.gone } }) { if (!it.company.gone) Cell(it.rank.toString(), end = true) },
        TableColumn("name", stringResource(Res.string.column_name), 130.dp, 2f, value = { it.company.name.lowercase() }) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Badge(Glyph.Home, if (it.company.gone) null else com.rm.interchange.map.companyColour(it.company.id), it.company.insignia, 24.dp)
                Cell(it.company.name, if (it.company.gone) c.textDim else c.text)
            }
        },
        TableColumn("owner", stringResource(Res.string.column_owner), 140.dp, 1.4f, value = { it.owner.lowercase() }) { r ->
            if (r.owner.isNotEmpty()) SmallButton(r.owner, strong = false, enabled = true) { onOwner(r.company.id) }
        },
        TableColumn("feels", stringResource(Res.string.column_feels), 64.dp, 0.4f, value = { it.feeling?.feel }) { r ->
            r.feeling?.let { Cell(feelingWord(it.feel), feelingColour(it.feel) ?: c.textDim) }
        },
        TableColumn("based", stringResource(Res.string.column_based), 90.dp, 2f, value = { r -> if (r.company.id == me) "" else r.home?.name?.lowercase() }) { r ->
            val home = r.home
            Cell(
                when {
                    r.company.gone -> stringResource(Res.string.company_gone)
                    r.forSale -> stringResource(Res.string.company_for_sale)
                    r.company.id == me -> yours
                    home != null -> listOf(home.name, styles.getOrElse(r.style) { "" }).filter { it.isNotEmpty() }.joinToString(", ")
                    else -> ""
                }, c.textDim,
            )
        },
        TableColumn("value", stringResource(Res.string.stat_value), 84.dp, 1f, end = true, value = { r -> r.worth.takeIf { !r.company.gone } }) { if (!it.company.gone) MoneyCell(it.worth) },
        TableColumn("money", stringResource(Res.string.stat_money), 84.dp, 1f, end = true, value = { r -> r.company.money.takeIf { !r.company.gone } }) { if (!it.company.gone) MoneyCell(it.company.money) },
        TableColumn("vehicles", stringResource(Res.string.stat_vehicles), 62.dp, end = true, value = { it.vehicles }) { if (!it.company.gone) Cell(Numbers.grouped(it.vehicles.toLong()), end = true) },
        TableColumn("stations", stringResource(Res.string.stat_stations), 62.dp, end = true, value = { it.stations }) { if (!it.company.gone) Cell(Numbers.grouped(it.stations.toLong()), end = true) },
        // Only with something to buy.
        if (rows.none { it.forSale || it.takeover && it.company.id != me }) null
        else TableColumn("price", "", 130.dp, end = true, value = { r -> if (r.takeover && r.company.id != me) r.takeoverPrice else if (r.forSale) r.salePrice else null }) { r ->
            val id = r.company.id
            val takeover = id != me && r.takeover
            val price = if (takeover) r.takeoverPrice else r.salePrice
            if (takeover || r.forSale) SmallButton(stringResource(if (sure == id) Res.string.buy_company_sure_for else Res.string.buy_for, money(price)), strong = r.forSale || sure == id, enabled = mine >= price) {
                if (takeover && sure != id) sure = id
                else {
                    send(com.rm.interchange.sim.Command.BuyCompany(me, id))
                    sure = -1
                }
            }
        },
    )
    Window(stringResource(Res.string.companies), onClose, Glyph.Briefcase, maxWidth = 1040.dp, share = TABLE_SHARE, scrollable = false) {
        Column(verticalArrangement = Arrangement.spacedBy(KitSpace.Gap)) {
            world.companies.getOrNull(me)?.takeIf { !it.gone }?.let { own ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) { RenameCompany(world, own, send) }
                    ActionButton(stringResource(Res.string.milestones), onClick = onMilestones)
                    ActionButton(stringResource(Res.string.insignia), onClick = onInsignia)
                }
            }
            CompanyGraphs(companyLines(rows))
            DataTable(columns, rows, { it.company.id }, settings.sorts["Companies"] ?: TableSort("value", down = true), { settings.sortBy("Companies", it) }, enabled = { it.home != null }) { r ->
                r.home?.let { onGo(it.x + 0.5f, it.y + 0.5f) }
            }
        }
    }
}

/** A button that fits in a table's row. */
@Composable
private fun SmallButton(text: String, strong: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val c = LocalColors.current
    Box(
        Modifier.heightIn(min = 26.dp).clip(RoundedCornerShape(6.dp)).background(if (enabled && strong) c.accent else c.button)
            .clickable(enabled = enabled, role = androidx.compose.ui.semantics.Role.Button, onClick = onClick).padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = if (!enabled) c.textDim else if (strong) c.onAccent else c.text, style = KitType.Cell, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
}

/** A field with the company's name and a button that renames it, if the name is new and no other company has it. */
@Composable
private fun RenameCompany(world: World, own: com.rm.interchange.sim.Company, send: (com.rm.interchange.sim.Command) -> Unit) {
    var text by remember(own.id) { mutableStateOf(own.name) }
    val clean = com.rm.interchange.sim.cleanCompanyName(text)
    val ok = clean.isNotEmpty() && clean != own.name && world.companyNameFree(clean, own.id)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.weight(1f)) {
            Field(text, stringResource(Res.string.company_name), { text = com.rm.interchange.sim.capCompanyName(it) })
        }
        ActionButton(stringResource(Res.string.rename), enabled = ok, strong = true) {
            send(com.rm.interchange.sim.Command.RenameCompany(own.id, clean))
        }
    }
}

/**
 * A town's hall: what it thinks of each company, what's been paid for and has time to run, and what the player can
 * pay for, at today's prices. Paying closes it on a phone.
 */
@Composable
fun TownWindow(world: World, t: com.rm.interchange.sim.Town, network: WorldView?, send: (com.rm.interchange.sim.Command) -> Unit, onClose: () -> Unit) {
    val me = LocalCompany.current
    val stays = LocalFrame.current != null
    val levels = stringArrayResource(Res.array.approval_levels)
    val actions = stringArrayResource(Res.array.town_actions)
    Window(t.name, onClose, Glyph.Home) {
        if (world.mayRenameTown(me, t)) RenameTile(com.rm.interchange.sim.Named.TOWN, t.id, t.name, world.towns.filter { it.id != t.id }.map { it.name }, send)
        Head(stringResource(Res.string.head_approval))
        for (co in world.companies.steady().filter { !it.gone }) {
            val name = if (co.id == me) stringResource(Res.string.your_company) else co.name
            val level = com.rm.interchange.sim.approvalLevel(t.approval[co.id])
            MeterRow(name, (level + 1f) / (levels.size.coerceAtLeast(1)), levels.getOrElse(level) { "" }, lead = {
                Badge(Glyph.Home, com.rm.interchange.map.companyColour(co.id), co.insignia, 24.dp)
            })
        }
        // Road works and exclusive rights count work days; the window shows days on the calendar.
        val dayLength = world.settings.dayLength
        val exclusive = world.companies.getOrNull(t.exclusive)
        if (t.roadWorks > 0 || t.funded > 0 || exclusive != null) {
            Head(stringResource(Res.string.town_action_running))
            if (t.roadWorks > 0) InfoRow(stringResource(Res.string.road_works), stringResource(Res.string.days_left, (t.roadWorks + dayLength - 1) / dayLength), Glyph.RoadWorks)
            if (t.funded > 0) InfoRow(stringResource(Res.string.funded_buildings), stringResource(Res.string.days_left, t.funded), Glyph.FundBuildings)
            exclusive?.let { co ->
                val name = if (co.id == me) stringResource(Res.string.your_company) else co.name
                InfoRow(stringResource(Res.string.exclusive_for, name), stringResource(Res.string.days_left, (t.exclusiveDays + dayLength - 1) / dayLength), Glyph.Exclusive)
            }
        }
        TownDemand(network, t.id)
        if (world.settings.townGrowth == com.rm.interchange.sim.TownGrowth.SUPPLIED) TownNeeds(world, t)
        Head(stringResource(Res.string.town_pay_for))
        val money = world.companies.getOrNull(me)?.money ?: 0L
        for (a in 0 until com.rm.interchange.sim.TownActions.COUNT) {
            val cost = world.townActionCost(a)
            val open = world.townActionOpen(me, t, a)
            val value = when {
                open -> money(cost)
                a == com.rm.interchange.sim.TownActions.STATUE && t.statue[0] >= 0 -> stringResource(Res.string.town_statue_up)
                a == com.rm.interchange.sim.TownActions.STATUE -> stringResource(Res.string.town_no_room)
                else -> stringResource(Res.string.town_action_running)
            }
            ActionRow(
                TOWN_ACTION_GLYPHS.getOrElse(a) { Glyph.Plus }, actions.getOrElse(a) { "" }, value,
                if (open && money >= cost) ({
                    send(com.rm.interchange.sim.Command.TownAction(me, t.id, a))
                    if (!stays) onClose()
                }) else null,
                valueColour = if (open && money < cost) LocalColors.current.bad else null,
            )
        }
    }
}

/** Each town action's glyph, by its number in [com.rm.interchange.sim.TownActions]. */
private val TOWN_ACTION_GLYPHS = listOf(Glyph.AdSmall, Glyph.AdMedium, Glyph.AdLarge, Glyph.RoadWorks, Glyph.Statue, Glyph.FundBuildings, Glyph.Exclusive)

/** What [t] needs each month to grow, when towns grow only supplied: what it got last month against what it needs, and whether it's growing. */
@Composable
private fun TownNeeds(world: World, t: com.rm.interchange.sim.Town) {
    val c = LocalColors.current
    Head(stringResource(Res.string.town_needs))
    val growing = t.funded > 0 || world.townSupplied(t)
    InfoRow(stringResource(Res.string.town_growth_now), stringResource(if (growing) Res.string.town_growing else Res.string.town_not_growing), Glyph.Home, valueColour = if (growing) c.good else c.warn)
    for (n in world.townNeeds(t)) {
        val name = if (n.heating) stringResource(Res.string.town_heating) else null
        val share = if (n.needed > 0) n.got.toFloat() / n.needed else 1f
        CargoRow(
            n.cargo, stringResource(Res.string.town_need_got, Numbers.grouped(n.got.toLong()), Numbers.grouped(n.needed.toLong())),
            share = if (n.met) 1f else share.coerceAtMost(0.99f), name = name,
        )
    }
}

/**
 * The game's goals, open ones first: what each asks, how far the company played here has got, or the leader for
 * someone watching, and who met it and when, or that it was missed. A tap on one with a place goes there.
 */
@Composable
fun GoalsWindow(world: World, onGo: (Float, Float) -> Unit, onClose: () -> Unit) {
    val c = LocalColors.current
    val me = LocalCompany.current
    val months = stringArrayResource(Res.array.months)
    Window(stringResource(Res.string.goals), onClose, Glyph.Flag) {
        if (world.goals.isEmpty()) Text(stringResource(Res.string.no_goals), color = c.textDim, style = KitType.Body)
        val order = world.goals.steady().withIndex().sortedWith(compareBy({ it.value.status != Goal.OPEN }, { it.index }))
        for ((i, g) in order) {
            val place = goalPlace(world, i)
            val by = world.companies.getOrNull(g.by)
            // Watching, the players' company furthest on.
            val viewer = if (me >= 0) me else List(world.companies.size) { world.companies[it] }.filter { !it.gone && world.human(it.id) }.maxByOrNull { world.goalProgress(g, it.id) }?.id ?: -1
            val status = when (g.status) {
                Goal.MET -> stringResource(
                    Res.string.goal_met_by, if (g.by == me) stringResource(Res.string.your_company) else by?.name ?: "",
                    stringResource(Res.string.month_year, months.getOrElse(g.doneMonth) { "" }, g.doneYear),
                )
                Goal.FAILED -> stringResource(Res.string.goal_missed, g.deadline)
                else -> if (viewer >= 0) goalCount(world, g, viewer, me < 0) else ""
            }
            val glyph = goalGlyph(g.kind)
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(c.button)
                    .then(if (place != null) Modifier.clickable(role = Role.Button) { onGo(place.first, place.second) } else Modifier)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val tint = when (g.status) {
                        Goal.MET -> by?.let { com.rm.interchange.map.companyColour(it.id) } ?: c.good
                        Goal.FAILED -> c.textDim
                        else -> null
                    }
                    Badge(glyph, tint)
                    Column(Modifier.weight(1f)) {
                        Text(goalText(world, g), color = if (g.status == Goal.FAILED) c.textDim else c.text, style = KitType.ListTitle)
                        if (status.isNotEmpty()) Text(status, color = if (g.status == Goal.FAILED) c.bad else c.textDim, style = KitType.ListLine)
                    }
                    if (g.status == Goal.MET) GlyphIcon(Glyph.Tick, c.good, Modifier.size(22.dp))
                }
                if (g.status == Goal.OPEN && viewer >= 0) GoalBar(world, g, viewer)
            }
        }
    }
}

/** How far [company] has got with [g], against its amount, the company named when [named]. */
@Composable
private fun goalCount(world: World, g: Goal, company: Int, named: Boolean): String {
    val got = world.goalProgress(g, company).coerceAtLeast(0L)
    val cash = g.kind == Goal.COMPANY_VALUE || g.kind == Goal.YEAR_PROFIT
    val count = stringResource(Res.string.goal_progress, if (cash) money(got) else Numbers.grouped(got), if (cash) money(g.amount) else Numbers.grouped(g.amount))
    // A town's people are the same for everyone.
    return if (named && g.kind != Goal.TOWN_POP) stringResource(Res.string.goal_leader, world.companies.getOrNull(company)?.name ?: "", count) else count
}

/** How far [company] has got with [g], as a bar in its colour. */
@Composable
private fun GoalBar(world: World, g: Goal, company: Int) {
    val got = world.goalProgress(g, company).coerceAtLeast(0L)
    val done = if (g.amount > 0) (got.toFloat() / g.amount).coerceIn(0f, 1f) else 1f
    // Lined up under the goal's words, past its badge.
    FillBar(done, Modifier.fillMaxWidth().padding(start = 46.dp, bottom = 2.dp), com.rm.interchange.map.companyColour(company))
}

/** Subsidies on offer, and those won with whoever won them; a tap goes to where the route starts. */
@Composable
fun SubsidiesWindow(world: World, onGo: (Float, Float) -> Unit, onClose: () -> Unit) {
    Window(stringResource(Res.string.subsidies), onClose, Glyph.Money) {
        val open = world.subsidies.steady().withIndex().filter { it.value.open }.sortedWith(compareBy({ it.value.company >= 0 }, { it.index }))
        if (open.isEmpty()) Text(stringResource(Res.string.no_subsidies), color = LocalColors.current.textDim, style = KitType.Body)
        for ((i, s) in open) {
            val won = world.companies.getOrNull(s.company)
            // A subsidy counts months of work; the window shows months on the calendar.
            val months = (s.months + world.settings.dayLength - 1) / world.settings.dayLength
            val line = if (won == null) stringResource(Res.string.subsidy_offered_for, months)
                else stringResource(Res.string.subsidy_won_by, if (won.id == LocalCompany.current) stringResource(Res.string.your_company) else won.name, months)
            val (x, y) = subsidyStart(world, i)
            ListRow(Glyph.Money, subsidyRoute(world, i), line, { onGo(x, y) }, tint = won?.let { com.rm.interchange.map.companyColour(it.id) })
        }
    }
}

/** Every industry open on the map, under a head and a picture for each kind, by name, with what it made last month; a tap goes to it. */
@Composable
fun IndustriesWindow(world: World, settings: Settings, onGo: (Float, Float) -> Unit, send: (com.rm.interchange.sim.Command) -> Unit, onClose: () -> Unit) {
    val me = LocalCompany.current
    val stays = LocalFrame.current != null
    val lang = languageCode()
    var funding by remember { mutableStateOf(false) }
    Window(stringResource(Res.string.industries), onClose, Glyph.Factory, maxWidth = if (stays && !funding) 680.dp else WINDOW_WIDTH, scrollable = !stays || funding) {
        if (stays && !funding) {
            Column(verticalArrangement = Arrangement.spacedBy(KitSpace.Gap)) {
                ActionButton(stringResource(Res.string.fund_industry)) { funding = true }
                IndustryTable(world, settings, onGo)
            }
            return@Window
        }
        BigButton(stringResource(Res.string.fund_industry), primary = !funding, glyph = Glyph.Plus) { funding = !funding }
        if (funding) {
            // What can be built this year, and what it costs now.
            val year = com.rm.interchange.sim.Calendar.year(world.startYear, world.day)
            for (kind in world.roster.industries.filter { it.enabled && (world.settings.future || !it.future) && year >= it.from && year < it.until }) {
                val prospect = kind.primary && kind.accepts == 0
                PictureRow(
                    kind.name(lang),
                    picture = { IndustryPicture(kind, it) },
                    titleEnd = money(world.price(com.rm.interchange.sim.fundCost(kind))),
                    line = stringResource(if (prospect) Res.string.fund_prospect else Res.string.fund_build),
                    onClick = {
                        send(com.rm.interchange.sim.Command.FundIndustry(me, kind.id))
                        funding = false
                        if (!stays) onClose()
                    },
                )
            }
            return@Window
        }
        val byKind = world.industries.steady().filter { !it.closed }.groupBy { it.kind }.entries.sortedBy { it.key }
        for ((k, list) in byKind) {
            val kind = world.roster.industries[k]
            val outputs = (0 until com.rm.interchange.sim.Cargo.MAX).filter { kind.outputs and (1 shl it) != 0 }
            Head(kind.name(lang))
            PictureGroup({ IndustryPicture(kind, it) }) {
                for (ind in list.sortedBy { industryName(world, it, lang) }) {
                    AmountsRow(industryName(world, ind, lang), outputs.map { it to ind.madeLastMonth[it] }, { onGo(ind.x + 1f, ind.y + 1f) })
                }
            }
        }
    }
}

/** An industry in the desktop's list, with what it's sorted by. */
private class IndustryRow(val id: Int, val name: String, val kind: String, val made: List<Pair<Int, Int>>, val carried: Int?, val x: Int, val y: Int) {
    val listName = ListName(name)
    val total = made.sumOf { it.second }
}

/** The industries open on the map. A second of a kind by the same town is numbered. */
private fun industryRows(world: World, lang: String): List<IndustryRow> {
    val seen = HashMap<Pair<Int, Int>, Int>()
    val out = ArrayList<IndustryRow>()
    for (ind in world.industries.steady().sortedBy { it.id }) {
        val n = (seen[ind.kind to ind.town] ?: 0) + 1
        seen[ind.kind to ind.town] = n
        if (ind.closed) continue
        val kind = world.roster.industries[ind.kind]
        val made = (0 until com.rm.interchange.sim.Cargo.MAX).filter { kind.outputs and (1 shl it) != 0 }.map { it to ind.madeLastMonth[it] }
        val total = made.sumOf { it.second }
        val moved = made.sumOf { ind.movedLastMonth[it.first] }
        out += IndustryRow(ind.id, industryName(world, ind, lang, n), kind.name(lang), made, if (total > 0) (moved * 100L / total).toInt().coerceAtMost(100) else null, ind.x, ind.y)
    }
    return out
}

/** Every industry open on the map as a table, with what it made last month and how much of that was carried off. */
@Composable
private fun IndustryTable(world: World, settings: Settings, onGo: (Float, Float) -> Unit) {
    val c = LocalColors.current
    val lang = languageCode()
    val rows by produceState(industryRows(world, lang), world, lang) {
        while (true) {
            kotlinx.coroutines.delay(1_000)
            value = industryRows(world, lang)
        }
    }
    val columns = listOf<TableColumn<IndustryRow>>(
        TableColumn("name", stringResource(Res.string.column_name), 160.dp, 2f, value = { it.listName }) { Cell(it.name) },
        TableColumn("kind", stringResource(Res.string.column_kind), 100.dp, 1f, value = { it.kind.lowercase() }) { Cell(it.kind, c.textDim) },
        TableColumn("made", stringResource(Res.string.column_made), 130.dp, 1f, end = true, value = { r -> r.total.takeIf { r.made.isNotEmpty() } }) { r ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                for ((cargo, n) in r.made) Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    CargoSwatch(cargo)
                    Cell(Numbers.grouped(n.toLong()))
                }
            }
        },
        TableColumn("carried", stringResource(Res.string.column_carried), 70.dp, end = true, value = { it.carried }) { r ->
            r.carried?.let { Cell(stringResource(Res.string.percent, it), end = true) }
        },
    )
    DataTable(columns, rows, { it.id }, settings.sorts["Industries"] ?: TableSort("name"), { settings.sortBy("Industries", it) }) { onGo(it.x + 1f, it.y + 1f) }
}
