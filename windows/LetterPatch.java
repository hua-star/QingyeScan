package io.qingye.scan;

import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;

// Pixel analysis for one horizontal run. All coordinates are local, right and bottom
// bounds are exclusive. No resampling or drawing occurs outside the patch.
final class LetterPatch {
  static final class Rect {
    final int left, top, right, bottom;

    Rect() {
      this(0, 0, 0, 0);
    }

    Rect(int l, int t, int r, int b) {
      left = l;
      top = t;
      right = r;
      bottom = b;
    }

    int width() {
      return right - left;
    }

    int height() {
      return bottom - top;
    }

    float exactCenterX() {
      return (left + right) * .5f;
    }

    float exactCenterY() {
      return (top + bottom) * .5f;
    }

    boolean isEmpty() {
      return width() <= 0 || height() <= 0;
    }
  }

  final Rectangle area;
  final int w, h;
  final int[] pixels;
  final byte[] coverage;
  final Rect ink;
  int background, foreground;
  final int[] projection;

  LetterPatch(BufferedImage image, Rectangle region) throws IOException {
    area = region.intersection(new Rectangle(image.getWidth(), image.getHeight()));
    w = area.width;
    h = area.height;
    if (w < 3 || h < 3) throw new IOException("请框选一行文字");
    if ((long) w * h > 1800000L) throw new IOException("范围较大，请只框一行或几个字");
    pixels = image.getRGB(area.x, area.y, w, h, null, 0, w);
    coverage = new byte[w * h];
    projection = new int[w];
    separate();
    ink = bounds(0, w);
    if (ink.width() < 2 || ink.height() < 2) throw new IOException("没有找到清晰文字，请缩小范围重新框选");
  }

  static int clamp(int x, int low, int high) {
    return Math.max(low, Math.min(high, x));
  }

  static int channel(int color, int k) {
    return (color >>> (k * 8)) & 255;
  }

  static int delta(int a, int b) {
    int d = 0;
    for (int k = 0; k < 4; k++) {
      int v = channel(a, k) - channel(b, k);
      d += v * v;
    }
    return d;
  }

  static int combine(int a, int b, float amount) {
    int c = 0;
    for (int k = 0; k < 4; k++)
      c |=
          clamp(Math.round(channel(a, k) + (channel(b, k) - channel(a, k)) * amount), 0, 255)
              << (8 * k);
    return c;
  }

  // Robustly estimate paper colour from the edges; include alpha for transparent artwork.
  private int median(boolean edges) {
    int[][] bin = new int[4][256];
    int n = 0;
    int margin = Math.max(1, Math.min(w, h) / 15);
    for (int y = 0; y < h; y++)
      for (int x = 0; x < w; x++) {
        if (edges && x >= margin && y >= margin && x < w - margin && y < h - margin) continue;
        int v = pixels[y * w + x];
        n++;
        for (int k = 0; k < 4; k++) bin[k][channel(v, k)]++;
      }
    int c = 0;
    for (int k = 0; k < 4; k++) {
      int need = (n + 1) / 2, j = 0;
      while (j < 255 && (need -= bin[k][j]) > 0) j++;
      c |= j << (k * 8);
    }
    return c;
  }

  private static int average(long[] sums, int n) {
    int c = 0;
    for (int k = 0; k < 4; k++) c |= (int) ((sums[k] + n / 2) / n) << (8 * k);
    return c;
  }

  private void separate() {
    background = median(true);
    int[] histogram = new int[512];
    for (int c : pixels) histogram[(int) Math.sqrt(delta(background, c))]++;
    int far = 511, tail = Math.max(3, pixels.length / 50);
    while (far > 0 && (tail -= histogram[far]) > 0) far--;
    long[] sums = new long[4];
    int count = 0;
    for (int c : pixels)
      if (delta(background, c) >= far * far) {
        for (int k = 0; k < 4; k++) sums[k] += channel(c, k);
        count++;
      }
    foreground = average(sums, Math.max(1, count));
    int contrast = delta(foreground, background);
    if (contrast < 64) return;
    for (int i = 0; i < pixels.length; i++) {
      int product = 0;
      for (int k = 0; k < 4; k++) {
        int b = channel(background, k);
        product += (channel(pixels[i], k) - b) * (channel(foreground, k) - b);
      }
      int a = clamp(Math.round(255f * product / contrast), 0, 255);
      coverage[i] = (byte) a;
      if (a > 76) projection[i % w] += a;
    }
  }

