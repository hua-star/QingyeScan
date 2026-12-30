package io.qingye.scan;

import io.qingye.scan.LetterPatch.Rect;
import java.awt.*;
import java.awt.font.*;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;
import java.util.List;

// Java2D port of the phone's normalized glyph comparison and selective reflow.
final class PrintMatch {
  static final String[] NAMES = {"黑体", "常规", "粗黑", "宋体", "粗宋", "衬线体", "粗衬线", "楷书", "手写体", "导入字体"};
  static final int SIDE = 18;
  static final FontRenderContext FRC = new FontRenderContext(null, true, true);

  static class Fonts {
    final Font[] faces = new Font[NAMES.length];
    final Map<Long, Stamp> templates =
        new LinkedHashMap<>(160, .75f, true) {
          protected boolean removeEldestEntry(Map.Entry<Long, Stamp> entry) {
            return size() > 130;
          }
        };

    Font get(int i) {
      if (faces[i] == null) {
        String name =
            switch (i) {
              case 0, 2 -> Desktop.UI_FONT;
              case 1 -> "SansSerif";
              case 3, 4 -> Desktop.MAC ? "Songti SC" : "SimSun";
              default -> "Serif";
            };
        Font font = new Font(name, i == 2 || i == 4 || i == 6 ? Font.BOLD : Font.PLAIN, 96);
        if (i == 7 || i == 8)
          try {
            font =
                Font.createFont(
                        Font.TRUETYPE_FONT,
                        new File(Desktop.asset(i == 7 ? "ink3.ttf" : "ink0.ttf")))
                    .deriveFont(96f);
          } catch (Exception ignored) {
          }
        faces[i] = font;
      }
      return faces[i];
    }

    void custom(File f) throws Exception {
      faces[9] = Font.createFont(Font.TRUETYPE_FONT, f).deriveFont(96f);
      templates.clear();
    }

    Stamp stamp(int id, int code, int weight) {
      long key = ((long) (id * 128 + weight + 64) << 24) + code;
      return templates.computeIfAbsent(key, k -> new Stamp(get(id), code, weight));
    }
  }

  static void hints(Graphics2D g) {
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    g.setRenderingHint(
        RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
    g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
  }

  static final class Stamp {
    final BufferedImage image;
    final Rect rect;
    final float[] profile;

    Stamp(Font face, int code, int weight) {
      if (!face.canDisplay(code)) face = new Font("SansSerif", Font.PLAIN, 96);
      BufferedImage b = new BufferedImage(156, 156, BufferedImage.TYPE_INT_ARGB);
      Graphics2D g = b.createGraphics();
      hints(g);
      g.setColor(Color.WHITE);
      Shape outline = face.createGlyphVector(FRC, Character.toString(code)).getOutline(22, 111);
      g.fill(outline);
      if (weight > 0) {
        g.setStroke(new BasicStroke(weight * .40f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(outline);
      }
      g.dispose();
      int[] px = Desktop.pixels(b);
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

      image = new BufferedImage(r - l, d - t, BufferedImage.TYPE_INT_ARGB);
      image.setRGB(0, 0, r - l, d - t, px, t * 156 + l, 156);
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

  private BufferedImage sample(Rect src) {
    int w = src.width(), h = src.height();
    BufferedImage b = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
    for (int y = 0; y < h; y++)
      for (int x = 0; x < w; x++) {
        int a = patch.value(x + src.left, y + src.top);
        b.setRGB(x, y, (a < 19 ? 0 : a << 24) | 0xffffff);
      }
    return b;
  }

  private void paint(Graphics2D g, BufferedImage mask, float x, float y, float w, float h) {
    BufferedImage ink =
        new BufferedImage(mask.getWidth(), mask.getHeight(), BufferedImage.TYPE_INT_ARGB_PRE);
    Graphics2D brush = ink.createGraphics();
    brush.drawImage(mask, 0, 0, null);
    brush.setComposite(AlphaComposite.SrcIn);
    brush.setColor(new Color(color, true));
    brush.fillRect(0, 0, ink.getWidth(), ink.getHeight());
    brush.dispose();
    while (ink.getWidth() > 2 * w
        && ink.getHeight() > 2 * h
        && ink.getWidth() > 2
        && ink.getHeight() > 2) {
      BufferedImage next =
          new BufferedImage(
              ink.getWidth() / 2, ink.getHeight() / 2, BufferedImage.TYPE_INT_ARGB_PRE);
      Graphics2D a = next.createGraphics();
      hints(a);
      a.drawImage(ink, 0, 0, next.getWidth(), next.getHeight(), null);
      a.dispose();
      ink = next;
    }
    AffineTransform at = AffineTransform.getTranslateInstance(x, y);
    at.scale(w / ink.getWidth(), h / ink.getHeight());
    g.drawImage(ink, at, null);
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

  private void write(
      Graphics2D root, int[] text, int start, int end, int from, int stop, float em) {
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

    Graphics2D c = (Graphics2D) root.create();
    c.clipRect(l, 0, r - l, patch.h);
    c.translate(shiftX, shiftY);
    c.rotate(Math.toRadians(angle), origin, patch.ink.exactCenterY());
    boolean latin = end - start > 1;
    for (int i = start; i < end; i++) if (text[i] > 127) latin = false;
    if (latin) {
      String word = new String(text, start, end - start);
      Font f = fonts.get(id).deriveFont(Map.of(TextAttribute.TRACKING, spacing / Math.max(1, em)));
      Shape outline = new TextLayout(word, f, FRC).getOutline(null);
      var box = outline.getBounds2D();
      if (!box.isEmpty()) {
        c.translate(zone.exactCenterX(), zone.exactCenterY());
        c.scale(
            fitted / box.getWidth() * width * scale / 10000.,
            zone.height() / box.getHeight() * scale / 100.);
        c.translate(-box.getCenterX(), -box.getCenterY());
        c.setColor(new Color(color, true));
        c.fill(outline);
        if (bold > 0) {
          c.setStroke(new BasicStroke(.36f * bold));
          c.draw(outline);
        }
      }
      c.dispose();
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
      BufferedImage shape;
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
      paint(c, shape, center - halfW, cy - halfH, 2 * halfW, 2 * halfH);
    }
    c.dispose();
  }

  private float oldUnits() {
    float units = 0;
    for (int cp : before) units += LetterPatch.advance(cp);
    return units;
  }

  // Unchanged cells are byte-for-byte copies. For insertions and deletions use the
  // smallest span that also leaves room for insertion, or reflow the selected run.
  BufferedImage render(String next) {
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

    BufferedImage b = new BufferedImage(patch.w, patch.h, BufferedImage.TYPE_INT_ARGB);
    b.setRGB(0, 0, patch.w, patch.h, clean, 0, patch.w);
    Graphics2D c = b.createGraphics();
    hints(c);
    float em = emHeight(face());
    for (int[] e : edits) write(c, text, e[2], e[3], e[0], e[1], em);
    c.dispose();
    return b;
  }
}
