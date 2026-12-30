package io.qingye.scan;

import android.content.Context;
import android.graphics.*;
import android.util.LruCache;
import java.io.*;
import java.util.*;

// Match the visible silhouettes, independent of the phone's configured display size.
// Existing glyphs in this run can be reused directly, without guessing a font file.
final class PrintMatch {
  static final String[] NAMES = {"黑体", "中黑", "粗黑", "宋体", "粗宋", "衬线体", "粗衬线", "楷书", "手写体", "导入字体"};
  static final int SIDE = 18;

  static final class Fonts {
    final Typeface[] faces = new Typeface[NAMES.length];
    final LruCache<Long, Stamp> templates = new LruCache<>(100);
    final Context ctx;

    Fonts(Context c) {
      ctx = c;
    }

    Typeface get(int id) {
      if (faces[id] == null)
        switch (id) {
          case 0:
            faces[id] = Typeface.create("sans-serif", Typeface.NORMAL);
            break;
          case 1:
            faces[id] = Typeface.create("sans-serif-medium", Typeface.NORMAL);
            break;
          case 2:
            faces[id] = Typeface.create("sans-serif", Typeface.BOLD);
            break;
          case 3:
          case 4:
            faces[id] =
                new Typeface.Builder(ctx.getAssets(), "print-serif.ttf")
                    .setFontVariationSettings("'wght' " + (id == 3 ? "400" : "700"))
                    .build();
            if (faces[id] == null) faces[id] = Typeface.create(Typeface.SERIF, id == 3 ? 0 : 1);
            break;
          case 5:
          case 6:
            faces[id] = Typeface.create(Typeface.SERIF, id == 5 ? 0 : 1);
            break;
          case 7:
          case 8:
            faces[id] =
                Typeface.createFromAsset(ctx.getAssets(), id == 7 ? "ink3.ttf" : "ink0.ttf");
            break;
          default:
            return Typeface.DEFAULT;
        }
      return faces[id];
    }

    void custom(File f) throws IOException {
      Typeface face = new Typeface.Builder(f).build();
      if (face == null) throw new IOException("请选用有效的 TTF 或 OTF 字体文件");
      faces[9] = face;
      templates.evictAll();
    }

    Stamp stamp(int id, int code, int weight) {
      long key = ((long) (id * 128 + weight + 64) << 24) + code;
      Stamp s = templates.get(key);
      if (s == null) {
        s = new Stamp(get(id), code, weight);
        templates.put(key, s);
      }
      return s;
    }
  }

  static final class Stamp {
    final Bitmap image;
    final Rect rect;
    final float advance;
    final float[] profile;

    Stamp(Typeface face, int code, int weight) {
      Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
      p.setTypeface(face);
      p.setTextSize(96);
      p.setColor(Color.WHITE);
      p.setHinting(Paint.HINTING_OFF);
      p.setStrokeJoin(Paint.Join.ROUND);
      String word = new String(Character.toChars(code));
      advance = Math.max(2, p.measureText(word));
      if (weight > 0) {
        p.setStyle(Paint.Style.FILL_AND_STROKE);
        p.setStrokeWidth(weight * .40f);
      }
      Bitmap b = Bitmap.createBitmap(156, 156, Bitmap.Config.ARGB_8888);
      Canvas c = new Canvas(b);
      c.drawText(word, 22, 111, p);
      int[] px = Library.pixels(b);
      if (weight < 0) {
        float reduce = Math.min(1.6f, -weight * .18f);
        int[] orig = px.clone();
        for (int i = 157; i < px.length - 157; i++) {
          int v = orig[i] >>> 24;
          int t =
              Math.min(
                  Math.min(orig[i - 1] >>> 24, orig[i + 1] >>> 24),
                  Math.min(orig[i - 156] >>> 24, orig[i + 156] >>> 24));
          px[i] = (Math.max(0, Math.round(v - (v - t) * reduce)) << 24) | 0xffffff;
        }
      }
      int l = 156, r = 0, t = 156, d = 0;
      for (int i = 0; i < px.length; i++)
        if ((px[i] >>> 24) > 48) {
          int x = i % 156, y = i / 156;
          l = Math.min(l, x);
          r = Math.max(r, x + 1);
          t = Math.min(t, y);
          d = Math.max(d, y + 1);
        }
      if (l >= r) {
        l = t = 0;
        r = d = 1;
      }
      rect = new Rect(l - 22, t - 111, r - 22, d - 111);
      // Filter down from a large raster so thin strokes stay visible at phone-photo sizes.
      Bitmap crop = Bitmap.createBitmap(r - l, d - t, Bitmap.Config.ARGB_8888);
      crop.setPixels(px, t * 156 + l, 156, 0, 0, r - l, d - t);
      image = crop;
      b.recycle();
      profile =
          signature(
              r - l, d - t, (x, y) -> px[(y + rect.top + 111) * 156 + x + rect.left + 22] >>> 24);
    }
  }

