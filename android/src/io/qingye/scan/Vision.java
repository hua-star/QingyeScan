package io.qingye.scan;

import java.util.*;

/** Image operations shared between Android and the host-side tests. */
final class Vision {
  static int gray(int p) {
    return (77 * (p >> 16 & 255) + 150 * (p >> 8 & 255) + 29 * (p & 255)) >> 8;
  }

  static int clamp(int n) {
    return Math.min(255, Math.max(0, n));
  }

  static int color(int r, int g, int b) {
    return 0xff000000 | (clamp(r) << 16) | (clamp(g) << 8) | clamp(b);
  }

  static float[] full() {
    return new float[] {0, 0, 1, 0, 1, 1, 0, 1};
  }

  static boolean valid(float[] q) {
    for (int i = 0; i < 8; i += 2) {
      int j = (i + 2) % 8, k = (i + 4) % 8;
      if ((q[j] - q[i]) * (q[k + 1] - q[j + 1]) - (q[j + 1] - q[i + 1]) * (q[k] - q[j]) < .002)
        return false;
    }
    return true;
  }

  // Pick the largest light region after a local closing pass. Extremal directions
  // supply candidate corners. Decline an uncertain crop to protect the margins.
  static float[] detect(int[] p, int w, int h) {
    int sw = Math.min(w, 440), sh = Math.max(1, (int) ((long) h * sw / w));
    if (sh > 580) {
      sh = 580;
      sw = Math.max(1, w * sh / h);
    }
    int n = sw * sh;
    int[] g = new int[n], hist = new int[256];
    long total = 0;
    for (int y = 0; y < sh; y++)
      for (int x = 0; x < sw; x++) {
        int v = gray(p[(y * h / sh) * w + x * w / sw]);
        g[y * sw + x] = v;
        hist[v]++;
        total += v;
      }
    double best = 0;
    int cut = 132, count = 0;
    long sum = 0;
    for (int i = 0; i < 255; i++) {
      count += hist[i];
      sum += (long) i * hist[i];
      if (count == 0 || count == n) continue;
      double gap = (double) sum / count - (double) (total - sum) / (n - count);
      double score = gap * gap * count * (n - count);
      if (score > best) {
        best = score;
        cut = i;
      }
    }
    cut = Math.min(218, Math.max(70, cut + 4));
    boolean[] on = new boolean[n];
    for (int y = 1; y < sh - 1; y++)
      for (int x = 1; x < sw - 1; x++) {
        int i = y * sw + x, l = 0;
        for (int v = -1; v <= 1; v++)
          for (int u = -1; u <= 1; u++) if (g[i + v * sw + u] > cut) l++;
        on[i] = l >= 5;
      }
    int[] queue = new int[n];
    int largest = n / 6;
    float[] out = full();
    int[] steps = {1, -1, sw, -sw};
    for (int start = 0; start < n; start++) {
      if (!on[start]) continue;
      int end = 1;
      queue[0] = start;
      on[start] = false;
      float[] q = new float[8];
      float a = 3, b = -3, c = -3, d = 3;
      for (int j = 0; j < end; j++) {
        int i = queue[j];
        float x = (i % sw + .5f) / sw, y = (i / sw + .5f) / sh;
        if (x + y < a) {
          a = x + y;
          q[0] = x;
          q[1] = y;
        }
        if (x - y > b) {
          b = x - y;
          q[2] = x;
          q[3] = y;
        }
        if (x + y > c) {
          c = x + y;
          q[4] = x;
          q[5] = y;
        }
        if (x - y < d) {
          d = x - y;
          q[6] = x;
          q[7] = y;
        }
        for (int step : steps)
          if (on[i + step]) {
            on[i + step] = false;
            queue[end++] = i + step;
          }
      }
      if (end > largest && valid(q)) {
        float area = 0;
        for (int i = 0; i < 8; i += 2) area += q[i] * q[(i + 3) % 8] - q[i + 1] * q[(i + 2) % 8];
        area /= 2;
        if (area < .23 || area > .93 || end < area * n * .44 || end > area * n * 1.22) continue;
        for (int i = 0; i < 8; i++)
          q[i] =
              Math.max(
                  0, Math.min(1, q[i] + ((i == 0 || i == 1 || i == 3 || i == 6) ? -.009f : .009f)));
        if (valid(q)) {
          out = q;
          largest = end;
        }
      }
    }
    return out;
  }

  static double side(float[] q, int i, int j, int w, int h) {
    return Math.hypot((q[i] - q[j]) * w, (q[i + 1] - q[j + 1]) * h);
  }

