package com.qseworks.reversefib;

import com.motivewave.platform.sdk.common.BarSize;
import com.motivewave.platform.sdk.common.SettingsBase;
import com.motivewave.platform.sdk.common.menu.Menu;
import com.motivewave.platform.sdk.common.menu.MenuItem;
import com.motivewave.platform.sdk.study.StudyHeader;
import java.awt.Point;
import java.awt.Rectangle;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.jar.JarFile;
import static com.qseworks.reversefib.ChartModel.*;
import static com.qseworks.reversefib.Fixture.*;
import static com.qseworks.reversefib.Projections.*;
import static com.qseworks.reversefib.Projections.Ratio.*;
import static com.qseworks.reversefib.ReverseFibonacciClusters.*;

public final class StudyTest {
  private static int assertions;

  static void check(boolean ok, String message) {
    assertions++;
    if (!ok) throw new AssertionError(message);
  }

  static void near(double actual, double expected) {
    check(Math.abs(actual - expected) < 1e-7, actual + " != " + expected);
  }

  static BigDecimal d(String value) { return new BigDecimal(value); }
  static void exact(BigDecimal actual, String expected) {
    check(actual.compareTo(d(expected)) == 0, actual + " != " + expected);
  }

  static void reject(Runnable task, String why) {
    try { task.run(); } catch (IllegalArgumentException ok) { check(true, why); return; }
    throw new AssertionError(why);
  }

  static Swing swing(int n, String p, String q) {
    return new Swing(n, new Pivot(n * 10L, d(p)), new Pivot(n * 10L + 2, d(q)), n * 10L + 3);
  }

  static void math() {
    Swing downLeg = swing(1, "120", "100"), upLeg = swing(2, "100", "120");
    exact(downLeg.project(R1382).price(), "127.64");
    exact(downLeg.project(R2000).price(), "140");
    exact(downLeg.project(R3000).price(), "160");
    exact(upLeg.project(R1382).price(), "92.36");
    exact(upLeg.project(R2000).price(), "80");
    exact(upLeg.project(R3000).price(), "60");
    exact(swing(1, "110", "100").project(R1382).price(), "113.82");
    check(downLeg.side() == Side.UP && upLeg.side() == Side.DOWN, "opposes correction");
    reject(() -> swing(1, "110", "110.0"), "flat");
    reject(() -> new Swing(2, upLeg.end(), upLeg.start(), 99), "reverse times");
    reject(() -> new Swing(2, upLeg.start(), new Pivot(upLeg.start().time(), d("5")), 99), "same time");
    for (String bad : List.of("abc", "2026-02-30T00:00:00Z 1", "0 NaN", "1 Infinity", "1 1e100000", "1 1.3 2",
        "2026-01-05T14:30:00.0001Z 123")) reject(() -> Pivot.parse(bad), bad);
    var p = Pivot.parse("2026-01-05T14:30:00Z -12.345678901234");
    check(p.time() == BASE && Pivot.parse(p.encode()).equals(p) && Pivot.parse(BASE + " -12.345678901234").equals(p),
        "absolute timestamps and precision");
    System.out.println("PASS  120 to 100 projects 127.64 / 140, 100 to 120 projects 92.36 / 80. Invalid inputs rejected.");
  }