  int value(int x, int y) {
    return coverage[y * w + x] & 255;
  }

  Rect bounds(int left, int right) {
    int l = right, t = h, r = left, b = 0;
    for (int y = 0; y < h; y++)
      for (int x = left; x < right; x++) {
        if (value(x, y) < 85) continue;
        l = Math.min(l, x);
        r = Math.max(r, x + 1);
        t = Math.min(t, y);
        b = Math.max(b, y + 1);
      }
    return l >= r ? new Rect() : new Rect(l, t, r, b);
  }

  static float advance(int cp) {
    if (cp == 0x3000) return 1;
    if (cp > 255) return 1;
    if ("iIl1.,!:;'| ".indexOf(cp) >= 0) return .31f;
    if ("MWmw%&@".indexOf(cp) >= 0) return .86f;
    if (cp >= 65 && cp <= 90) return .68f;
    return .55f;
  }

  // Prefer inter-character whitespace near the expected advance rather than cutting
  // through a radical. Use code points to avoid breaking supplementary Chinese characters.
  int[] divide(int[] text) {
    int n = text.length;
    int[] cuts = new int[n + 1];
    cuts[n] = w;
    if (n <= 1) return cuts;
    if (ink.width() < n) return new int[] {0, w};
    float total = 0;
    for (int cp : text) total += advance(cp);

    int spaces = 0;
    for (int cp : text) if (Character.isSpaceChar(cp)) spaces++;
    ArrayList<Integer> runs = new ArrayList<>();
    boolean black = false;
    for (int x = ink.left; x < ink.right; x++) {
      boolean present = projection[x] > 0;
      if (present && !black) runs.add(x);
      if (!present && black) runs.add(x);
      black = present;
    }
    if (black) runs.add(ink.right);
    if (spaces == 0 && runs.size() == 2 * n) {
      for (int i = 1; i < n; i++) cuts[i] = (runs.get(i * 2 - 1) + runs.get(i * 2)) / 2;
      return cuts;
    }
    // OCR may omit spaces in Latin text. Recover word boundaries from large empty
    // column runs before distributing advances within each word.
    ArrayList<Integer> words = new ArrayList<>();
    if (spaces == 0 && n >= 5 && Arrays.stream(text).allMatch(cp -> cp < 128)) {
      for (int i = 1; i < runs.size() - 1; i += 2)
        if (runs.get(i + 1) - runs.get(i) > .48f * ink.height()) {
          words.add(runs.get(i));
          words.add(runs.get(i + 1));
        }
    }
    if (words.size() > 0 && words.size() < 2 * n) {
      int visible = ink.width();
      for (int i = 0; i < words.size(); i += 2) visible -= words.get(i + 1) - words.get(i);
      int consumed = 0, first = 0;
      for (int group = 0; group <= words.size(); group += 2) {
        int left = group == 0 ? ink.left : words.get(group - 1);
        int right = group == words.size() ? ink.right : words.get(group);
        consumed += right - left;
        int upto = n;
        if (group < words.size()) {
          float u = 0, min = Float.MAX_VALUE;
          for (int j = 1; j <= n - (words.size() - group) / 2; j++) {
            u += advance(text[j - 1]);
            float err = Math.abs(u * visible / total - consumed);
            if (j > first && err < min) {
              min = err;
              upto = j;
            }
          }
          cuts[upto] = (right + words.get(group + 1)) / 2;
        }
        float span = 0, pos = 0;
        for (int i = first; i < upto; i++) span += advance(text[i]);
        for (int i = first + 1; i < upto; i++) {
          pos += advance(text[i - 1]);
          cuts[i] = Math.round(left + (right - left) * pos / span);
        }
        first = upto;
      }
      boolean sane = true;
      for (int i = 1; i <= n; i++) if (cuts[i] <= cuts[i - 1]) sane = false;
      if (sane) return cuts;
    }

    float step = ink.width() / total, sofar = 0;
    for (int j = 1; j < n; j++) {
      sofar += advance(text[j - 1]);
      float center = ink.left + step * sofar;
      int radius =
          Math.max(2, Math.round(step * .39f * Math.max(advance(text[j - 1]), advance(text[j]))));
      int lo =
          Math.max(
              cuts[j - 1] + Math.max(1, (int) (step * advance(text[j - 1]) * .52f)),
              Math.round(center) - radius);
      int hi =
          Math.min(
              w - (n - j),
              Math.min(
                  Math.round(center) + radius,
                  Math.round(center + step * advance(text[j]) * .42f)));
      float best = Float.MAX_VALUE;
      int pick = clamp(Math.round(center), cuts[j - 1] + 1, w - (n - j));
      for (int x = lo; x <= hi; x++) {
        float a = projection[x - 1], b = projection[x];
        float cost = (Math.min(a, b) + .19f * Math.max(a, b)) / (ink.height() * 255f);
        float gap = (x - center) / radius;
        cost += .105f * gap * gap;
        if (cost < best) {
          best = cost;
          pick = x;
        }
      }
      cuts[j] = pick;
    }
    return cuts;
  }

