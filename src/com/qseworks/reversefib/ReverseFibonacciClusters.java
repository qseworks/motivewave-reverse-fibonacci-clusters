package com.qseworks.reversefib;

import com.motivewave.platform.sdk.common.DataContext;
import com.motivewave.platform.sdk.common.Defaults;
import com.motivewave.platform.sdk.common.DrawContext;
import com.motivewave.platform.sdk.common.SettingsBase;
import com.motivewave.platform.sdk.common.desc.BooleanDescriptor;
import com.motivewave.platform.sdk.common.desc.ColorDescriptor;
import com.motivewave.platform.sdk.common.desc.IntegerDescriptor;
import com.motivewave.platform.sdk.common.desc.StringDescriptor;
import com.motivewave.platform.sdk.common.menu.Menu;
import com.motivewave.platform.sdk.common.menu.MenuDescriptor;
import com.motivewave.platform.sdk.common.menu.MenuItem;
import com.motivewave.platform.sdk.common.menu.MenuSeparator;
import com.motivewave.platform.sdk.study.Study;
import com.motivewave.platform.sdk.study.StudyHeader;
import java.awt.Color;
import java.awt.Point;
import java.util.ArrayList;
import java.util.List;
import static com.qseworks.reversefib.ChartModel.*;
import static com.qseworks.reversefib.Projections.*;

@StudyHeader(namespace="com.qseworks", id="REVERSE_FIBONACCI_CLUSTERS", menu="QSE Works",
    name="Reverse Fibonacci Clusters", label="Reverse Fib",
    desc="Mark each completed correction from start to end. The study projects in the opposite direction.",
    overlay=true, strategy=false, signals=false, supportsBarUpdates=false)
public class ReverseFibonacciClusters extends Study {
  static final String CLUSTER = "cluster", TICKS = "ticks", MINIMUM = "minimum",
      SHOW_LINES = "levels", SHOW_MARKS = "marks", SHOW_LABELS = "labels", TOP = "toolbar.top",
      UP = "up.color", DOWN = "down.color", BAND = "band.color";
  static final Color BLUE = new Color(0x3793ed), ROSE = new Color(0xe55c78), GOLD = new Color(0xf4ad37);

  private volatile Overlay active;
  private volatile Handle target;
  private volatile boolean confirming;
  private volatile String message = "";

  @Override public void initialize(Defaults defaults) {
    var sd = createSD();
    var tab = sd.addTab("Projections");
    var ratios = tab.addGroup("Reverse ratios");
    for (Ratio r : Ratio.values())
      ratios.addRow(new BooleanDescriptor(r.key(), r.toString(), r != Ratio.R3000));
    var zones = tab.addGroup("Same-direction clusters");
    zones.addRow(new BooleanDescriptor(CLUSTER, "Show clusters", true));
    zones.addRow(new IntegerDescriptor(TICKS, "Maximum total width in ticks", 4, 0, 100000, 1));
    zones.addRow(new IntegerDescriptor(MINIMUM, "Minimum distinct swings", 2, 2, MAX_SWINGS, 1));
    var style = tab.addGroup("Display");
    style.addRow(new BooleanDescriptor(SHOW_LINES, "Individual levels", true),
        new BooleanDescriptor(SHOW_LABELS, "Price labels", true));
    style.addRow(new BooleanDescriptor(SHOW_MARKS, "Swing marks", true),
        new BooleanDescriptor(TOP, "Controls at top left", false));
    style.addRow(new ColorDescriptor(UP, "Up", BLUE), new ColorDescriptor(DOWN, "Down", ROSE),
        new ColorDescriptor(BAND, "Cluster", GOLD));
    for (int start = 1; start <= MAX_SWINGS; start += 3) {
      var anchors = sd.addTab("S" + start + " – S" + (start + 2));
      var fields = anchors.addGroup("Bar start in UTC and price, e.g. 2026-01-05T14:30:00Z 120");
      for (int n = start; n < start + 3; n++) {
        var a = new Handle(n, false);
        for (var h : List.of(a, a.other())) {
          var setting = new StringDescriptor(h.key(), h.label(), "");
          setting.setAllowUserDefaults(false);
          setting.setDescription("Exact UTC bar start or epoch milliseconds, one space, decimal price. Clear both fields to remove.");
          fields.addRow(setting);
        }
      }
    }
    var scope = new StringDescriptor(SCOPE, "Saved chart", "");
    scope.setAllowUserDefaults(false);
    sd.addInvisibleSetting(scope);
    sd.addQuickSettings(CLUSTER, TICKS, MINIMUM, SHOW_LINES, SHOW_LABELS);
    createRD();
  }

  // The headless harness supplies the SDK's descriptor-backed SettingsBase.
  SettingsBase preferences() { return getSettings(); }
  Handle target() { return target; }
  boolean confirming() { return confirming; }
  String message() { return message; }

