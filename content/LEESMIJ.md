# De feitjes van Wisk

Wisk is een app voor kinderen, scholieren en volwassenen. Hij laat steeds één feitje zien, en je kiest: *Wist ik al*,
*Dieper*, *Breder*, *Stel me vragen* of *Iets anders*. Een feitje dat niet klopt is het ergste wat er in kan staan.

`content/*.jsonl` heeft één feitje per regel. `content/categorieen.json` heeft de categorieën en hun onderwerpen.

## Een hoofdfeitje

```json
{"id":"1","cat":"dieren","topic":"zee- en waterdieren","d":2,"age":6,"text":"Een octopus heeft drie harten en blauw bloed.","why":"Twee harten pompen bloed door de kieuwen, het derde door de rest van het lichaam. Het bloed is blauw doordat er koper in zit in plaats van ijzer.","src":"en:Octopus","ev":["three hearts","copper"],"checked":"2026-12-31","broader":[["57","een ander dier met een vreemd lijf"],["130","wat koper nog meer kan"]],"q":[["mc","Hoeveel harten heeft een octopus?","Drie","Eén","Twee","Negen"],["tf","Het bloed van een octopus is rood, net als dat van ons.",false],["mc","Waardoor is octopusbloed blauw?","Door koper","Door inkt","Door zout water","Door algen"]]}
```

- **id**: een getal, en voor een feitje dat dieper gaat hetzelfde getal met een letter: `1a`, `1b`, `1c`. Een id verandert
  nooit en wordt nooit hergebruikt: de voortgang van mensen hangt eraan.
- **cat, topic**: precies zoals in `categorieen.json`.
- **d**: moeilijkheid. 1 = weet bijna iedereen, 2 = velen, 3 = de helft misschien, 4 = weinigen, 5 = alleen kenners.
- **age**: vanaf welke leeftijd het te begrijpen en geschikt is (6 tot 16). De meeste zijn 6, 8 of 10. Zet 12 of hoger bij
  oorlog, dood, geweld, drank, of als je er voorkennis voor nodig hebt.
- **text**: het feitje. Hooguit 150 tekens, liefst onder de 110. Leuk en te begrijpen zonder de rest.
- **why**: een of twee zinnen meer: waarom, hoe, hoeveel. Hooguit 260 tekens.
- **src**: een pagina van Wikipedia die er zelf over gaat (`en:Octopus`, `nl:Hunebed`).
- **ev**: reguliere expressies die samen laten zien dat álles in `text` en `why` klopt: elk getal, elke naam, elk jaar.
  Hoofdletters tellen niet. Met `en:Andere pagina=regex` zoekt hij op een andere pagina.
- **checked**: de dag waarop je het feitje naast de bron hebt gelegd.
- **broader** (alleen hoofdfeitjes): 2 of 3 andere hoofdfeitjes, met in een paar woorden (hooguit 60 tekens) het verband.
  Minstens één uit een andere categorie. Het verband moet echt zijn: hetzelfde verschijnsel, dezelfde tijd, dezelfde plek,
  dezelfde persoon, een tegenvoorbeeld, een toepassing. De lezer ziet het verband boven het volgende feitje staan, dus
  schrijf het voor hem: "ook uit de tijd van de farao's", niet "zelfde thema".
- **q**: minstens twee vragen, waarvan minstens één meerkeuze.

## Dieper

Bij elk hoofdfeitje horen 2 of 3 feitjes die er **dieper** op ingaan (`1a`, `1b`, `1c`): zelfde velden, zonder `broader`.
Dieper is over precies hetzelfde onderwerp: hoe werkt het, waarom, wie ontdekte het, wat gaat er mis. Een dieper-feitje
is een volwaardig feitje: iemand kan het later los tegenkomen, dus noem altijd waar het over gaat ("Een octopus…", niet
"Hij…"), en herhaal het hoofdfeitje niet. Meestal is het iets moeilijker (`d` één hoger).

## Vragen

- `["mc", vraag, goed, fout, fout, fout]`, `["tf", bewering, true|false]`, `["est", vraag, antwoord, min, max, eenheid]`.
  De app husselt de antwoorden.
- **Wie het feitje (`text` + `why`) las, moet het antwoord weten.** Vraag nooit iets wat er niet staat.
- De vraag moet los te begrijpen zijn, weken later, tussen andere vragen. Dus geen "hij" of "dit".
- Foute antwoorden zijn geloofwaardig, van hetzelfde soort en ongeveer even lang als het goede, en echt fout. Geen
  grapjes, geen "alle bovenstaande", geen twee antwoorden die allebei verdedigbaar zijn.
- De twee vragen gaan liefst over iets anders, of vragen hetzelfde van de andere kant.
- Van de beweringen is ongeveer de helft niet waar. Een bewering die niet waar is, wordt door het feitje weerlegd.
- Een schatvraag alleen bij een getal dat leuk is om te schatten, met ruime grenzen en het antwoord niet in het midden.
- Na het antwoord laat de app het feitje als uitleg zien. Is dat niet genoeg, zet dan één zin als laatste veld erbij.

## Toon

- Gewoon, levendig Nederlands dat een kind van tien kan volgen en waar een volwassene niet van zucht. Korte zinnen.
- Geen uitroeptekens, clickbait, "wist je dat", emoji of gedachtestrepen (— of –).
- Getallen die kunnen veranderen altijd met jaartal ("In 2024 …"). Liever helemaal geen records van nu.
- Is iets omstreden of een legende, zeg dat dan in het feitje zelf ("volgens een legende", "onderzoekers zijn het oneens").
- Geen politiek van nu, niets over levende privépersonen, geen ziekte of dood als grap.
- Pas op voor bekende broodjeaapverhalen. Twijfel je, laat het dan weg.

## Nakijken

```bash
node tools/content.mjs check content/dieren.jsonl
```

kijkt naar de vorm, en

```bash
node tools/content.mjs bron content/dieren.jsonl --toon
```

zoekt het bewijs op de pagina's op en laat de woorden eromheen zien. Een gevonden woord is nog geen bewijs: lees of de bron
het echt zegt. Klopt het niet, verander dan het feitje, nooit alleen het bewijs.