  static void clusters() {
    // Synthetic units, chosen to recreate the geometry of a three-level 1.382 illustration.
    var a = swing(1, "100.04", "95.04");
    var b = swing(2, "100.904", "97.904");
    var c = swing(3, "101.577", "100.077");
    var all = List.of(c, b, a);
    var one = Set.of(R1382);
    var result = calculate(all, one, d(".2"), 3);
    var z = result.zones().getFirst();
    exact(z.low(), "101.95"); exact(z.high(), "102.15");
    exact(result.levels().get(1).price(), "102.05");
    check(z.slots().equals(List.of(1, 2, 3)) && z.available() == c.available(), "distinct, latest known");
    check(calculate(all, one, d(".1999999"), 3).zones().isEmpty(), "no chained third vote");
    var split = calculate(all, one, d(".10"), 2).zones();
    check(split.size() == 1 && split.getFirst().slots().equals(List.of(1, 2)), "tie picks lower price");
    var inner = calculate(List.of(c, b), one, d(".10"), 2).zones().getFirst();
    exact(inner.low(), "102.05"); exact(inner.high(), "102.15");
    var ratios = EnumSet.allOf(Ratio.class);
    var duplicate = new Swing(2, a.start(), a.end(), a.available());
    var changed = new Swing(3, new Pivot(a.start().time(), d("120")), a.end(), a.available());
    var repeat = calculate(List.of(a, duplicate, changed), ratios, d("999"), 2);
    check(repeat.levels().size() == 3 && repeat.zones().isEmpty(), "no repeat votes");
    check(calculate(List.of(a, b), ratios, d("999"), 3).zones().isEmpty(), "never count ratios as swings");
    check(calculate(List.of(a, b), ratios, d("999"), 2).zones().stream()
        .allMatch(zone -> zone.slots().equals(List.of(1, 2))), "contributors unique in every band");
    check(calculate(List.of(swing(1, "110", "100"), swing(2, "130", "140")), Set.of(R2000), d("0"), 2)
        .zones().isEmpty(), "opposite directions isolated at the same price");
    var same = swing(2, "100.04", "95.04");
    check(calculate(List.of(a, same), one, d("0"), 2).zones().size() == 1, "coincident lines on different bars");
    check(calculate(all, one, null, 2).zones().isEmpty(), "optional clustering");
    var mixed = calculate(List.of(swing(1, "120", "100"), swing(2, "122.64", "117.64")),
        Set.of(R1382, R2000), d("0"), 2);
    exact(mixed.zones().getFirst().low(), "127.64");
    // Independent invariant checks across several spacings, permutations and thresholds.
    for (int step = 0; step <= 8; step++) {
      var moves = new ArrayList<Swing>();
      for (int i = 1; i <= 6; i++) {
        var base = BigDecimal.valueOf(10000L + i * step + i % 3, 2);
        moves.add(swing(i, decimal(base), decimal(base.subtract(d("0.10")))));
      }
      for (int min = 2; min <= 6; min++) for (int ticks = 0; ticks < 15; ticks++) {
        var width = BigDecimal.valueOf(ticks, 2);
        var r = calculate(moves, ratios, width, min);
        check(r.equals(calculate(moves.reversed(), ratios, width, min)), "stable permutation");
        BigDecimal prior = null;
        for (var zone : r.zones()) {
          check(zone.high().subtract(zone.low()).compareTo(width) <= 0, "max diameter");
          check(prior == null || zone.low().compareTo(prior) > 0, "disjoint");
          prior = zone.high();
          var covered = r.levels().stream().filter(l -> l.price().compareTo(zone.low()) >= 0
              && l.price().compareTo(zone.high()) <= 0).toList();
          var unique = covered.stream().map(l -> l.swing().slot()).distinct().sorted().toList();
          check(unique.equals(zone.slots()) && unique.size() >= min, "distinct swings");
          check(zone.low().equals(covered.getFirst().price()) && zone.high().equals(covered.getLast().price()), "exact edges");
        }
      }
    }
    System.out.println("PASS  Decimal boundaries, identical prices, ratios, unique votes, direction and bounded spread.");
  }

  static void jar() throws Exception {
    var path = Path.of(ReverseFibonacciClusters.class.getProtectionDomain().getCodeSource().getLocation().toURI());
    check(path.getFileName().toString().equals("ReverseFibonacciClusters.jar"), "from release jar");
    int entryCount = 0;
    try (var file = new JarFile(path.toFile())) {
      for (var e : file.stream().filter(entry -> !entry.isDirectory()).toList()) {
        String name = e.getName();
        check(name.matches("com/qseworks/reversefib/[A-Za-z0-9$]+[.]class"), "only study binaries");
        var bytes = file.getInputStream(e).readNBytes(8);
        check(bytes[6] == 0 && bytes[7] == 69, "Java 25");
        var type = Class.forName(name.substring(0, name.length() - 6).replace('/', '.'));
        if (!type.isAnnotationPresent(StudyHeader.class)) continue;
        entryCount++;
        var study = (ReverseFibonacciClusters)type.getConstructor().newInstance();
        var header = study.getHeader();
        check(header.name().equals("Reverse Fibonacci Clusters") && header.menu().equals("QSE Works"), "study identity");
        check(header.overlay() && !header.signals() && !header.strategy(), "no strategy or signals");
        study.initialize(null);
        var sd = study.getSettingsDescriptor();
        for (int n = 1; n <= MAX_SWINGS; n++) {
          var a = new Handle(n, false);
          for (var h : List.of(a, a.other())) check(!sd.getSetting(h.key()).isAllowUserDefaults(), "per study marks");
        }
        check(!sd.getSetting(SCOPE).isAllowUserDefaults(), "private series");
      }
    }
    check(entryCount == 1, "one study");
    System.out.println("PASS  Loaded JAR entry point, SDK initialization and settings descriptors in the headless harness.");
  }

