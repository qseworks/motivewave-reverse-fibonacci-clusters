package com.qseworks.reversefib;

import com.motivewave.platform.sdk.common.DataContext;
import com.motivewave.platform.sdk.common.DataSeries;
import com.motivewave.platform.sdk.common.DrawContext;
import com.motivewave.platform.sdk.common.SettingsBase;
import java.awt.Point;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import static com.qseworks.reversefib.Projections.*;

/** Resolve absolute timestamps on every redraw. Never store bar indexes or pixel positions. */
record ChartModel(List<Mark> marks, List<Swing> swings, Result result, Handle next,
                  String issue, boolean blocked) {
  static final String SCOPE = "anchors.series";
  record Handle(int slot, boolean end) {
    String key() { return "swing." + slot + (end ? ".end" : ".start"); }
    String label() { return "S" + slot + (end ? " end" : " start"); }
    Handle other() { return new Handle(slot, !end); }
    String field(SettingsBase settings) { return settings.getString(key(), "").strip(); }
  }
  record Mark(Handle handle, Pivot pivot) {}
  enum Snap { NEAREST, HIGH, LOW }

  static boolean occupied(SettingsBase prefs, int n) {
    return !new Handle(n, false).field(prefs).isEmpty() || !new Handle(n, true).field(prefs).isEmpty();
  }

  static boolean any(SettingsBase prefs) {
    for (int n = 1; n <= MAX_SWINGS; n++) if (occupied(prefs, n)) return true;
    return false;
  }

  static String scope(DataContext data) {
    if (data == null || data.getDataSeries() == null || data.getInstrument() == null) return "";
    var size = data.getDataSeries().getBarSize();
    String symbol = data.getInstrument().getSymbol();
    if (size == null || size.getKey() == null || size.getKey().isBlank() || symbol == null || symbol.isBlank())
      return "";
    return symbol.length() + "#" + symbol + "|" + size.getKey() + "|" + data.isRTH()
        + "|" + data.getInstrument().getDataSource() + "|" + data.getDataSeries().getBarData();
  }

  // Includes settings-only entry. Never transfer an existing binding when a chart changes.
  static void bind(SettingsBase prefs, DataContext data) {
    String saved = prefs.getString(SCOPE, "");
    if (!any(prefs)) {
      if (!saved.isEmpty()) prefs.setValue(SCOPE, "");
    } else if (saved.isEmpty() && !scope(data).isEmpty()) {
      prefs.setValue(SCOPE, scope(data));
    }
  }

  private static ChartModel hidden(String why) {
    return new ChartModel(List.of(), List.of(), new Result(List.of(), List.of()), null, why, true);
  }

  static ChartModel read(DataContext data, SettingsBase prefs) {
    String chart = scope(data);
    if (chart.isEmpty()) return hidden("Waiting for the chart");
    if (any(prefs) && !chart.equals(prefs.getString(SCOPE, ""))) return hidden("Different series · return or reset");
    var marks = new ArrayList<Mark>();
    var swings = new ArrayList<Swing>();
    var seen = new HashSet<Pair>();
    Handle partial = null, free = null;
    String issue = "";
    for (int slot = 1; slot <= MAX_SWINGS; slot++) {
      Handle a = new Handle(slot, false), b = a.other();
      String first = a.field(prefs), last = b.field(prefs);
      if (first.isEmpty() && last.isEmpty()) {
        if (free == null) free = a;
        continue;
      }
      try {
        if (first.isEmpty() || last.isEmpty()) {
          Handle present = first.isEmpty() ? b : a;
          if (partial == null) partial = present.other();
          var pivot = Pivot.parse(present.field(prefs));
          closeTime(data, pivot.time());
          marks.add(new Mark(present, pivot));
          continue;
        }
        Pivot start = Pivot.parse(first), end = Pivot.parse(last);
        closeTime(data, start.time());
        var swing = new Swing(slot, start, end, closeTime(data, end.time()));
        if (!seen.add(swing.id())) throw new IllegalArgumentException("Duplicate swing");
        swings.add(swing);
        marks.add(new Mark(a, start));
        marks.add(new Mark(b, end));
      } catch (IllegalArgumentException ex) {
        if (issue.isEmpty()) issue = "S" + slot + " · " + ex.getMessage();
      }
    }

    var enabled = EnumSet.noneOf(Ratio.class);
    for (Ratio r : Ratio.values()) if (prefs.is(r.key(), r != Ratio.R3000)) enabled.add(r);
    if (enabled.isEmpty()) issue = "Enable a ratio in Settings";
    BigDecimal width = null;
    if (prefs.is(ReverseFibonacciClusters.CLUSTER, true)) {
      var tick = data.getInstrument().getTickSize();
      int ticks = Math.max(0, prefs.getInteger(ReverseFibonacciClusters.TICKS, 4));
      if (ticks == 0) width = BigDecimal.ZERO;
      else if (tick > 0 && Double.isFinite(tick)) width = BigDecimal.valueOf(tick).multiply(BigDecimal.valueOf(ticks));
      else if (issue.isEmpty()) issue = "No tick size · zones paused";
    }
    int minimum = Math.max(2, prefs.getInteger(ReverseFibonacciClusters.MINIMUM, 2));
    var result = calculate(swings, enabled, width, minimum);
    return new ChartModel(List.copyOf(marks), List.copyOf(swings), result, partial == null ? free : partial, issue, false);
  }

  /** Exact matches only. A replay host may retain already-completed bars ahead of the cursor. */
  static long closeTime(DataContext data, long time) {
    DataSeries series = data.getDataSeries();
    int n = series.size();
    int i = n == 0 ? -1 : series.findIndex(time);
    if (i < 0 || i >= n || series.getStartTime(i) != time)
      throw new IllegalArgumentException("Load the exact bar");
    if ((i > 0 && series.getStartTime(i - 1) == time) || (i + 1 < n && series.getStartTime(i + 1) == time))
      throw new IllegalArgumentException("Duplicate bar time");
    long close = series.getEndTime(i);
    if (close <= time || !series.isBarComplete(i) || (data.isReplayMode() && data.getCurrentTime() < close))
      throw new IllegalArgumentException("Waiting for bar close");
    return close;
  }

  /** Compare displayed bar centers across session gaps. No automatic snap in blank future space. */
  static Pivot pick(DrawContext ctx, Point click, Snap snap) {
    var data = ctx.getDataContext();
    var bars = data.getDataSeries();
    int n = bars.size(), lo = 0, hi = n;
    while (lo < hi) {
      int mid = (lo + hi) >>> 1;
      if (ctx.translateTimeD(bars.getStartTime(mid)) < click.x) lo = mid + 1;
      else hi = mid;
    }
    int winner = -1;
    double radius = Math.max(0.75, ctx.getBarWidthAsDouble() * 0.55);
    for (int i = Math.max(0, lo - 1); i < Math.min(n, lo + 1); i++) {
      double dx = Math.abs(ctx.translateTimeD(bars.getStartTime(i)) - click.x);
      if (dx <= radius) { winner = i; radius = dx; }
    }
    if (winner < 0) throw new IllegalArgumentException("Choose a loaded bar");
    long time = bars.getStartTime(winner);
    closeTime(data, time);
    float high = bars.getHigh(winner), low = bars.getLow(winner);
    if (!Float.isFinite(high) || !Float.isFinite(low) || low > high)
      throw new IllegalArgumentException("Invalid high or low");
    boolean upper = snap == Snap.HIGH || (snap == Snap.NEAREST &&
        Math.abs(ctx.translateValueD(high) - click.y) <= Math.abs(ctx.translateValueD(low) - click.y));
    float price = upper ? high : low;
    var instrument = data.getInstrument();
    BigDecimal saved = new BigDecimal(Float.toString(price));
    double tick = instrument.getTickSize();
    if (tick > 0 && Double.isFinite(tick)) {
      double rounded = instrument.round((double) price);
      if (!Double.isFinite(rounded)) throw new IllegalArgumentException("Invalid tick price");
      saved = BigDecimal.valueOf(rounded);
    }
    return new Pivot(time, saved);
  }

  static void validateEdit(DataContext data, SettingsBase prefs, Handle handle, Pivot candidate) {
    String other = handle.other().field(prefs);
    if (other.isEmpty()) return;
    var peer = Pivot.parse(other);
    long peerClose = closeTime(data, peer.time());
    var swing = handle.end ? new Swing(handle.slot, peer, candidate, closeTime(data, candidate.time()))
        : new Swing(handle.slot, candidate, peer, peerClose);
    for (int slot = 1; slot <= MAX_SWINGS; slot++) {
      if (slot == handle.slot) continue;
      Pair pair;
      try {
        var first = new Handle(slot, false);
        if (first.field(prefs).isEmpty() || first.other().field(prefs).isEmpty()) continue;
        pair = new Pair(Pivot.parse(first.field(prefs)).time(), Pivot.parse(first.other().field(prefs)).time());
      } catch (IllegalArgumentException ex) {
        continue; // A malformed, unrelated manual field must not block editing.
      }
      if (pair.equals(swing.id())) throw new IllegalArgumentException("Already used by S" + slot);
    }
  }
}
