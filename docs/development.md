[Readme](../README.md) · [Features](features.md) · [Commands and settings](commands-and-settings.md) · [How it works](how-it-works.md) · [Loot data](loot-data.md) · **Development** · [Test kit](../testkit/README.md)

# Development

Building the mod, testing it, trying it without Hypixel, and how its menu is made.

**On this page:** [Building](#building) · [Tests](#tests) · [Trying it without Hypixel](#trying-it-without-hypixel) · [The menu](#the-menu)

---

## Building

Needs JDK 25 (the Gradle wrapper downloads Gradle 9.7.1, Loom and Minecraft itself).

```sh
./gradlew build
```

- On Windows use `gradlew.bat build`.
- The mod jar is `build/libs/tyche-1.0.1+26.3.jar` (not the `-sources` one).
- Put it in `.minecraft/mods` with Fabric Loader 0.19.5+ and Fabric API for 26.3.
- For Minecraft 26.2, add `-Pminecraft_version=26.2` to this or any other command here. That jar ends in `+26.2.jar`, and lies beside the other.

The GitHub Actions workflow (`.github/workflows/build.yml`) builds the jars for both versions for every pull request, every change to `main` and every release tag; download it from the
run's **tyche-jar** artifact.

### Two versions of Minecraft

Both jars come from the same code. Only what Minecraft itself changed between 26.2 and 26.3 is there twice, in `src/mc26.2` and `src/mc26.3`: `GameInput` for keys and
typing (GLFW in 26.2, SDL in 26.3) and `Paint` for the shaders. The client tests have the same in `gametest/mc26.2` and `gametest/mc26.3`. `build.gradle` rewrites the few
lines of the shaders that 26.2 words differently. `gradle.properties` has the Fabric API for each version.

---

## Tests

`./gradlew build` also runs the unit tests. Two more runs start a real Minecraft client, click through the mod and take screenshots:

```sh
./gradlew :runClientGameTest
./gradlew :testkit:runClientGameTest
```

| Run | What it covers |
| :-- | :-- |
| The first | The `/tyche` menu, changing every setting in it, on OpenGL and on Vulkan |
| The second | The chests, RNG meters, boost check and profit tracker, using the test kit |

GitHub Actions runs both on every pull request and every release tag (`.github/workflows/game-tests.yml`). A pull request runs them on 26.3 only, a release tag on 26.2 too.

Both use stored auction prices (`gametest/resources/tyche-stored-prices.json`), because Coflnet refuses an address that asks for too much. A new auction drop needs a price
there, and the second run names the ones that are missing. To check that the mod still understands the real price sites, look up a few prices with
`./gradlew :checkLivePrices`, or tick **live-prices** when you start the **build** workflow by hand. Do that after changing how prices are fetched, and before a release.

Both skip the time in which the game would only wait, so you'll see it run several times faster than normal.

---

## Trying it without Hypixel

The [test kit](../testkit/README.md) is a second jar that imitates Hypixel's menus and chat in a singleplayer world.

---

## The menu

The `/tyche` menu's layout was inspired by that of [IQ Addons](https://github.com/iqaddons/IQ); its code is this mod's own. The font is [Inter](https://rsms.me/inter/), cut down to the
letters the menu needs, under the SIL Open Font License beside it in `assets/tyche/font`.

### Drawing and windows

- **Drawing:** `Canvas` draws everything, through Minecraft's own GUI renderer, so it works on OpenGL and on Vulkan. It is the only place that
  knows the game's drawing types.
- **Shapes:** `Shape` sends a box as one rectangle with its measures, and the `shape` shader works out how much of each pixel it covers. Fills, outlines,
  round corners, gradients and shadows all come from that.
- **Text:** `Letters` is one weight and height of the font. It gets each letter from the game once and puts them side by side on whole screen pixels. There is a
  font definition in `font/text` for every height in `TextSizes`, so text of any usual size isn't stretched. Letters that Inter doesn't have, such as a star, come from the game's own font.
- **On screen:** The chest panel, the profit tracker and the rest that is drawn over the game use the same `Canvas`, and take their text sizes, buttons
  and edges from `Hud`, so they look like the menu. `PanelLayout` lays out and draws the panel's lines.
- **Windows:** `MenuScreen` has the window and its controls. Every control has a name, which is how the test in `src/gametest` finds it.
  `PagedMenu` adds the scrolling list, `KismetMenu` is the menu itself and `EditHudScreen` is **Edit HUD**.

### Adding to it

- **A new setting:** a new field in `Settings` shows up in the menu by itself. Give it a category, a name and a short line of help in `SettingInfo`; its control
  follows from its type. Help is about 8 words on one line, or nothing where the name says enough. The rest goes in its detail, which shows when you
  point at the row. A unit test fails until it has them.
- **Anything else:** add a row from `Rows` in `KismetMenu.sections`.