  interface Alpha {
    int get(int x, int y);
  }

  static float[] signature(int w, int h, Alpha alpha) {
    float[] result = new float[SIDE * SIDE + 1];
    if (w * h == 0) return result;
    float sum = 0;
    for (int y = 0; y < SIDE; y++)
      for (int x = 0; x < SIDE; x++) {
        float val = 0;
        for (int j = 0; j < 5; j++)
          for (int i = 0; i < 5; i++)
            val +=
                alpha.get(
                    (10 * x + 2 * i + 1) * w / (SIDE * 10), (10 * y + 2 * j + 1) * h / (SIDE * 10));
        val /= 6375f;
        result[y * SIDE + x] = val;
        sum += val;
      }
    result[SIDE * SIDE] = sum / (SIDE * SIDE);
    return result;
  }

  static float density(float[] profile) {
    return profile[profile.length - 1];
  }

  static float compare(float[] a, float[] b) {
    float dot = 0, aa = 0, bb = 0;
    for (int i = 0; i < SIDE * SIDE; i++) {
      dot += a[i] * b[i];
      aa += a[i] * a[i];
      bb += b[i] * b[i];
    }
    return (float) (dot / Math.sqrt(aa * bb + 1e-5)) - .55f * Math.abs(density(a) - density(b));
  }

  final LetterPatch patch;
  final Fonts fonts;
  final String original;
  final int[] before, cuts;
  final Rect[] cells;
  final int auto;
  int family = -1, weight = 0, scale = 100, width = 100, shiftX, shiftY, angle, spacing;
  int color;
  boolean copy = true;
  int reused;
  int autoWeight;
  final Paint drawPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

  PrintMatch(Fonts fonts, LetterPatch patch, String old) {
    this.fonts = fonts;
    this.patch = patch;
    this.original = old;
    this.color = patch.foreground;
    int[] symbols = old.codePoints().toArray();
    cuts = patch.divide(symbols);
    before = cuts.length == symbols.length + 1 ? symbols : new int[0];
    cells = new Rect[before.length];
    for (int i = 0; i < cells.length; i++) cells[i] = patch.bounds(cuts[i], cuts[i + 1]);
    auto = match();
  }

  int match() {
    float[] score = new float[9], d = new float[9];
    int samples = 0;
    for (int i = 0; i < before.length && samples < 7; i++) {
      Rect b = cells[i];
      int code = before[i];
      if (b.height() < patch.ink.height() * .57f
          || b.width() < 3
          || !Character.isLetterOrDigit(code)) continue;
      float[] ref = signature(b.width(), b.height(), (x, y) -> patch.value(x + b.left, y + b.top));
      for (int k = 0; k < score.length; k++) {
        Stamp s = fonts.stamp(k, code, 0);
        score[k] += compare(ref, s.profile);
        d[k] += density(ref) - density(s.profile);
      }
      samples++;
    }
    int winner = 0;
    for (int k = 1; k < score.length; k++)
      if ((k < 7 || Arrays.stream(before).anyMatch(c -> c > 255))
          && score[k] > score[winner] + .002f) winner = k;
    autoWeight = LetterPatch.clamp(Math.round(d[winner] * 25 / Math.max(samples, 1)), -3, 6);
    return winner;
  }

  int face() {
    return family < 0 ? auto : family;
  }

  static boolean space(int c) {
    return Character.isWhitespace(c) || Character.isSpaceChar(c);
  }

  float emHeight(int face) {
    float[] sizes = new float[before.length];
    int n = 0;
    for (int i = 0; i < before.length && n < 14; i++) {
      if (cells[i].isEmpty() || !Character.isLetterOrDigit(before[i])) continue;
      Stamp s = fonts.stamp(face, before[i], 0);
      float v = cells[i].height() * 96f / s.rect.height();
      if (v >= .55f * patch.ink.height() && v <= 2.4f * patch.ink.height()) sizes[n++] = v;
    }
    if (n == 0) return patch.ink.height() * 1.1f;
    Arrays.sort(sizes, 0, n);
    return sizes[n / 2];
  }

