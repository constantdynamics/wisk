package nl.constantdynamics.wisk.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import nl.constantdynamics.wisk.R
import nl.constantdynamics.wisk.data.FactRow
import nl.constantdynamics.wisk.kern.CategoryInsight
import nl.constantdynamics.wisk.kern.Insight
import nl.constantdynamics.wisk.kern.Knowledge
import kotlin.math.roundToInt

private fun facts(n: Int) = if (n == 1) "1 feitje" else "$n feitjes"

/** What somebody has seen, what they say they knew and what was tested; for everything, and for every category. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProgressScreen(insight: Insight?, quizEvery: Int, back: () -> Unit, open: (String) -> Unit) = Page("Voortgang", back) {
    if (insight == null) return@Page
    if (insight.seen == 0) {
        Text("Hier zie je straks wat je hebt gezien en wat erin zit.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground)
        return@Page
    }
    Text("${insight.mastered}", style = MaterialTheme.typography.displayLarge, color = MaterialTheme.colorScheme.onBackground)
    Text(
        if (insight.mastered == 1) "feitje zit erin: gezien, en later in een quiz bewezen" else "feitjes zitten erin: gezien, en later in een quiz bewezen",
        style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground,
    )
    FlowRow(Modifier.padding(top = 18.dp), Arrangement.spacedBy(10.dp), Arrangement.spacedBy(10.dp)) {
        Stat("${insight.seen}", "gezien")
        Stat("${insight.claimed}", "keer wist je het al")
        if (insight.answers > 0) Stat("${(insight.answersRight * 100.0 / insight.answers).roundToInt()}%", "goed van ${insight.answers} antwoorden")
        if (insight.streak > 1) Stat("${insight.streak}", "dagen op rij")
    }
    if (quizEvery > 0) Text(
        if (insight.sinceQuiz >= quizEvery) "Je volgende quiz staat klaar." else "Nog ${facts(quizEvery - insight.sinceQuiz)} tot je volgende quiz.",
        Modifier.padding(top = 16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Group("Per onderwerp") {
        Legend()
        insight.categories.sortedByDescending { it.seen }.forEach { CategoryRow(it) { open(it.category.id) } }
    }
}

@Composable
private fun Stat(value: String, label: String) {
    Column(Modifier.clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surface).padding(horizontal = 16.dp, vertical = 12.dp).semantics(mergeDescendants = true) {}) {
        Text(value, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Legend() = FlowRow(Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 4.dp).clearAndSetSemantics {}, Arrangement.spacedBy(16.dp)) {
    listOf(extra.mastered to "Zit erin", extra.seen to "Gezien", MaterialTheme.colorScheme.surfaceVariant to "Nog niet gezien").forEach { (color, text) ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(10.dp).background(color, RoundedCornerShape(3.dp)))
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun CategoryRow(c: CategoryInsight, open: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = open).semantics(mergeDescendants = true) {}.padding(horizontal = 16.dp, vertical = 12.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        CategoryDot(c.category.id, 40.dp)
        Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(c.category.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                Text("${c.seen} van ${c.total}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Bar(c)
            val more = listOfNotNull(
                if (c.mastered > 0) "${c.mastered} ${if (c.mastered == 1) "zit" else "zitten"} erin" else null,
                if (c.claimed > 0) "${c.claimed} wist je al" else null,
            )
            if (more.isNotEmpty()) Text(more.joinToString(", "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The facts there are, from what is mastered through what was seen to what is still to come. */
@Composable
private fun Bar(c: CategoryInsight) {
    Row(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).clearAndSetSemantics {}, Arrangement.spacedBy(2.dp)) {
        val total = maxOf(1, c.total).toFloat()
        // Something is something: even one fact is visible.
        fun part(n: Int) = if (n == 0) 0f else maxOf(n / total, 0.015f)
        val mastered = part(c.mastered)
        val seen = part(c.seen - c.mastered)
        val rest = 1f - mastered - seen
        if (mastered > 0) Piece(mastered, extra.mastered)
        if (seen > 0) Piece(seen, extra.seen)
        if (rest > 0) Piece(rest, MaterialTheme.colorScheme.surfaceVariant)
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Piece(part: Float, color: Color) = Box(Modifier.weight(part).fillMaxHeight().background(color))

/** One category: the level, how far "wist ik al" holds up, and everything that was seen. */
@Composable
fun CategoryScreen(c: CategoryInsight?, seen: List<FactRow>, back: () -> Unit, look: (String) -> Unit) = Page(c?.category?.name.orEmpty(), back) {
    if (c == null) return@Page
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        CategoryDot(c.category.id, 56.dp)
        Column {
            Text("Niveau ${c.level} van 5", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
            Text("Zo moeilijk zijn de feitjes die nu bij je passen", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    Spacer(Modifier.height(16.dp))
    Bar(c)
    val mastery = c.mastery?.let { " Daarvan zit ${(it * 100).roundToInt()}% erin." }.orEmpty()
    Text("Je hebt ${c.seen} van de ${facts(c.total)} gezien.$mastery", Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onBackground)
    c.claimTrust?.let { trust ->
        val text = "Van wat je hier al wist, klopte ${c.claimsRight} van de ${c.claimsTested} keer in een quiz." +
            if (trust < 0.6) " Daarom telt “Wist ik al” hier wat minder mee voor je niveau." else ""
        Text(text, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onBackground)
    }
    if (seen.isNotEmpty()) Group("Wat je hebt gezien") {
        seen.forEach { row -> Item(row.fact.text, row.knowledge.label, onClick = { look(row.fact.id) }, leading = { State(row.knowledge) }) }
    }
}

@Composable
private fun State(k: Knowledge) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val (icon, tint) = when (k) {
        Knowledge.MASTERED -> R.drawable.ic_right to extra.right
        Knowledge.SHAKY -> R.drawable.ic_shaky to quiet
        Knowledge.MISSED -> R.drawable.ic_missed to extra.wrong
        Knowledge.CLAIMED -> R.drawable.ic_check to quiet
        else -> R.drawable.ic_seen to quiet
    }
    Picture(icon, tint = tint)
}

@Composable
fun <T> loaded(version: Any?, initial: T, load: suspend () -> T): T {
    val value by produceState(initial, version) { value = load() }
    return value
}