  // Replace only the stroke mask. Interpolate between opposing clean neighbours,
  // favouring the shorter span. Low-contrast pixels and the gaps between strokes stay intact.
  void remove(int[] dest, int l, int r) {
    if (r <= l) return;
    int width = r - l, n = width * h;
    boolean[] mask = new boolean[n];
    int pad = clamp(Math.round(ink.height() * .035f), 1, 5);
    int[] dist = new int[n];
    Arrays.fill(dist, 100000);
    for (int y = 0; y < h; y++)
      for (int x = 0; x < width; x++) {
        int i = y * width + x;
        if (value(x + l, y) > 48) dist[i] = 0;
        if (x > 0) dist[i] = Math.min(dist[i], dist[i - 1] + 1);
        if (y > 0) dist[i] = Math.min(dist[i], dist[i - width] + 1);
      }
    for (int y = h - 1; y >= 0; y--)
      for (int x = width - 1; x >= 0; x--) {
        int i = y * width + x;
        if (x + 1 < width) dist[i] = Math.min(dist[i], dist[i + 1] + 1);
        if (y + 1 < h) dist[i] = Math.min(dist[i], dist[i + width] + 1);
        mask[i] = dist[i] <= pad || (dist[i] <= pad + 1 && value(l + x, y) > 20);
      }
    for (int y = 0; y < h; y++)
      for (int x = 0; x < width; ) {
        if (!mask[y * width + x]) {
          x++;
          continue;
        }
        int from = x;
        while (x < width && mask[y * width + x]) x++;
        int a =
            from == 0
                ? (x < width ? pixels[y * w + l + x] : background)
                : pixels[y * w + l + from - 1];
        int b = x == width ? a : pixels[y * w + l + x];
        for (int u = from; u < x; u++) {
          dest[y * w + l + u] = combine(a, b, (u - from + 1f) / (x - from + 1));
          dist[y * width + u] = from == 0 && x == width ? 100000 : x - from;
        }
      }
    for (int x = 0; x < width; x++)
      for (int y = 0; y < h; ) {
        if (!mask[y * width + x]) {
          y++;
          continue;
        }
        int from = y;
        while (y < h && mask[y * width + x]) y++;
        if (from == 0 && y == h) continue;
        int a = from == 0 ? pixels[y * w + l + x] : pixels[(from - 1) * w + l + x],
            b = y == h ? a : pixels[y * w + l + x];
        for (int v = from; v < y; v++) {
          float ratio = (y - from) / (float) dist[v * width + x];
          int j = v * w + l + x;
          dest[j] =
              combine(
                  dest[j],
                  combine(a, b, (v - from + 1f) / (y - from + 1)),
                  1 / (1 + ratio * ratio));
        }
      }
  }
}
