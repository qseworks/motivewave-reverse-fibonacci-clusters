# Reverse Fibonacci Clusters

A MotiveWave overlay for measuring completed corrections and finding prices where separate projections agree. Pick up to six swings by hand. Each one projects back through its start, with an arrow, ratio and price beside each level. An amber band identifies the swings that contributed to a cluster.

**[Download the v1.0.0 JAR](https://github.com/qseworks/motivewave-reverse-fibonacci-clusters/releases/download/v1.0.0/ReverseFibonacciClusters.jar)** · [Release notes](https://github.com/qseworks/motivewave-reverse-fibonacci-clusters/releases/tag/v1.0.0) · [Installation](#install-and-add-the-study) · [Five-minute chart check](#five-minute-chart-check) · [Build and test](#build-and-check)

![Three falling corrections produce upward projections. The three 1.382 levels fall within a four-tick band.](docs/up.png)

*The three upward projections land at 101.910, 101.928 and 101.946. Their 0.036 spread fits inside four 0.01 ticks. Both previews use fictional one-minute candles rendered by the packaged study.*

## Install and add the study

1. [Build the current JAR](#build-and-check) for the **qseworks** menu or download the earlier [ReverseFibonacciClusters.jar](https://github.com/qseworks/motivewave-reverse-fibonacci-clusters/releases/download/v1.0.0/ReverseFibonacciClusters.jar). Use a MotiveWave installation that supports Java 25 studies. GitHub’s source archives are for building and testing.
2. Choose **Study → All Studies → Import** and select the JAR. See [MotiveWave’s custom study instructions](https://docs.motivewave.com/knowledge-base/study/add-a-custom-study).
3. On a chart with ordinary time bars, choose **Study → qseworks → Reverse Fibonacci Clusters** for the current build. The v1.0.0 release uses **Study → QSE Works**. You can also search by name under **All Studies**.
4. Find **+ S1** at the lower left of the price chart. You should see the controls immediately. Price levels appear after you mark the first pair. A cluster needs at least two distinct pairs by default.

Start with a linear price axis and room on the right for labels. The overlay leaves the chart scale alone. Zoom out vertically if the panel reports off-scale levels.

The current `qseworks` build has SHA-256 `7a81db0ae6b61787dbb0c0b0de5d03542d58612cb70e15dbbb6ebb9e40336f36`. The v1.0.0 JAR’s SHA-256 is `026f899b0f3196c519ba5981b1c1eb9c8069d9ade06f16dfd5a05851e7b5f3f0`. This study has no account connection, trading actions, signals or alerts.

## Five-minute chart check

1. **Mark one correction.** Click **+ S1** at lower left, then click near a completed high and a later completed low. The closer wick snaps to the instrument tick. While marking, right-click a bar to select its high or low explicitly. Look for two upward arrows, a solid 1.382 line and a dashed 2.000 line. A low followed by a high gives downward arrows.
2. **Check the arithmetic.** Open settings, **S1 – S3**, and inspect the two saved prices. With a high of 120 and a low of 100 the targets are **127.64** and **140**. For a rise from 100 to 120 they are **92.36** and **80**. Your chart uses its own prices. The formula below works for either direction.
3. **Force a visible cluster.** Mark **+ S2** on two different completed bars. In settings keep the new timestamps and copy just S1’s two prices into the corresponding S2 fields. Set **Maximum total width in ticks** to 0. The two matching projections should each give a single amber line labeled **2 swings**. Increase **Minimum distinct swings** to 3 and both amber lines should disappear. This deliberate manual test uses fictional prices. Restore the defaults of 4 and 2 afterward.
4. **Edit and replay.** Click a dot, then its replacement bar. Try a different bar size and return. The saved marks should disappear and return. If you use replay, rewind before the second swing finishes. Its projections and any band needing it should be hidden until its ending bar closes.
5. **Clear the test.** Select **Reset → Clear?** to remove all pairs in this instance. Click elsewhere to cancel confirmation. Before clearing, optionally save and reopen the test chart to check native persistence.

### Marking and editing

- A pair is chronological. Start at the first extreme of the correction and end at its last extreme. For wave 3 mark wave 2. For wave 5 mark wave 4. For C mark B.
- **Stop** releases chart clicks. A saved first dot remains available for **End S1**. Right-click the study controls to move a named mark or remove a particular swing. A failed click leaves the previous coordinates intact.
- **S1 – S3** and **S4 – S6** accept the exact bar start in UTC plus a decimal price, such as `2026-01-05T14:30:00Z 120`. Epoch milliseconds also work. Use a space and a decimal point. A typed price is used as entered, even outside the candle. Clear both fields to remove that pair.
- **Projections** controls the three ratios, cluster width and minimum, colors, text and swing marks. Hide **Individual levels** to show only bands. Move **Controls at top left** if the panel covers a bar. Hover a dot or a price label for details.
- Use unique, loaded bar start times. The study saves snapshots with the instance, bound to the instrument symbol, data source, bar size, bar data and regular-hours mode. To reuse it on a different series, return to the original chart or deliberately reset. Each instance holds one set of marks.

## What the study measures

Jeffrey Kennedy’s reverse measurement uses a preceding swing. For a correction starting at price **P** and ending at **Q**, the opposite-direction target is

```text
Q + r × (P − Q)  =  P + (r − 1) × (P − Q)
```

The full **138.2%** starts at Q. Only **38.2%** lies beyond P. Adding a further 138.2% at P would put a 120 → 100 move at 147.64, which is a different construction. This study takes two points. No third projection anchor is used.

| Correction | Direction | 1.382 | 2.000 | 3.000, optional |
| --- | --- | ---: | ---: | ---: |
| 120 → 100 | Up | 127.64 | 140 | 160 |
| 100 → 120 | Down | 92.36 | 80 | 60 |

Kennedy describes the two primary ratios, occasional 3.000 and confluence across several swings. The following numerical rules are choices for this implementation.

- **Width** is the largest permitted high minus low across an entire zone, inclusive. The default is 4 instrument ticks. At a 0.01 tick that means 0.04 price units. Zero accepts exact matches only. A missing tick size pauses nonzero-width clustering. Target prices are unrounded decimals and may fall between ticks.
- **Votes** come from distinct pairs of bar start times. Reusing the same two bars or changing their prices cannot add a vote. Distinct pairs can overlap or share one bar. This counts selections and makes no assumption of statistical independence. The default minimum is two. The same ratio or different enabled reverse ratios may agree. Up and down targets are always grouped separately.
- **Selection** considers every bounded price interval. The group with most distinct swings wins, then the narrower interval, then the lower price. The same procedure repeats above and below the chosen band. Adjacent near misses cannot chain into an oversized zone. Exact outer target prices set the edges. The tolerance adds no padding. Coincident edges draw one line.
- **Timing** uses the end time of the ending bar for a projection and the latest contributing close for a band. Both bars must exist, have unique timestamps and be complete. In replay the SDK clock must also have reached each close. The drawing recomputes the current grouping, so a later swing can change or replace an earlier zone. No historical sequence of old zones is retained. Choosing pivots after the fact introduces hindsight.

![Three rising corrections produce a downward cluster.](docs/down.png)

*Mirrored synthetic example. The 1.382 zone runs from 98.054 to 98.09.*

### Limits

The study skips off-screen projections. Dense labels move with leader lines and short charts prioritize band labels. Dots or labels near each other can overlap, so use the context menu for precise edits. A level outside the visible range may require a wider price axis. The price calculation is arithmetic even when a chart uses another display transform. Use standard time bars with unique timestamps. Non-time bars and nonstandard transforms remain unverified. Changing historical OHLC data will not move a saved price.

## Build and check

Use a JDK capable of `--release 25` and your own MotiveWave installation. On macOS the script detects Homebrew OpenJDK and looks in `/Applications/MotiveWave.app/Contents`. Set `JAVA_HOME`, `MOTIVEWAVE_HOME`, `MW_SDK` or `MW_RUNTIME` to override these locations. The runtime classpath needs the app’s Java and JavaFX libraries for headless SDK tests.

```bash
./build.sh
# Only compile and package when just the SDK is present
./build.sh --jar-only
```

The full command loads the JAR, runs synthetic cases and writes previews to `build/up.png` and `build/down.png`. Both commands output `dist/ReverseFibonacciClusters.jar`. Neither installs the study or launches MotiveWave. Further details, source notes and exact fixtures are in [verification.md](docs/verification.md).
