package com.qseworks.reversefib;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/** Price arithmetic is decimal. The first conversion to screen pixels is in Overlay. */
final class Projections {
  private Projections() {}
  static final int MAX_SWINGS = 6;
  private static final Pattern PRICE = Pattern.compile("[+-]?(?:\\d{1,18}(?:\\.\\d{0,18})?|\\.\\d{1,18})");

  enum Ratio {
    R1382("1.382"), R2000("2.000"), R3000("3.000");
    final BigDecimal factor;
    Ratio(String value) { factor = new BigDecimal(value); }
    String key() { return "ratio." + name(); }
    @Override public String toString() { return factor.toPlainString(); }
  }

  enum Side {
    UP("↑", "Up"), DOWN("↓", "Down");
    final String arrow, label;
    Side(String arrow, String label) { this.arrow = arrow; this.label = label; }
  }

  static String decimal(BigDecimal price) { return price.stripTrailingZeros().toPlainString(); }

  record Pivot(long time, BigDecimal price) {
    Pivot {
      price = price.stripTrailingZeros();
      if (!PRICE.matcher(price.toPlainString()).matches())
        throw new IllegalArgumentException("Price outside supported range");
    }
    String encode() { return Instant.ofEpochMilli(time) + " " + decimal(price); }

    static Pivot parse(String input) {
      String[] parts = input.strip().split("\\s+");
      if (parts.length != 2 || !PRICE.matcher(parts[1]).matches())
        throw new IllegalArgumentException("Use UTC bar start and decimal price");
      try {
        long time;
        if (parts[0].matches("-?\\d+")) time = Long.parseLong(parts[0]);
        else {
          Instant stamp = Instant.parse(parts[0]);
          time = stamp.toEpochMilli();
          if (!stamp.equals(Instant.ofEpochMilli(time))) throw new IllegalArgumentException("Use milliseconds");
        }
        return new Pivot(time, new BigDecimal(parts[1]));
      } catch (DateTimeParseException | ArithmeticException | NumberFormatException ex) {
        throw new IllegalArgumentException("Check UTC bar start", ex);
      }
    }
  }

  /** Two selections on the same two bars identify just one swing, even after a price edit. */
  record Pair(long start, long end) {}

  record Swing(int slot, Pivot start, Pivot end, long available) {
    Swing {
      if (start.time >= end.time) throw new IllegalArgumentException("End must be on a later bar");
      if (start.price.compareTo(end.price) == 0) throw new IllegalArgumentException("Choose different prices");
      if (available <= end.time) throw new IllegalArgumentException("Missing bar close");
    }
    Pair id() { return new Pair(start.time, end.time); }
    Side side() { return start.price.compareTo(end.price) > 0 ? Side.UP : Side.DOWN; }

    Level project(Ratio ratio) {
      // Measure from the END, reversing the correction. At 1.382 just 0.382
      // of its height lies beyond the start. No third anchor is involved.
      var price = end.price.add(start.price.subtract(end.price).multiply(ratio.factor));
      return new Level(this, ratio, price);
    }
  }

  record Level(Swing swing, Ratio ratio, BigDecimal price) {
    Side side() { return swing.side(); }
    String label() { return side().arrow + "  S" + swing.slot + "   " + ratio + "   " + decimal(price); }
  }

  record Zone(Side side, BigDecimal low, BigDecimal high, long available, List<Integer> slots) {
    String label() {
      String bounds = decimal(low) + (low.compareTo(high) == 0 ? "" : " – " + decimal(high));
      String contributors = String.join(" + ", slots.stream().map(i -> "S" + i).toList());
      return side.arrow + "  " + slots.size() + " swings   " + contributors + "   " + bounds;
    }
  }

  record Result(List<Level> levels, List<Zone> zones) {}

  static Result calculate(List<Swing> swings, Set<Ratio> ratios, BigDecimal width, int minimum) {
    if (minimum < 2 || (width != null && width.signum() < 0))
      throw new IllegalArgumentException("Invalid cluster settings");
    var levels = new ArrayList<Level>();
    var seen = new HashSet<Pair>();
    for (Swing swing : swings) {
      if (!seen.add(swing.id())) continue;
      for (Ratio r : Ratio.values()) if (ratios.contains(r)) levels.add(swing.project(r));
    }
    levels.sort(Comparator.comparing(Level::price).thenComparingInt(l -> l.swing.slot));
    var zones = new ArrayList<Zone>();
    if (width != null) for (Side side : Side.values()) {
      var ordered = levels.stream().filter(l -> l.side() == side).toList();
      partition(ordered, width, minimum, zones);
    }
    return new Result(List.copyOf(levels), List.copyOf(zones));
  }

  // At most 18 levels. Examine complete price intervals so that near neighbors
  // cannot chain into a band wider than the setting. Equal prices stay together.
  private static void partition(List<Level> levels, BigDecimal limit, int minimum, List<Zone> out) {
    if (levels.size() < minimum) return;
    int left = -1, right = -1, bestCount = minimum - 1;
    BigDecimal bestWidth = null;
    for (int i = 0; i < levels.size(); i++) {
      if (i > 0 && levels.get(i).price.compareTo(levels.get(i - 1).price) == 0) continue;
      Set<Pair> contributors = new HashSet<>();
      for (int j = i; j < levels.size(); j++) {
        BigDecimal width = levels.get(j).price.subtract(levels.get(i).price);
        if (width.compareTo(limit) > 0) break;
        contributors.add(levels.get(j).swing.id());
        if (j + 1 < levels.size() && levels.get(j + 1).price.compareTo(levels.get(j).price) == 0) continue;
        int count = contributors.size();
        if (count > bestCount || (count == bestCount && bestWidth != null && width.compareTo(bestWidth) < 0)) {
          left = i;
          right = j;
          bestCount = count;
          bestWidth = width;
        }
      }
    }
    if (left < 0) return;
    var chosen = levels.subList(left, right + 1);
    long available = chosen.stream().mapToLong(l -> l.swing.available).max().orElseThrow();
    var slots = chosen.stream().map(l -> l.swing.slot).distinct().sorted().toList();
    partition(levels.subList(0, left), limit, minimum, out);
    out.add(new Zone(chosen.getFirst().side(), chosen.getFirst().price, chosen.getLast().price, available, slots));
    partition(levels.subList(right + 1, levels.size()), limit, minimum, out);
  }
}