  static int blend(int a, int b, int t) {
    int r = (((a >> 16 & 255) * (256 - t) + (b >> 16 & 255) * t) >> 8);
    int g = (((a >> 8 & 255) * (256 - t) + (b >> 8 & 255) * t) >> 8);
    int v = (((a & 255) * (256 - t) + (b & 255) * t) >> 8);
    return 0xff000000 | (r << 16) | (g << 8) | v;
  }

  // Project a unit square onto a convex quadrilateral, using bilinear sampling.
  static int[] warp(int[] p, int w, int h, float[] q, int ow, int oh) {
    if (!valid(q)) throw new IllegalArgumentException("请按顺序摆放四个角");
    double dx = q[0] - q[2] + q[4] - q[6], dy = q[1] - q[3] + q[5] - q[7];
    double ax = q[2] - q[4], ay = q[3] - q[5], bx = q[6] - q[4], by = q[7] - q[5];
    double det = ax * by - bx * ay, g = (dx * by - bx * dy) / det, k = (ax * dy - dx * ay) / det;
    double a = q[2] * (1 + g) - q[0],
        b = q[6] * (1 + k) - q[0],
        d = q[3] * (1 + g) - q[1],
        e = q[7] * (1 + k) - q[1];
    int[] out = new int[ow * oh];
    for (int y = 0; y < oh; y++) {
      double v = (double) y / Math.max(1, oh - 1);
      for (int x = 0; x < ow; x++) {
        double u = (double) x / Math.max(1, ow - 1), s = 1 / (g * u + k * v + 1);
        double sx = Math.max(0, Math.min(w - 1, (a * u + b * v + q[0]) * s * (w - 1)));
        double sy = Math.max(0, Math.min(h - 1, (d * u + e * v + q[1]) * s * (h - 1)));
        int ix = (int) sx,
            iy = (int) sy,
            i = iy * w + ix,
            j = ix + 1 < w ? i + 1 : i,
            z = iy + 1 < h ? w : 0;
        int t = (int) ((sx - ix) * 256);
        out[y * ow + x] =
            blend(blend(p[i], p[j], t), blend(p[i + z], p[j + z], t), (int) ((sy - iy) * 256));
      }
    }
    return out;
  }

  // Running box mean removes slowly varying shadows without an integral-image allocation.
  static void filter(int[] p, int w, int h, int mode) {
    if (mode == 0) return;
    if (mode == 1 && DocumentTone.paperPhoto(p, w, h)) {
      DocumentTone.enhance(p, w, h);
      return;
    }
    int r = Math.max(8, Math.min(w, h) / 38);
    byte[] y0 = new byte[p.length];
    for (int i = 0; i < p.length; i++) y0[i] = (byte) gray(p[i]);
    int[] col = new int[w];
    for (int y = 0; y < h; y++) {
      for (int x = 0; x < w; x++) {
        if (y == 0) for (int z = 0; z < Math.min(r, h); z++) col[x] += y0[z * w + x] & 255;
        if (y + r < h) col[x] += y0[(y + r) * w + x] & 255;
        if (y > r) col[x] -= y0[(y - r - 1) * w + x] & 255;
      }
      int rows = Math.min(h, y + r + 1) - Math.max(0, y - r), sum = 0;
      for (int x = 0; x < Math.min(r, w); x++) sum += col[x];
      for (int x = 0; x < w; x++) {
        if (x + r < w) sum += col[x + r];
        if (x > r) sum -= col[x - r - 1];
        int i = y * w + x,
            v = y0[i] & 255,
            z = p[i],
            a = z >> 16 & 255,
            b = z >> 8 & 255,
            c = z & 255;
        int mean = sum / (rows * (Math.min(w, x + r + 1) - Math.max(0, x - r)));
        int t = clamp((v * 255 / Math.max(68, mean) - 125) * 14 / 10 + 94);
        if (mode == 1)
          p[i] = color(t + (a - v) * 13 / 10, t + (b - v) * 13 / 10, t + (c - v) * 13 / 10);
        else if (mode == 2) p[i] = color(t, t, t);
        else if (mode == 3) p[i] = v < Math.max(54, mean - 14) ? 0xff000000 : 0xffffffff;
        else if (mode == 4)
          p[i] =
              color(
                  (a - 100) * 12 / 10 + 110, (b - 100) * 12 / 10 + 110, (c - 100) * 12 / 10 + 110);
        else if (mode == 5)
          p[i] =
              Math.max(a, Math.max(b, c)) - Math.min(a, Math.min(b, c)) > 35
                  ? 0xffffffff
                  : color(t, t, t);
        else p[i] = color(255 - v, 255 - v, 255 - v);
      }
    }
  }
}
