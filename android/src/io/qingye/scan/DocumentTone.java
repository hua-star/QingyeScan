package io.qingye.scan;

import static io.qingye.scan.Vision.*;

import java.util.Arrays;

/** Local paper and ink estimates. Works on original camera pixels, before interpolation. */
final class DocumentTone {
  static boolean photograph(int[] p, int w, int h) {
    return w >= 480 && h >= 1.08 * w && h <= 1.98 * w && paperPhoto(p, w, h);
  }

  static boolean paperPhoto(int[] p, int w, int h) {
    if (w < 100 || h < 100) return false;
    int n = 0, paper = 0, clean = 0, inks = 0;
    int step = Math.max(2, w / 220);
    for (int y = h / 10; y < 9 * h / 10; y += step)
      for (int x = w / 10; x < 9 * w / 10; x += step) {
        int c = p[y * w + x], r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
        int v = gray(c);
        n++;
        if (v > 100 && Math.abs(r - g) + Math.abs(g - b) < 45) paper++;
        if (v >= 248) clean++;
        if (Math.abs(v - gray(p[y * w + x + step / 2])) > 25) inks++;
      }
    return paper > .56 * n && clean < .73 * n && inks > .008 * n && inks < .47 * n;
  }

  // Ignore broad, dark runs connected to the outside of the frame. Require
  // vertical support to avoid interpreting a printed rule as the desk.
  static void desk(int[] p, int w, int h) {
    int cut = Math.max(5, w / 200);
    for (int side = 0; side < 2; side++) {
      int dir = side == 0 ? 1 : -1;
      int[] length = new int[h];
      for (int y = 0; y < h; y++) {
        int start = y * w + (side == 0 ? 0 : w - 1), j = 0;
        while (j < w / 4 && gray(p[start + j * dir]) < 76) j++;
        if (j == 0) {
          // The mat may stop short of the camera frame.
          int run = 0;
          for (int n = 0; n < w / 4; n++) {
            if (gray(p[start + n * dir]) < 62) run++;
            else run = 0;
            if (run > w / 24) {
              j = n + 1;
              while (j < w / 4 && gray(p[start + j * dir]) < 76) j++;
              break;
            }
          }
        }
        if (j < w / 4) length[y] = j;
      }
      int first = 0;
      while (first < h / 4 && length[first] < w / 24) first++;
      // Fit inside the dark region. Its first few rows may be the sloping
      // edge of a desk mat rather than the true edge of the sheet.
      int anchor = first + 2 * cut;
      if (first < h / 4 && length[anchor] > 0 && length[anchor + cut * 6] > 0) {
        float angle = (length[anchor] - length[anchor + cut * 6]) / (float) (cut * 6);
        angle = Math.min(.20f, Math.max(-.1f, angle));
        for (int y = first - 1; y >= 0; y--) {
          int start = y * w + (side == 0 ? 0 : w - 1);
          int span =
              Math.min(w / 4, Math.max(0, (int) (length[anchor] + angle * (anchor - y)) + cut));
          for (int j = 0; j < span; j++) {
            int c = p[start + j * dir];
            if ((c >> 16 & 255) - (c >> 8 & 255) > 18
                || (c & 255) - (c >> 16 & 255) > 30
                || gray(c) < 62) break;
            p[start + j * dir] = 0;
          }
        }
      }
      for (int y = 0; y < h; y++) {
        int k = length[y];
        if (k == 0
            || Math.max(length[Math.max(0, y - cut)], length[Math.min(h - 1, y + cut)])
                < Math.max(1, k - cut)) continue;
        int start = y * w + (side == 0 ? 0 : w - 1);
        int limit = Math.min(w / 4, k + Math.max(2, w / 550));
        // A second sheet may form a narrow lip just inside the desk edge.
        for (int j = limit; j < Math.min(w / 4, k + w / 58); j++) {
          int c = p[start + j * dir];
          if ((c >> 16 & 255) - (c >> 8 & 255) > 14) break;
          if (gray(c) < 112) limit = j + 2;
        }
        for (int j = 0; j < limit; j++) p[start + j * dir] = 0;
      }
    }
  }

