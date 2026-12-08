# TRASA - Nuosavas kompiuterio serveris be jokių limitų

Šiame `server/` aplanke yra visi reikalingi failai, kad ant savo kompiuterio (Windows, Linux arba macOS) pasileistumėte **pilną Lietuvos TRASA žemėlapių, greičio limitų ir maršrutų serverį** be jokių viešų API apribojimų:

1. **OSRM Lietuvos maršrutų serveris (`trasa-osrm`)** - akimirksniu skaičiuoja maršrutus, perskaičiuoja nukrypus nuo kelio ir prilipdo GPS lokaciją prie kelio (`Road-Snapping`).
2. **Overpass Lietuvos greičio limitų ir POI serveris (`trasa-overpass`)** - neribotai teikia Lietuvos kelių greičio limitus (`maxspeed`), savitarnos bei automatines plovyklas, degalines ir stovėjimo aikšteles.
3. **Žemėlapio plytelių ir adresų paieškos spartintuvas (`trasa-gateway`)** - išsaugo žemėlapio plyteles kompiuterio diske (iki 10 GB), todėl žemėlapis užsikrauna akimirksniu ir niekada neblokuojamas.

---

## Kaip paleisti ant Windows kompiuterio (3 žingsniai)

1. Įsidiekite ir įjunkite **[Docker Desktop](https://www.docker.com/products/docker-desktop/)**.
2. Nukopijuokite šį `server` aplanką į savo kompiuterį (arba išskleiskite eksportuotą projekto `.zip` archyvą) ir du kartus paspauskite **`PALEISTI_SERVERI_WINDOWS.bat`**.
   - Pirmą kartą paleidus, serveris automatiškai atsisiųs Lietuvos žemėlapį (`lithuania-latest.osm.pbf`, ~130 MB) ir paruoš duomenų bazę.
3. Juodame lange pamatysite savo kompiuterio adresą (pvz., `http://192.168.1.50:8080`) arba, pasirinkus **`T`**, gausite viešą `https://....trycloudflare.com` adresą, veikiantį ir su mobiliaisiais duomenimis (4G/5G).
4. **TRASA** programėlėje atidarykite **Garažas -> Admin valdymas -> Serveris**, įklijuokite šį adresą ir paspauskite **„Patikrinti ir išsaugoti“**.
