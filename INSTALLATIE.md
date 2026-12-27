# Flick Home installeren

Flick Home staat als aparte app naast Projectivy en de gewone Flick TV. Je kan dus altijd terug.

## 1. Installeren

Zet op de Mi Box ontwikkelaarsopties en USB- of draadloze foutopsporing aan. Vervang `BOX` door het IP-adres.

```sh
adb connect BOX
adb install -r Flick-Home.apk
adb shell cmd package set-home-activity app.flick.tv.home/app.flick.tv.MainActivity
```

Projectivy neemt de Home-knop over via "Override current launcher". Zet dat uit in Projectivy, anders blijft Home daar openen.

Google TV negeert het gekozen startscherm. Flick Home neemt de Home-knop daarom zelf over via de knoppendienst uit stap 2.
Uitzetten kan onder **Settings > Home screen > Use Home button**. Home lang indrukken opent de snelle instellingen.

## 2. Rechten

```sh
# Verder kijken
adb shell pm grant app.flick.tv.home android.permission.READ_TV_LISTINGS
# Knoppen van de afstandsbediening. Let op: dit vervangt andere toegankelijkheidsdiensten.
adb shell settings put secure enabled_accessibility_services app.flick.tv.home/app.flick.tv.remote.RemoteButtonService
adb shell settings put secure accessibility_enabled 1
# Screensaver
adb shell settings put secure screensaver_components app.flick.tv.home/app.flick.tv.screensaver.PhotoDreamService
adb shell settings put secure screensaver_enabled 1
# Meldingen van Home Assistant boven andere apps
adb shell appops set app.flick.tv.home SYSTEM_ALERT_WINDOW allow
```

## 3. Instellen

1. **Settings > Profiles**: geef je eigen profiel een PIN en maak daarna Kids (Child) en Gast (Guest) aan.
2. Kies per profiel een picture, **Allowed apps**, **Continue watching**, **Extra rows** en **Screensaver**.
   Extra rijen komen van een app zelf, uit de catalogus van Stremio of van een addon-link. Titels openen in Nuvio of Stremio.
   Extra rijen zitten niet in een back-up, omdat een addon-link een persoonlijke sleutel kan bevatten.
3. **Settings > Remote buttons > Add a button**: druk op Xiaomi TV+ en kies "Choose profile".
4. **Settings > Device > Immich photos**: vul het adres en een API-sleutel in met `album.read`, `asset.read` en `asset.view`.

**App profiles** koppelt een profiel aan het profiel van dezelfde persoon in VTM GO of VRT MAX. Open de app eerst één keer vanuit Flick Home,
zodat de namen bekend zijn. De toegankelijkheidsdienst leest daarvoor alleen het scherm "wie kijkt er" van die twee apps.

Koppel de Netflix-knop aan Netflix zelf. Dan werkt hij alleen in profielen waar Netflix toegestaan is.

## 4. Updates via GitHub

Op een Mac maakt `github.command` de repository aan, zet de secrets en doet de eerste push. Met de hand kan ook:

De repository moet openbaar zijn. Voeg bij **Settings > Secrets and variables > Actions** deze secrets toe:
`FLICK_KEYSTORE_BASE64`, `FLICK_KEYSTORE_PASSWORD` en `FLICK_KEY_ALIAS`. Zet onder **Actions** de workflows aan.

Elke push naar `main` maakt een nieuwe versie. Installeer de eerste release één keer met `adb install -r`.
Daarna vind je nieuwe versies op de tv onder **Settings > Updates**.

Bewaar de sleutel goed: zonder dezelfde sleutel weigert Android elke volgende update.