  // SettingsBase supplies the real SDK descriptors and JSON round trip. Only the
  // workstation's preferences owner and paint notification need substitution.
  static final class Harness extends ReverseFibonacciClusters {
    final Fixture chart;
    final SettingsBase settings;
    int redraws;
    Harness(Fixture chart) {
      this.chart = chart;
      initialize(null);
      settings = new SettingsBase(getSettingsDescriptor());
      onNewDataSeries(chart.data);
    }
    @Override SettingsBase preferences() { return settings; }
    @Override protected void notifyRedraw() { redraws++; }
    Overlay overlay() {
      check(getFigures().size() == 1, "replace figure");
      var f = (Overlay)getFigures().getFirst();
      f.layout(chart.ctx);
      return f;
    }
    Overlay.Scene view() { return overlay().scene(chart.ctx); }
    ChartModel model() { return view().model(); }
    void click(Point p) {
      check(overlay().contains(p.x, p.y, chart.ctx), "hit target " + p);
      check(!onClick(p, 0), "study handles action");
    }
    void button(Rectangle box) { click(new Point((int)box.getCenterX(), (int)box.getCenterY())); }
    void add() { button(Overlay.tools(chart.bounds, settings).add()); }
    void reset() { button(Overlay.tools(chart.bounds, settings).reset()); }
    void menu(Point p, String... names) {
      List<?> items = onMenu("Price", p, chart.ctx).getMenuItems();
      for (String name : names) {
        var item = items.stream().map(MenuItem.class::cast).filter(i -> name.equals(i.getText())).findFirst().orElseThrow();
        if (item instanceof Menu menu) items = menu.getItems();
        else item.getAction().run();
      }
    }
    void fill(int pairs) {
      for (int i = 0; i < pairs; i++) {
        add();
        click(chart.pivot(2 * i));
        check(model().result().levels().size() == i * 2, "first mark alone cannot project");
        click(chart.pivot(2 * i + 1));
        check(target() == null && model().issue().isEmpty(), "complete swing " + i + " " + model().issue());
      }
    }
    void set(String key, Object value) { settings.setValue(key, value); onSettingsUpdated(chart.data); }
  }

  static void checkGeometry(Fixture c, Overlay.Scene v) {
    check(v.pins().size() == 6 && v.rays().size() == 7, "all coordinates visible");
    for (int i = 0; i < AT.length; i++) {
      var pin = v.pins().get(i);
      near(pin.x(), c.x(AT[i])); near(pin.y(), c.y(c.price(LEVELS[i])));
    }
    var zone = v.model().result().zones().getFirst();
    check(zone.side() == (c.up ? Side.UP : Side.DOWN), "cluster direction");
    exact(zone.low(), c.up ? "101.91" : "98.054");
    exact(zone.high(), c.up ? "101.946" : "98.09");
    check(zone.label().contains("S1 + S2 + S3") && zone.label().startsWith(c.up ? "↑" : "↓"), "contributors");
    var band = v.rays().getFirst();
    check(band.band(), "band geometry");
    near(band.x(), Math.max(c.bounds.x, c.x(49)));
    near(band.top(), c.y(zone.high().doubleValue())); near(band.bottom(), c.y(zone.low().doubleValue()));
    double[][] expected = {{101.91, 105}, {101.928, 104.4}, {101.946, 103.8}};
    for (int i = 0; i < 3; i++) for (int r = 0; r < 2; r++) {
      String prefix = (c.up ? "↑" : "↓") + "  S" + (i + 1) + "   " + (r == 0 ? "1.382" : "2.000");
      var line = v.rays().stream().filter(l -> l.label().startsWith(prefix)).findFirst().orElseThrow();
      near(line.top(), c.y(c.price(expected[i][r]))); near(line.bottom(), line.top());
      near(line.x(), Math.max(c.bounds.x, c.x(AT[2 * i + 1] + 1)));
    }
  }

