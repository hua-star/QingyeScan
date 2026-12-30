package io.qingye.scan;

/** Align ink profiles in neighboring strips. Offsets are proxy pixels. */
final class TextFlow {
  static final int COLS = 30, STEP = 32, SCALE = 1360, PAD = 192, ROW = 48;
  static final int BANDS = (SCALE + 2 * PAD) / ROW + 1;
  float top = 1, bottom = 0, left = 1, right = 0;
  final float[][] offsets = new float[BANDS][COLS];

  TextFlow(int[] p, int w, int h, float[] grid) {
    int rows = SCALE + 2 * PAD;
    float[][] values = new float[COLS][rows];
    int[] cols = new int[COLS * STEP + 192], box = new int[rows];
    for (int y = 0; y < rows; y++) {
      float v = (float) (y - PAD) / SCALE;
      for (int x = -96; x < COLS * STEP + 96; x++) {
        float u = (x + .5f) / (COLS * STEP);
        int sx = Math.round(PageGrid.at(grid, u, v, 0) * (w - 1));
        int sy = Math.round(PageGrid.at(grid, u, v, PageGrid.L) * (h - 1));
        if (sx < 0 || sx >= w || sy < 0 || sy >= h) continue;
        int g = Vision.gray(p[sy * w + sx]);
        if (g < 168) {
          box[y]++;
          cols[x + 96]++;
        }
        if (x >= 0 && x < COLS * STEP && g < 200) values[x / STEP][y] += (200 - g) / 200f;
      }
    }
    for (int y = 2; y < rows - 2; y++)
      if (box[y] > 3 && box[y - 2] + box[y - 1] + box[y + 1] + box[y + 2] > 14) {
        top = Math.min(top, (float) (y - PAD) / SCALE);
        bottom = Math.max(bottom, (float) (y - PAD) / SCALE);
      }
    for (int x = 2; x < cols.length - 2; x++)
      if (cols[x] > 4 && cols[x - 2] + cols[x - 1] + cols[x + 1] + cols[x + 2] > 15) {
        left = Math.min(left, (x - 96f) / (COLS * STEP));
        right = Math.max(right, (x - 96f) / (COLS * STEP));
      }
    heading(values, box);
    // Smooth individual strokes while preserving line gaps.
    for (int x = 0; x < COLS; x++)
      for (int pass = 0; pass < 3; pass++) {
        float[] a = values[x], smooth = new float[rows];
        int r = pass == 0 ? 4 : 3;
        float sum = 0;
        for (int y = -r; y < rows; y++) {
          if (y + r < rows) sum += a[y + r];
          if (y > r) sum -= a[y - r - 1];
          if (y >= 0) smooth[y] = sum / (2 * r + 1);
        }
        values[x] = smooth;
      }
    for (int k = 0; k < BANDS; k++) {
      int y0 = Math.max(18, k * ROW - 88), y1 = Math.min(rows - 18, k * ROW + 88);
      float[] slope = new float[COLS], weight = new float[COLS];
      for (int gap = 1; gap <= 2; gap++)
        for (int x = gap; x < COLS; x++) {
          float[] a = values[x - gap], b = values[x];
          int bound = gap * 6 + 1;
          float best = .27f, shift = 0;
          float[] scores = new float[2 * bound + 1];
          for (int d = -bound; d <= bound; d++) {
            float sa = 0, sb = 0, sab = 0, saa = 0, sbb = 0;
            for (int z = y0; z < y1; z++) {
              float f = a[z], g = b[z + d];
              sa += f;
              sb += g;
              sab += f * g;
              saa += f * f;
              sbb += g * g;
            }
            int n = y1 - y0;
            float va = saa - sa * sa / n, vb = sbb - sb * sb / n;
            if (va < 20 || vb < 20) continue;
            float score = (float) ((sab - sa * sb / n) / Math.sqrt(va * vb)) - .0009f * d * d / gap;
            scores[bound + d] = score;
            if (score > best) {
              best = score;
              shift = d;
            }
          }
          if (best <= .27f) continue;
          int index = (int) shift + bound;
          if (index > 0 && index < 2 * bound) {
            float l = scores[index - 1], r = scores[index + 1];
            shift += .5f * (r - l) / Math.max(.0001f, 2 * best - l - r);
          }
          float confidence = (best - .27f) * (best - .27f);
          for (int i = x - gap + 1; i <= x; i++) {
            slope[i] += confidence * shift / gap;
            weight[i] += confidence;
          }
        }
      float sum = 0;
      for (int x = 1; x < COLS; x++) {
        offsets[k][x] = offsets[k][x - 1] + slope[x] / (.028f + weight[x]);
        sum += offsets[k][x];
      }
      for (int x = 0; x < COLS; x++) offsets[k][x] -= sum / COLS;
    }
    float[][] tmp = new float[BANDS][COLS];
    for (int k = 0; k < BANDS; k++)
      for (int x = 0; x < COLS; x++) {
        float val = offsets[k][x];
        float prev = offsets[Math.max(0, k - 1)][x], next = offsets[Math.min(BANDS - 1, k + 1)][x];
        val = Math.max(Math.min(prev, next) - 5, Math.min(Math.max(prev, next) + 5, val));
        tmp[k][x] = .5f * val + .25f * (prev + next);
      }
    for (int k = 0; k < BANDS; k++)
      for (int x = 0; x < COLS; x++) {
        float t =
            .7f * tmp[k][x]
                + .15f * (tmp[k][Math.max(x - 1, 0)] + tmp[k][Math.min(COLS - 1, x + 1)]);
        t = Math.max(-34, Math.min(34, t));
        if (k > 0) t = Math.max(offsets[k - 1][x] - 11, Math.min(offsets[k - 1][x] + 11, t));
        offsets[k][x] = t;
      }
  }

