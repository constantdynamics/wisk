package nl.constantdynamics.wisk.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import nl.constantdynamics.wisk.R
import nl.constantdynamics.wisk.data.Came
import nl.constantdynamics.wisk.data.Reading
import nl.constantdynamics.wisk.data.WiskState
import nl.constantdynamics.wisk.kern.Catalog
import nl.constantdynamics.wisk.kern.Fact

/** What can be done on the screen with the fact. The number is [Reading.turn]: a second tap never hits the next fact. */
class FactActions(
    val knew: (Int) -> Unit = {},
    val deeper: (Int) -> Unit = {},
    val broader: (Int) -> Unit = {},
    val ask: (Int) -> Unit = {},
    val other: (Int) -> Unit = {},
    val previous: (Int) -> Unit = {},
    val backTo: (Int) -> Unit = {},
    val startQuiz: () -> Unit = {},
    val postponeQuiz: () -> Unit = {},
    val profiles: () -> Unit = {},
    val progress: () -> Unit = {},
    val settings: () -> Unit = {},
)

/**
 * One fact, and five ways on. The fact is on a field in the colour of its category; "dieper" goes down to a darker one,
 * and the facts you came past stay above it as the way back.
 */
@Composable
fun FactScreen(state: WiskState, catalog: Catalog, act: FactActions) {
    val reading = state.reading
    if (reading == null) {
        Empty(state, act)
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(CategoryLook.of(reading.fact.category).field(reading.trail.size - 1, extra.dark))) {
        val side = maxWidth > maxHeight && maxHeight < 560.dp
        if (side) Row {
            Field(reading, state, catalog, act, Modifier.weight(1f).fillMaxHeight(), bottomInset = true)
            Panel(reading, state, act, Modifier.width(360.dp).fillMaxHeight(), RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp), WindowInsetsSides.Vertical + WindowInsetsSides.End)
        } else Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Field(reading, state, catalog, act, Modifier.weight(1f).fillMaxWidth(), bottomInset = false)
            Panel(reading, state, act, Modifier.fillMaxWidth(), RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
        }
    }
}

@Composable
private fun Field(reading: Reading, state: WiskState, catalog: Catalog, act: FactActions, modifier: Modifier, bottomInset: Boolean) {
    val dark = extra.dark
    val sides = WindowInsetsSides.Top + WindowInsetsSides.Start + if (bottomInset) WindowInsetsSides.Bottom else WindowInsetsSides.End
    Box(modifier) {
        AnimatedContent(
            reading, Modifier.fillMaxSize(), contentKey = { it.turn }, label = "feitje",
            transitionSpec = {
                val time = 320
                when (targetState.came) {
                    Came.DEEPER -> slideInVertically(tween(time)) { it } togetherWith slideOutVertically(tween(time)) { -it / 3 } + fadeOut(tween(time))
                    Came.BROADER -> slideInHorizontally(tween(time)) { it } togetherWith slideOutHorizontally(tween(time)) { -it / 3 } + fadeOut(tween(time))
                    Came.BACK -> slideInVertically(tween(time)) { -it } togetherWith slideOutVertically(tween(time)) { it / 3 } + fadeOut(tween(time))
                    Came.NEW -> fadeIn(tween(220)) + scaleIn(tween(220), 0.97f) togetherWith fadeOut(tween(120))
                }
            },
        ) { r ->
            Column(
                Modifier.fillMaxSize().background(CategoryLook.of(r.fact.category).field(r.trail.size - 1, dark))
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(sides)).padding(top = 60.dp).verticalScroll(rememberScrollState())
                    .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 28.dp),
                Arrangement.Center,
            ) {
                Column(Modifier.widthIn(max = ReadingWidth).align(Alignment.CenterHorizontally).fillMaxWidth()) {
                    if (r.trail.size > 1) Trail(r, catalog, act.backTo)
                    FactText(r.fact, catalog, via = r.trail.last().first.via, label = r.label, announce = r.turn == reading.turn)
                }
            }
        }
        TopBar(reading, state, act, Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(sides)))
    }
}

