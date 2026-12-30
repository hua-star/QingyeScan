package io.qingye.scan;

import android.content.Context;
import android.graphics.*;
import android.util.LruCache;
import java.io.*;
import java.util.*;

final class Ink {
  static final int W = 1800, H = 2546;
  static final String[] STYLES = {"日常硬笔", "清劲行楷", "小赖圆体", "毛笔正楷", "洒脱行书", "速记草书"};
  static final String[] PAPERS = {"素白纸", "暖色横线", "浅色方格"},
      COLORS = {"墨黑", "蓝黑", "钢笔蓝"},
      SIZES = {"小字", "中号", "大字", "特大"},
      MOOD = {"工整", "自然", "随性"};
  static final int[] RGB = {0xff191f26, 0xff142f56, 0xff1744aa}, EM = {46, 56, 68, 82};
  static final float[] MOTION = {.42f, 1f, 1.52f}, FIT = {1f, 1.10f, 1f, 1f, 1.06f, 1.1f};
  static final String CLOSE = "，。！？；、：》】）〉”’」』…,.!?;:%)]}°", OPEN = "《【（〈“‘「『([{";
  int style = 1, paper = 1, color = 1, size = 1, mood = 1;
  boolean located;
  long seed = new Random().nextLong();
  private final Context ctx;
  private final Typeface[] faces = new Typeface[STYLES.length];
  private final byte[] cmap = new byte[8192 * STYLES.length];
  private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
  private final LruCache<Integer, Glyph> cache = new LruCache<>(220);

  Ink(Context c) throws IOException {
    ctx = c;
    try (DataInputStream f = new DataInputStream(ctx.getAssets().open("ink.map"))) {
      f.readFully(cmap);
    }
    pen.setTextSize(100);
    pen.setHinting(Paint.HINTING_OFF);
    pen.setStrokeJoin(Paint.Join.ROUND);
    pen.setStrokeCap(Paint.Cap.ROUND);
  }

  Typeface face(int id) {
    if (faces[id] == null)
      faces[id] = Typeface.createFromAsset(ctx.getAssets(), "ink" + id + ".ttf");
    return faces[id];
  }

  boolean has(int id, int cp) {
    return cp >= 0 && cp < 65536 && (cmap[8192 * id + (cp >> 3)] & (1 << (cp & 7))) != 0;
  }

  int font(int cp) {
    if (has(style, cp)) return style;
    if (has(0, cp)) return 0;
    if (has(2, cp)) return 2;
    return style;
  }

  static class Source {
    String text;
    final ArrayList<Reader.Line> boxes = new ArrayList<>();

    Source(String t) {
      text = t.replace("\r\n", "\n").replace('\r', '\n').replace("\0", "");
    }

    Source(Library.Page page) {
      this(page.text);
      for (Reader.Line b : page.lines)
        if (b.h < .7f && b.w > 0 && b.h > 0 && !b.text.trim().isEmpty())
          boxes.add(new Reader.Line(b.x, b.y, b.w, b.h, b.text));
    }

    String[] splitRows(String value) {
      String[] rows = value.split("\n", -1);
      if (rows.length != boxes.size()) rows = value.split("[\t\n]", -1);
      return rows;
    }

    boolean located() {
      return !boxes.isEmpty() && boxes.size() == splitRows(text).length;
    }

    void replace(String t) {
      String[] rows = splitRows(t);
      if (rows.length != boxes.size()) boxes.clear();
      else for (int i = 0; i < rows.length; i++) boxes.get(i).text = rows[i];
      text = t;
    }
  }

  static class Row {
    final String text;
    final float x, base, em, step;

    Row(String t, float x, float y, float e, float s) {
      text = t;
      this.x = x;
      base = y;
      em = e;
      step = s;
    }
  }

  static class Sheet {
    final int source;
    final ArrayList<Row> rows = new ArrayList<>();
    int grid, top, left, columns, lines;

    Sheet(int src) {
      source = src;
    }

