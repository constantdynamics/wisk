# Keuzes

Per keuze: wat, waarom, en wat is afgevallen. De nieuwste onderaan.

## Opzet

**Naam en id.** De app heet Wisk en het `applicationId` is `nl.constantdynamics.wisk`. Dat id verandert nooit, anders is het voor
Android een andere app en raakt iedereen zijn voortgang kwijt.

**De regels staan los van Android.** `kern/` is pure Kotlin: het kiest, rekent en plant. Daardoor zijn er simulaties mee te doen die
duizenden feitjes lezen in een paar seconden, en kan Tep precies dezelfde regels gebruiken. Afgevallen: de regels in de app zelf.

**Gebeurtenissen zijn de enige waarheid.** De database heeft profielen, gebeurtenissen en de koppeling, meer niet. Niveau,
interesse en voortgang worden er elke keer uit berekend. Een beter rekenmodel werkt zo met terugwerkende kracht, en twee
apparaten samenvoegen is niet meer dan twee lijsten bij elkaar. Afgevallen: scores opslaan en bijwerken.

**Terugnemen is ook een gebeurtenis.** *Vorige* na *Wist ik al* of *Iets anders* schrijft een `UNDO` erbij. Er verdwijnt nooit iets.
Dat je dieper of breder ging, blijft wel staan: dat vond je echt leuk.

**De feitjes zitten als één bestand in de app.** `feitjes.json` is nog geen megabyte en in een oogwenk gelezen, achter de interface
`FactSource`. Later kan er een andere bron achter. Afgevallen: een tweede database voor de inhoud, met eigen migraties.

**Geen Hilt, Navigation Compose of ViewModel per scherm.** Er is één `WiskStore` met één toestand en een handvol schermen. Dat is
minder code en makkelijker te testen. Afgevallen: de gebruikelijke lagen, die hier niets oplossen.

**Nederlandse teksten staan in de code.** Er is één taal. Komt er ooit een tweede bij, dan verhuizen ze naar `strings.xml`.

## Kiezen wat je krijgt

**Niveau als schaakrating.** Elk onderwerp heeft een Elo-getal, elk feitje ook (uit de moeilijkheid). Het verschil geeft de kans dat
je het al weet, en Wisk mikt op feitjes die net nieuw zijn. Een goed antwoord telt mee met aftrek van de gokkans.

***Wist ik al* wordt gewogen.** Hoe vaak bleek het bij een vraag ook echt zo? Wie altijd ja zegt, telt minder zwaar.

***Iets anders* is niet hetzelfde als niet leuk.** Het telt zwaarder naarmate je het zelden doet, en het vlakt af. Wie er altijd mee
doorbladert, zegt er niets mee.

**Een onderwerp verdwijnt nooit helemaal.** Eén op de acht feitjes komt uit een onderwerp dat je weinig zag. Onderwerpen die je bij het
begin niet koos, krijg je alleen via *Breder*.

**Herhalen met vaste stappen:** na 1, 4, 10, 25, 60 en 150 dagen. Twee keer goed met tijd ertussen is *beheerst*; antwoorden binnen
twaalf uur tellen als één keer. Afgevallen: FSRS en SM-2, die vragen hoe moeilijk iets voelde. Die vraag past niet bij deze app.

**Schatten telt als goed binnen 8 procent van de schuif.** Eerst gold 10 procent van het antwoord, maar dan was elk jaartal
goed. Het midden van de schuif mag nooit bijna goed zijn; dat controleert `tools/content.mjs`.

**Alle gewichten staan in `Weights.kt`** en zijn afgesteld met gesimuleerde lezers (`SimulationTest`). In de app zie je achter zeven tikken
op het versienummer hoe het laatste feitje is gekozen.

## Vragen

**De quiz dringt zich niet op.** Na 100 feitjes ligt hij klaar. Stel je hem uit, dan blijft er één stille regel staan, en na een half uur
weg komt hij opnieuw langs. Instelbaar op 25, 50, 100, 200 of uit.

