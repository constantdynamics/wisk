# Wisk

Elke keer één feitje, en jij kiest hoe het verdergaat. Een app voor Android (vanaf 8.0) voor kinderen, scholieren en volwassenen.

| | | | |
|---|---|---|---|
| ![Een feitje met de vijf keuzes](docs/screenshots/feitje.png) | ![Breder: een feitje dat ermee te maken heeft](docs/screenshots/breder.png) | ![Een vraag, met uitleg](docs/screenshots/vraag.png) | ![Je voortgang per onderwerp](docs/screenshots/voortgang.png) |

- **Wist ik al**, **Dieper**, **Breder**, **Stel me vragen hierover** of **Vertel me iets anders**: ook bij een dieper of breder feitje,
  en met *Vorige* kom je altijd terug.
- Wisk leert wat je weet en wat je leuk vindt, en zoekt daar het volgende feitje bij. Wat je lang niet zag, komt terug als vraag.
- Na elke 100 feitjes ligt er een quiz klaar (instelbaar). Alleen over wat je hebt gezien.
- Meer mensen op één telefoon: elk een eigen profiel, met een eigen leeftijd en eigen onderwerpen.
- 300 hoofdfeitjes en 711 die dieper gaan, elk met een bron en minstens twee vragen.
- Werkt helemaal zonder internet. Geen reclame, geen account, niets dat meekijkt. Alleen als je een profiel deelt met
  [Tep](#tep) gaat er iets over internet, en dan versleuteld.

Wat er per versie nieuw is, staat in [CHANGELOG.md](CHANGELOG.md). Waarom dingen zijn zoals ze zijn, staat in
[DECISIONS.md](DECISIONS.md).

## Hoe het in elkaar zit

- `kern/`: pure Kotlin, zonder Android. De feitjes (`Catalog`, achter `FactSource`), wat iemand weet en leuk vindt (`Model`), het
  volgende feitje kiezen (`Picker`), quizzen (`Quiz`), de toon (`Tone`) en de documenten voor Tep (`Docs`). Alle gewichten staan
  in `Weights.kt`.
- `app/`: de schermen (Jetpack Compose), de database (Room), back-up, herinnering en de koppeling.
- `content/`: de feitjes als tekst, één per regel. Hoe je er een schrijft staat in [content/LEESMIJ.md](content/LEESMIJ.md).
- `tools/`: `content.mjs` controleert en bouwt de feitjes, `naar-tep.sh` zet de kern over naar Tep.

**Alles wat iemand doet is een gebeurtenis** (gezien, wist ik al, dieper, antwoord goed of fout, en zo verder). Die lijst is de
enige waarheid: niveau, interesse en voortgang worden er elke keer uit berekend. Een beter rekenmodel werkt daardoor meteen
ook voor alles wat er al was.

## Feitjes toevoegen of verbeteren

```bash
node tools/content.mjs check
```

```bash
node tools/content.mjs bron
```

```bash
node tools/content.mjs
```

De eerste controleert de vorm (lengte, vragen, verbanden, dubbele feitjes), de tweede zoekt elk bewijs op in de bron, en de
derde schrijft `kern/src/main/resources/wisk/feitjes.json`, het bestand dat in de app zit. Een id verandert nooit en wordt nooit
hergebruikt: de voortgang van mensen hangt eraan. `ContentTest` controleert hetzelfde nog eens op wat er echt in de app zit.

## Bouwen

Nodig: JDK 21 en de Android SDK (platform 37). Er draait niets op GitHub Actions: bouwen en testen gebeurt lokaal.

```bash
./gradlew :kern:test :app:testDebugUnitTest
```

```bash
./gradlew :app:testDebugUnitTest -Pshots
```

```bash
./gradlew :app:assembleRelease
```

De tweede tekent ook alle schermen, in `app/build/shots`. De APK komt in `app/build/outputs/apk/release/`.

### Ondertekenen

Elke APK krijgt dezelfde sleutel, anders weigert Android hem als update en ben je je voortgang kwijt. Deze repository is openbaar,
dus de sleutel staat hier niet: hij staat in de privé-repository `tep`, in `sleutels/wisk/`. Zet in de hoofdmap een
`keystore.properties` (git slaat hem over):

```
storeFile=/pad/naar/tep/sleutels/wisk/wisk.jks
storePassword=…
keyAlias=wisk
keyPassword=…
```

Zonder dat bestand krijgt een release de testsleutel: handig om te proberen, nooit om uit te delen. Controleer voor je deelt:

```bash
$ANDROID_HOME/build-tools/36.0.0/apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
```

SHA-256 van het certificaat:
`6ad3aea4fee6435cc599b9e5690f6eaae030d536ba8b8aa86252cfb50d0ee700`

### Een nieuwe versie

1. Verhoog `wiskVersionName` in `app/build.gradle.kts`; het versienummer voor Android volgt daaruit.
2. Schrijf in `CHANGELOG.md` wat er nieuw is, in gewone taal.
3. Is de database veranderd? Dan een `Migration` met een test, en `app/schemas/` meesturen. Nooit een destructieve migratie.
4. Is `kern/` of de vormgeving veranderd? Zet het over met `tools/naar-tep.sh <map van Tep>`.

`applicationId` is `nl.constantdynamics.wisk` en verandert nooit.

## Tep

[Tep](https://github.com/constantdynamics/tep) is een dashboard op een tablet. Wisk heeft er een eigen scherm: hetzelfde feitje met
dezelfde vijf keuzes, vanaf Tep 1.50.0. Dat werkt ook zonder telefoon. Koppel je een profiel (*Instellingen* → *Delen met Tep*),
dan houden de twee samen bij wat dat profiel weet. Het gaat end-to-end versleuteld via de server van Tep, die er niets van kan
lezen.

## Licenties

Letters: Gabarito en Figtree (SIL Open Font License 1.1). Pictogrammen: Phosphor Icons (MIT). De teksten staan in `licenses/`. De
feitjes zijn zelf geschreven, met Wikipedia als bron.
