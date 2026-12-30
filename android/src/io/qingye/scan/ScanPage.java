package io.qingye.scan;

/**
 * Render a curved page in one resampling pass, keeping a safety margin beyond the predicted
 * boundary for tightly framed photographs.
 */
final class ScanPage {
  final int[] pixels;
  final int w, h;

  ScanPage(int[] p, int width, int height) {
    pixels = p;
    w = width;
    h = height;
  }

  static ScanPage flatten(int[] p, int w, int h, float[] grid, int max) {
    if (!PageGrid.valid(grid)) return null;
    DocumentTone.desk(p, w, h);
    boolean[] keep = DocumentTone.strokes(p, w, h);
    DocumentTone.enhance(p, w, h);
    DocumentTone.clean(p, w, h, keep);
    TextFlow flow = new TextFlow(p, w, h, grid);
    float pad = Math.max(.04f, Math.min(.11f, (flow.right - flow.left) * .117f));
    float left = Math.min(0, flow.left - pad), right = Math.max(1, flow.right + pad);
    float top = Math.min(.018f, flow.top - .062f), bottom = Math.max(.985f, flow.bottom + .056f);
    int height = Math.min(max, Math.round(1.12f * h));
    int width = Math.round(height * .7071f);
    int[] dst = new int[width * height];
    for (int y = 0; y < height; y++) {
      float v = top + (bottom - top) * y / (height - 1);
      for (int x = 0; x < width; x++) {
        float u = left + (right - left) * x / (width - 1);
        float t = v + flow.dy(u, v);
        float sx = PageGrid.at(grid, u, t, 0) * (w - 1);
        float sy = PageGrid.at(grid, u, t, PageGrid.L) * (h - 1);
        dst[y * width + x] = PageGrid.sample(p, w, h, sx, sy);
      }
    }
    return new ScanPage(dst, width, height);
  }
}
