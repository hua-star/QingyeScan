package io.qingye.scan;

import android.content.*;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.util.*;

final class Art extends View {
  final String name;
  final int tint;
  Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

  Art(Context c, String name, int tint) {
    super(c);
    this.name = name;
    this.tint = tint;
  }

  void path(Canvas c, float... xy) {
    Path v = new Path();
    v.moveTo(xy[0], xy[1]);
    for (int i = 2; i < xy.length; i += 2) v.lineTo(xy[i], xy[i + 1]);
    c.drawPath(v, p);
  }

  void fill(Canvas c, int color, float l, float t, float r, float b, float radius) {
    p.setStyle(Paint.Style.FILL);
    p.setColor(color);
    c.drawRoundRect(l, t, r, b, radius, radius, p);
  }

  protected void onDraw(Canvas c) {
    if (name.equals("art")) {
      float s = Math.min(getWidth() / 130f, getHeight() / 108f);
      c.translate((getWidth() - 130 * s) / 2, (getHeight() - 108 * s) / 2);
      c.scale(s, s);
      c.save();
      c.rotate(12, 68, 55);
      fill(c, 0xff62c3a0, 39, 16, 100, 94, 7);
      c.restore();
      c.save();
      c.rotate(-9, 62, 55);
      fill(c, 0xffd4f2d6, 28, 12, 91, 93, 6);
      fill(c, 0xfffafdf3, 32, 15, 95, 96, 6);
      fill(c, 0xff35947e, 42, 28, 64, 33, 2);
      fill(c, 0xffb6dace, 42, 41, 82, 44, 2);
      fill(c, 0xffb6dace, 42, 49, 75, 52, 2);
      fill(c, 0xffb6dace, 42, 57, 82, 60, 2);
      fill(c, 0xffb6dace, 42, 65, 66, 68, 2);
      fill(c, 0xff6cbca8, 66, 79, 83, 83, 2);
      c.restore();
      fill(c, 0x35aeffaf, 10, 52, 119, 65, 6);
      fill(c, 0xffbcff94, 12, 57, 117, 60, 2);
      p.setColor(0xffbcff94);
      p.setStyle(Paint.Style.STROKE);
      p.setStrokeWidth(2.3f);
      p.setStrokeCap(Paint.Cap.ROUND);
      path(c, 12, 32, 12, 20, 24, 20);
      path(c, 103, 20, 115, 20, 115, 32);
      path(c, 12, 78, 12, 90, 24, 90);
      path(c, 103, 90, 115, 90, 115, 78);
      return;
    }
    float s = Math.min(getWidth(), getHeight()) / 24f;
    c.scale(s, s);
    p.setStyle(Paint.Style.STROKE);
    p.setColor(tint);
    p.setStrokeWidth(1.85f);
    p.setStrokeCap(Paint.Cap.ROUND);
    p.setStrokeJoin(Paint.Join.ROUND);
    switch (name) {
      case "camera":
        path(c, 3, 7, 7, 7, 9, 4, 15, 4, 17, 7, 21, 7, 21, 20, 3, 20, 3, 7);
        c.drawCircle(12, 13, 4, p);
        break;
      case "img":
        c.drawRoundRect(3, 3, 21, 21, 3, 3, p);
        c.drawCircle(8, 8, 1.4f, p);
        path(c, 4, 18, 9, 13, 12, 16, 16, 11, 21, 16);
        break;
      case "search":
        c.drawCircle(10, 10, 7, p);
        path(c, 15, 15, 21, 21);
        break;
      case "ocr":
        path(c, 3, 8, 3, 3, 8, 3);
        path(c, 16, 3, 21, 3, 21, 8);
        path(c, 3, 16, 3, 21, 8, 21);
        path(c, 16, 21, 21, 21, 21, 16);
        path(c, 8, 8, 16, 8);
        path(c, 12, 8, 12, 16);
        break;
      case "pdf":
        path(c, 5, 3, 14, 3, 19, 8, 19, 21, 5, 21, 5, 3);
        path(c, 14, 3, 14, 8, 19, 8);
        path(c, 9, 12, 15, 12);
        path(c, 9, 16, 13, 16);
        break;
      case "id":
        c.drawRoundRect(2, 5, 22, 19, 2, 2, p);
        c.drawCircle(8, 10, 2, p);
        path(c, 5, 15, 6, 14, 10, 14, 11, 15);
        path(c, 14, 10, 19, 10);
        path(c, 14, 14, 17, 14);
        break;
      case "back":
        path(c, 15, 4, 7, 12, 15, 20);
        break;
      case "plus":
        path(c, 4, 12, 20, 12);
        path(c, 12, 4, 12, 20);
        break;
      case "crop":
        path(c, 6, 3, 6, 18, 21, 18);
        path(c, 3, 6, 18, 6, 18, 21);
        path(c, 10, 14, 14, 10);
        break;
      case "type":
        path(c, 3, 8, 3, 5, 17, 5, 17, 8);
        path(c, 10, 5, 10, 19);
        path(c, 6, 19, 12, 19);
        path(c, 15, 16, 20, 11, 22, 13, 17, 18, 14, 19, 15, 16);
        break;
      case "ink":
        path(c, 4, 16, 16, 4, 20, 8, 8, 20, 3, 21, 4, 16);
        path(c, 13, 7, 17, 11);
        path(c, 14, 20, 21, 20);
        break;
      case "pages":
        c.drawRoundRect(6, 3, 20, 18, 2, 2, p);
        path(c, 3, 7, 3, 21, 16, 21);
        path(c, 10, 8, 16, 8);
        path(c, 10, 12, 14, 12);
        break;
      case "sort":
        path(c, 3, 6, 21, 6);
        path(c, 3, 12, 16, 12);
        path(c, 3, 18, 11, 18);
        break;
      case "grid":
        for (int x : new int[] {3, 14})
          for (int y : new int[] {3, 14}) c.drawRoundRect(x, y, x + 7, y + 7, 1, 1, p);
        break;
      case "more":
        p.setStyle(Paint.Style.FILL);
        for (int i = 5; i <= 19; i += 7) c.drawCircle(i, 12, 1.8f, p);
        break;
    }
  }
}

