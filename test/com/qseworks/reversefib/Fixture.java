package com.qseworks.reversefib;

import com.motivewave.platform.sdk.common.BarSize;
import com.motivewave.platform.sdk.common.DataContext;
import com.motivewave.platform.sdk.common.DataSeries;
import com.motivewave.platform.sdk.common.DrawContext;
import com.motivewave.platform.sdk.common.Instrument;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.function.BiFunction;
import javax.imageio.ImageIO;

/** Only fictional data. Fail on unexpected SDK service access. */
final class Fixture {
  static final int[] AT = {5, 15, 23, 31, 40, 48};
  static final double[] LEVELS = {100, 95, 100.4, 96.4, 100.8, 97.8};
  static final long BASE = Instant.parse("2026-01-05T14:30:00Z").toEpochMilli();
  static final long STEP = 60000;
  final long[] times = new long[62];
  final double[] low = new double[times.length], high = low.clone(), open = low.clone(), close = low.clone();
  final boolean up;
  final Rectangle bounds = new Rectangle(14, 5, 1252, 644);
  final DataContext data;
  final DrawContext ctx;
  final DataSeries series;
  double left = 47.25, gap = 14.125, scale = 48, tick = .01;
  String symbol = "DEMO";
  BarSize size = BarSize.minute(1);
  int first = 0, count = times.length, developing = -1;
  boolean rth = true, replay, log;
  long now = BASE + times.length * STEP;
  int reads;

  Fixture(boolean up) {
    this.up = up;
    int[] knots = {0, 5, 15, 23, 31, 40, 48, 54, 57, 61};
    double[] heights = {97.6, 99.64, 95.37, 100.04, 96.77, 100.42, 98.16, 100.17, 99.34, 101.15};
    for (int i = 0, j = 1; i < times.length; i++) {
      times[i] = BASE + STEP * i;
      if (i > knots[j]) j++;
      double progress = (i - knots[j-1]) / (double)(knots[j] - knots[j-1]);
      double v = heights[j-1] + progress * (heights[j] - heights[j-1]);
      double mid = v + .27 * Math.sin(i * 1.87);
      double move = .23 * Math.signum(heights[j] - heights[j-1]) + .37 * Math.sin(i * 2.79);
      open[i] = mid - move / 2;
      close[i] = mid + move / 2;
      low[i] = Math.min(open[i], close[i]) - .15;
      high[i] = Math.max(open[i], close[i]) + .15;
      int k = Arrays.binarySearch(AT, i);
      if (k >= 0) {
        double sign = k % 2 == 0 ? -1 : 1;
        open[i] = LEVELS[k] + sign * .18;
        close[i] = LEVELS[k] + sign * .47;
        low[i] = Math.min(LEVELS[k], LEVELS[k] + sign * .66);
        high[i] = Math.max(LEVELS[k], LEVELS[k] + sign * .66);
      }
      if (!up) {
        double tmp = high[i];
        high[i] = price(low[i]); low[i] = price(tmp);
        open[i] = price(open[i]); close[i] = price(close[i]);
      }
    }
    var instrument = proxy(Instrument.class, (name, args) -> switch (name) {
      case "getSymbol" -> symbol;
      case "getDataSource" -> null;
      case "getTickSize" -> tick;
      case "round" -> Math.rint((double)args[0] * 100) / 100;
      default -> throw new AssertionError(name);
    });
    series = proxy(DataSeries.class, (name, args) -> switch (name) {
      case "size" -> count - first;
      case "getBarSize" -> size;
      case "getBarData" -> null;
      case "hasData" -> count > first;
      case "getStartTime" -> times[first + (int)args[0]];
      case "getEndTime" -> times[first + (int)args[0]] + STEP;
      case "findIndex" -> Arrays.binarySearch(times, first, count, (long)args[0]) - first;
      case "isBarComplete" -> first + (int)args[0] != developing;
      case "getHigh", "getLow" -> {
        int index = first + (int)args[0];
        if (index == developing || (replay && now < times[index] + STEP)) throw new AssertionError("future data read");
        reads++;
        yield (float)(name.equals("getHigh") ? high[index] : low[index]);
      }
      default -> throw new AssertionError(name);
    });
    data = proxy(DataContext.class, (name, args) -> switch (name) {
      case "getInstrument" -> instrument;
      case "getDataSeries" -> series;
      case "isRTH" -> rth;
      case "isReplayMode" -> replay;
      case "getCurrentTime" -> now;
      default -> throw new AssertionError(name);
    });
    ctx = proxy(DrawContext.class, (name, args) -> switch (name) {
      case "getDataContext" -> data;
      case "getBounds" -> bounds;
      case "translateTimeD" -> x(((long)args[0] - BASE) / (double)STEP);
      case "translateValueD" -> y((double)args[0]);
      case "getBarWidthAsDouble" -> gap;
      default -> throw new AssertionError(name);
    });
  }

  private static <T> T proxy(Class<T> type, BiFunction<String, Object[], Object> dispatch) {
    return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
        (proxy, method, args) -> dispatch.apply(method.getName(), args)));
  }

  double price(double v) { return up ? v : 200 - v; }
  double x(double i) { return left + gap * i; }
  double y(double value) { return 305 - (log ? 100 * Math.log(value / 100) : value - 100) * scale; }
  Point at(int i, double value) { return new Point((int)Math.round(x(i)), (int)Math.round(y(value))); }
  Point pivot(int i) { return at(AT[i], price(LEVELS[i])); }

  BufferedImage paint(Overlay overlay, Path out) throws java.io.IOException {
    var image = new BufferedImage(1326, 728, BufferedImage.TYPE_INT_RGB);
    var g = image.createGraphics();
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    g.setColor(new Color(0x101c2d));
    g.fillRect(0, 0, image.getWidth(), image.getHeight());
    g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 21));
    g.setColor(new Color(0xebf4ff));
    g.drawString("Reverse Fibonacci Clusters", 29, 39);
    g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 15));
    g.setColor(new Color(0xc4d6ea));
    g.drawString(up ? "Falling corrections   /   Upward projections" : "Rising corrections   /   Downward projections", 391, 38);
    String note = "Synthetic 1-minute bars    ·    Tick 0.01    ·    Width 4 ticks";
    g.drawString(note, image.getWidth() - g.getFontMetrics().stringWidth(note) - 26, 38);
    g.translate(0, 61);
    g.setColor(new Color(0x17273d));
    g.fill(bounds);
    g.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
    for (int p = 94; p <= 106; p++) {
      int py = (int)y(p);
      g.setColor(new Color(0x293b52));
      g.drawLine(bounds.x, py, (int)bounds.getMaxX(), py);
      g.setColor(new Color(0xadbed5));
      g.drawString(String.valueOf(p), 1280, py + 5);
    }
    g.setStroke(new BasicStroke(1.4f));
    for (int i = first; i < count; i++) {
      int px = (int)Math.round(x(i));
      g.setColor(new Color(open[i] < close[i] ? 0x6ecbb8 : 0xe78380));
      g.drawLine(px, (int)y(high[i]), px, (int)y(low[i]));
      g.fillRoundRect(px - 4, (int)Math.min(y(open[i]), y(close[i])), 9,
          Math.max(2, (int)Math.abs(y(open[i]) - y(close[i]))), 2, 2);
    }
    overlay.layout(ctx);
    overlay.draw(g, ctx);
    g.dispose();
    if (out != null) ImageIO.write(image, "png", out.toFile());
    return image;
  }
}
