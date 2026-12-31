package nl.constantdynamics.wisk.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import nl.constantdynamics.wisk.R
import nl.constantdynamics.wisk.kern.QuizRun
import nl.constantdynamics.wisk.kern.QuizStep
import nl.constantdynamics.wisk.kern.AgeGroup
import nl.constantdynamics.wisk.kern.Asked
import nl.constantdynamics.wisk.kern.Catalog
import nl.constantdynamics.wisk.kern.Context
import nl.constantdynamics.wisk.kern.Quiz
import nl.constantdynamics.wisk.kern.Tone

/** One question at a time; after an answer the right one, why, and the way back to the fact. */
@Composable
fun QuizScreen(run: QuizRun, catalog: Catalog, age: AgeGroup, answer: (Boolean) -> Unit, next: () -> Unit, close: () -> Unit, look: (String) -> Unit) {
    if (run.done) {
        Result(run, age, close, look)
        return
    }
    val step = run.current ?: return
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safe(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.widthIn(max = ReadingWidth).fillMaxWidth().padding(start = 8.dp, end = 20.dp, top = 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            RoundButton(R.drawable.ic_close, "Stoppen met de quiz", close)
            Steps(run, Modifier.weight(1f))
        }
        val scroll = rememberScrollState()
        // The explanation comes in under the answers: on a small screen it would be out of sight.
        LaunchedEffect(step.ok, run.at) { if (step.ok != null) scroll.animateScrollTo(scroll.maxValue) else scroll.scrollTo(0) }
        Column(Modifier.weight(1f).verticalScroll(scroll).widthIn(max = ReadingWidth).fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 16.dp)) {
            val look = CategoryLook.of(step.fact.category)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Picture(look.icon, size = 20.dp, tint = look.mark(extra.dark))
                Text(catalog.category(step.fact.category)?.name.orEmpty(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(step.asked.question.text, Modifier.padding(top = 12.dp, bottom = 22.dp).semantics { heading(); liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onBackground)
            key(run.at) {
                when (val a = step.asked) {
                    is Asked.Choice -> {
                        var chosen by rememberSaveable { mutableStateOf<Int?>(null) }
                        Options(a.options, a.right, chosen, step.ok != null) { chosen = it; answer(it == a.right) }
                    }
                    is Asked.TrueFalse -> {
                        var chosen by rememberSaveable { mutableStateOf<Int?>(null) }
                        Options(listOf("Waar", "Niet waar"), if (a.question.answer) 0 else 1, chosen, step.ok != null) { chosen = it; answer((it == 0) == a.question.answer) }
                    }
                    is Asked.Estimate -> Guess(a, step.ok) { answer(Quiz.close(a.question, it)) }
                }
            }
            if (step.ok != null) Why(step, age, run.at) { look(step.fact.id) }
        }
        if (step.ok != null) Box(Modifier.widthIn(max = ReadingWidth).fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
            BigButton(if (run.at + 1 == run.steps.size) "Bekijk de uitslag" else "Volgende vraag", next)
        }
    }
}

/** A piece for every question: right, wrong, or still to come. */
@Composable
private fun Steps(run: QuizRun, modifier: Modifier) {
    Row(modifier.semantics { contentDescription = "Vraag ${run.at + 1} van ${run.steps.size}" }, Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        run.steps.forEachIndexed { i, s ->
            val color = when {
                s.ok == true -> extra.right
                s.ok == false -> extra.wrong
                i == run.at -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.outlineVariant
            }
            Box(Modifier.weight(1f).height(if (i == run.at) 8.dp else 5.dp).background(color, CircleShape))
        }
        Text("${run.at + 1}/${run.steps.size}", Modifier.padding(start = 8.dp).clearAndSetSemantics {}, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Options(options: List<String>, right: Int, chosen: Int?, done: Boolean, onChoose: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        options.forEachIndexed { i, text ->
            val good = done && i == right
            val bad = done && i == chosen && i != right
            val fill = if (good) extra.rightFill else if (bad) extra.wrongFill else MaterialTheme.colorScheme.surface
            val edge = if (good) extra.right else if (bad) extra.wrong else MaterialTheme.colorScheme.outlineVariant
            Row(
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(fill).border(if (good || bad) 2.dp else 1.dp, edge, MaterialTheme.shapes.medium)
                    .clickable(!done, role = Role.Button) { onChoose(i) }.heightIn(min = 60.dp).padding(horizontal = 18.dp, vertical = 14.dp)
                    .semantics(mergeDescendants = true) { if (good) stateDescription = "Het goede antwoord" else if (bad) stateDescription = "Jouw antwoord, dat klopte niet" },
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = if (done && !good && !bad) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                if (good) Picture(R.drawable.ic_right, tint = extra.right) else if (bad) Picture(R.drawable.ic_wrong, tint = extra.wrong)
            }
        }
    }
}

@Composable
private fun Guess(asked: Asked.Estimate, ok: Boolean?, onGuess: (Double) -> Unit) {
    val q = asked.question
    var value by rememberSaveable { mutableDoubleStateOf(asked.at(0.5)) }
    fun place(v: Double) = ((v - q.min) / (q.max - q.min)).toFloat()
    val done = ok != null
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(asked.show(value), Modifier.fillMaxWidth().padding(bottom = 8.dp), style = MaterialTheme.typography.displaySmall, textAlign = TextAlign.Center, color = if (ok == true) extra.right else if (ok == false) extra.wrong else MaterialTheme.colorScheme.onBackground)
        Row(verticalAlignment = Alignment.CenterVertically) {
            RoundButton(R.drawable.ic_minus, "Iets minder", { if (!done) value = asked.nudge(value, up = false) })
            Slider(
                place(value), { value = asked.at(it.toDouble()) },
                Modifier.weight(1f).padding(horizontal = 4.dp).semantics { contentDescription = "Je schatting"; stateDescription = asked.show(value) }, enabled = !done,
            )
            RoundButton(R.drawable.ic_plus, "Iets meer", { if (!done) value = asked.nudge(value, up = true) })
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp).clearAndSetSemantics {}) {
            Text(asked.show(q.min), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(asked.show(q.max), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End)
        }
        Spacer(Modifier.height(20.dp))
        if (done) Row(
            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(extra.rightFill).border(2.dp, extra.right, MaterialTheme.shapes.medium).padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Het is ${asked.show(q.answer)}", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            Picture(R.drawable.ic_right, tint = extra.right)
        } else BigButton("Dit is mijn schatting", { onGuess(value) })
    }
}

@Composable
private fun Why(step: QuizStep, age: AgeGroup, n: Int, look: () -> Unit) {
    val ok = step.ok == true
    Column(Modifier.padding(top = 22.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
        val tone = if (step.asked is Asked.Estimate && ok) (if (age == AgeGroup.CHILD) "Goed geschat!" else "Goed geschat.") else Tone.answer(ok, age, n)
        Text(tone, style = MaterialTheme.typography.titleLarge, color = if (ok) extra.right else extra.wrong)
        val explanation = step.asked.question.explanation
        Text(explanation ?: step.fact.text, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground)
        // The question can be about the fact or about its explanation: together they always hold the answer.
        if (explanation == null) Text(step.fact.why, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Link("Bekijk het feitje", flush = true, onClick = look)
}

@Composable
private fun Result(run: QuizRun, age: AgeGroup, close: () -> Unit, look: (String) -> Unit) = Page("Uitslag", null, footer = { BigButton("Verder met feitjes", close) }) {
    Text("${run.right} van de ${run.steps.size}", Modifier.semantics { heading() }, style = MaterialTheme.typography.displayMedium, color = MaterialTheme.colorScheme.onBackground)
    Text(Tone.result(run.right, run.steps.size, age), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground)
    if (run.context == Context.AUTO) Text("Over een tijdje staat de volgende quiz klaar.", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Group("Je antwoorden") {
        run.steps.forEach { s ->
            Item(s.asked.question.text, s.asked.answer, onClick = { look(s.fact.id) }, leading = {
                Picture(if (s.ok == true) R.drawable.ic_right else R.drawable.ic_wrong, tint = if (s.ok == true) extra.right else extra.wrong, label = if (s.ok == true) "Goed" else "Fout")
            })
        }
    }
}

/** Looking a fact up again, from a quiz or a list: to read, without the choices. */
@Composable
fun LookScreen(id: String, catalog: Catalog, back: () -> Unit) {
    val fact = catalog[id] ?: return
    Column(Modifier.fillMaxSize().background(CategoryLook.of(fact.category).field(0, extra.dark)).safe(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) { RoundButton(R.drawable.ic_back, "Terug", back, tint = Color.White) }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).widthIn(max = ReadingWidth).fillMaxWidth().padding(24.dp)) { FactText(fact, catalog) }
    }
}