class Board extends View {
  Bitmap image;
  RectF box = new RectF();
  float[] q;
  int handle = -1, tool = 0;
  float zoom = 1, dx, dy, lastX, lastY;
  final ScaleGestureDetector detector;
  Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

  static final class Stroke {
    Path path = new Path();
    int color;
    float width;
    float x, y, endX, endY;
    boolean cover;

    void draw(Canvas c, Paint p, float w, float h) {
      p.setColor(color);
      p.setStrokeWidth(width * w);
      p.setStrokeCap(Paint.Cap.ROUND);
      p.setStrokeJoin(Paint.Join.ROUND);
      if (cover) {
        p.setStyle(Paint.Style.FILL);
        c.drawRect(
            Math.min(x, endX) * w,
            Math.min(y, endY) * h,
            Math.max(x, endX) * w,
            Math.max(y, endY) * h,
            p);
      } else {
        p.setStyle(Paint.Style.STROKE);
        Matrix m = new Matrix();
        m.setScale(w, h);
        Path actual = new Path();
        path.transform(m, actual);
        c.drawPath(actual, p);
      }
    }
  }

  ArrayList<Stroke> strokes = new ArrayList<>();
  Stroke active;

  Board(Context context, Bitmap b) {
    super(context);
    image = b;
    detector =
        new ScaleGestureDetector(
            context,
            new ScaleGestureDetector.SimpleOnScaleGestureListener() {
              public boolean onScale(ScaleGestureDetector d) {
                float old = zoom;
                zoom = Math.max(1, Math.min(6, old * d.getScaleFactor()));
                float x = d.getFocusX() - getWidth() * .5f, y = d.getFocusY() - getHeight() * .5f;
                dx = x - (x - dx) * zoom / old;
                dy = y - (y - dy) * zoom / old;
                invalidate();
                return true;
              }
            });
  }

  float dp(float v) {
    return v * getResources().getDisplayMetrics().density;
  }

