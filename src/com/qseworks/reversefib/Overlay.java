package com.qseworks.reversefib;

import com.motivewave.platform.sdk.common.DrawContext;
import com.motivewave.platform.sdk.common.SettingsBase;
import com.motivewave.platform.sdk.draw.Figure;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import static com.qseworks.reversefib.ChartModel.*;
import static com.qseworks.reversefib.Projections.*;
import static com.qseworks.reversefib.ReverseFibonacciClusters.*;

/** One figure per study. Layout, drawing and picking share chart-native transforms. */
final class Overlay extends Figure {
  private static final Color INK = new Color(14, 26, 43, 242), PAPER = new Color(0xe9f2ff);
  private static final Font FONT = new Font(Font.SANS_SERIF, Font.BOLD, 12);
  private static final BasicStroke FINE = new BasicStroke(1.4f);
  private static final BasicStroke DASH = new BasicStroke(1.5f, BasicStroke.CAP_ROUND,
      BasicStroke.JOIN_ROUND, 1f, new float[]{4f, 4f}, 0);
  final ReverseFibonacciClusters study;
  final SettingsBase prefs;
  volatile DrawContext context;
  private volatile List<Tag> tags = List.of();

  Overlay(ReverseFibonacciClusters study, SettingsBase prefs) {
    this.study = study;
    this.prefs = prefs;
  }

  record Tools(Rectangle panel, Rectangle add, Rectangle reset) {}
  record Pin(Handle handle, double x, double y, String hint, Color color, boolean above) {
    boolean hit(double px, double py) { return Math.hypot(px - x, py - y) <= 8; }
  }
  record Ray(double x, double top, double bottom, String label, Color color, Ratio ratio) {
    boolean band() { return ratio == null; }
    double center() { return (top + bottom) / 2; }
    boolean hit(double px, double py) { return px >= x && py >= top - 3 && py <= bottom + 3; }
  }
  record Scene(ChartModel model, List<Pin> pins, List<Ray> rays, int offscreen) {}
  record Tag(Rectangle box, Ray ray) {}

  static Tools tools(Rectangle b, SettingsBase prefs) {
    int x = b.x + 9, y = prefs.is(TOP, false) ? b.y + 9 : b.y + b.height - 65;
    return new Tools(new Rectangle(x, y, 238, 56), new Rectangle(x + 91, y + 6, 76, 23),
        new Rectangle(x + 172, y + 6, 60, 23));
  }

  @Override public boolean isVisible(DrawContext ctx) { return true; }
  @Override public void layout(DrawContext ctx) {
    context = ctx;
    setBounds(ctx.getBounds());
  }

  private Color color(Side side) { return side == Side.UP ? prefs.getColor(UP, BLUE) : prefs.getColor(DOWN, ROSE); }

  Scene scene(DrawContext ctx) {
    var model = read(ctx.getDataContext(), prefs);
    var pins = new ArrayList<Pin>();
    var rays = new ArrayList<Ray>();
    var b = ctx.getBounds();
    if (prefs.is(SHOW_MARKS, true)) for (Mark mark : model.marks()) {
      var h = mark.handle();
      var pivot = mark.pivot();
      var side = model.swings().stream().filter(s -> s.slot() == h.slot()).map(Swing::side).findFirst().orElse(null);
      double x = ctx.translateTimeD(pivot.time()), y = ctx.translateValueD(pivot.price().doubleValue());
      if (Double.isFinite(x) && Double.isFinite(y))
        pins.add(new Pin(h, x, y, h.label() + "   " + pivot.encode(),
            side == null ? PAPER : color(side), h.end() == (side == Side.DOWN)));
    }
    int offscreen = 0;
    for (Zone z : model.result().zones()) {
      double y1 = ctx.translateValueD(z.low().doubleValue()), y2 = ctx.translateValueD(z.high().doubleValue());
      double x = ctx.translateTimeD(z.available());
      if (!visible(b, x, y1, y2)) { offscreen++; continue; }
      rays.add(new Ray(Math.max(x, b.x), Math.min(y1, y2), Math.max(y1, y2), z.label(), prefs.getColor(BAND, GOLD), null));
    }
    if (prefs.is(SHOW_LINES, true)) for (Level level : model.result().levels()) {
      double x = ctx.translateTimeD(level.swing().available());
      double y = ctx.translateValueD(level.price().doubleValue());
      if (!visible(b, x, y, y)) { offscreen++; continue; }
      rays.add(new Ray(Math.max(x, b.x), y, y, level.label(), color(level.side()), level.ratio()));
    }
    return new Scene(model, List.copyOf(pins), List.copyOf(rays), offscreen);
  }

  private static boolean visible(Rectangle b, double x, double y1, double y2) {
    return Double.isFinite(x) && Double.isFinite(y1) && Double.isFinite(y2)
        && x < b.getMaxX() && Math.max(y1, y2) >= b.getMinY() && Math.min(y1, y2) < b.getMaxY();
  }