    void attach(Library.Page page) {
      StringBuilder sb = new StringBuilder();
      for (Row r : rows) {
        if (r.text.trim().isEmpty()) continue;
        if (sb.length() > 0) sb.append('\n');
        sb.append(r.text);
        page.lines.add(
            new Reader.Line(
                r.x / W,
                Math.max(0, (r.base - r.em * .86f) / H),
                Math.min(W - r.x, r.step * units(r.text, grid > 0)) / W,
                r.em / H,
                r.text));
      }
      page.text = sb.toString();
    }
  }

  static float advance(int c, boolean grid) {
    if (c == '\t') return 2;
    if (c < 128) {
      if (grid) return .5f;
      if ("ilI.,!'|:; ".indexOf(c) >= 0) return .34f;
      if ("WMwm@#%".indexOf(c) >= 0) return .86f;
      if (c >= 'A' && c <= 'Z') return .68f;
      return .56f;
    }
    if (!grid && (CLOSE.indexOf(c) >= 0 || OPEN.indexOf(c) >= 0)) return .74f;
    return Character.getType(c) == Character.NON_SPACING_MARK ? 0 : 1;
  }

  static float units(String s, boolean grid) {
    float u = 0;
    for (int i = 0; i < s.length(); ) {
      int c = s.codePointAt(i);
      i += Character.charCount(c);
      u += advance(c, grid);
    }
    return u;
  }

  // Avoid orphaning punctuation, splitting short Latin words and breaking surrogate pairs.
  static int wrap(String s, int begin, float cap, boolean grid) {
    int end = begin, word = -1;
    float u = 0;
    while (end < s.length()) {
      int c = s.codePointAt(end);
      if (c < 128 && Character.isLetterOrDigit(c)) {
        if (word < 0) word = end;
      } else word = -1;
      u += advance(c, grid);
      if (u > cap + .005f && end > begin) {
        if (word > begin && end - word <= 20) end = word;
        for (int k = 0; k < 4 && end > begin; k++) {
          int prev = s.codePointBefore(end);
          if (OPEN.indexOf(prev) < 0 && CLOSE.indexOf(s.codePointAt(end)) < 0) break;
          if (end - Character.charCount(prev) == begin) break;
          end -= Character.charCount(prev);
        }
        break;
      }
      end += Character.charCount(c);
    }
    return end;
  }

  boolean canLocate(List<Source> sources) {
    for (Source s : sources) if (!s.text.trim().isEmpty() && !s.located()) return false;
    return true;
  }

  ArrayList<Sheet> plan(List<Source> sources) throws IOException {
    ArrayList<Sheet> out = new ArrayList<>();
    int em = EM[size], src = -1;
    boolean square = paper == 2 && !located;
    int grid = Math.round(em * (square ? 1.31f : 1.64f));
    float step = square ? grid : em * 1.025f;
    int cols = (int) ((W - 245) / step), left = Math.round((W - cols * step) / 2);
    int count = (H - 235) / grid, top = (H - count * grid) / 2;
    for (Source in : sources) {
      src++;
      if (located && in.located()) {
        Sheet sh = new Sheet(src);
        out.add(sh);
        for (Reader.Line b : in.boxes) {
          if (b.text.trim().isEmpty()) continue;
          float x = Math.max(6, Math.min(W - 10, b.x * W)), y = Math.max(0, b.y * H);
          float cell = Math.min(b.w * W, W - x - 4) / Math.max(.3f, units(b.text, false));
          float e = Math.min(b.h * H * 1.02f, cell * 1.06f) * EM[size] / EM[1];
          e = Math.min(Math.min(e, cell * 1.14f), Math.max(1, (H - y) * .92f));
          sh.rows.add(
              new Row(
                  b.text,
                  x,
                  Math.min(H - .17f * e, y + b.h * H * .5f + .35f * e),
                  e,
                  Math.min(cell, e * 1.35f)));
        }
        continue;
      }
      Sheet sh = null;
      int n = 0;
      String[] blocks = in.text.split("\n", -1);
      for (int j = 0; j < blocks.length; j++) {
        String t = blocks[j].replace("\t", "　　");
        int begin = 0;
        do {
          if (sh == null || n >= count) {
            sh = new Sheet(src);
            sh.top = top;
            sh.left = left;
            sh.grid = square ? grid : 0;
            sh.columns = cols;
            sh.lines = count;
            out.add(sh);
            n = 0;
            if (out.size() > 300) throw new IOException("排版超过 300 页，请分段转换");
          }
          int end = wrap(t, begin, cols, square);
          String part = t.substring(begin, end);
          float x = left;
          if (j == 0
              && blocks.length > 1
              && end == t.length()
              && begin == 0
              && !part.trim().isEmpty()
              && units(part, square) < Math.min(16, cols * .72)
              && "。，、；：,.!:".indexOf(part.charAt(part.length() - 1)) < 0) {
            if (square) x += step * (int) ((cols - units(part, true)) / 2);
            else x = (W - units(part, false) * step) / 2;
          }
          sh.rows.add(new Row(part, x, top + (n + .5f) * grid + em * .36f, em, step));
          begin = end;
          n++;
        } while (begin < t.length());
      }
    }
    if (out.isEmpty() || out.size() > 300) throw new IOException("请选取 1 至 300 页内容");
    return out;
  }