@Composable
private fun TopBar(reading: Reading, state: WiskState, act: FactActions, modifier: Modifier) {
    Row(modifier.fillMaxWidth().height(60.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        val name = state.active?.name.orEmpty()
        Box(
            Modifier.size(48.dp).clip(CircleShape).clickable(onClickLabel = "wisselen", role = Role.Button, onClick = act.profiles).semantics { contentDescription = "Profiel van $name" },
            Alignment.Center,
        ) { Box(Modifier.clearAndSetSemantics {}) { Initial(name, 34.dp, Color.White.copy(alpha = 0.2f), Color.White) } }
        if (reading.canGoBack) Row(
            Modifier.clip(CircleShape).clickable(role = Role.Button, onClickLabel = "terug naar het vorige feitje") { act.previous(reading.turn) }.heightIn(min = 48.dp).padding(horizontal = 12.dp),
            Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
        ) {
            Picture(R.drawable.ic_undo, size = 20.dp, tint = Color.White)
            Text("Vorige", style = MaterialTheme.typography.labelMedium, color = Color.White)
        }
        Spacer(Modifier.weight(1f))
        RoundButton(R.drawable.ic_progress, "Voortgang", act.progress, tint = Color.White)
        RoundButton(R.drawable.ic_settings, "Instellingen", act.settings, tint = Color.White)
    }
}

/** The facts you came past, oldest first, with a line down to the one on screen. In a long trail the middle is left out. */
@Composable
private fun Trail(r: Reading, catalog: Catalog, backTo: (Int) -> Unit) {
    val before = r.trail.dropLast(1)
    val shown = if (before.size <= 3) before.indices.toList() else listOf(0, before.size - 2, before.size - 1)
    Column(Modifier.padding(bottom = 14.dp)) {
        shown.forEachIndexed { n, i ->
            val fact = before[i].second
            if (n == 1 && shown[1] != 1) Row(Modifier.height(22.dp), verticalAlignment = Alignment.CenterVertically) {
                Line(Modifier.fillMaxHeight())
                Text("en nog ${shown[1] - 1} ertussen", Modifier.padding(start = 14.dp), style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.8f))
            }
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min).heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.Button, onClickLabel = "teruggaan") { backTo(i) }
                    .semantics { contentDescription = (if (i == 0) "Terug naar het begin: " else "Terug naar: ") + fact.text },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.width(24.dp).fillMaxHeight(), Alignment.Center) {
                    Line(Modifier.fillMaxHeight(if (n == 0) 0.5f else 1f).align(Alignment.BottomCenter))
                    Box(Modifier.size(24.dp).background(CategoryLook.of(fact.category).color, CircleShape).background(Color.White.copy(alpha = 0.22f), CircleShape), Alignment.Center) {
                        Picture(CategoryLook.of(fact.category).icon, size = 14.dp, tint = Color.White)
                    }
                }
                Text(
                    fact.text, Modifier.padding(start = 12.dp, end = 8.dp).clearAndSetSemantics {}, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.86f),
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(Modifier.height(18.dp)) { Line(Modifier.fillMaxHeight()) }
    }
}

@Composable
private fun Line(modifier: Modifier) = Box(modifier.width(24.dp), Alignment.Center) { Box(Modifier.width(2.dp).fillMaxHeight().background(Color.White.copy(alpha = 0.35f))) }

/** The fact itself, white on a field: also where a fact is looked up again. */
@Composable
fun FactText(fact: Fact, catalog: Catalog, via: String? = null, label: String? = null, announce: Boolean = false) {
    val soft = Color.White.copy(alpha = 0.86f)
    val look = CategoryLook.of(fact.category)
    val open = LocalUriHandler.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Picture(look.icon, size = 20.dp, tint = soft)
        Text(listOfNotNull(catalog.category(fact.category)?.name, fact.topic.takeIf { it != fact.category }).joinToString(", "), style = MaterialTheme.typography.labelMedium, color = soft)
    }
    val how = via?.let { "Verband: $it" } ?: label
    if (how != null) Text(how, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = soft)
    Text(
        fact.text,
        Modifier.padding(top = 14.dp).semantics {
            heading()
            if (announce) liveRegion = LiveRegionMode.Polite
        },
        style = if (fact.text.length > 95) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.headlineLarge, color = Color.White,
    )
    Text(fact.why, Modifier.padding(top = 16.dp), style = MaterialTheme.typography.bodyLarge, color = Color.White.copy(alpha = 0.92f))
    Row(
        Modifier.padding(top = 8.dp).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClickLabel = "openen in je browser") { open.go(fact.sourceUrl) }.heightIn(min = 48.dp),
        Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
    ) {
        Text("Bron: ${fact.sourceTitle}", style = MaterialTheme.typography.bodySmall, color = soft, modifier = Modifier.weight(1f, fill = false))
        Picture(R.drawable.ic_link, size = 14.dp, tint = soft)
    }
}

