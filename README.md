<div align="center">

<img src="app/src/main/res/drawable/img_auth_hero_1796511546195.jpg" alt="Trasa - Tamsus naktinis autosporto žemėlapis" width="100%" />

# TRASA

**Socialinis vairuotojų žemėlapis: Waze stiliaus 3D navigacija, draugai gyvai, kelio bei KTVIS sektoriniai radarai, automobilių garažas, postai su žymėjimu, susitikimai ir Android Auto.**

[![Android](https://img.shields.io/badge/Android-7.0%2B%20(API%2024--36)-3DDC84?style=for-the-badge&logo=android&logoColor=090B10)](https://developer.android.com/)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.4-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-CCFF00?style=for-the-badge&logo=jetpackcompose&logoColor=090B10)](https://developer.android.com/compose)
[![Firebase](https://img.shields.io/badge/Firebase-Firestore%20%26%20Auth-FFB020?style=for-the-badge&logo=firebase&logoColor=090B10)](https://firebase.google.com/)
[![OpenStreetMap](https://img.shields.io/badge/OpenStreetMap-OSRM%20%26%20Overpass-00E5FF?style=for-the-badge&logo=openstreetmap&logoColor=090B10)](https://www.openstreetmap.org/)
[![Android Auto](https://img.shields.io/badge/Android%20Auto-Navigacija-22E58A?style=for-the-badge&logo=androidauto&logoColor=090B10)](https://developer.android.com/training/cars)

[Pagrindinės funkcijos](#-pagrindinės-funkcijos) •
[Nuosavas serveris be limitų](#-nuosavas-serveris-be-limitų-self-hosted) •
[Dizaino sistema](#-dizaino-sistema-dark-night-motorsport) •
[Ekrano nuotraukos](#-ekrano-nuotraukos) •
[Technologijos](#-technologijos-automatinis-apk-kūrimas-ir-paleidimas) •
[Roadmap](#-tolimesni-planai-roadmap)

</div>

---

## Apie „TRASA“

**TRASA** sujungia realaus laiko kelio įspėjimus, Waze stiliaus 3D važiavimo ir navigacijos režimą su alternatyviais maršrutais bei tarpinėmis stotelėmis, tikslų vidutinio (sektorinio) greičio matavimą su kryptimis ir OSRM greičio limitų nustatymu, automobilių paslaugas (plovyklas, degalines, aikšteles) ir lietuvišką automobilių entuziastų bendruomenę vienoje tamsaus naktinio autosporto sąsajoje.

Stebėk tik patvirtintų draugų lokacijas žemėlapyje (net ir užrakinus telefoną), vienu paspaudimu pranešk apie kelyje esančius objektus visiems vairuotojams, dalinkis automobilių akimirkomis pažymėdamas kitus vairuotojus ir jų automobilius, organizuok susitikimus (*Meets*) su automatiniu atvykimo fiksavimu ir naudokis navigacija tiesiogiai **Android Auto** automobilio ekrane.

---

## Pagrindinės funkcijos

### Waze stiliaus 3D navigacija, prilipimas prie kelio ir KTVIS matuokliai
- **Tamsus OpenStreetMap žemėlapis be API raktų** - naktiniam važiavimui pritaikyta spalvų schema su sklandžiu („nespyruokliuojančiu“) braukimu, kompaso ir GPS trajektorijos krypties nuspėjimu (vaizdas nesisukinėja esant netikslumams).
- **Nuolatinis prilipimas prie kelio (*Road Snapping*)** - automobilio žymeklis prilipdomas prie realios kelio geometrijos tiek važiuojant su nustatytu maršrutu, tiek laisvo važiavimo režime, kartu su Kalman greičio ir krypties nuspėjimu.
- **Išmanus priartinimas pagal greitį ir posūkius** - žemėlapis automatiškai priartėja lėtėjant arba artėjant prie maršruto posūkio / manevro (`≤ 380 m`), ir nutolsta važiuojant didesniu greičiu magistralėje.
- **Waze apatinė ETA juosta** - spidometras ir mygtukas **Pranešti** išdėstyti virš ETA juostos, kad niekada nebūtų uždengti. Paspaudus ant ETA centro atsidaro **alternatyvūs maršrutai**, o šalia esantis paieškos mygtukas leidžia **pridėti tarpinę stotelę** arba pakeisti kelionės tikslą.
- **Automatinis maršruto perskaičiavimas** - nukrypus nuo maršruto trajektorijos, OSRM automatiškai perskaičiuoja kelią ir iškart atnaujina greičio ribas.
- **Pranešimai kelyje su artėjimo juosta** - artėjant prie pranešimo (*Policija*, *Radaras*, *Pavojus*, *Reidas*), viršuje parodoma Waze tipo artėjimo kortelė su atstumu, kuri pravažiavus po trumpo laiko automatiškai užsidaro.
- **Oficiali Lietuvos KTVIS (*Via Lietuva*) + OSRM integracija** - tiesioginis stacionarių greičio matuoklių ir sektorinių atkarpų įkėlimas iš `gis.ktvis.lt`. Jei KTVIS nepateikia atkarpos greičio limito, jis automatiškai nustatomas pagal **OSRM** maršruto greičio profilį, kelio numerį (`A1`-`A21`, krašto ir rajoniniai keliai) bei OpenStreetMap `maxspeed` duomenis.

### Sektorinis (vidutinio greičio) matavimas
- **Realus GPS posūkių įrašymas** - paspaudus *Pranešti → Sektorinis matuoklis*, pradžia pažymima dabartinėje GPS vietoje, važiuojant fiksuojami tarpiniai posūkių taškai, o paspaudus **Baigti** sektorius išsaugomas. Vartotojai gali redaguoti arba pašalinti savo sukurtus sektorius.
- **Gyvas vidutinio greičio HUD** - važiuojant per sektorių rodomas dabartinis greitis, vidutinis greitis, likęs atstumas ir spalvinis įspėjimas:
  - 🟢 **Žalia** - vidutinis greitis neviršija ribos.
  - 🟡 **Geltona** - riba viršyta iki **+10 km/h**.
  - 🔴🔵 **Mirksinti raudona / mėlyna** - pavojingas viršijimas **> +10 km/h**.
- **Sektoriaus pabaigos suvestinė su laikmačiu** - pravažiavus atkarpą parodomas galutinis vidutinis greitis, o mygtukas **„Supratau“** turi pildymo juostą (*loading bar*), kuriai užsipildžius (po 8 sek.) lentelė išsijungia automatiškai.

### Draugai, foninė lokacija, Namų ir Garažo vietos
- **Foninis lokacijos atnaujinimas** - įjungus lokacijos dalinimąsi (*Gyvai*), specialus `ForegroundService` atnaujina tavo lokaciją draugams net ir užrakinus telefoną ar išjungus ekraną.
- **Aiškios draugų žymės žemėlapyje** - prie draugo lokacijos žemėlapyje ir paspaudus ant žymeklio rodomas tik draugo **vardas bei automobilio markė su modeliu**.
- **Namų ir Garažo lokacijos** - kuriant paskyrą arba profilio nustatymuose galima nurodyti savo **Namų** ir **Garažo** vietas pagal GPS, įvedus adresą arba **pasirinkus tašką tiesiai interaktyviame žemėlapyje**. Kai esi 160 m spinduliu, draugams automatiškai rodoma būsena `Namuose` arba `Garaže`.

### Postai su kitų vairuotojų ir jų automobilių žymėjimu (Taginimu)
- **Vidinė CameraX kamera** - fotografavimas vyksta tiesiogiai programėlėje.
- **Vairuotojų ir automobilių žymėjimas (*Tagging*)** - kuriant postą galima pažymėti ne tik savo automobilį, bet ir **kitus vairuotojus (`@handle`) bei jų automobilius** (arba įvesti papildomą pastebėtą automobilį). Paspaudus ant pažymėto vairuotojo žymos po postu, iškart atsidaro jo profilis.
- **Patinka ir komentarai** - realaus laiko paspaudimai „Patinka“ ir komentarai po kiekvienu postu.

### Automobilių susitikimai (Meets / Spotai), Admin skiltis ir Android Auto
- **Automatinis „Aš spote!“ fiksavimas** - atvykus į aktyvaus susitikimo vietą (`≤ 180 m`), programėlė automatiškai pažymi tavo dalyvavimą („Aš spote!“).
- **Admin valdymo panelė (su PIN apsauga)** - administratoriaus paskyrai Garaže pasiekiamas slaptas valdymo meniu su interaktyviu žemėlapiu, leidžiantis redaguoti arba trinti pranešimus ir sektorius, **ištrinti ir iš naujo sinchronizuoti KTVIS radarus**, bei **pridėti ar keisti kelio greičio limitų zonas**.
- **Android Auto (tik navigacija)** - automobilio ekrane veikia švari, tik navigacijai ir kelionės tikslo paieškai skirta sąsaja, o visos socialinės ir bendruomenės funkcijos lieka telefone.

---

## Nuosavas serveris be limitų (Self-Hosted)

Aplanke [`/server`](server/README_SERVERIS.md) paruoštas pilnas **Docker Compose** paketas (`docker-compose.yml`, `PALEISTI_SERVERI_WINDOWS.bat`, `paleisti_serveri_linux_mac.sh`, `nginx.conf`), kurį gali paleisti savo kompiuteryje (Windows / Linux / macOS):
- **OSRM** (`:5000`) - greitas Lietuvos kelių maršrutų, prilipimo prie kelio ir greičio limitų serveris be viešų limitų.
- **Overpass API** (`:8080`) - greičio ribų (`maxspeed`), plovyklų, degalinių ir aikštelių paieška be vėlavimų.
- Programėlės *Garažas → Nuosavas TRASA serveris* lange pakanka įvesti savo kompiuterio IP adresą.

---

## Dizaino sistema („Dark Night Motorsport“)

| Paskirtis | Pavadinimas | HEX | Spalva |
| :--- | :--- | :---: | :---: |
| Pagrindinis fonas | **Asphalt Black** | `#090B10` | ![#090B10](https://img.shields.io/badge/%20-090B10?style=flat-square&color=090B10) |
| Kortelės ir navigacija | **Carbon Surface** | `#121620` | ![#121620](https://img.shields.io/badge/%20-121620?style=flat-square&color=121620) |
| Pagrindinis veiksmas / spidometras | **Acid Lime** | `#CCFF00` | ![#CCFF00](https://img.shields.io/badge/%20-CCFF00?style=flat-square&color=CCFF00) |
| Draugai, Meets ir komentarai | **Nitro Cyan** | `#00E5FF` | ![#00E5FF](https://img.shields.io/badge/%20-00E5FF?style=flat-square&color=00E5FF) |
| Saugus vidutinis greitis | **Sector Safe Green** | `#22E58A` | ![#22E58A](https://img.shields.io/badge/%20-22E58A?style=flat-square&color=22E58A) |
| Radarai ir įspėjimas (≤ +10 km/h) | **Amber Flash** | `#FFB020` | ![#FFB020](https://img.shields.io/badge/%20-FFB020?style=flat-square&color=FFB020) |
| Pavojus (> +10 km/h) / mirksėjimas | **Radar Crimson & Police Blue** | `#FF3B4E` / `#1A7BFF` | ![#FF3B4E](https://img.shields.io/badge/%20-FF3B4E?style=flat-square&color=FF3B4E) ![#1A7BFF](https://img.shields.io/badge/%20-1A7BFF?style=flat-square&color=1A7BFF) |

---

## Ekrano nuotraukos

| Žemėlapis, Waze ETA ir KTVIS | Sektorinio greičio HUD | Postai su vairuotojų žymėjimu |
| :---: | :---: | :---: |
| ![Žemėlapis ir spidometras](docs/screenshots/01_map_radar.png)<br><sub>*3D važiavimo režimas, Waze ETA juosta, alternatyvūs maršrutai ir KTVIS*</sub> | ![Sektorinis greitis](docs/screenshots/02_sector_speed.png)<br><sub>*Vidutinis greitis su spalvine indikacija ir automatiškai užsidarančia suvestine*</sub> | ![Postai ir komentarai](docs/screenshots/03_posts_comments.png)<br><sub>*Vidinė kamera, vairuotojų bei jų automobilių taginimas ir komentarai*</sub> |

| Vairuotojo profilis | Garažas, Namų/Garažo žemėlapis ir Admin | Meets / Android Auto navigacija |
| :---: | :---: | :---: |
| ![Vairuotojo profilis](docs/screenshots/04_driver_profile.png)<br><sub>*Instagram stiliaus profilis su automobilių kortelėmis ir nuotraukų tinkleliu*</sub> | ![Automobilio detalės](docs/screenshots/05_car_detail.png)<br><sub>*Galia kW, modifikacijos, Namų/Garažo vietos žemėlapyje ir Admin valdymas*</sub> | ![Meets ir Android Auto](docs/screenshots/06_meets_auto.png)<br><sub>*Automatinis „Aš spote!“ žymėjimasis ir Android Auto navigacija*</sub> |

---

## Technologijos, automatinis APK kūrimas ir paleidimas

| Sritis | Sprendimas |
| :--- | :--- |
| **Kalba ir UI** | Kotlin, Jetpack Compose, Material Design 3, Coroutines & StateFlow |
| **Žemėlapiai, maršrutai ir telemetrija** | OpenStreetMap (MapLibre/Canvas 3D kamera), OSRM maršrutai ir greičio profiliai, Overpass POI/maxspeed, Fused Location + Rotation Vector kompasas, KTVIS ArcGIS REST |
| **Duomenys ir autentifikacija** | Firebase Firestore (realaus laiko sinchronizacija ir saugumo taisyklės), Firebase Auth + Google Sign-In (`Credential Manager`) |
| **Kamera ir medija** | CameraX (`camera-core`, `camera-camera2`, `camera-lifecycle`, `camera-view`), Android Photo Picker, Coil |
| **Automobilio ekranas** | Android for Cars App Library (`androidx.car.app` - navigacijos sąsaja) |
| **CI/CD (GitHub Actions)** | `.github/workflows/build-apk.yml` - automatinis `TRASA-latest.apk` sukompiliavimas ir paskelbimas į **GitHub Releases** po kiekvieno pakeitimo |

### Automatinis APK sukompiliavimas per GitHub Actions
Kiekvieną kartą įkėlus pakeitimus į `main` arba `master` šaką, GitHub Actions (`.github/workflows/build-apk.yml`) automatiškai:
1. Atstato projekto parašo raktą iš `debug.keystore.base64` (kad išliktų suderinamas **Google Sign-In** ir galėtum atnaujinti programėlę telefone be perrašymo).
2. Sukompiliuoja naujausią **`TRASA-latest.apk`**.
3. Paskelbia jį repozitorijos **Releases** (`latest`) skiltyje ir **Actions → Artifacts** sąraše.

---

## Tolimesni planai (Roadmap)

### Įgyvendinta
- [x] Waze stiliaus 3D važiavimo režimas su ETA juosta, tarpinėmis stotelėmis, alternatyviais maršrutais ir priartinimu prie posūkių
- [x] Nuolatinis prilipimas prie kelio (*Road Snapping*) ir važiavimo krypties nuspėjimas pagal trajektoriją
- [x] Oficialių KTVIS (*Via Lietuva*) matuoklių bei sektorių integracija su OSRM greičio limitų nustatymu
- [x] Sektorinio greičio matuoklis su automatiškai išsijungiančia suvestinės lentele (*loading bar* ant „Supratau“)
- [x] Foninis lokacijos dalinimasis draugams užrakinus ekraną ir tik vardo + automobilio markės/modelio rodymas prie žymeklio
- [x] Namų ir Garažo lokacijų parinkimas GPS, adresu arba interaktyviame žemėlapyje
- [x] Kitų vairuotojų ir jų automobilių žymėjimas (*taginimas*) postuose
- [x] Automatinis „Aš spote!“ fiksavimas priartėjus prie susitikimo vietos
- [x] Admin valdymo skiltis su PIN apsauga, žemėlapio redaktoriumi, KTVIS per-sinchronizavimu ir greičio limitų keitimu
- [x] Android Auto navigacijos sąsaja ir nuosavo serverio (`/server`) failai

---

<div align="center">
  <sub>Sukurta automobilių entuziastams Lietuvoje • <strong>TRASA</strong></sub>
</div>