  // A local valley in the source luma is evidence of a stroke. Gradual
  // shading and a single edge at the perimeter are much less likely to be ink.
  static boolean[] strokes(int[] p, int w, int h) {
    int d = Math.max(12, w / 64), nx = (w + d - 1) / d, ny = (h + d - 1) / d;
    boolean[] keep = new boolean[nx * ny];
    int gap = Math.max(3, d / 4);
    int[] activity = new int[ny];
    for (int by = 0; by < ny; by++)
      for (int bx = 0; bx < nx; bx++) {
        int across = 0, down = 0, dye = 0;
        int threshold = (bx >= 10 && bx < nx - 10) ? 19 : 26;
        for (int y = by * d; y < Math.min(h, by * d + d); y++) {
          for (int x = bx * d; x < Math.min(w, bx * d + d); x++) {
            int i = y * w + x, c = p[i], v = gray(c);
            if (c == 0) continue;
            int r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
            if ((r > g + 23 && r > b + 14) || b > r + 32) dye++;
            if (x >= gap
                && x + gap < w
                && Math.min(gray(p[i - gap]), gray(p[i + gap])) > v + threshold) across++;
            if (y >= gap
                && y + gap < h
                && Math.min(gray(p[i - gap * w]), gray(p[i + gap * w])) > v + threshold) down++;
          }
        }
        // A horizontal rule or a table column may run across many otherwise
        // blank tiles. It needs contrast in only one direction.
        boolean rule =
            (down >= d / 2 && by > ny / 10 && by < ny * 9 / 10)
                || (across >= d / 2 && bx > nx / 6 && bx < nx * 5 / 6);
        if (!rule
            && dye < Math.max(4, d / 2)
            && (across + down < Math.max(4, d * d / 100)
                || (Math.min(across, down) < 3
                    && (bx < 9 || bx > nx - 10 || by < 3 || by > ny - 4)))) continue;
        if (across + down > d * d / 22 && Math.min(across, down) > d * d / 150 || dye > d * d / 8)
          activity[by]++;
        for (int j = Math.max(0, by - 1); j <= Math.min(ny - 1, by + 1); j++)
          for (int i = Math.max(0, bx - 1); i <= Math.min(nx - 1, bx + 1); i++)
            keep[j * nx + i] = true;
      }
    // Only discard isolated noisy tiles well outside rows of actual strokes.
    for (int by = 0; by < Math.min(ny - 1, ny / 9) && activity[by] + activity[by + 1] < 2; by++)
      Arrays.fill(keep, by * nx, (by + 1) * nx, false);
    for (int by = ny - 1; by > ny * .96 && activity[by] + activity[by - 1] < 1; by--)
      Arrays.fill(keep, by * nx, (by + 1) * nx, false);
    return keep;
  }

  static void clean(int[] p, int w, int h, boolean[] keep) {
    int d = Math.max(12, w / 64), nx = (w + d - 1) / d;
    for (int y = 0; y < h; y++)
      for (int x = 0; x < w; x++) {
        if (keep[y / d * nx + x / d]) continue;
        int i = y * w + x;
        if (x < w * .15f || x > w * .85f || y < h * .105f || y > h * .965f || gray(p[i]) > 110)
          p[i] = -1;
      }
  }

  static int percentile(int[] hist, int rank) {
    for (int i = 0; i < 255; i++) if ((rank -= hist[i]) < 0) return i;
    return 255;
  }