**De toon is rustig.** Bij een fout antwoord staat wat het wel is, zonder uitroeptekens of straf. Kinderen krijgen iets
uitbundiger woorden dan volwassenen.

**In de uitslag staat per vraag het goede antwoord.** Eerst stond er het feitje, maar gaan er drie vragen over hetzelfde feitje, dan staat er
drie keer hetzelfde.

## Schermen

**Een kleur per onderwerp.** Het feitje staat op een vlak in de kleur van zijn onderwerp, elke stap dieper of breder iets
donkerder, met de weg ernaartoe erboven. Zo zie je zonder uitleg waar je bent.

**_Vorige_ gaat stap voor stap terug, zo ver als je kwam.** Eerst nam de knop alleen de laatste keuze terug en verdween hij daarna, terwijl er
nog een weg terug was. Na vragen over een feitje kom je bij een nieuw feitje, en ook dan brengt *Vorige* je terug.

**Geen vegen.** Vijf keuzes passen niet op vier richtingen, en vegen is voor TalkBack en voor kinderen lastig. Er zijn alleen knoppen.

**Een tik hoort bij één feitje.** Elke tik weet voor welk feitje hij was, dus een dubbele tik slaat nooit het volgende over.

**Gabarito voor de koppen, Figtree om te lezen.** Atkinson Hyperlegible viel af door de streep in de nul, die in grote getallen op een
rare 8 lijkt.

## Feitjes

**De 300 feitjes van Feitjeskeizer zijn de basis.** Ze zijn herschreven, en kregen 711 feitjes die dieper gaan, verbanden met andere
onderwerpen en 2312 vragen.

**Wikipedia is de bron, en het bewijs is na te zoeken.** Bij elk feitje staan stukjes tekst die op de bronpagina moeten staan;
`tools/content.mjs bron` zoekt ze allemaal op. Daarna zijn alle feitjes nog eens met een frisse blik nagelopen. Een kwart is toen
aangescherpt, meestal omdat iets te stellig was of omdat een fout antwoord ook goed kon zijn.

**Zware onderwerpen pas vanaf 12 jaar.** Elk feitje heeft een leeftijd; geweld, de dood en drank krijgen 12 of hoger. Kinderen krijgen die niet,
ook niet via *Dieper* of *Breder*.

## Je gegevens

**Een back-up is een leesbaar bestand.** Terugzetten vult aan en wist niets. De sleutel van de koppeling met Tep zit er niet in: wie het bestand
heeft, kan niet meelezen.

**De automatische back-up van Android gaat alleen versleuteld naar de cloud.** Lukt dat niet op een toestel, dan gaat hij niet.

**De app zoekt zelf niet naar nieuwe versies.** Internet is er alleen voor Tep. Nieuwe versies komen als APK.

**De sleutel om te ondertekenen staat in de privé-repository `tep`.** Deze repository is openbaar. Zo is hij in elke bouwomgeving
beschikbaar en toch niet te vinden.

**Geen GitHub Actions.** Bouwen en testen gebeurt lokaal. Er staat geen enkele workflow in deze repository.

## Tep

**Tep heeft alles zelf.** De tablet heeft een kopie van `kern/` met alle feitjes, en werkt dus zonder telefoon. Koppelen is een keuze.
Afgevallen: de telefoon feitjes laten klaarzetten; dan staat de tablet stil als de telefoon uit is.

**Eén profiel per koppeling.** Wat op Tep gebeurt telt voor het profiel dat je koos. Ontkoppel je, dan begint de tablet opnieuw, zodat
de kennis van de een nooit bij de ander belandt.

**Op Tep telt een feitje pas als gezien na een tik.** Een tablet laat zijn schermen de hele dag zien, ook aan een lege kamer.

**Op Tep komt geen automatische quiz.** Hij hoort bij rustig zitten met je telefoon. Vragen over het feitje dat er staat, kan wel.
