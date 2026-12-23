# Interchange

Interchange is a transport game based on OpenTTD. It runs on Android, Linux, Windows and in a web browser.

Move goods and people by rail, road, water and air. Build your company, upgrade vehicles, lay out railway networks and deal with the weather. Play against computer rivals and other players, or run a company together.

There's a campaign of seven chapters from 1836 on, goals to play for in your own games, and a scenario editor to make your own.

It's playable and still being worked on. Build things, run trains into each other, tell me what works and what doesn't.

Join me in #interchange [on my discord](https://discord.gg/9Wun47jGC6) to talk about the game or report bugs, or open an issue here.

Enjoy!
Dan

---

## Screenshots

A desktop window with a train and its station open, then the game on a phone.

<img src="screenshots/desktop.jpg" width="100%" alt="Maplewood on desktop, with the cards of a train and of its station open over the map and the minimap in the corner">

<table>
  <tr>
    <td align="center" width="25%"><img src="screenshots/station.jpg" width="100%" alt="Three passenger trains at Maplewood station in July"></td>
    <td align="center" width="25%"><img src="screenshots/winter.jpg" width="100%" alt="Road traffic and a train in snowy Port Albert in March"></td>
    <td align="center" width="25%"><img src="screenshots/water.jpg" width="100%" alt="Ferries and other ships in Port Albert harbour in September 1969"></td>
    <td align="center" width="25%"><img src="screenshots/airport.jpg" width="100%" alt="Airliners on the runway at Saint-Rémi-Sud airport, with Dorval, its buses and the railway beside it, in 1962"></td>
  </tr>
</table>

<table>
  <tr>
    <td align="center" width="25%"><img src="screenshots/early.jpg" width="100%" alt="A steam train with wooden coaches below Port Albert in 1861, horse wagons on Church Street and a flour mill by the line"></td>
    <td align="center" width="25%"><img src="screenshots/junction.jpg" width="100%" alt="An ore train and a passenger train on the curved junction outside Maplewood in October"></td>
    <td align="center" width="25%"><img src="screenshots/snow-station.jpg" width="100%" alt="A diesel passenger train leaving a snowed-in station on the Canadian Shield"></td>
    <td align="center" width="25%"><img src="screenshots/night.jpg" width="100%" alt="Maplewood at night, with lit windows and trains with their headlights on at the station"></td>
  </tr>
</table>

---

## What's in it

Six regions: mixed, prairies, Canadian Shield, Rockies, Maritimes and the north. The weather comes from a real town in that region. Towns are named in English or French depending on where they are, and they grow. Snow piles up and drifts, trains get stuck in it, lakes freeze over, the ground heaves in the spring and track washes out. Later on it's warmer than in 1900. The map is drawn on the GPU, so it stays sharp while you pan, zoom and turn it, and the snow comes and goes with the season. Night falls every few minutes, with lit windows, street lamps and headlights, or turn it off in Settings. Station buildings change through five eras.

Trains have grades and grip, bridges and tunnels, wires, and snow plows for the drifts. They run on smooth curves and slow down for tight bends. Drag along a line to signal it, path signals and presignals, each kind shown by a coloured band on the mast, and turn on the overlay to see what track a train has claimed. Leave the signals out and trains run into each other, as in OpenTTD. You can turn crashes off. Engines and cars from the 1830s on, up to 300 km/h trains. Mix wagons, add locomotives and rearrange a train in its depot, with a cargo choice for each car.

Roads from dirt tracks to highways, one-way roads, trams, buses and trucks. Horse-drawn wagons and coaches early on, winter tires, sand, salt and plows later. Roads can go over water, rail and other roads on bridges, or through hills in tunnels. Level crossings flash and drop their gates when a train's coming. Don't let traffic queue across them. Canals and locks, ferries, hovercraft, lakers and icebreakers, strips, seaplane bases and airports, and bush planes on floats and skis with the seasons. Aircraft taxi between the runway, stands and hangars, and land into the wind.

Logging camps, farms, mines, mills, oil sands and ports. Loans, subsidies, company value and a league table. Copy, refit and replace vehicles, put them in groups, and let autorenew replace them as they get old. Up to 7 computer companies run buses, trucks and railways. Each has an owner who remembers how you've treated them and races you for contracts. They open routes, give them up, and go under when they can't pay their way. Buy one outright, or pick up one that's in trouble. Name your company and give it an insignia, one of 24 or one you draw, in your company's colour. At the town hall you can advertise, fund new buildings, put up a statue, do road works or buy exclusive rights.