  static void enhance(int[] pixels, int w, int h) {
    int step = Math.max(18, Math.min(w, h) / 38);
    int nx = (w + step - 1) / step, ny = (h + step - 1) / step;
    float[] paper = new float[nx * ny], ink = new float[nx * ny];
    int[] hist = new int[256];
    for (int j = 0; j < ny; j++)
      for (int i = 0; i < nx; i++) {
        Arrays.fill(hist, 0);
        int count = 0;
        for (int y = j * step; y < Math.min(h, (j + 1) * step); y++)
          for (int x = i * step; x < Math.min(w, (i + 1) * step); x++) {
            int c = pixels[y * w + x];
            if (c == 0) continue;
            hist[gray(c)]++;
            count++;
          }
        int idx = j * nx + i;
        if (count > 0) {
          paper[idx] = percentile(hist, (count * 78) / 100);
          ink[idx] = Math.max(50, paper[idx] - percentile(hist, count / 60));
        }
      }
    // Empty desk tiles should not lower the estimated paper brightness.
    for (int k = 0; k < paper.length; k++)
      if (paper[k] == 0) {
        int neighbor = k % nx < nx / 2 ? 1 : -1;
        int i = k;
        while (i / nx == k / nx && i >= 0 && i < paper.length && paper[i] == 0) i += neighbor;
        paper[k] = i >= 0 && i < paper.length && i / nx == k / nx ? paper[i] : 175;
        ink[k] = 70;
      }
    int radius = Math.max(1, Math.min(w, h) / 600);
    int[] sums = new int[w];
    byte[] luma = new byte[w * h];
    for (int i = 0; i < w * h; i++) luma[i] = (byte) gray(pixels[i]);
    for (int y = 0; y < h; y++) {
      for (int v = y == 0 ? 0 : y + radius; v <= y + radius && v < h; v++)
        for (int x = 0; x < w; x++) sums[x] += luma[v * w + x] & 255;
      if (y > radius) for (int x = 0; x < w; x++) sums[x] -= luma[(y - radius - 1) * w + x] & 255;
      int rows = Math.min(y + radius + 1, h) - Math.max(0, y - radius);
      float ty = Math.max(0, (y + .5f) / step - .5f);
      int top = (int) ty * nx, bottom = Math.min(ny - 1, (int) ty + 1) * nx;
      ty -= (int) ty;
      int sum = 0;
      for (int x = 0; x < Math.min(radius, w); x++) sum += sums[x];
      for (int x = 0; x < w; x++) {
        if (x + radius < w) sum += sums[x + radius];
        if (x > radius) sum -= sums[x - radius - 1];
        int k = y * w + x, c = pixels[k];
        if (c == 0) {
          pixels[k] = -1;
          continue;
        }
        int v = luma[k] & 255;
        float tx = Math.max(0, (x + .5f) / step - .5f);
        int i = (int) tx, j = Math.min(nx - 1, i + 1);
        tx -= i;
        float bg =
            (1 - ty) * ((1 - tx) * paper[top + i] + tx * paper[top + j])
                + ty * ((1 - tx) * paper[bottom + i] + tx * paper[bottom + j]);
        float span =
            (1 - ty) * ((1 - tx) * ink[top + i] + tx * ink[top + j])
                + ty * ((1 - tx) * ink[bottom + i] + tx * ink[bottom + j]);
        float mean = (float) sum / (rows * (Math.min(w, x + radius + 1) - Math.max(0, x - radius)));
        int red = c >> 16 & 255, green = c >> 8 & 255, blue = c & 255;
        float edge = mean - v;
        float dark = bg - v + (.36f + Math.max(0, 92 - span) * .009f) * edge;
        float floor = 10 + .052f * span;
        int tone = clamp(255 - Math.round((dark - floor) * 302 / (Math.max(58, span) + 1)));
        int chroma = Math.max(red, Math.max(green, blue)) - Math.min(red, Math.min(green, blue));
        if (chroma <= 12) {
          pixels[k] = 0xff000000 | tone * 0x010101;
        } else if (red - green > 12 && red - blue > 9) {
          // The red channel remains bright in a seal, even in a dark shadow.
          int dye = clamp((Math.min(red - green, red - blue + 5) - 7) * 7);
          int value = clamp(255 - Math.round((bg - red + .32f * edge - floor) * 300 / span));
          pixels[k] =
              color(value, Math.min(tone, value - dye), Math.min(tone + 5, value - dye * 9 / 10));
        } else {
          float gain = Math.min(3f, (chroma - 12) * .12f);
          int light =
              Math.max(
                  tone,
                  clamp(
                      255
                          - (int)
                              ((bg - Math.max(red, Math.max(green, blue)) - floor) * 300 / span)));
          int high = Math.max(red, Math.max(green, blue));
          pixels[k] =
              color(
                  light - Math.round(gain * (high - red)),
                  light - Math.round(gain * (high - green)),
                  light - Math.round(gain * (high - blue)));
        }
      }
    }
  }
}