  static void chart(boolean up, Path folder) throws Exception {
    var c = new Fixture(up);
    var h = new Harness(c);
    check(h.model().marks().isEmpty() && !h.model().blocked(), "starts empty");
    check(!h.overlay().contains(724, 124, c.ctx) && h.onClick(new Point(724, 124), 0), "normal chart events");
    h.fill(3);
    check(c.reads == 12, "two extrema per click");
    checkGeometry(c, h.view());
    var picture = c.paint(h.overlay(), folder.resolve(up ? "up.png" : "down.png"));
    int row = (int)Math.round(c.y(c.price(105)));
    var pixel = new java.awt.Color(picture.getRGB(275, row + 61));
    check(up ? pixel.getBlue() > 110 : pixel.getRed() > 100, "first 2.000 ray actually painted");
    var mark = c.pivot(0);
    check(h.overlay().getPopupMessage(mark.x, mark.y, c.ctx).contains("S1 start"), "price popup");
    var labels = new java.util.HashSet<String>();
    var figure = h.overlay();
    for (int y = c.bounds.y; y < c.bounds.getMaxY(); y++) {
      String tip = figure.getPopupMessage(c.bounds.getMaxX() - 45, y, c.ctx);
      if (tip != null) labels.add(tip);
    }
    for (var ray : h.view().rays()) check(labels.contains(ray.label()), "each label reachable " + ray.label());
    var saved = h.settings.toJson();
    var restored = new Harness(c);
    restored.settings.fromJson(saved);
    restored.onNewDataSeries(c.data);
    check(saved.equals(restored.settings.toJson()), "real SDK settings JSON round trip");
    checkGeometry(c, restored.view());
    restored.onDataSeriesUpdated(c.data);
    restored.onSettingsUpdated(c.data);
    restored.onBarClose(c.data);
    check(restored.redraws > 0, "close redraw");
    c.left = -212.27; c.gap = 16.375; c.scale = 46.475;
    restored.onDataSeriesMoved(c.data);
    checkGeometry(c, restored.view());
    c.log = true;
    checkGeometry(c, restored.view());
    c.left = -450; c.log = false;
    checkGeometry(c, restored.view());
    c.scale = 180;
    if (!up) check(restored.view().rays().size() == 2, "last 0.2 pixels of band and one level visible");
    c.scale = 200;
    check(restored.view().offscreen() == 7 && restored.view().rays().isEmpty(), "off-scale prices don't pin to edge");
    c.scale = 48; c.left = 47.25; c.gap = 14.125;
    check(c.reads == 12, "redrawing never resamples extrema");
    restored.set(TICKS, 3);
    check(restored.model().result().zones().getFirst().slots().size() == 2, "width in ticks");
    restored.set(MINIMUM, 3);
    check(restored.model().result().zones().isEmpty(), "minimum votes");
    restored.set(TICKS, 4);
    check(restored.model().result().zones().size() == 1, "inclusive bounds");
    restored.set(R3000.key(), true);
    check(restored.model().result().levels().size() == 9, "third ratio opt-in");
    restored.set(R3000.key(), false);
    restored.set(SHOW_LINES, false);
    check(restored.view().rays().size() == 1 && restored.view().rays().getFirst().band(), "clusters only");
    restored.set(SHOW_MARKS, false);
    check(restored.view().pins().isEmpty(), "hide pins");
    restored.set(CLUSTER, false);
    check(restored.view().rays().isEmpty(), "clustering off");
    restored.set(SHOW_LINES, true);
    check(restored.view().rays().size() == 6, "levels alone");
    restored.set(CLUSTER, true);
    c.tick = Double.NaN;
    check(!restored.model().issue().isEmpty() && restored.view().rays().size() == 6, "unknown tick size");
    c.tick = .01;
    restored.set(R1382.key(), false);
    restored.set(R2000.key(), false);
    check(restored.view().rays().isEmpty() && restored.model().issue().contains("ratio"), "all ratios disabled");
    c.bounds.setSize(450, 175);
    c.paint(restored.overlay(), null);
    System.out.println("PASS  " + (up ? "Upward" : "Downward") + " clicks, drawing, pan, scaling, serialization and toggles.");
  }