  void render(Canvas c, float w, float h) {
    for (Stroke s : strokes) s.draw(c, p, w, h);
  }

  Bitmap painted() {
    Bitmap out = image.copy(Bitmap.Config.ARGB_8888, true);
    render(new Canvas(out), out.getWidth(), out.getHeight());
    return out;
  }

  protected void onDraw(Canvas c) {
    if (image == null || image.isRecycled()) return;
    float pad = dp(q == null ? 8 : 20), sw = getWidth(), sh = getHeight();
    float scale =
        Math.min((sw - 2 * pad) / image.getWidth(), (sh - 2 * pad) / image.getHeight()) * zoom;
    if (scale <= 0) return;
    float w = image.getWidth() * scale, h = image.getHeight() * scale;
    float mx = Math.max(0, (w - sw) / 2), my = Math.max(0, (h - sh) / 2);
    dx = Math.max(-mx, Math.min(mx, dx));
    dy = Math.max(-my, Math.min(my, dy));
    float x = (sw - w) / 2 + dx, y = (sh - h) / 2 + dy;
    box.set(x, y, x + w, y + h);
    p.setColor(Color.WHITE);
    c.drawBitmap(image, null, box, p);
    c.save();
    c.translate(x, y);
    if (q != null) {
      Path line = new Path();
      line.moveTo(q[0] * w, q[1] * h);
      for (int i = 2; i < 8; i += 2) line.lineTo(q[i] * w, q[i + 1] * h);
      line.close();
      p.setStyle(Paint.Style.FILL);
      p.setColor(0x3326e8a1);
      c.drawPath(line, p);
      p.setStyle(Paint.Style.STROKE);
      p.setColor(0xff16bc8b);
      p.setStrokeWidth(dp(2));
      c.drawPath(line, p);
      p.setStyle(Paint.Style.FILL);
      for (int i = 0; i < 8; i += 2) {
        p.setColor(Color.WHITE);
        c.drawCircle(q[i] * w, q[i + 1] * h, dp(10), p);
        p.setColor(0xff04976e);
        c.drawCircle(q[i] * w, q[i + 1] * h, dp(6), p);
      }
    }
    c.clipRect(0, 0, w, h);
    render(c, w, h);
    c.restore();
  }

  public boolean onTouchEvent(MotionEvent e) {
    if (box.width() <= 0) return true;
    float x = e.getX(),
        y = e.getY(),
        u = Math.max(0, Math.min(1, (x - box.left) / box.width())),
        v = Math.max(0, Math.min(1, (y - box.top) / box.height()));
    int a = e.getActionMasked();
    if (q == null && tool == 0) {
      detector.onTouchEvent(e);
      if (a == MotionEvent.ACTION_MOVE && !detector.isInProgress() && e.getPointerCount() == 1) {
        dx += x - lastX;
        dy += y - lastY;
        invalidate();
      }
      lastX = x;
      lastY = y;
      return true;
    }
    if (a == MotionEvent.ACTION_DOWN) {
      if (q != null) {
        double best = dp(55);
        for (int i = 0; i < 8; i += 2) {
          double dist =
              Math.hypot(q[i] * box.width() + box.left - x, q[i + 1] * box.height() + box.top - y);
          if (dist < best) {
            handle = i;
            best = dist;
          }
        }
      } else if (box.contains(x, y) && tool > 0) {
        active = new Stroke();
        strokes.add(active);
        active.x = active.endX = u;
        active.y = active.endY = v;
        active.path.moveTo(u, v);
        active.color =
            tool == 1
                ? 0xff122e54
                : tool == 2
                    ? 0xffc53127
                    : tool == 3 ? 0x65ffdc17 : tool == 4 ? Color.BLACK : Color.WHITE;
        active.cover = tool >= 4;
        active.width = tool == 3 ? .038f : .005f;
      }
    }
    if (handle >= 0) {
      q[handle] = u;
      q[handle + 1] = v;
    }
    if (active != null) {
      active.path.lineTo(u, v);
      active.endX = u;
      active.endY = v;
    }
    if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
      handle = -1;
      active = null;
    }
    invalidate();
    return true;
  }
}