  private void stationery(Canvas c, Sheet sh) {
    c.drawColor(paper == 1 && !located ? 0xfffffcf4 : 0xffffffff);
    if (paper == 0 || located) return;
    Paint guide = new Paint(Paint.ANTI_ALIAS_FLAG);
    guide.setStrokeWidth(1.6f);
    if (sh.grid == 0) {
      guide.setColor(0xffccdadb);
      float step = Math.round(EM[size] * 1.64f);
      for (int j = 0; j < sh.lines; j++) {
        float y = sh.top + (j + .5f) * step + .56f * EM[size];
        c.drawLine(106, y, W - 106, y, guide);
      }
    } else {
      guide.setColor(0xffd6dfda);
      int g = sh.grid, r = sh.left + g * sh.columns, b = sh.top + g * sh.lines;
      for (int j = 0; j <= sh.lines; j++)
        c.drawLine(sh.left, sh.top + j * g, r, sh.top + j * g, guide);
      for (int j = 0; j <= sh.columns; j++)
        c.drawLine(sh.left + j * g, sh.top, sh.left + j * g, b, guide);
    }
  }

  // Sample each outline once, including its internal counters. A smooth random
  // displacement field moves nearby strokes together without redrawing the character.
  static final class Glyph {
    final ArrayList<float[]> paths = new ArrayList<>();
    final String text;
    final float width;
    final int face;

    Glyph(Paint pen, int id, int cp) {
      text = new String(Character.toChars(cp));
      face = id;
      width = pen.measureText(text);
      Path p = new Path();
      pen.getTextPath(text, 0, text.length(), 0, 0, p);
      PathMeasure pm = new PathMeasure(p, true);
      float[] pos = new float[2];
      do {
        float len = pm.getLength();
        if (len < .05f) continue;
        int n = Math.min(6000, Math.max(5, (int) Math.ceil(len / 1.25)));
        float[] points = new float[2 * n];
        for (int k = 0; k < n; k++) {
          pm.getPosTan(k * len / n, pos, null);
          points[2 * k] = pos[0] - width * .5f;
          points[2 * k + 1] = pos[1] + 36;
        }
        paths.add(points);
      } while (pm.nextContour());
    }
  }

  private final Path path = new Path();
  private final float[] field = new float[50];

  private static float rnd(Random r) {
    return r.nextFloat() * 2 - 1;
  }