  private int donor(int cp) {
    if (!copy || family >= 0 || weight != 0 || space(cp)) return -1;
    for (int i = 0; i < before.length; i++) {
      Rect cell = cells[i];
      if (before[i] != cp || cell.width() < 1 || cell.height() < 1) continue;
      if (cp > 255 && Character.isLetter(cp) && cell.width() > patch.ink.height() * 1.65f) continue;
      return i;
    }
    return -1;
  }

  private Bitmap sample(Rect src) {
    int w = src.width(), h = src.height();
    int[] data = new int[w * h];
    for (int y = 0; y < h; y++)
      for (int x = 0; x < w; x++) {
        int pos = (src.top + y) * patch.w + x + src.left;
        int a = patch.coverage[pos] & 255;
        data[y * w + x] = (a < 19 ? 0 : a << 24) | 0xffffff;
      }
    return Bitmap.createBitmap(data, w, h, Bitmap.Config.ARGB_8888);
  }

  private void paint(Canvas canvas, Bitmap b, RectF to) {
    Bitmap scaled = b;
    while (scaled.getWidth() > 2 * to.width()
        && scaled.getHeight() > 2 * to.height()
        && scaled.getWidth() > 2
        && scaled.getHeight() > 2) {
      Bitmap next =
          Bitmap.createScaledBitmap(scaled, scaled.getWidth() / 2, scaled.getHeight() / 2, true);
      if (scaled != b) scaled.recycle();
      scaled = next;
    }
    canvas.drawBitmap(scaled, null, to, drawPaint);
    if (b != scaled) scaled.recycle();
  }

  private float yCenter(int code, int oldIndex, Stamp stamp, float height, float em) {
    if (oldIndex >= 0
        && oldIndex < cells.length
        && !cells[oldIndex].isEmpty()
        && ((code >= 0x2e80
                && before[oldIndex] >= 0x2e80
                && Character.isLetter(code)
                && Character.isLetter(before[oldIndex]))
            || (Character.isUpperCase(code) && Character.isUpperCase(before[oldIndex]))
            || (Character.isDigit(code) && Character.isDigit(before[oldIndex])))) {
      Rect originalCell = cells[oldIndex];
      if (originalCell.height() >= .64f * patch.ink.height()) return originalCell.exactCenterY();
    }
    if (code > 255 && Character.isLetterOrDigit(code)) return patch.ink.exactCenterY();
    float[] baselines = new float[Math.min(14, before.length)];
    int n = 0;
    for (int i = 0; i < before.length && n < baselines.length; i++) {
      if (!cells[i].isEmpty() && Character.isLetterOrDigit(before[i])) {
        Stamp a = fonts.stamp(face(), before[i], 0);
        baselines[n++] = cells[i].bottom - a.rect.bottom * em / 96;
      }
    }
    Arrays.sort(baselines, 0, n);
    return n == 0
        ? patch.ink.exactCenterY()
        : baselines[n / 2] + stamp.rect.exactCenterY() * em / 96;
  }

  int latinFace(int from, int stop, Rect box) {
    if (family >= 0 || stop <= from || before.length == 0 || box.isEmpty()) return face();
    String token = new String(before, from, stop - from);
    float[] ref =
        signature(box.width(), box.height(), (x, y) -> patch.value(box.left + x, box.top + y));
    int best = 0;
    float max = -2;
    for (int id : new int[] {0, 1, 2, 5, 6}) {
      Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
      p.setTypeface(fonts.get(id));
      p.setTextSize(96);
      p.setColor(Color.BLACK);
      Rect actual = new Rect();
      p.getTextBounds(token, 0, token.length(), actual);
      if (actual.isEmpty()) continue;
      Bitmap temp = Bitmap.createBitmap(216, 72, Bitmap.Config.ARGB_8888);
      Canvas canvas = new Canvas(temp);
      canvas.scale(216f / actual.width(), 72f / actual.height());
      canvas.drawText(token, -actual.left, -actual.top, p);
      int[] values = Library.pixels(temp);
      temp.recycle();
      float[] profile = signature(216, 72, (x, y) -> values[y * 216 + x] >>> 24);
      float score = compare(ref, profile);
      if (score > max) {
        best = id;
        max = score;
      }
    }
    return best;
  }

