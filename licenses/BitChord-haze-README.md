# BitChord — every haze blur file

Source project: **https://github.com/kushagrasinghx/BitChord** (GPL-3.0).
Commit: `a085ac6fa7690f017f10ad49a22992c68061cd5f` (2026-11-29).

This is the complete haze side of BitChord's glass: **all 51 files** that sample, style
or draw a haze blur, byte for byte, at their repo paths under `files/`. `INDEX.md`
lists each one with what it does and which haze API it calls.

The earlier zip (`BitChord-glass-and-buttons.zip`) already has the glass *material*
wrapped up for reuse — `GlassSurface.kt`, `GlassPanel`, `glassFrost`, `glassRim`.
This zip is the raw material: every place in the app that uses it, plus the two Gradle
files that declare the dependency.

## How haze works here

Haze splits a screen in two:

1. **A source** — `Modifier.hazeSource(hazeState)` on whatever should be blurred: the
   page, the album art, the video. It records that content.
2. **An effect** — `Modifier.hazeEffect(hazeState, style)` on the surface drawn over it.
   It reads the recording, blurs it, tints it, and draws it in the surface's shape.

One `HazeState` per screen connects them. BitChord keeps the state high (in
`MainActivity` and the player host) and passes it down, so a bar or a menu can sample
the page it sits on.

## The numbers BitChord uses

| Use | Function | Style |
|---|---|---|
| Menus, drawers, popups | `menuFrost(fill, alpha)` | blur 24 dp, `noiseFactor = 0`, `tints = [HazeTint(fill @ 0.80)]`, `fallbackTint = HazeTint(fill)` |
| Menus over moving video | `liveMenuFrost(state, fill, alpha)` | the same style, sampled live at `HazeInputScale.Fixed(0.10)`, `canDrawArea = { true }` |
| Player bars over artwork | `glassFrost(state, flat)` | `liveMenuFrost(..., alpha = 0.38)`; `0.72` slab with no blur when flat |
| Menu / bar slab alphas | `playerMenuSurface`, `playerBarSurface` | 0.80 menus, 0.45 bars (0.70 when blend effects are off) |
| Every effect | `optimizedHazeEffect` | `inputScale = HazeInputScale.Fixed(0.33)` instead of full resolution |
| The fill colour | `MenuFrostDark` | `#1C1C1E` |

The `inputScale` values are the performance story: a 24 dp blur cannot show the pixels
it throws away, so a third (or a tenth, for live video) of the resolution is nine times
(or a hundred times) less work per frame with nothing visible lost.

## Using it in your own app

```kotlin
// build.gradle.kts
implementation("dev.chrisbanes.haze:haze:1.3.1")
// optional presets:
implementation("dev.chrisbanes.haze:haze-materials:1.3.1")
```

```kotlin
val hazeState = remember { HazeState() }

Box(Modifier.fillMaxSize()) {
    Box(Modifier.fillMaxSize().hazeSource(hazeState)) { Page() }

    Box(
        Modifier
            .hazeEffect(
                state = hazeState,
                style = HazeStyle(
                    backgroundColor = Color(0xFF1C1C1E),
                    tints = listOf(HazeTint(Color(0xFF1C1C1E).copy(alpha = 0.80f))),
                    blurRadius = 24.dp,
                    noiseFactor = 0f,
                    fallbackTint = HazeTint(Color(0xFF1C1C1E)),
                ),
            ) { /* menu content */ },
    )
}
```

To reduce the cost, wrap that in BitChord's `optimizedHazeEffect` (33 %) or set
`inputScale = HazeInputScale.Fixed(0.10f)` for anything blurred over video.

## Files

```
BitChord-haze-blur-files/
├── INDEX.md      <- all 51 files, what each does, which haze API it uses
├── README.md     <- this file
├── README.bn.md  <- the same in Bengali
└── files/        <- the 51 files at their repo paths
    ├── app/…
    ├── sharedUi/…
    └── …
```

## Licence

BitChord is **GPL-3.0** — shipping this code makes your app GPL-3.0, credited to the
project. Haze itself is dev.chrisbanes.haze, **Apache-2.0**, used as a normal dependency.