@Composable
private fun Panel(r: Reading, state: WiskState, act: FactActions, modifier: Modifier, shape: RoundedCornerShape, sides: WindowInsetsSides) {
    val look = CategoryLook.of(r.fact.category)
    Surface(modifier, shape, MaterialTheme.colorScheme.surface) {
        Column(
            Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(sides)).verticalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 12.dp),
            Arrangement.spacedBy(10.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
        ) {
            if (state.quizReady) QuizReady(state, act)
            Column(Modifier.widthIn(max = ReadingWidth), Arrangement.spacedBy(10.dp)) {
                Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(10.dp)) {
                    Tile(R.drawable.ic_deeper, "Dieper", "Dieper: meer over precies dit", look, r.canGoDeeper, Modifier.weight(1f)) { act.deeper(r.turn) }
                    Tile(R.drawable.ic_broader, "Breder", "Breder: iets wat hiermee te maken heeft", look, r.canGoBroader, Modifier.weight(1f)) { act.broader(r.turn) }
                    Tile(R.drawable.ic_ask, "Vraag me", "Stel me vragen hierover", look, true, Modifier.weight(1f)) { act.ask(r.turn) }
                }
                Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(10.dp)) {
                    Onward(R.drawable.ic_knew, "Wist ik al", "Wist ik al", look.field(0, extra.dark), Color.White, Modifier.weight(1f)) { act.knew(r.turn) }
                    Onward(R.drawable.ic_other, "Iets anders", "Vertel me iets anders", MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer, Modifier.weight(1f)) { act.other(r.turn) }
                }
            }
        }
    }
}

/** Stay around this fact. */
@Composable
private fun Tile(@DrawableRes icon: Int, text: String, full: String, look: CategoryLook, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.fillMaxHeight().heightIn(min = 76.dp).clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(enabled, role = Role.Button, onClick = onClick).clearAndSetSemantics {
                contentDescription = full
                role = Role.Button
                if (enabled) onClick { onClick(); true } else disabled()
            }.alpha(if (enabled) 1f else 0.38f).padding(horizontal = 6.dp, vertical = 10.dp),
        Arrangement.spacedBy(6.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) {
        Picture(icon, tint = look.mark(extra.dark))
        Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
    }
}

/** On to the next fact. */
@Composable
private fun Onward(@DrawableRes icon: Int, text: String, full: String, background: Color, color: Color, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.fillMaxHeight().heightIn(min = 60.dp).clip(MaterialTheme.shapes.medium).background(background)
            .clickable(role = Role.Button, onClick = onClick).clearAndSetSemantics {
                contentDescription = full
                role = Role.Button
                onClick { onClick(); true }
            }.padding(horizontal = 10.dp, vertical = 8.dp),
        Arrangement.spacedBy(9.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
    ) {
        Picture(icon, size = 22.dp, tint = color)
        Text(text, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelLarge, color = color)
    }
}

/** The quiz after so many facts: an offer the first time, one quiet line after it was put off. */
@Composable
private fun QuizReady(state: WiskState, act: FactActions) {
    Row(
        Modifier.widthIn(max = ReadingWidth).fillMaxWidth().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.primaryContainer).padding(start = 16.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
        Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
    ) {
        val ink = MaterialTheme.colorScheme.onPrimaryContainer
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text("Je quiz staat klaar", style = MaterialTheme.typography.labelLarge, color = ink)
            if (!state.quizPostponed) Text("Over wat je hebt gezien", style = MaterialTheme.typography.bodySmall, color = ink)
        }
        if (!state.quizPostponed) Link("Later", ink, onClick = act.postponeQuiz)
        Link("Begin", ink, onClick = act.startQuiz)
    }
}

/** A word to tap. [flush] when it stands under text: then the letters line up, not the space around them. */
@Composable
fun Link(text: String, color: Color = MaterialTheme.colorScheme.primary, flush: Boolean = false, onClick: () -> Unit) {
    Box(Modifier.offset(x = if (flush) (-12).dp else 0.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick).heightIn(min = 48.dp).widthIn(min = 48.dp).padding(horizontal = 12.dp), Alignment.Center) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = color)
    }
}

/** Only when there is nothing for this reader at all: no facts for their age in the categories they picked. */
@Composable
private fun Empty(state: WiskState, act: FactActions) = Page("Wisk", null) {
    Text(
        if (state.loaded) "Er zijn geen feitjes in de onderwerpen die je hebt gekozen. Kies er een paar bij." else "",
        style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground,
    )
    if (state.loaded) {
        Spacer(Modifier.height(20.dp))
        BigButton("Naar de instellingen", act.settings)
    }
}