  @Override protected void calculateValues(DataContext data) {
    var prefs = preferences();
    bind(prefs, data);
    var figure = new Overlay(this, prefs);
    active = figure;
    setFigures(List.of(figure));
  }

  @Override public void onSettingsUpdated(DataContext data) {
    message = "";
    calculateValues(data);
  }

  @Override public void onNewDataSeries(DataContext data) {
    cancel();
    active = null;
    super.onNewDataSeries(data);
  }

  @Override public void clearState() {
    active = null;
    super.clearState();
  }

  @Override public void onBarClose(DataContext data) { notifyRedraw(); }

  @Override public void destroy() {
    active = null;
    cancel();
    super.destroy();
  }

  private void cancel() {
    target = null;
    confirming = false;
    message = "";
  }

  private void arm(Handle next) {
    cancel();
    target = next;
    notifyRedraw();
  }

  private void changed(SettingsBase prefs) {
    prefs.notifyUpdated();
    notifyRedraw();
  }

  private void remove(SettingsBase prefs, int slot) {
    cancel();
    var a = new Handle(slot, false);
    prefs.setValue(a.key(), "");
    prefs.setValue(a.other().key(), "");
    if (!any(prefs)) prefs.setValue(SCOPE, "");
    changed(prefs);
  }

  private void reset(SettingsBase prefs) {
    if (!confirming) {
      cancel();
      confirming = true;
      notifyRedraw();
      return;
    }
    cancel();
    for (int i = 1; i <= MAX_SWINGS; i++) {
      var h = new Handle(i, false);
      prefs.setValue(h.key(), "");
      prefs.setValue(h.other().key(), "");
    }
    prefs.setValue(SCOPE, "");
    changed(prefs);
  }

  private void place(DrawContext ctx, SettingsBase prefs, Point click, Handle h, Snap snap) {
    var data = ctx.getDataContext();
    if (!h.equals(target) || read(data, prefs).blocked()) { arm(null); return; }
    try {
      Pivot pivot = pick(ctx, click, snap);
      validateEdit(data, prefs, h, pivot);
      prefs.setValue(SCOPE, scope(data));
      prefs.setValue(h.key(), pivot.encode());
      target = h.other().field(prefs).isEmpty() ? h.other() : null;
      message = "";
      changed(prefs);
    } catch (IllegalArgumentException ex) {
      message = ex.getMessage();
      notifyRedraw();
    }
  }

  @Override public boolean onClick(Point p, int flags) {
    var overlay = active;
    if (overlay == null || overlay.context == null) return true;
    var ctx = overlay.context;
    var prefs = overlay.prefs;
    var tools = Overlay.tools(ctx.getBounds(), prefs);
    if (tools.reset().contains(p) && any(prefs)) reset(prefs);
    else if (confirming) arm(null);
    else if (tools.add().contains(p)) {
      var model = read(ctx.getDataContext(), prefs);
      arm(target == null ? model.next() : null);
    } else if (tools.panel().contains(p)) return true;
    else if (target != null && ctx.getBounds().contains(p)) place(ctx, prefs, p, target, Snap.NEAREST);
    else {
      Handle hit = overlay.markAt(ctx, p.x, p.y);
      if (hit == null) return true;
      arm(hit);
    }
    return false;
  }

  @Override public MenuDescriptor onMenu(String plotName, Point p, DrawContext ctx) {
    var overlay = active;
    if (overlay == null) return null;
    var prefs = overlay.prefs;
    var model = read(ctx.getDataContext(), prefs);
    var items = new ArrayList<MenuItem>();
    if (!model.blocked()) {
      Handle h = target;
      if (h != null) {
        var loc = new Point(p);
        items.add(new MenuItem("Set " + h.label() + " at high", () -> place(ctx, prefs, loc, h, Snap.HIGH)));
        items.add(new MenuItem("Set " + h.label() + " at low", () -> place(ctx, prefs, loc, h, Snap.LOW)));
        items.add(new MenuItem("Stop marking", () -> arm(null)));
      } else if (model.next() != null) {
        items.add(new MenuItem("Mark " + model.next().label(), () -> arm(model.next())));
      }
      var moves = new ArrayList<MenuItem>();
      var removals = new ArrayList<MenuItem>();
      for (int n = 1; n <= MAX_SWINGS; n++) {
        if (!occupied(prefs, n)) continue;
        var a = new Handle(n, false);
        for (Handle mark : List.of(a, a.other()))
          moves.add(new MenuItem(mark.label(), () -> arm(mark)));
        removals.add(new MenuItem("S" + n, () -> remove(prefs, a.slot())));
      }
      if (!moves.isEmpty()) {
        items.add(new Menu("Move mark", moves));
        items.add(new Menu("Remove swing", removals));
      }
    }
    if (any(prefs)) items.add(new MenuItem(confirming ? "Confirm reset" : "Reset all…", () -> reset(prefs)));
    if (items.isEmpty()) return null;
    items.add(new MenuSeparator());
    return new MenuDescriptor(items, true);
  }
}