  private void contour(Canvas canvas, Glyph glyph, Random rng, float degree) {
    if (glyph.paths.isEmpty()) {
      pen.setTypeface(face(glyph.face));
      canvas.drawText(glyph.text, -glyph.width * .5f, 36, pen);
      return;
    }
    for (int j = 0; j < field.length; j++) field[j] = rnd(rng) * degree;
    path.rewind();
    for (float[] points : glyph.paths) {
      for (int i = 0; i < points.length; i += 2) {
        float x = points[i], y = points[i + 1];
        float u = Math.max(0, Math.min(3.999f, 2 + .036f * x)),
            v = Math.max(0, Math.min(3.999f, 2 + .036f * y));
        int p = (int) u + 5 * (int) v;
        float fx = u - (int) u, fy = v - (int) v;
        float a = (1 - fx) * (1 - fy), b = fx * (1 - fy), d = (1 - fx) * fy, e = fx * fy;
        x += a * field[p] + b * field[p + 1] + d * field[p + 5] + e * field[p + 6];
        p += 25;
        y += a * field[p] + b * field[p + 1] + d * field[p + 5] + e * field[p + 6];
        if (i == 0) path.moveTo(x, y);
        else path.lineTo(x, y);
      }
      path.close();
    }
    canvas.drawPath(path, pen);
  }

  // Use the same seed at preview and save. Drift, slant and pressure are correlated
  // within a line, with smaller independent changes in each character.
  Bitmap render(Sheet s, int page) {
    Bitmap bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
    Canvas c = new Canvas(bmp);
    stationery(c, s);
    Random r = new Random(seed + 0x59aae51bL * page);
    float m = MOTION[mood];
    boolean square = s.grid > 0;
    pen.setStyle(Paint.Style.FILL_AND_STROKE);
    for (Row row : s.rows) {
      float x = row.x, em = row.em, phase = r.nextFloat() * 6.28f, slant = rnd(r) * .028f;
      float drift = rnd(r) * .04f, pressure = .5f;
      for (int j = 0; j < row.text.length(); ) {
        int cp = row.text.codePointAt(j);
        j += Character.charCount(cp);
        float unit = advance(cp, square), cell = unit * row.step;
        float center = x + cell * .5f;
        x += cell;
        if (!square && cp >= 0x3000 && CLOSE.indexOf(cp) >= 0) center += em * .16f;
        if (!square && cp >= 0x3000 && OPEN.indexOf(cp) >= 0) center -= em * .10f;
        if (Character.isWhitespace(cp) || Character.isSpaceChar(cp) || Character.isISOControl(cp))
          continue;
        int id = font(cp), key = id * 0x110000 + cp;
        Glyph g = cache.get(key);
        if (g == null) {
          pen.setTypeface(face(id));
          g = new Glyph(pen, id, cp);
          cache.put(key, g);
        }
        pressure = .68f * pressure + .32f * r.nextFloat();
        phase += unit * .46f;
        float wave = (float) Math.sin(phase);
        boolean han = cp >= 0x2e80;
        float motion = m * (han ? 1 : .6f), fit = FIT[id] * (han ? 1 : .99f);
        float sx = em * .01f * fit * (1 + rnd(r) * motion * .052f);
        float sy = em * .01f * fit * (1 + rnd(r) * motion * .055f + wave * .013f * m);
        if (cp < 128) sx = Math.min(sx, cell * .99f / Math.max(1, g.width));
        float vertical = wave * .034f + drift * (center / W - .5f) + rnd(r) * .033f;
        int gray = (int) (9 * (1 - pressure) + rnd(r) * 4);
        pen.setColor(RGB[color] + gray * 0x010101);
        pen.setStrokeWidth((id == 0 || id == 2 ? .29f : .12f) + pressure * .47f + .10f * rnd(r));
        c.save();
        c.translate(
            center + rnd(r) * em * .042f * motion, row.base - .36f * em + em * vertical * motion);
        c.rotate((rnd(r) * 3.1f + wave * .72f) * motion);
        c.skew((slant + rnd(r) * .046f) * motion, 0);
        c.scale(sx, sy);
        contour(c, g, r, 3.05f * motion);
        c.restore();
      }
    }
    return bmp;
  }
}