  Handle markAt(DrawContext ctx, double x, double y) {
    for (Pin pin : scene(ctx).pins) if (pin.hit(x, y)) return pin.handle;
    return null;
  }

  @Override public boolean contains(double x, double y, DrawContext ctx) {
    context = ctx;
    if (!ctx.getBounds().contains(x, y)) return false;
    if (study.target() != null || study.confirming() || tools(ctx.getBounds(), prefs).panel.contains(x, y)) return true;
    for (Tag tag : tags) if (tag.box.contains(x, y)) return true;
    var scene = scene(ctx);
    for (Pin pin : scene.pins) if (pin.hit(x, y)) return true;
    for (Ray ray : scene.rays) if (ray.hit(x, y)) return true;
    return false;
  }

  @Override public String getPopupMessage(double x, double y, DrawContext ctx) {
    if (tools(ctx.getBounds(), prefs).panel.contains(x, y)) return "Mark a completed correction. Right-click for edits.";
    var view = scene(ctx);
    for (Pin pin : view.pins) if (pin.hit(x, y)) return pin.hint;
    for (Tag tag : tags) if (tag.box.contains(x, y) && view.rays.contains(tag.ray)) return tag.ray.label;
    for (Ray ray : view.rays) if (ray.hit(x, y)) return ray.label;
    return null;
  }

  @Override public void draw(Graphics2D canvas, DrawContext ctx) {
    context = ctx;
    var g = (Graphics2D)canvas.create();
    try {
      var b = ctx.getBounds();
      g.clip(b);
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      g.setFont(FONT);
      var scene = scene(ctx);
      for (Ray ray : scene.rays) if (ray.band()) {
        g.setColor(alpha(ray.color, 54));
        g.fill(new Rectangle2D.Double(ray.x, ray.top, b.getMaxX() - ray.x, ray.bottom - ray.top));
      }
      for (Ray ray : scene.rays) if (!ray.band()) {
        g.setStroke(ray.ratio == Ratio.R1382 ? FINE : DASH);
        g.setColor(alpha(ray.color, 216));
        g.draw(new Line2D.Double(ray.x, ray.top, b.getMaxX(), ray.top));
      }
      for (Ray ray : scene.rays) if (ray.band()) {
        g.setStroke(new BasicStroke(1.9f));
        g.setColor(ray.color);
        g.draw(new Line2D.Double(ray.x, ray.top, b.getMaxX(), ray.top));
        if (ray.top != ray.bottom) g.draw(new Line2D.Double(ray.x, ray.bottom, b.getMaxX(), ray.bottom));
        g.draw(new Line2D.Double(ray.x, ray.top, ray.x, ray.bottom));
      }
      drawPins(g, scene.pins, b);
      boolean show = prefs.is(SHOW_LABELS, true);
      tags = show ? drawTags(g, scene.rays, b) : List.of();
      drawTools(g, b, scene, show ? scene.rays.size() - tags.size() : 0);
    } finally { g.dispose(); }
  }

  private static Color alpha(Color c, int a) { return new Color(c.getRed(), c.getGreen(), c.getBlue(), a); }

  private void drawPins(Graphics2D g, List<Pin> pins, Rectangle bounds) {
    Pin last = null;
    for (Pin p : pins) {
      if (last != null && last.handle.slot() == p.handle.slot()) {
        g.setStroke(DASH);
        g.setColor(p.color);
        g.draw(new Line2D.Double(last.x, last.y, p.x, p.y));
      }
      last = p;
    }
    for (Pin p : pins) {
      if (!bounds.contains(p.x, p.y)) continue;
      g.setColor(INK);
      g.fill(new Ellipse2D.Double(p.x - 5, p.y - 5, 10, 10));
      g.setStroke(new BasicStroke(2.3f));
      g.setColor(p.handle.equals(study.target()) ? GOLD : p.color);
      g.draw(new Ellipse2D.Double(p.x - 4, p.y - 4, 8, 8));
      if (!prefs.is(SHOW_LABELS, true)) continue;
      String text = p.handle.label();
      int w = g.getFontMetrics().stringWidth(text) + 14;
      int x = (int)Math.max(bounds.x, Math.min(bounds.getMaxX() - w, p.x - w * 0.5));
      int y = (int)Math.round(p.y) + (p.above ? -30 : 10);
      g.setColor(INK);
      g.fillRoundRect(x, y, w, 20, 7, 7);
      g.setColor(PAPER);
      g.drawString(text, x + 7, y + 14);
    }
  }