  private void write(Canvas c, int[] text, int start, int end, int from, int stop, float em) {
    if (start >= end) return;
    boolean one = stop - from == 1 && end - start == 1 && before.length > 0;
    int l = before.length == 0 ? 0 : cuts[from], r = before.length == 0 ? patch.w : cuts[stop];
    Rect zone = patch.bounds(l, r);
    if (zone.isEmpty()) zone = new Rect(l, patch.ink.top, r, patch.ink.bottom);
    float span = 0;
    int id = face(), bold = LetterPatch.clamp(weight + (family == -1 ? autoWeight : 0), -8, 16);
    for (int i = start; i < end; i++) span += LetterPatch.advance(text[i]);
    float fitted = zone.width(), offset = zone.left;
    if (one && Character.isLetterOrDigit(text[start]) && Character.isLetterOrDigit(before[from])) {
      float nominal =
          Math.min(
              r - l,
              patch.ink.width() * LetterPatch.advance(text[start]) / Math.max(1, oldUnits()));
      if (zone.width() < .54f * nominal && text[start] >= 0x2e80) {
        fitted = nominal * .88f;
        offset = (r + l - fitted) * .5f;
      }
    }
    float origin = offset + fitted * .5f;
    c.save();
    c.clipRect(l, 0, r, patch.h);
    c.translate(shiftX, shiftY);
    c.rotate(angle, origin, patch.ink.exactCenterY());

    boolean latin = end - start > 1;
    for (int i = start; i < end; i++) if (text[i] > 127) latin = false;
    if (latin) {
      String word = new String(text, start, end - start);
      Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
      p.setTypeface(fonts.get(latinFace(from, stop, zone)));
      p.setTextSize(128);
      p.setColor(color);
      p.setHinting(Paint.HINTING_OFF);
      p.setLetterSpacing(spacing / Math.max(1, em));
      if (bold > 0) {
        p.setStyle(Paint.Style.FILL_AND_STROKE);
        p.setStrokeWidth(bold * .48f);
      }
      Rect bound = new Rect();
      p.getTextBounds(word, 0, word.length(), bound);
      if (!bound.isEmpty()) {
        c.translate(zone.exactCenterX(), zone.exactCenterY());
        c.scale(
            fitted / bound.width() * width / 100 * scale / 100,
            zone.height() / (float) bound.height() * scale / 100);
        c.drawText(word, -bound.exactCenterX(), -bound.exactCenterY(), p);
      }
      c.restore();
      return;
    }

    float used = 0;
    for (int i = start; i < end; i++) {
      int cp = text[i];
      float u = LetterPatch.advance(cp);
      float center = offset + fitted * (used + u * .5f) / span;
      float cellWidth = fitted * u / span;
      used += u;
      if (space(cp)) continue;
      center += (i - (start + end - 1) * .5f) * spacing;
      Stamp glyph = fonts.stamp(id, cp, bold);
      int index = donor(cp);
      Bitmap shape;
      float h, w, cy;
      if (index >= 0) {
        Rect src = cells[index];
        shape = sample(src);
        reused++;
        h = src.height();
        w =
            Math.min(
                r - l, Math.min(src.width(), one ? Math.max(cellWidth, src.width()) : cellWidth));
        cy = src.exactCenterY();
      } else {
        shape = glyph.image;
        h = Math.min(patch.ink.height() * 1.1f, em * glyph.rect.height() / 96);
        w = em * glyph.rect.width() / 96;
        if (before.length == 0) {
          h = Math.min(patch.ink.height(), em * glyph.rect.height() / 96);
          if (cp < 256 && Character.isUpperCase(cp)) h = patch.ink.height();
        }
        if (cp >= 0x2e80 && Character.isLetterOrDigit(cp)) {
          float pitch = Math.min(patch.ink.height() * 1.28f, cellWidth * (one ? 1.08f : 1));
          w = Math.min(w, pitch * glyph.rect.width() / 88f);
        }
        float maxWidth = one ? r - l : cellWidth * .985f;
        w = Math.min(maxWidth, w);
        cy = yCenter(cp, one ? from : -1, glyph, h, em);
      }
      float halfW = Math.max(.5f, w * .5f * scale / 100 * width / 100),
          halfH = Math.max(.5f, h * .5f * scale / 100);
      center = Math.max(l + halfW, Math.min(r - halfW, center));
      cy = Math.max(halfH, Math.min(patch.h - halfH, cy));
      if (index < 0 && halfH > 42) {
        Paint sharp = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        sharp.setColor(color);
        sharp.setTypeface(fonts.get(id));
        sharp.setTextSize(192);
        if (bold > 0) {
          sharp.setStyle(Paint.Style.FILL_AND_STROKE);
          sharp.setStrokeWidth(bold * .80f);
        }
        String ch = new String(Character.toChars(cp));
        Rect rbox = new Rect();
        sharp.getTextBounds(ch, 0, ch.length(), rbox);
        if (!rbox.isEmpty()) {
          c.save();
          c.translate(center, cy);
          c.scale(2 * halfW / rbox.width(), 2 * halfH / rbox.height());
          c.drawText(ch, -rbox.exactCenterX(), -rbox.exactCenterY(), sharp);
          c.restore();
        }
      } else paint(c, shape, new RectF(center - halfW, cy - halfH, center + halfW, cy + halfH));
      if (index >= 0) shape.recycle();
    }
    c.restore();
  }

