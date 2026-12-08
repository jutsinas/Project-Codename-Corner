<div align="center">

<img src="app/src/main/res/drawable/img_auth_hero_1796511546195.jpg" alt="Trasa — Tamsus naktinis autosporto žemėlapis" width="100%" />

# TRASA

**Socialinis vairuotojų žemėlapis: draugai gyvai, kelio bei sektoriniai radarai, automobilių garažas, susitikimai ir Android Auto.**

[![Android](https://img.shields.io/badge/Android-7.0%2B%20(API%2024--36)-3DDC84?style=for-the-badge&logo=android&logoColor=090B10)](https://developer.android.com/)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.4-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-CCFF00?style=for-the-badge&logo=jetpackcompose&logoColor=090B10)](https://developer.android.com/compose)
[![Firebase](https://img.shields.io/badge/Firebase-Firestore%20%26%20Auth-FFB020?style=for-the-badge&logo=firebase&logoColor=090B10)](https://firebase.google.com/)
[![OpenStreetMap](https://img.shields.io/badge/OpenStreetMap-Keyless%20Dark-00E5FF?style=for-the-badge&logo=openstreetmap&logoColor=090B10)](https://www.openstreetmap.org/)
[![Android Auto](https://img.shields.io/badge/Android%20Auto-Car%20App%20Library-22E58A?style=for-the-badge&logo=androidauto&logoColor=090B10)](https://developer.android.com/training/cars)

[Pagrindinės funkcijos](#-pagrindinės-funkcijos) •
[Dizaino sistema](#-dizaino-sistema-dark-night-motorsport) •
[Ekrano nuotraukos](#-ekrano-nuotraukos) •
[Technologijos](#-technologijos-ir-paleidimas) •
[Roadmap](#-tolimesni-planai-roadmap)

</div>

---

## Apie „TRASA“

**TRASA** sujungia realaus laiko kelio įspėjimus, Waze tipo važiavimo režimą, tikslų vidutinio (sektorinio) greičio matavimą su kryptimis, automatines kelio greičio ribas, automobilių paslaugas (plovyklas, degalines, aikšteles) ir lietuvišką automobilių entuziastų bendruomenę vienoje tamsaus naktinio autosporto sąsajoje.

Stebėk tik patvirtintų draugų lokacijas žemėlapyje, vienu paspaudimu pranešk apie kelyje esančius objektus visiems vairuotojams, dalinkis automobilių akimirkomis su integruota kamera, organizuok susitikimus (*Meets*) ir naudokis svarbiausia informacija tiesiogiai **Android Auto** automobilio ekrane.

---

## Pagrindinės funkcijos

### Žemėlapis, kelio įspėjimai ir oficialūs KTVIS matuokliai
- **Tamsus OpenStreetMap žemėlapis be API raktų** — naktiniam važiavimui pritaikyta spalvų schema su aiškiais keliais ir ryškiais žymekliais.
- **Pranešimas vienu paspaudimu** — pasirinkus objektą (*Fotoaparatas*, *Policija*, *Šviesos ženklas*, *Pavojus kelyje*, *Patikra / Reidas*), pranešimas iškart paskelbiamas visiems vairuotojams. Bendruomenė gali realiuoju laiku patvirtinti („Dar stovi“) arba atšaukti („Nebėra“).
- **Oficiali Lietuvos KTVIS (*Via Lietuva*) integracija** — tiesioginis stacionarių greičio matuoklių ir sektorinių atkarpų įkėlimas iš viešojo `gis.ktvis.lt` ArcGIS portalo (valdomas mygtuku **KTVIS** žemėlapio viršuje).
- **Išmanus spidometras** — apačioje kairėje rodomas dabartinis greitis ir maksimalus leidžiamas greitis; jį viršijus, viršuje dešinėje iššoka ryškus viršijimo indikatorius.

### Sektorinis (vidutinio greičio) matavimas
- **Realus GPS posūkių įrašymas** — paspaudus *Pranešti → Sektorinis matuoklis*, pradžia iškart pažymima dabartinėje GPS vietoje, važiuojant automatiškai fiksuojami tarpiniai kelio posūkių taškai (kreiva trajektorija, o ne tiesi linija), o paspaudus **Baigti** sektorius užbaigiamas dabartinėje GPS pozicijoje.
- **Gyvas vidutinio greičio HUD** — važiuojant per sektorių rodomas dabartinis greitis, dabartinis vidutinis greitis, likęs atstumas ir spalvinis įspėjimas:
  - 🟢 **Žalia** — vidutinis greitis neviršija ribos.
  - 🟡 **Geltona** — riba viršyta iki **+10 km/h**.
  - 🔴🔵 **Mirksinti raudona / mėlyna** — pavojingas viršijimas **> +10 km/h** (ekrano kraštai mirksi perspėdami vairuotoją).
- **Sektoriaus pabaigos suvestinė** — pravažiavus visą atkarpą parodomas galutinis vidutinis greitis su atitinkama spalvine indikacija.

### Draugai, privatumas ir pokalbiai
- **Griežtas privatumo modelis** — kelio įspėjimai matomi visiems vairuotojams, tačiau tavo gyva lokacija dalinamasi **tik su patvirtintais draugais** (su greitu perjungimu *Gyvai* / *Nematomas*).
- **Realaus laiko būsenos** — prie kiekvieno draugo rodoma: `Kelyje • 74 km/h`, `Spote • <pavadinimas>` arba `Garaže`.
- **Instagram stiliaus vairuotojų profiliai** — profilio nuotrauka, statistika (*Postai / Automobiliai / kW*), draugo garažo kortelės ir 3 stulpelių kvadratinių nuotraukų tinklelis.
- **Tiesioginis draugų pokalbis (Chat)** — realaus laiko žinutės ir nuotraukų siuntimas iš vidinės kameros ar galerijos.

### Postai su integruota CameraX kamera
- **Atskira „Postai“ skiltis** — visų vairuotojų vieši ir draugų pasidalinti automobilių kadrai viename sraute.
- **Vidinė kamera programėlėje** — fotografavimas vyksta tiesiogiai „Trasa“ viduje (be perėjimo į išorinę kameros programėlę).
- **Lankstus skelbimas** — po nufotografavimo pasirenkamas matomumas (*Viešai visiems* arba *Tik draugams*) ir kuris automobilis buvo nufotografuotas.
- **Patinka ir komentarai** — realaus laiko paspaudimai „Patinka“ ir pokalbiai komentaruose po kiekvienu postu.

### Garažas ir išsami automobilio peržiūra
- **Techniniai duomenys** — markė, modelis, metai, galia kilovatais (**kW**), variklio tūris (pvz., `2.0 L`, `3.0 L`, `EV`), kėbulo tipas, valstybinis numeris ir žymeklio spalva žemėlapyje.
- **Struktūrizuotos modifikacijos ir aprašymas** — atskirai pridedami modifikacijų elementai (*Stage 1/2*, *Išmetimas*, *Pakaba*, *Ratlankiai*, *Stabdžiai* ar pasirinktiniai) bei bendras projekto aprašymas po jais.
- **Išsamus automobilio langas** — paspaudus ant bet kurio automobilio garaže ar draugo profilyje, atsidaro pilna jo specifikacijų kortelė kartu su **susijusių nuotraukų galerija**.

### Automobilių susitikimai (Meets / Spotai) ir Android Auto
- **Susitikimų kūrimas** — patogus datos ir laiko parinkiklis (numatyta šiandien + 1 val.), vietos pasirinkimas pagal dabartinę GPS padėtį arba tašką žemėlapyje, dalyvavimo (*RSVP*) ir „Aš spote!“ žymėjimasis bei galimybė ištrinti savo sukurtą susitikimą.
- **Android Auto integracija** — pritaikyta automobilio ekrano sąsaja su aktyviu sektorinio greičio sekimu, netoliese esančiais kelio pranešimais, draugų būsenomis ir greito pranešimo mygtukais (*Policija*, *Radaras*).

---

## Dizaino sistema („Dark Night Motorsport“)

Programėlės vizualinė kalba sukurta naktiniam vairavimui — gilūs tamsaus asfalto ir anglies pluošto paviršiai užtikrina, kad ekranas neakintų tamsoje, o funkciniai akcentai leidžia per akimirką atskirti greitį, pavojus ir draugus.

### Spalvų paletė

| Paskirtis | Pavadinimas | HEX | Spalva |
| :--- | :--- | :---: | :---: |
| Pagrindinis fonas | **Asphalt Black** | `#090B10` | ![#090B10](https://img.shields.io/badge/%20-090B10?style=flat-square&color=090B10) |
| Kortelės ir navigacija | **Carbon Surface** | `#121620` | ![#121620](https://img.shields.io/badge/%20-121620?style=flat-square&color=121620) |
| Pagrindinis veiksmas / spidometras | **Acid Lime** | `#CCFF00` | ![#CCFF00](https://img.shields.io/badge/%20-CCFF00?style=flat-square&color=CCFF00) |
| Draugai, Meets ir komentarai | **Nitro Cyan** | `#00E5FF` | ![#00E5FF](https://img.shields.io/badge/%20-00E5FF?style=flat-square&color=00E5FF) |
| Saugus vidutinis greitis | **Sector Safe Green** | `#22E58A` | ![#22E58A](https://img.shields.io/badge/%20-22E58A?style=flat-square&color=22E58A) |
| Radarai ir įspėjimas (≤ +10 km/h) | **Amber Flash** | `#FFB020` | ![#FFB020](https://img.shields.io/badge/%20-FFB020?style=flat-square&color=FFB020) |
| Pavojus (> +10 km/h) / mirksėjimas | **Radar Crimson & Police Blue** | `#FF3B4E` / `#1A7BFF` | ![#FF3B4E](https://img.shields.io/badge/%20-FF3B4E?style=flat-square&color=FF3B4E) ![#1A7BFF](https://img.shields.io/badge/%20-1A7BFF?style=flat-square&color=1A7BFF) |

### Tipografija ir adaptyvumas
- **Space Grotesk** — ryškios techninės antraštės ir ekranų pavadinimai.
- **Plus Jakarta Sans** — lengvai skaitomi aprašymai, komentarai ir žinutės.
- **JetBrains Mono** — tikslūs telemetrijos skaičiai: greitis (`km/h`), vidutinis greitis, atstumas (`m` / `km`), galia (`kW`) ir variklio tūris.
- **Adaptyvus išdėstymas** — portreto režime naudojama apatinė navigacijos juosta, o pasukus telefoną horizontaliai ar naudojant planšetę automatiškai įsijungia šoninė `NavigationRail` juosta, kad žemėlapis niekada neuždengtų valdymo elementų.

---

## Ekrano nuotraukos

> **Kaip pridėti tikrus ekranvaizdžius:** įkelk savo telefono ekrano nuotraukas į aplanką `docs/screenshots/` žemiau nurodytais pavadinimais, ir ši galerija automatiškai atsinaujins GitHub puslapyje.

| Žemėlapis, spidometras ir KTVIS | Sektorinio greičio HUD | Postų srautas ir komentarai |
| :---: | :---: | :---: |
| ![Žemėlapis ir spidometras](docs/screenshots/01_map_radar.png)<br><sub>*Tamsus OpenStreetMap, spidometras su greičio riba ir 1-tap pranešimai*</sub> | ![Sektorinis greitis](docs/screenshots/02_sector_speed.png)<br><sub>*Dabartinis ir vidutinis greitis su spalvine indikacija bei GPS trajektorija*</sub> | ![Postai ir komentarai](docs/screenshots/03_posts_comments.png)<br><sub>*Vidinė kamera, vieši / draugų postai, „Patinka“ ir komentarai*</sub> |

| Vairuotojo profilis | Garažas ir automobilio detalės | Meets / Android Auto |
| :---: | :---: | :---: |
| ![Vairuotojo profilis](docs/screenshots/04_driver_profile.png)<br><sub>*Instagram stiliaus profilis su automobilių kortelėmis ir nuotraukų tinkleliu*</sub> | ![Automobilio detalės](docs/screenshots/05_car_detail.png)<br><sub>*Galia kW, variklio tūris, modifikacijos ir susijusios nuotraukos*</sub> | ![Meets ir Android Auto](docs/screenshots/06_meets_auto.png)<br><sub>*Susitikimai spote ir pritaikyta Android Auto sąsaja*</sub> |

---

## Technologijos ir paleidimas

| Sritis | Sprendimas |
| :--- | :--- |
| **Kalba ir UI** | Kotlin, Jetpack Compose, Material Design 3, Coroutines & StateFlow |
| **Žemėlapiai ir lokacija** | OpenStreetMap (tamsus stilius be API rakto), Fused Location Provider, KTVIS ArcGIS REST (`OkHttp`) |
| **Duomenys ir autentifikacija** | Firebase Firestore (realaus laiko sinchronizacija ir saugumo taisyklės), Firebase Auth + Google Sign-In (`Credential Manager`) |
| **Kamera ir medija** | CameraX (`camera-core`, `camera-camera2`, `camera-lifecycle`, `camera-view`), Android Photo Picker, Coil |
| **Automobilio ekranas** | Android for Cars App Library (`androidx.car.app`) |

### Trumpas paleidimas lokaliai
1. Klonuok repozitoriją ir atidaryk projektą **Android Studio** (reikalinga JDK 11+ ir Android SDK 36).
2. Įsitikink, kad `app/google-services.json` yra sukonfigūruotas tavo Firebase projektui su įjungtu **Google Sign-In** ir **Cloud Firestore**.
3. Paleisk programėlę Android įrenginyje ar emuliatoriuje (Android 7.0 / API 24 ar naujesnėje versijoje).

---

## Tolimesni planai (Roadmap)

### Įgyvendinta
- [x] Tamsus OpenStreetMap žemėlapis su draugų lokacijomis ir privatumo valdymu (*Gyvai* / *Nematomas*)
- [x] Kelio įspėjimai vienu paspaudimu ir oficialių KTVIS (*Via Lietuva*) matuoklių bei sektorių integracija
- [x] Sektorinio greičio matuoklis su realiu GPS posūkių įrašymu ir spalviniu perspėjimu (žalia / geltona / raudona-mėlyna)
- [x] Garažas su galia (`kW`), variklio tūriu, struktūrizuotomis modifikacijomis ir atskiru automobilio detalių langu su susijusiomis nuotraukomis
- [x] Postų srautas su vidine CameraX kamera, matomumo pasirinkimu ir realaus laiko komentarais
- [x] Instagram stiliaus draugų profiliai, tiesioginis susirašinėjimas ir automobilių susitikimai (*Meets / Spotai*)
- [x] Android Auto integracija

### Planuojama ateityje
- [ ] **Balso perspėjimai (TTS)** apie artėjančius matuoklius, policiją ir viršijamą sektorinį vidurkį
- [ ] **Grupiniai važiavimai (Konvojai)** su bendru maršrutu ir lyderio sekimu žemėlapyje
- [ ] **Push pranešimai** apie netoliese paskelbtus naujus *Meets* ir draugų žinutes ar komentarus
- [ ] **Kelionių ir sektorių istorija** su asmenine statistika bei maršrutų peržiūra
- [ ] **Automobilių klubų paskyros** ir uždari klubų susitikimai
- [ ] **Išplėstinis Android Auto žemėlapio šablonas** su navigaciniais posūkių pranešimais

---

<div align="center">
  <sub>Sukurta automobilių entuziastams Lietuvoje • <strong>Trasa</strong></sub>
</div>