  static void replay() throws Exception {
    var c = new Fixture(true);
    var h = new Harness(c);
    h.fill(3);
    var saved = h.settings.toJson();
    c.replay = true;
    for (int complete = 0; complete <= 3; complete++) {
      int end = complete == 0 ? 0 : AT[complete * 2 - 1] + 1;
      c.now = BASE + end * STEP;
      h.onDataSeriesUpdated(c.data);
      var scene = h.view();
      check(scene.model().swings().size() == complete, "completed pairs at clock " + end);
      check(scene.model().result().levels().size() == complete * 2, "no early level");
      check(scene.pins().size() == complete * 2, "no future pin");
      if (complete < 2) check(scene.model().result().zones().isEmpty(), "no early cluster");
      else check(scene.model().result().zones().getFirst().slots().size() == complete, "only available contributors");
      if (complete > 0) {
        c.now--;
        check(h.model().swings().size() == complete - 1, "1ms before endpoint close");
        c.now++;
        c.developing = end - 1;
        check(h.model().swings().size() == complete - 1, "wait for SDK completion flag");
        c.developing = -1;
      }
    }
    var oldFigure = h.overlay();
    c.now = BASE + STEP;
    c.paint(oldFigure, null);
    check(oldFigure.scene(c.ctx).rays().isEmpty(), "rewind draw without recalculation");
    c.now = BASE + 60 * STEP;
    c.count = 31;
    check(h.model().swings().size() == 1 && h.model().result().zones().isEmpty(), "truncated replay feed");
    c.count = 62; c.first = AT[0] + 1;
    check(h.model().swings().size() == 2 && h.model().swings().getFirst().slot() == 2, "missing start isolated");
    c.first = 0;
    c.times[15] += 1;
    check(h.model().swings().size() == 2, "no nearby fallback");
    c.times[15]--;
    c.times[16] = c.times[15];
    check(h.model().swings().size() == 2 && h.model().issue().contains("Duplicate"), "ambiguous time");
    c.times[16] += STEP;
    h.onDataSeriesUpdated(c.data);
    checkGeometry(c, h.view());
    check(saved.equals(h.settings.toJson()), "clock and history never change marks");
    h.add();
    c.symbol = "OTHER";
    h.onNewDataSeries(c.data);
    check(h.target() == null && h.model().blocked() && h.view().pins().isEmpty() && h.view().rays().isEmpty(), "symbol isolation");
    h.add();
    check(h.target() == null, "no marking on wrong instrument");
    c.symbol = "DEMO";
    c.size = BarSize.minute(5);
    h.onNewDataSeries(c.data);
    check(h.model().blocked() && h.view().rays().isEmpty(), "timeframe isolation");
    c.size = BarSize.minute(1); c.rth = false;
    check(h.model().blocked(), "session isolation");
    c.rth = true;
    h.onNewDataSeries(c.data);
    checkGeometry(c, h.view());
    check(saved.equals(h.settings.toJson()), "restored exactly");
    System.out.println("PASS  Replay clock, partial bars, rewind, missing or duplicate timestamps and symbol/timeframe changes.");
  }