  private float oldUnits() {
    float units = 0;
    for (int cp : before) units += LetterPatch.advance(cp);
    return units;
  }

  // Unchanged cells are byte-for-byte copies. For insertions and deletions use the
  // smallest span that also leaves room for insertion, or reflow the selected run.
  Bitmap render(String next) {
    int[] text = next.codePoints().toArray();
    reused = 0;
    int[] clean = patch.pixels.clone();
    List<int[]> edits = new ArrayList<>();
    boolean manual = before.length == 0;
    if (manual) edits.add(new int[] {0, 0, 0, text.length});
    else if (before.length == text.length) {
      for (int i = 0; i < text.length; i++)
        if (text[i] != before[i]) {
          int j = i + 1;
          if (text[i] < 128 && Character.isLetterOrDigit(text[i])) {
            while (j < text.length
                && text[j] < 128
                && Character.isLetterOrDigit(text[j])
                && text[j] != before[j]) j++;
            int last = i + 1, changes = 1;
            boolean lower = false;
            for (int t = i + 1;
                t < text.length && text[t] < 128 && Character.isLetterOrDigit(text[t]);
                t++) {
              if (t > i
                  && cuts[t] > 0
                  && cuts[t] < patch.w
                  && patch.projection[cuts[t] - 1] == 0
                  && patch.projection[cuts[t]] == 0) {
                int left = cuts[t] - 1, right = cuts[t];
                while (left >= 0 && patch.projection[left] == 0) left--;
                while (right < patch.w && patch.projection[right] == 0) right++;
                if (right - left - 1 > .48f * patch.ink.height()) break;
              }
              lower |= Character.isLowerCase(text[t]);
              if (text[t] != before[t]) {
                last = t + 1;
                changes++;
              }
            }
            if (lower && changes >= 3) j = last;
            if (j - i < 3) j = i + 1;
          }
          edits.add(new int[] {i, j, i, j});
          i = j - 1;
        }
    } else {
      int prefix = 0, suffix = 0;
      while (prefix < Math.min(before.length, text.length) && before[prefix] == text[prefix])
        prefix++;
      while (suffix < Math.min(before.length, text.length) - prefix
          && before[before.length - 1 - suffix] == text[text.length - 1 - suffix]) suffix++;
      if (prefix + suffix == before.length
          || text.length - prefix - suffix > 1.55f * (before.length - prefix - suffix))
        prefix = suffix = 0;
      edits.add(new int[] {prefix, before.length - suffix, prefix, text.length - suffix});
    }
    for (int[] e : edits)
      patch.remove(clean, manual ? 0 : cuts[e[0]], manual ? patch.w : cuts[e[1]]);
    Bitmap b = Bitmap.createBitmap(patch.w, patch.h, Bitmap.Config.ARGB_8888);
    b.setPixels(clean, 0, patch.w, 0, 0, patch.w, patch.h);
    Canvas c = new Canvas(b);
    drawPaint.setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN));
    float em = emHeight(face());
    for (int[] e : edits) write(c, text, e[2], e[3], e[0], e[1], em);
    return b;
  }
}
