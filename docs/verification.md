# Verification notes

## Method checks

The following works by Jeffrey Kennedy were consulted for the study. Only bibliographic references and independent examples are included.

| Reference | What it establishes |
| --- | --- |
| *The Trader’s Classroom Collection*, Volume 4, “What If ... Using Reverse Fibonacci To Find Trade Setups,” October 2007, pp. 10–12, charts 2–5 | Gold shows a downward projection after a rally. The Swiss franc and Live Cattle charts show upward projections after declines. Several different swings can contribute the same 1.382 ratio. |
| *Reviewing Reverse Fibonacci*, Trader’s Classroom transcript | A decline is measured from high to low and projected upward from the low. |
| *Reverse Fibonacci*, transcript and lesson note, December 2, 2020 | The preceding wave supplies the measured move, typically 1.382 and 2.000. The infrequent 3.000 option starts disabled here. Wave 2 can measure wave 3, and B can measure C. |
| *Identifying High-Probability Objectives Using Reverse Fibonacci*, January 9, 2013, lesson excerpt | Wave 4 can supply the move used for wave 5. |
| *Put It in Reverse*, Trader’s Classroom | Confluence among reverse projections and confluence with conventional retracements are separate techniques. This version implements only the first. |

These references describe the reverse measurement and confluence across swings. The six slots, four-tick limit, two-pair minimum, tie breaking, visibility checks and manual workflow are software choices. Every fixture below uses fictional bars or invented input prices.

## Numerical fixtures

For P = 120 and Q = 100, the signed distance back toward the start is +20. Applying 1.382 from 100 gives 127.64. Applying 2.000 gives 140. Mirroring the input to 100 → 120 yields 92.36 and 80. The tests also exercise 3.000, zero-length moves, nonchronological marks and malformed entries.

Three synthetic pairs put the targets exactly 0.10 apart, which makes the interval boundaries easy to check.

| Pair | Start | End | Upward 1.382 |
| --- | ---: | ---: | ---: |
| S1 | 100.04 | 95.04 | 101.95 |
| S2 | 100.904 | 97.904 | 102.05 |
| S3 | 101.577 | 100.077 | 102.15 |

- Width 0.20 and minimum 3 admit all three. Width 0.1999999 excludes the third vote, despite both adjacent gaps being 0.10.
- Width 0.10 and minimum 2 with all three present select the lower tied pair. Selecting just S2 and S3 gives 102.05–102.15. These results illustrate a deterministic tie rule.
- A different example combines S1 at 120 → 100 with S2 at 122.64 → 117.64. Their 1.382 and 2.000 prices respectively coincide at 127.64. An opposite-direction match never counts.

The [upward preview](up.png) and [downward preview](down.png) instead use the default four ticks of 0.01 and three swings. The test starts at 2026-01-05T14:30:00Z. Each minute below identifies a fictional bar by its UTC start.

| Pair | UTC times | Prices | Upward 1.382 | Upward 2.000 |
| --- | --- | --- | ---: | ---: |
| S1 | 14:35 → 14:45 | 100 → 95 | 101.910 | 105 |
| S2 | 14:53 → 15:01 | 100.4 → 96.4 | 101.928 | 104.4 |
| S3 | 15:10 → 15:18 | 100.8 → 97.8 | 101.946 | 103.8 |

The three-vote band begins at 15:19 UTC. Its width is 0.036. Mirroring every price around 100 yields a downward band from 98.054 to 98.090. These cases test geometry, timing and rendering only.

## Package and test scope

The study targets Java 25 class-file version 69. The release build used Homebrew OpenJDK 26.0.2.1 with `--release 25` on macOS and the installed MotiveWave SDK. The desktop target is MotiveWave 7.1.7. The import JAR contains only this study’s compiled classes. The current `qseworks` build has SHA-256 `7a81db0ae6b61787dbb0c0b0de5d03542d58612cb70e15dbbb6ebb9e40336f36`. The v1.0.0 release has SHA-256 `026f899b0f3196c519ba5981b1c1eb9c8069d9ade06f16dfd5a05851e7b5f3f0`.

- `./build.sh` compiles with all lint warnings enabled and treated as errors. It loads the class carrying the SDK study header from the newly packaged JAR, invokes the public constructor and initialization method, checks the `qseworks` menu name and settings descriptors and verifies the Java target.
- The headless harness uses the SDK’s figure list, settings descriptors, SettingsBase JSON serialization, callback methods and Java2D drawing. It supplies fictional chart data, a settings owner and a redraw counter. The test process uses an isolated user home under `build/`. JavaFX native-access and legacy time-zone warnings may appear from the host libraries.
- The suite passed 7,571 assertions including the arithmetic, 675 spacing/minimum/width combinations and their reversed input orders, mouse and menu paths, distinct votes, bar availability, replay clock, rewind, time and value translations, rendered line pixels, label access, zoom, series isolation and reset. The two PNGs are synthetic drawings from the packaged figure.
- Before the menu change, MotiveWave’s desktop registry recognized the JAR as a price overlay under QSE Works. A tester reported successful use. The automated suite exercises simulated chart services. It does not verify native pointer handling, live replay timing, theme rendering or persistence across workspace restarts. No trading performance has been evaluated. No broker, account, trading API, automatic wave detection or order action is involved.

## SDK references

MotiveWave’s [SDK index](https://motivewave.com/llms.txt) and [programming guide](https://www.motivewave.com/sdk/MotiveWave_SDK_Programming_Guide.md) describe public APIs, settings, lifecycle events and figures. The implementation was checked against [study](https://www.motivewave.com/sdk/api/study.md), [draw](https://www.motivewave.com/sdk/api/draw.md), [common](https://www.motivewave.com/sdk/api/common.md), [setting descriptors](https://www.motivewave.com/sdk/api/common.desc.md) and [menus](https://www.motivewave.com/sdk/api/common.menu.md), then compiled against the local `mwave_sdk.jar`.