  static void edits() {
    var c = new Fixture(true);
    var h = new Harness(c);
    h.add();
    c.developing = AT[0];
    h.click(c.pivot(0));
    check(c.reads == 0 && !any(h.settings) && h.message().contains("close"), "refuse opening bar before price read");
    c.developing = -1; c.replay = true; c.now = BASE + STEP;
    h.click(c.pivot(0));
    check(c.reads == 0 && !any(h.settings), "future clicks blocked");
    c.replay = false;
    h.click(new Point(1020, 186));
    check(!any(h.settings), "blank future space");
    h.menu(c.pivot(0), "Set S1 start at high");
    check(h.target().end() && h.model().marks().size() == 1, "context menu sets high");
    var saved = h.settings.toJson();
    h.click(c.at(5, 99.34));
    check(!h.message().isEmpty() && saved.equals(h.settings.toJson()), "same candle rejected");
    h.click(c.at(1, 98));
    check(saved.equals(h.settings.toJson()), "earlier candle rejected");
    h.menu(c.pivot(1), "Set S1 end at low");
    check(h.target() == null && h.model().swings().size() == 1, "explicit low");
    saved = h.settings.toJson();
    h.click(c.pivot(0));
    h.click(c.pivot(3));
    check(saved.equals(h.settings.toJson()), "rejected edit preserves original");
    h.click(c.at(6, c.high[6]));
    check(h.model().swings().getFirst().start().time() == c.times[6], "dot edit");
    h.menu(c.pivot(1), "Move mark", "S1 start");
    h.click(c.pivot(0));
    check(saved.equals(h.settings.toJson()), "menu edit exact restore");
    h.add();
    h.click(c.pivot(0));
    h.click(c.pivot(1));
    check(h.model().swings().size() == 1 && h.message().contains("Already"), "reject duplicate pair");
    h.add();
    check(h.target() == null && h.model().next().equals(new Handle(2, true)), "stop, retain partial");
    h.menu(c.pivot(0), "Remove swing", "S2");
    check(saved.equals(h.settings.toJson()), "remove single swing");
    h.reset();
    check(h.confirming() && saved.equals(h.settings.toJson()), "confirmation step");
    h.click(new Point(222, 120));
    check(!h.confirming() && saved.equals(h.settings.toJson()), "cancel");
    h.reset(); h.reset();
    check(!any(h.settings) && h.settings.getString(SCOPE, "").isBlank(), "reset clears scope");
    System.out.println("PASS  Bar selection, explicit high/low, correction, duplicate rejection, stop, remove and reset.");
  }

  static void manual() {
    var c = new Fixture(true);
    var h = new Harness(c);
    var a = new Handle(1, false);
    var b = new Handle(2, false);
    h.set(a.key(), java.time.Instant.ofEpochMilli(BASE).toString() + " 120");
    h.set(a.other().key(), c.times[1] + " 100");
    check(scope(c.data).equals(h.settings.getString(SCOPE, "")), "manual input binds");
    exact(h.model().result().levels().getFirst().price(), "127.64");
    c.symbol = "OTHER";
    h.onNewDataSeries(c.data);
    check(h.model().blocked() && h.model().swings().isEmpty(), "manual fields bound to same symbol");
    c.symbol = "DEMO";
    h.onNewDataSeries(c.data);
    h.set(b.key(), c.times[0] + " 121");
    h.set(b.other().key(), c.times[1] + " 101");
    check(h.model().swings().size() == 1 && h.model().issue().contains("Duplicate"), "duplicate manually entered pair");
    h.set(b.key(), "invalid");
    check(h.model().swings().size() == 1 && !h.model().issue().isEmpty(), "bad field isolated");
    h.set(b.key(), c.times[2] + " 101");
    h.set(b.other().key(), c.times[3] + " 101.000");
    check(h.model().swings().size() == 1 && h.model().issue().contains("prices"), "equal endpoints hidden");
    for (int i = 1; i <= MAX_SWINGS; i++) {
      var mark = new Handle(i, false);
      h.set(mark.key(), c.times[(i - 1) * 2] + " 120");
      h.set(mark.other().key(), c.times[2 * i - 1] + " 100");
    }
    check(h.model().next() == null && h.model().swings().size() == MAX_SWINGS, "all slots");
    h.set(TICKS, 0); h.set(MINIMUM, MAX_SWINGS);
    var zones = h.model().result().zones();
    check(zones.size() == 2 && zones.getFirst().slots().size() == 6, "all six distinct at identical prices");
    h.reset(); h.reset();
    check(h.model().marks().isEmpty() && h.model().next().equals(a), "fresh start");
    System.out.println("PASS  Settings-only flow, validation, chart binding and six independent manual swings.");
  }

  public static void main(String[] args) throws Exception {
    jar(); math(); clusters();
    chart(true, Path.of(args[0]));
    chart(false, Path.of(args[0]));
    replay(); edits(); manual();
    System.out.println("PASS  " + assertions + " assertions");
  }
}