Goals to grow towns, carry cargo and build the company up. The campaign runs from 1836 to 2072, and there's a scenario editor for your own. The chronicle keeps the news, and you can read back through it. Slow the days down, up to 16 times, so vehicles get more done in a year. Follow a vehicle around the map, look back over its history, and rename vehicles, stations and towns. **Needs attention** lists what's losing money, stuck or waiting, with the likely cause.

On a computer you can keep several windows open over the map, sort your vehicles in a table, change the keys and run a game alone at up to 32x.

Vehicles, buildings and industries come from packs, and you can make your own. The spec is in [packs/SPEC.md](packs/SPEC.md), with a template in [packs/template](packs/template).

---

## Playing together

Start your own company, share one or watch. Everyone needs the same version of Interchange.

To host on Android or desktop, open the menu in a game, choose Multiplayer, then Open to players. You can set a password. On Android, the game keeps running in the background and the notification has a button to stop hosting.

To join, choose Multiplayer from the title screen. Android and desktop list games on your local network and let you enter a server address. In a browser, enter the host's WebSocket URL. Packs you need are sent when you join. You can set a company password in the Players window. Chat is in the top bar.

### Running a server

A dedicated server keeps the game going when everyone leaves. From the repository root, run it with Docker:

```sh
cp .env.example .env        # set ADMIN_PASSWORD
docker compose up --build
```

Android and desktop players on your network find it by themselves. In the browser, join at `ws://SERVER:45689/` from an HTTP page, or use the server's `wss://` URL from an HTTPS page. The admin page is at `http://<this machine>:8088`. From there you can pause, change the speed, chat, kick, save or start a new game. Settings are in [dedicated/README.md](dedicated/README.md).

---

## Installing

Download Interchange 0.18.0 from [GitHub releases](https://github.com/roge-rm/Interchange/releases/latest).

- **Android** needs Android 8.1 or newer and OpenGL ES 3.0. Download the signed APK or add [my F-Droid repo](https://hunke.ws/fdroid/repo).
- **Linux** needs OpenGL 4.2. Install the Debian package or make the AppImage executable and open it. Both are built for x86-64 and ARM64. The Debian package is also in [my apt repo](https://hunke.ws/apt/).
- **Windows** needs an x64 system and OpenGL 4.2. Run the installer or extract the portable zip and open Interchange.
- **Browser** needs WebGL2 and WebAssembly garbage collection (WasmGC) support. [Play online](https://play.hunke.ws/interchange/) or serve the extracted browser build over HTTP for local testing or HTTPS when hosting it online.

In Settings, choose Sound to change the volume. On desktop you can also choose the audio output device. Restart Interchange to use a different output.

## Building it

Use JDK 21 or newer. The Android build needs the Android SDK and NDK, the desktop build needs CMake and a C++ compiler, and the browser build needs Emscripten for audio.

```sh
./gradlew :app:assembleDebug                 # Android APK
./gradlew :app:assembleFast                  # optimised Android APK, debug-signed
./gradlew :desktop:run                       # desktop game
./gradlew :shared:wasmJsBrowserDistribution  # browser build
./gradlew :sim:jvmTest                       # simulation tests
./gradlew :dedicated:installDist             # server without Docker
```

Serve the contents of `shared/build/dist/wasmJs/productionExecutable` to run the browser build. With `interchange.buildRoot` set, look in `<build root>/<checkout name>/shared/dist/wasmJs/productionExecutable`.

The release script, [tools/build-release.sh](tools/build-release.sh), builds the signed Android APK, desktop packages and browser zip with SHA-256 checksums.

## How it's laid out

| | |
|---|---|
| `sim` | the game itself: the world, towns, vehicles, weather and rivals, with no screen |
| `server` | runs a game on its own thread, for hosting and joining |
| `net` | messages and connections between players |
| `shared` | the screen, in Compose Multiplatform |
| `app`, `desktop` | the Android and desktop apps |
| `web/synth` | the browser audio build and worklet |
| `dedicated`, `web-admin`, `docker` | the dedicated server and its admin page |
| `packs`, `packtool` | the base pack, the pack spec and template, and the tool that checks packs |
| `tools` | Blender scripts that render the art, and the tool that packs it into sheets |

## Licence

Music made in Acidulous.

GPL 3.0. See [LICENSE](LICENSE).
