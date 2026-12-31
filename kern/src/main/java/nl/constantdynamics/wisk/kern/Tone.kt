package nl.constantdynamics.wisk.kern

/** What the app says after an answer. A wrong one is something you know from now on, never a failure. */
object Tone {
    /** [n] is a number that differs from question to question, so it does not say the same thing every time. */
    fun answer(ok: Boolean, age: AgeGroup, n: Int): String {
        val lines = when {
            ok && age == AgeGroup.CHILD -> listOf("Goed zo!", "Ja, helemaal goed!", "Knap van je!", "Precies!")
            ok -> listOf("Klopt.", "Goed.", "Precies.", "Helemaal goed.")
            age == AgeGroup.CHILD -> listOf("Goed geprobeerd!", "Bijna! Nu weet je het.", "Moeilijke vraag, hè?")
            else -> listOf("Net niet.", "Niet deze keer.", "Nu weet je het.")
        }
        return lines[Math.floorMod(n, lines.size)]
    }

    fun result(right: Int, all: Int, age: AgeGroup): String = when {
        right == all -> if (age == AgeGroup.CHILD) "Alles goed. Wat weet jij veel!" else "Alles goed."
        right * 10 >= all * 7 -> "Dat zit er goed in."
        right * 2 >= all -> "Je bent op weg. Wat je miste, komt later terug."
        else -> "Wat je miste, komt later terug. Zo blijft het hangen."
    }
}