  // Large, widely spaced headings have too little overlap for local
  // correlation. Use only isolated rows with several similarly sized groups.
  float[] titleX = new float[COLS], titleY = new float[COLS];
  int titles = 0;
  float center, fadeStart, fadeEnd;

  void heading(float[][] values, int[] rows) {
    int start = 0;
    while (start < rows.length && rows[start] < 8) start++;
    if (start > PAD + SCALE / 9) return;
    int last = start;
    for (int y = start; y < rows.length && y - last <= 19; y++) if (rows[y] >= 5) last = y;
    if (last - start < 53 || last - start > 155) return;
    int count = 0;
    float mid = 0;
    for (int x = 0; x < COLS; ) {
      int first = x, lo = last, hi = start;
      while (x < COLS) {
        int points = 0;
        for (int y = start; y <= last; y++) if (values[x][y] > 1.2f) points++;
        if (points < 3) break;
        for (int y = start; y <= last; y++)
          if (values[x][y] > 1.2f) {
            lo = Math.min(lo, y);
            hi = Math.max(hi, y);
          }
        x++;
      }
      if (x > first) {
        if (hi - lo < 34 || hi - lo > 100 || x - first > 6) return;
        titleX[count] = (first + x) * .5f / COLS;
        titleY[count] = (lo + hi) * .5f;
        mid += titleY[count++];
      }
      x++;
    }
    if (count < 3) return;
    center = mid / count;
    for (int i = 0; i < count; i++) if (Math.abs(titleY[i] - center) > 44) return;
    titles = count;
    fadeStart = last - 2;
    fadeEnd = last + 68;
  }

  float dy(float u, float v) {
    float x = Math.max(0, Math.min(COLS - 1.001f, u * COLS - .5f));
    float y = Math.max(0, Math.min(BANDS - 1.001f, (v * SCALE + PAD) / ROW));
    int i = (int) x, j = (int) y;
    float tx = x - i, ty = y - j;
    float d =
        (1 - ty) * ((1 - tx) * offsets[j][i] + tx * offsets[j][i + 1])
            + ty * ((1 - tx) * offsets[j + 1][i] + tx * offsets[j + 1][i + 1]);
    float row = v * SCALE + PAD;
    if (titles > 0 && row < fadeEnd) {
      int k = 1;
      while (k < titles - 1 && u > titleX[k]) k++;
      float t = Math.max(0, Math.min(1, (u - titleX[k - 1]) / (titleX[k] - titleX[k - 1])));
      t = t * t * (3 - 2 * t);
      float shift = titleY[k - 1] * (1 - t) + titleY[k] * t - center;
      float blend = Math.min(1, (fadeEnd - row) / (fadeEnd - fadeStart));
      d += blend * (shift - d);
    }
    return d / SCALE;
  }
}