  // Offset labels only. Neither the horizontal rays nor the bounds of a zone
  // move to make room for text. On a short plot retain the zone labels first.
  private List<Tag> drawTags(Graphics2D g, List<Ray> rays, Rectangle b) {
    final int gap = 24;
    int top = b.y + 14, bottom = b.y + b.height - 14;
    if (b.width < 610) {
      if (prefs.is(TOP, false)) top += 66;
      else bottom -= 66;
    }
    if (bottom < top) return List.of();
    var ordered = rays.stream().filter(r -> g.getFontMetrics().stringWidth(r.label) + 52 <= b.width)
        .limit(1 + (bottom - top) / gap).sorted(Comparator.comparingDouble(Ray::center)).toList();
    int n = ordered.size();
    // Merge overlapping rows around their mean so that neighboring labels
    // share the displacement. Each block uses a common y - index * gap.
    double[] centers = new double[n];
    int[] sizes = new int[n];
    int blocks = 0;
    for (int i = 0; i < n; i++) {
      centers[blocks] = ordered.get(i).center() - (double)i * gap;
      sizes[blocks++] = 1;
      while (blocks > 1 && centers[blocks - 2] > centers[blocks - 1]) {
        int j = blocks - 2;
        centers[j] = (centers[j] * sizes[j] + centers[j + 1] * sizes[j + 1]) / (sizes[j] + sizes[j + 1]);
        sizes[j] += sizes[j + 1];
        blocks--;
      }
    }
    var placed = new ArrayList<Tag>();
    int right = b.x + b.width;
    for (int j = 0; j < blocks; j++) {
      int base = (int)Math.round(Math.max(top, Math.min(bottom - (n - 1.0) * gap, centers[j])));
      for (int k = 0; k < sizes[j]; k++) {
        int i = placed.size(), y = base + i * gap;
        Ray ray = ordered.get(i);
        int width = g.getFontMetrics().stringWidth(ray.label) + 23;
        var box = new Rectangle(right - width - 29, y - 10, width, 20);
        placed.add(new Tag(box, ray));
        g.setColor(ray.color);
        g.setStroke(FINE);
        g.draw(new Line2D.Double(box.getMaxX() - 1, y, Math.max(right - 6, ray.x), ray.center()));
        g.setColor(ray.band() ? ray.color : INK);
        g.fillRoundRect(box.x, box.y, width, box.height, 7, 7);
        if (!ray.band()) {
          g.setColor(ray.color);
          g.fillRoundRect(box.x + 4, box.y + 3, 4, 14, 3, 3);
          g.setColor(PAPER);
        } else {
          int lightness = ray.color.getRed() * 3 + ray.color.getGreen() * 6 + ray.color.getBlue();
          g.setColor(lightness > 1470 ? INK : Color.WHITE);
        }
        g.drawString(ray.label, box.x + 13, y + 4);
      }
    }
    return List.copyOf(placed);
  }

  private void drawTools(Graphics2D g, Rectangle b, Scene scene, int hidden) {
    var tools = tools(b, prefs);
    var panel = tools.panel;
    var model = scene.model;
    Handle target = study.target();
    g.setColor(INK);
    g.fillRoundRect(panel.x, panel.y, panel.width, panel.height, 12, 12);
    g.setColor(PAPER);
    g.drawString("Reverse Fib", panel.x + 9, panel.y + 22);
    String add = target != null ? "Stop" : model.blocked() ? "–" : model.next() == null ? "Full"
        : (model.next().end() ? "End S" : "+  S") + model.next().slot();
    button(g, tools.add, add, target != null || model.next() != null ? new Color(0x245fa8) : new Color(0x34465d));
    button(g, tools.reset, study.confirming() ? "Clear?" : "Reset",
        study.confirming() ? new Color(0xa13c47) : new Color(0x34465d));
    String status;
    if (study.confirming()) status = "Click Clear? to delete all swings";
    else if (model.blocked()) status = model.issue();
    else if (!study.message().isEmpty()) status = study.message();
    else if (target != null) status = "Pick " + target.label() + "  ·  near high or low";
    else if (!model.issue().isEmpty()) status = model.issue();
    else if (model.marks().isEmpty()) status = "Add a swing  ·  start then end";
    else if (hidden > 0) status = hidden + " labels hidden  ·  enlarge chart";
    else {
      int swings = model.swings().size(), zones = model.result().zones().size();
      status = swings + (swings == 1 ? " swing" : " swings") + "  ·  " + zones + (zones == 1 ? " zone" : " zones");
      if (scene.offscreen > 0) status += "  ·  " + scene.offscreen + " off scale";
    }
    g.setFont(FONT.deriveFont(Font.PLAIN));
    g.setColor(model.blocked() || !study.message().isEmpty() || !model.issue().isEmpty() ? GOLD : PAPER);
    g.drawString(status, panel.x + 9, panel.y + 46);
  }

  private static void button(Graphics2D g, Rectangle box, String title, Color color) {
    g.setColor(color);
    g.fillRoundRect(box.x, box.y, box.width, box.height, 8, 8);
    g.setColor(Color.WHITE);
    g.drawString(title, box.x + (box.width - g.getFontMetrics().stringWidth(title)) / 2, box.y + 16);
  }
}
